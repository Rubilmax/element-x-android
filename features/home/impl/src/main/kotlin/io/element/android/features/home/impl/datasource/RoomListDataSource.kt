/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.datasource

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.home.impl.filters.countRoomListFilters
import io.element.android.features.home.impl.filters.selection.FilterSelectionState
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.libraries.androidutils.diff.DiffCacheUpdater
import io.element.android.libraries.androidutils.diff.MutableListDiffCache
import io.element.android.libraries.androidutils.system.DateTimeObserver
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.coroutine.childScope
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.notificationsettings.NotificationSettingsService
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.api.spaces.SpaceServiceFilter
import io.element.android.services.analytics.api.AnalyticsService
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds

private const val PAGE_SIZE = 20
private const val ROOM_PREFETCH_COUNT = 20
private const val SUBSCRIBE_TO_VISIBLE_ROOMS_DEBOUNCE_IN_MILLIS = 300L
private const val PAGINATION_THRESHOLD = 3 * PAGE_SIZE
private val INITIAL_VISIBLE_RANGE = 0 until PAGE_SIZE

internal fun IntRange.withRoomPrefetch(): IntRange = if (isEmpty()) {
    this
} else {
    (first - ROOM_PREFETCH_COUNT).coerceAtLeast(0)..(last + ROOM_PREFETCH_COUNT)
}

