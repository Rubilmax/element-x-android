/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.timeline

import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.RoomMembershipContent
import io.element.android.libraries.matrix.api.timeline.item.event.TimelineItemEventOrigin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.matrix.rustcomponents.sdk.TimelineDiff
import org.matrix.rustcomponents.sdk.TimelineItem
import timber.log.Timber

internal class MatrixTimelineDiffProcessor(
    private val timelineItems: MutableSharedFlow<List<MatrixTimelineItem>>,
    private val membershipChangeEventReceivedFlow: MutableSharedFlow<Unit>,
    private val syncedEventReceivedFlow: MutableSharedFlow<Unit>,
    private val timelineItemMapper: MatrixTimelineItemMapper,
) {
    private val mutex = Mutex()

    suspend fun postDiffs(diffs: List<TimelineDiff>) {
        mutex.withLock {
            Timber.v("Update timeline items from postDiffs (with ${diffs.size} items) on ${Thread.currentThread()}")
            val items = timelineItems.replayCache.lastOrNull().orEmpty().toMutableList()
            var hasNewEventsFromSync = false
            var hasMembershipChangeEventFromSync = false
            diffs.forEach { diff ->
                items.applyTimelineDiff(diff) { item ->
                    timelineItemMapper.map(item).also { mapped ->
                        if (mapped is MatrixTimelineItem.Event && mapped.event.origin == TimelineItemEventOrigin.SYNC) {
                            hasNewEventsFromSync = true
                            if (mapped.event.content is RoomMembershipContent) {
                                hasMembershipChangeEventFromSync = true
                            }
                        }
                    }
                }
            }
            timelineItems.emit(items)
            if (hasNewEventsFromSync) syncedEventReceivedFlow.emit(Unit)
            if (hasMembershipChangeEventFromSync) membershipChangeEventReceivedFlow.emit(Unit)
        }
    }
}

internal inline fun <T> MutableList<T>.applyTimelineDiff(diff: TimelineDiff, mapItem: (TimelineItem) -> T) {
    when (diff) {
        is TimelineDiff.Append -> diff.values.forEach { add(mapItem(it)) }
        is TimelineDiff.PushBack -> add(mapItem(diff.value))
        is TimelineDiff.PushFront -> add(0, mapItem(diff.value))
        is TimelineDiff.Set -> set(diff.index.toInt(), mapItem(diff.value))
        is TimelineDiff.Insert -> add(diff.index.toInt(), mapItem(diff.value))
        is TimelineDiff.Remove -> removeAt(diff.index.toInt())
        is TimelineDiff.Reset -> {
            clear()
            diff.values.forEach { add(mapItem(it)) }
        }
        TimelineDiff.PopFront -> removeFirstOrNull()
        TimelineDiff.PopBack -> removeLastOrNull()
        TimelineDiff.Clear -> clear()
        is TimelineDiff.Truncate -> subList(diff.length.toInt(), size).clear()
    }
}
