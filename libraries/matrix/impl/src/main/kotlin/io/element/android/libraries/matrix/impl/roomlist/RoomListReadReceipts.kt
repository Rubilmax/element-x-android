/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.roomlist

import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.roomlist.RoomListReadReceipts
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.impl.timeline.applyTimelineDiff
import io.element.android.libraries.matrix.impl.timeline.timelineDiffFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import org.matrix.rustcomponents.sdk.MsgLikeKind
import org.matrix.rustcomponents.sdk.Receipt
import org.matrix.rustcomponents.sdk.Room
import org.matrix.rustcomponents.sdk.TimelineItem
import org.matrix.rustcomponents.sdk.TimelineItemContent
import org.matrix.rustcomponents.sdk.use

internal fun Room.observeReadReceipts(eventTimestamp: Long, maxProfiles: Int): Flow<RoomListReadReceipts> = flow {
    val serviceMembers = roomInfo().serviceMembers.toSet()
    val items = mutableListOf<ReceiptTimelineEvent?>()
    val profiles = mutableMapOf<String, MatrixUser>()
    timeline().use { timeline ->
        emitAll(
            timeline.timelineDiffFlow()
                .map { diffs ->
                    diffs.forEach { diff ->
                        diff.use { items.applyTimelineDiff(it, TimelineItem::toReceiptEvent) }
                    }
                    items.readersForPreview(eventTimestamp, serviceMembers)
                }
                .distinctUntilChanged()
                .map { readers ->
                    val visibleReaders = readers.take(maxProfiles)
                    profiles.keys.retainAll(visibleReaders.toSet())
                    RoomListReadReceipts(
                        readers = visibleReaders.map { userId ->
                            profiles[userId] ?: loadReaderProfile(userId)?.also { profiles[userId] = it } ?: MatrixUser(UserId(userId))
                        },
                        totalCount = readers.size,
                    )
                }
        )
    }
}

private suspend fun Room.loadReaderProfile(userId: String): MatrixUser? = runCatchingExceptions {
    val member = member(userId)
    MatrixUser(UserId(userId), member.displayName, member.avatarUrl)
}.getOrNull()

private data class ReceiptTimelineEvent(
    val timestamp: Long,
    val ownSender: String?,
    val receipts: Map<String, Receipt>,
)

private fun TimelineItem.toReceiptEvent(): ReceiptTimelineEvent? = asEvent()?.use { event ->
    if (event.isRemote) {
        val kind = (event.content as? TimelineItemContent.MsgLike)?.content?.kind
        val ownMessage = event.isOwn && (kind is MsgLikeKind.Message || kind is MsgLikeKind.Sticker)
        ReceiptTimelineEvent(event.timestamp.toLong(), event.sender.takeIf { ownMessage }, event.readReceipts)
    } else {
        null
    }
}

private fun List<ReceiptTimelineEvent?>.readersForPreview(eventTimestamp: Long, serviceMembers: Set<String>): List<String> {
    // The Rust room preview exposes the timestamp and sender but has no event ID.
    // Skip ambiguous matches rather than attach another message's receipts.
    val index = indices.singleOrNull { i -> this[i]?.let { it.timestamp == eventTimestamp && it.ownSender != null } == true }
        ?: return emptyList()
    val ownSender = this[index]?.ownSender
    // A receipt on a later event in the same timeline also covers the preview.
    return subList(index, size)
        .asReversed()
        .asSequence()
        .filterNotNull()
        .flatMap { it.receipts.asSequence() }
        .filter { (userId, _) -> userId != ownSender && userId !in serviceMembers }
        .distinctBy { it.key }
        .sortedWith(compareByDescending<Map.Entry<String, Receipt>> { it.value.timestamp }.thenBy { it.key })
        .map { it.key }
        .toList()
}
