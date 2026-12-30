/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.datasource

import io.element.android.features.home.impl.components.MAX_ROOM_LIST_RECEIPT_AVATARS
import io.element.android.features.home.impl.model.RoomListReadReceiptKey
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.model.readReceiptKey
import io.element.android.libraries.matrix.api.roomlist.RoomListReadReceipts
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEmpty
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

private const val RECEIPT_CACHE_SIZE = 200
private val INITIAL_RECEIPT_TIMEOUT = 250.milliseconds

internal class RoomListReadReceiptStore(private val roomListService: RoomListService) {
    private val cache = MutableStateFlow(persistentMapOf<RoomListReadReceiptKey, RoomListReadReceipts>())
    val receipts: StateFlow<ImmutableMap<RoomListReadReceiptKey, RoomListReadReceipts>> = cache

    suspend fun awaitInitialReceipts(
        summaries: Flow<ImmutableList<RoomListRoomSummary>>,
        visibleRange: Flow<IntRange>,
    ): ImmutableList<RoomListRoomSummary>? = withTimeoutOrNull(INITIAL_RECEIPT_TIMEOUT) {
        combine(summaries, visibleRange, receipts) { rooms, range, cachedReceipts ->
            rooms.takeIf { cachedReceipts.keys.containsAll(it.receiptKeys(range)) }
        }
            .filterNotNull()
            .first()
    }

    suspend fun observe(summaries: Flow<List<RoomListRoomSummary>>, visibleRange: Flow<IntRange>) = coroutineScope {
        val observers = mutableMapOf<RoomListReadReceiptKey, Job>()
        val lock = Mutex()
        combine(summaries, visibleRange) { rooms, range ->
            rooms.receiptKeys(range) + rooms.receiptKeys(range.withRoomPrefetch())
        }.distinctUntilChanged().collect { keys ->
            lock.withLock {
                (observers.keys - keys).forEach { observers.remove(it)?.cancel() }
                (keys - observers.keys).forEach { key ->
                    observers[key] = launch {
                        roomListService.observeReadReceipts(key.roomId, key.eventTimestamp, MAX_ROOM_LIST_RECEIPT_AVATARS)
                            .onEmpty { emit(cache.value[key] ?: RoomListReadReceipts(emptyList(), 0)) }
                            .collect { receipts ->
                                lock.withLock {
                                    ensureActive()
                                    cache.update { current ->
                                        val updated = current.putting(key, receipts)
                                        val oldestInactive = if (updated.size > RECEIPT_CACHE_SIZE) {
                                            updated.keys.firstOrNull { it !in observers }
                                        } else {
                                            null
                                        }
                                        oldestInactive?.let(updated::removing) ?: updated
                                    }
                                }
                            }
                    }
                }
            }
        }
    }

    private fun List<RoomListRoomSummary>.receiptKeys(range: IntRange): Set<RoomListReadReceiptKey> {
        val indicesInList = range.first.coerceAtLeast(0)..range.last.coerceAtMost(lastIndex)
        return indicesInList.mapNotNullTo(mutableSetOf()) { this[it].readReceiptKey }
    }
}
