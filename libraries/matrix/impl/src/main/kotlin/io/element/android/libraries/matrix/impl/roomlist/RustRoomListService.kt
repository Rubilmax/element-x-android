/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.roomlist

import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomlist.DynamicRoomList
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.impl.room.RoomSyncSubscriber
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.matrix.rustcomponents.sdk.Membership
import org.matrix.rustcomponents.sdk.Room
import org.matrix.rustcomponents.sdk.RoomListServiceState
import org.matrix.rustcomponents.sdk.RoomListServiceSyncIndicator
import org.matrix.rustcomponents.sdk.use
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import org.matrix.rustcomponents.sdk.RoomListService as InnerRustRoomListService

private val SERVICE_MEMBER_SYNC_RETRY_DELAY = 30.seconds

internal class RustRoomListService(
    private val innerRoomListService: InnerRustRoomListService,
    private val sessionDispatcher: CoroutineDispatcher,
    private val roomListFactory: RoomListFactory,
    private val roomSyncSubscriber: RoomSyncSubscriber,
    private val sessionCoroutineScope: CoroutineScope,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) : RoomListService {
    private val _isInitialSyncDone = AtomicBoolean(false)
    override val isInitialSyncDone: Boolean get() = _isInitialSyncDone.get()

    private val visibleRoomsForMemberSync = MutableSharedFlow<Set<RoomId>>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val serviceMemberSyncRetryAfter = mutableMapOf<RoomId, TimeMark>()

    init {
        sessionCoroutineScope.launch(sessionDispatcher) {
            // Finish in-flight loads even when the viewport changes, and skip queued rooms that are no longer visible.
            visibleRoomsForMemberSync.collect { roomIds ->
                roomIds.forEach { roomId ->
                    if (roomId in visibleRoomsForMemberSync.replayCache.last()) {
                        runCatchingExceptions {
                            innerRoomListService.roomOrNull(roomId)?.use { syncServiceMembersForPreview(roomId, it) }
                        }.onFailure {
                            Timber.w(it, "Failed to sync service members for room %s", roomId)
                        }
                    }
                }
            }
        }
    }

    override fun createRoomList(
        pageSize: Int,
        source: RoomList.Source,
        coroutineScope: CoroutineScope,
        initialFilter: RoomListFilter,
    ): DynamicRoomList {
        return roomListFactory.createRoomList(
            pageSize = pageSize,
            coroutineContext = sessionDispatcher,
            coroutineScope = coroutineScope,
            initialFilter = initialFilter,
        ) {
            when (source) {
                RoomList.Source.All -> innerRoomListService.allRooms()
            }
        }
    }

    override suspend fun subscribeToVisibleRooms(roomIds: List<RoomId>, prefetchRoomIds: List<RoomId>) {
        roomSyncSubscriber.batchSubscribe(roomIds + prefetchRoomIds)
        visibleRoomsForMemberSync.tryEmit(roomIds.toSet())
    }

    override fun observeReadReceipts(roomId: RoomId, eventTimestamp: Long, maxProfiles: Int) = flow {
        innerRoomListService.roomOrNull(roomId)?.use { room ->
            emitAll(room.observeReadReceipts(eventTimestamp, maxProfiles))
        }
    }.catch {
        Timber.w(it, "Failed to observe room preview receipts for %s", roomId)
    }.flowOn(sessionDispatcher)

    private suspend fun syncServiceMembersForPreview(roomId: RoomId, room: Room) {
        if (serviceMemberSyncRetryAfter[roomId]?.hasNotPassedNow() == true) return
        if (room.activeMembersCount() <= 2uL) return
        val info = room.roomInfo()
        if (
            info.membership != Membership.JOINED ||
            info.isDm ||
            !info.serviceMembersCanAffectRoomPreview() ||
            info.activeMembersCount <= 2uL + info.activeServiceMembersCount
        ) {
            return
        }

        val knownServiceMembers = room.knownServiceMembers()
        val knownActiveServiceCount = knownServiceMembers.count { it.isActive() }.toULong()
        val unknownServiceCount = (info.serviceMembers.size - knownServiceMembers.size).coerceAtLeast(0).toULong()
        if (
            info.activeMembersCount > 2uL + knownActiveServiceCount &&
            info.activeMembersCount <= 2uL + knownActiveServiceCount + unknownServiceCount
        ) {
            // Sync lazy-loaded memberships only if the missing data can change the preview.
            runCatchingExceptions {
                room.activeHumanMemberIds()
            }.onFailure {
                serviceMemberSyncRetryAfter.entries.removeAll { (_, retryAfter) -> retryAfter.hasPassedNow() }
                serviceMemberSyncRetryAfter[roomId] = timeSource.markNow() + SERVICE_MEMBER_SYNC_RETRY_DELAY
            }.getOrThrow()
        }
    }

    override val allRooms: RoomList = roomListFactory.createRoomList(
        pageSize = Int.MAX_VALUE,
        coroutineContext = sessionDispatcher,
        coroutineScope = sessionCoroutineScope,
    ) {
        innerRoomListService.allRooms()
    }

    override val syncIndicator: StateFlow<RoomListService.SyncIndicator> =
        innerRoomListService.syncIndicator()
            .map { it.toSyncIndicator() }
            .onEach { syncIndicator ->
                Timber.d("SyncIndicator = $syncIndicator")
            }
            .distinctUntilChanged()
            .stateIn(sessionCoroutineScope, SharingStarted.Eagerly, RoomListService.SyncIndicator.Hide)

    override val state: StateFlow<RoomListService.State> =
        innerRoomListService.stateFlow()
            .map { it.toRoomListState() }
            .onEach { state ->
                Timber.d("RoomList state=$state")
                if (state == RoomListService.State.Running) {
                    _isInitialSyncDone.set(true)
                }
            }
            .distinctUntilChanged()
            .stateIn(sessionCoroutineScope, SharingStarted.Eagerly, RoomListService.State.Idle)
}

private fun RoomListServiceState.toRoomListState(): RoomListService.State {
    return when (this) {
        RoomListServiceState.INITIAL,
        RoomListServiceState.RECOVERING,
        RoomListServiceState.SETTING_UP -> RoomListService.State.Idle
        RoomListServiceState.RUNNING -> RoomListService.State.Running
        RoomListServiceState.ERROR -> RoomListService.State.Error
        RoomListServiceState.TERMINATED -> RoomListService.State.Terminated
    }
}

private fun RoomListServiceSyncIndicator.toSyncIndicator(): RoomListService.SyncIndicator {
    return when (this) {
        RoomListServiceSyncIndicator.SHOW -> RoomListService.SyncIndicator.Show
        RoomListServiceSyncIndicator.HIDE -> RoomListService.SyncIndicator.Hide
    }
}