@Inject
@SingleIn(SessionScope::class)
class RoomListDataSource(
    private val roomListService: RoomListService,
    private val roomListRoomSummaryFactory: RoomListRoomSummaryFactory,
    private val coroutineDispatchers: CoroutineDispatchers,
    private val notificationSettingsService: NotificationSettingsService,
    @SessionCoroutineScope
    private val sessionCoroutineScope: CoroutineScope,
    private val dateTimeObserver: DateTimeObserver,
    private val analyticsService: AnalyticsService,
) {
    init {
        observeNotificationSettings()
        observeDateTimeChanges()
    }

    private val roomList = roomListService.createRoomList(
        pageSize = PAGE_SIZE,
        source = RoomList.Source.All,
        coroutineScope = sessionCoroutineScope
    )
    private val favoriteRoomList = MutableStateFlow(roomListService.allRooms)
    private var favoriteRoomListScope: CoroutineScope? = null
    private var currentFilter = RoomListFilter.all()
    private val _roomSummariesFlow = MutableSharedFlow<ImmutableList<RoomListRoomSummary>>(replay = 1)
    private val visibleRange = MutableStateFlow<IntRange?>(null)
    private val receiptRange = visibleRange.map { it ?: INITIAL_VISIBLE_RANGE }.distinctUntilChanged()
    private val receiptStore = RoomListReadReceiptStore(roomListService)

    private val lock = Mutex()
    private val diffCache = MutableListDiffCache<RoomListRoomSummary>()
    private val diffCacheUpdater = DiffCacheUpdater<RoomSummary, RoomListRoomSummary>(diffCache = diffCache, detectMoves = true) { old, new ->
        old?.roomId == new?.roomId
    }

    internal val readReceipts = receiptStore.receipts

    val roomSummariesFlow: Flow<ImmutableList<RoomListRoomSummary>> = flow {
        _roomSummariesFlow.onEach { if (it.isEmpty()) emit(it) }.first { it.isNotEmpty() }
        // Wait within one startup budget, following room list changes while receipts load.
        val initialRooms = receiptStore.awaitInitialReceipts(_roomSummariesFlow, receiptRange) ?: _roomSummariesFlow.replayCache.last()
        emit(initialRooms)
        emitAll(_roomSummariesFlow.dropWhile { it === initialRooms })
    }

    val loadingState = roomList.loadingState

    internal fun filterCounts(
        chips: List<FilterSelectionState>,
        selectedSpace: SpaceServiceFilter?,
        spaces: List<SpaceServiceFilter>,
    ) = roomListService.allRooms.summaries
        .map { countRoomListFilters(it, chips, selectedSpace, spaces) }
        .distinctUntilChanged()
        .flowOn(coroutineDispatchers.computation)

    fun launchIn(coroutineScope: CoroutineScope): Job = coroutineScope.launch {
        launch { receiptStore.observe(_roomSummariesFlow, receiptRange) }
        launch { subscribeToVisibleRooms() }
        favoriteRoomList.collectLatest { list ->
            val favoritesFlow = list.summaries
                .onStart { if (list.summaries.replayCache.isEmpty()) emit(emptyList()) }
                .map { summaries -> summaries.filter { it.info.isFavorite } }
                .distinctUntilChanged()
                .flowOn(coroutineDispatchers.computation)
            combine(roomList.summaries, favoritesFlow) { summaries, favorites ->
                summaries.withPinnedFavorites(favorites)
            }
                .distinctUntilChanged()
                .collect { replaceWith(it) }
        }
    }

    suspend fun updateFilter(filter: RoomListFilter) {
        lock.withLock {
            if (filter != currentFilter) {
                favoriteRoomListScope?.cancel()
                favoriteRoomListScope = null
                favoriteRoomList.value = if (filter == RoomListFilter.all()) {
                    roomListService.allRooms
                } else {
                    // Load matching favorites independently so they can be pinned before their page is loaded.
                    val scope = sessionCoroutineScope.childScope(coroutineDispatchers.computation, "FavoriteRoomList")
                    favoriteRoomListScope = scope
                    roomListService.createRoomList(
                        pageSize = Int.MAX_VALUE,
                        source = RoomList.Source.All,
                        coroutineScope = scope,
                        initialFilter = RoomListFilter.all(filter, RoomListFilter.Favorite),
                    )
                }
                currentFilter = filter
            }
            roomList.updateFilter(filter)
        }
    }

    fun updateVisibleRange(range: IntRange, coroutineScope: CoroutineScope) {
        visibleRange.value = range.takeUnless { it.isEmpty() }
        if (range.isEmpty()) return
        val displayedCount = _roomSummariesFlow.replayCache.lastOrNull().orEmpty().size
        if (range.last >= displayedCount - PAGINATION_THRESHOLD) {
            coroutineScope.launch { roomList.loadMore() }
        }
    }

    fun onRoomListHidden() {
        visibleRange.value = IntRange.EMPTY
    }

    private suspend fun subscribeToVisibleRooms() {
        visibleRange.collectLatest { range ->
            if (range == null || range.isEmpty()) return@collectLatest
            // Cancel pending subscriptions as soon as the viewport changes or disappears.
            delay(SUBSCRIBE_TO_VISIBLE_ROOMS_DEBOUNCE_IN_MILLIS)
            val rooms = _roomSummariesFlow.replayCache.lastOrNull().orEmpty()
            val roomIds = range.mapNotNull { rooms.getOrNull(it)?.roomId }
            if (roomIds.isEmpty()) return@collectLatest
            val prefetchRoomIds = range.withRoomPrefetch().mapNotNull { index ->
                rooms.getOrNull(index)?.roomId?.takeUnless { index in range }
            }
            roomListService.subscribeToVisibleRooms(roomIds, prefetchRoomIds)
        }
    }

    @OptIn(FlowPreview::class)
    private fun observeNotificationSettings() {
        notificationSettingsService.notificationSettingsChangeFlow
            .debounce(0.5.seconds)
            .onEach {
                roomList.rebuildSummaries()
                favoriteRoomList.value.rebuildSummaries()
            }
            .launchIn(sessionCoroutineScope)
    }

    private fun observeDateTimeChanges() {
        dateTimeObserver.changes
            .onEach { event ->
                when (event) {
                    is DateTimeObserver.Event.TimeZoneChanged -> rebuildAllRoomSummaries()
                    is DateTimeObserver.Event.DateChanged -> rebuildAllRoomSummaries()
                }
            }
            .launchIn(sessionCoroutineScope)
    }

    private suspend fun replaceWith(roomSummaries: List<RoomSummary>) = withContext(coroutineDispatchers.computation) {
        lock.withLock {
            diffCacheUpdater.updateWith(roomSummaries)
            buildAndEmitAllRooms(roomSummaries)
        }
    }

    private suspend fun buildAndEmitAllRooms(roomSummaries: List<RoomSummary>, useCache: Boolean = true) {
        // Used to detect duplicates in the room list summaries - see comment below
        data class CacheResult(val index: Int, val fromCache: Boolean)

        val cachingResults = mutableMapOf<RoomId, MutableList<CacheResult>>()

        val roomListRoomSummaries = diffCache.indices().mapNotNull { index ->
            if (useCache) {
                diffCache.get(index)?.let { cachedItem ->
                    // Add the cached item to the caching results
                    val pairs = cachingResults.getOrDefault(cachedItem.roomId, mutableListOf())
                    pairs.add(CacheResult(index, fromCache = true))
                    cachingResults[cachedItem.roomId] = pairs
                    cachedItem
                } ?: run {
                    roomSummaries.getOrNull(index)?.roomId?.let {
                        // Add the non-cached item to the caching results
                        val pairs = cachingResults.getOrDefault(it, mutableListOf())
                        pairs.add(CacheResult(index, fromCache = false))
                        cachingResults[it] = pairs
                    }
                    buildAndCacheItem(roomSummaries, index)
                }
            } else {
                roomSummaries.getOrNull(index)?.roomId?.let {
                    // Add the non-cached item to the caching results
                    val pairs = cachingResults.getOrDefault(it, mutableListOf())
                    pairs.add(CacheResult(index, fromCache = false))
                    cachingResults[it] = pairs
                }
                buildAndCacheItem(roomSummaries, index)
            }
        }

        // TODO remove once https://github.com/element-hq/element-x-android/issues/5031 has been confirmed as fixed
        val duplicates = cachingResults.filter { (_, operations) -> operations.size > 1 }
        if (duplicates.isNotEmpty()) {
            analyticsService.trackError(
                IllegalStateException(
                    "Found duplicates in room summaries after a local UI update: $duplicates. " +
                        "This could be a race condition/caching issue of some kind"
                )
            )

            // Remove duplicates before emitting the new values
            _roomSummariesFlow.emit(roomListRoomSummaries.distinctBy { it.roomId }.toImmutableList())
        } else {
            _roomSummariesFlow.emit(roomListRoomSummaries.toImmutableList())
        }
    }

    private fun buildAndCacheItem(roomSummaries: List<RoomSummary>, index: Int): RoomListRoomSummary? {
        val roomListSummary = roomSummaries.getOrNull(index)?.let { roomListRoomSummaryFactory.create(it) }
        diffCache[index] = roomListSummary
        return roomListSummary
    }

    private suspend fun rebuildAllRoomSummaries() {
        lock.withLock {
            roomList.summaries.replayCache.firstOrNull()?.let { roomSummaries ->
                val favorites = favoriteRoomList.value.summaries.replayCache.lastOrNull().orEmpty().filter { it.info.isFavorite }
                val displayedSummaries = roomSummaries.withPinnedFavorites(favorites)
                diffCacheUpdater.updateWith(displayedSummaries)
                buildAndEmitAllRooms(displayedSummaries, useCache = false)
            }
        }
    }

    private fun List<RoomSummary>.withPinnedFavorites(favorites: List<RoomSummary>): List<RoomSummary> {
        if (favorites.isEmpty()) return sortedByDescending { it.info.isFavorite }
        val favoriteIds = favorites.mapTo(HashSet()) { it.roomId }
        return favorites + filterNot { it.roomId in favoriteIds }
    }
}
