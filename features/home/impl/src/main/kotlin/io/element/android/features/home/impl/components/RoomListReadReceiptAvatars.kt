/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.home.impl.model.LatestEvent
import io.element.android.features.home.impl.model.aRoomListRoomSummary
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.roomlist.RoomListReadReceipts
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.ui.model.getAvatarData
import io.element.android.libraries.ui.strings.CommonPlurals
import io.element.android.libraries.ui.strings.CommonStrings

internal const val MAX_ROOM_LIST_RECEIPT_AVATARS = 4

@Composable
internal fun RoomListReadReceiptAvatars(receipts: RoomListReadReceipts, modifier: Modifier = Modifier) {
    val firstReader = receipts.readers.firstOrNull() ?: return
    val firstName = firstReader.displayName ?: firstReader.userId.value
    val remaining = receipts.totalCount - receipts.readers.size
    val description = when {
        receipts.totalCount == 1 -> stringResource(CommonStrings.a11y_read_receipts_single, firstName)
        receipts.totalCount == 2 && receipts.readers.size == 2 -> {
            val secondReader = receipts.readers[1]
            stringResource(CommonStrings.a11y_read_receipts_multiple, firstName, secondReader.displayName ?: secondReader.userId.value)
        }
        else -> {
            val otherReaders = receipts.totalCount - 1
            pluralStringResource(CommonPlurals.a11y_read_receipts_multiple_with_others, otherReaders, firstName, otherReaders)
        }
    }
    val bubble = Modifier
        .clip(CircleShape)
        .background(ElementTheme.colors.bgCanvasDefault)
        .padding(1.dp)
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy((-4).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        receipts.readers.forEach { reader ->
            Avatar(
                modifier = bubble,
                avatarData = reader.getAvatarData(AvatarSize.TimelineReadReceipt, showBadge = false),
                avatarType = AvatarType.User,
            )
        }
        if (remaining > 0) {
            Box(
                modifier = bubble
                    .clip(CircleShape)
                    .background(ElementTheme.colors.bgSubtlePrimary)
                    .heightIn(min = AvatarSize.TimelineReadReceipt.dp)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "+$remaining",
                    style = ElementTheme.typography.fontBodyXsMedium,
                    color = ElementTheme.colors.textSecondary,
                )
            }
        }
    }
}

@PreviewsDayNight
@Composable
internal fun RoomListReadReceiptsPreview(
    @PreviewParameter(RoomListReadReceiptsPreviewParam::class) receipts: RoomListReadReceipts,
) = ElementPreview {
    val count = receipts.totalCount
    RoomSummaryRow(
        room = aRoomListRoomSummary(
            id = "!receipts$count:example.org",
            name = when (count) {
                0 -> "No recipients have read"
                1 -> "1 recipient"
                else -> "$count recipients"
            },
            timestamp = "12:04",
            latestEvent = LatestEvent.Synced("See you tomorrow!", isOwnMessage = true),
        ),
        hideInviteAvatars = false,
        isInviteSeen = false,
        onClick = {},
        previewReadReceipts = receipts,
        eventSink = {},
    )
}

internal class RoomListReadReceiptsPreviewParam : PreviewParameterProvider<RoomListReadReceipts> {
    override val values: Sequence<RoomListReadReceipts>
        get() {
            val readers = listOf("Amara", "Leo", "Priya", "Sofia").mapIndexed { index, name ->
                MatrixUser(UserId("@reader$index:example.org"), displayName = name)
            }
            val bridgedReaders = listOf(
                MatrixUser(UserId("@instagram_123:example.org"), displayName = "Amara", avatarUrl = "mxc://example.org/amara"),
                MatrixUser(UserId("@instagram_456:example.org"), displayName = "Leo"),
            )
            return sequenceOf(0, 1, 2, 3, 4, 10, 15).map { count ->
                RoomListReadReceipts(readers.take(count), count)
            } + RoomListReadReceipts(bridgedReaders, bridgedReaders.size)
        }
}
