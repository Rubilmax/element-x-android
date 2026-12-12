/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.components.avatar.internal

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.components.avatar.anAvatarData
import io.element.android.libraries.designsystem.components.avatar.avatarShape
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import kotlinx.collections.immutable.toImmutableList

@Composable
internal fun RoomAvatar(
    avatarData: AvatarData,
    avatarType: AvatarType.Room,
    modifier: Modifier = Modifier,
    hideAvatarImage: Boolean = false,
    forcedAvatarSize: Dp? = null,
    contentDescription: String? = null,
) {
    when {
        avatarType.isTombstoned -> {
            TombstonedRoomAvatar(
                size = forcedAvatarSize ?: avatarData.size.dp,
                modifier = modifier,
                avatarShape = avatarType.avatarShape(),
                contentDescription = contentDescription
            )
        }
        !avatarData.url.isNullOrBlank() || avatarType.heroes.isEmpty() -> {
            InitialOrImageAvatar(
                avatarData = avatarData,
                hideAvatarImage = hideAvatarImage,
                avatarShape = avatarType.avatarShape(),
                forcedAvatarSize = forcedAvatarSize,
                modifier = modifier,
                contentDescription = contentDescription,
            )
        }
        else -> {
            AvatarCluster(
                avatars = avatarType.heroes,
                // Note: even for a room avatar, we use AvatarType.User here to display the avatar of heroes
                avatarType = AvatarType.User,
                modifier = modifier,
                hideAvatarImages = hideAvatarImage,
                contentDescription = contentDescription,
                forcedAvatarSize = forcedAvatarSize ?: avatarData.size.dp,
                reserveBadgeSpace = avatarData.badge != null,
            )
        }
    }
}

internal class AvatarTypeRoomPreviewParam : PreviewParameterProvider<AvatarType.Room> {
    override val values = sequence {
        yield(AvatarType.Room())
        val names = listOf("Alice", "Bob", "Carol", "David", "Eve")
        for (participantCount in 1..names.size) {
            for (photoCount in 0..participantCount) {
                val participants = names.take(participantCount).mapIndexed { index, name ->
                    anAvatarData(
                        id = "@${name.lowercase()}:example.org",
                        name = name,
                        url = if (index >= participantCount - photoCount) "mxc://example.org/$name" else null,
                    )
                }.toImmutableList()
                yield(AvatarType.Room(heroes = participants))
            }
        }
    }
}

@PreviewsDayNight
@Composable
internal fun RoomAvatarPreview(@PreviewParameter(AvatarTypeRoomPreviewParam::class) avatarType: AvatarType.Room) = ElementPreview {
    RoomAvatar(
        avatarData = anAvatarData(id = "!room:example.org", name = "Room", size = AvatarSize.RoomListItem),
        avatarType = avatarType,
        modifier = Modifier.padding(4.dp),
    )
}
