/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.components.avatar.internal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.components.avatar.anAvatarData
import io.element.android.libraries.designsystem.components.avatar.avatarShape
import io.element.android.libraries.designsystem.preview.ElementThemedPreview
import io.element.android.libraries.designsystem.preview.PreviewGroup
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import java.util.Collections
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val MAX_AVATAR_COUNT = 4

@Composable
internal fun AvatarCluster(
    avatars: ImmutableList<AvatarData>,
    avatarType: AvatarType,
    modifier: Modifier = Modifier,
    hideAvatarImages: Boolean = false,
    contentDescription: String? = null,
    forcedAvatarSize: Dp? = null,
    reserveBadgeSpace: Boolean = false,
) {
    val limitedAvatars = remember(avatars) {
        avatars.sortedWith(compareBy({ it.url.isNullOrBlank() }, { it.id })).take(MAX_AVATAR_COUNT).also {
            if (it.size == MAX_AVATAR_COUNT) {
                // Place the fourth avatar in the bottom-right slot.
                Collections.swap(it, 2, 3)
            }
        }
    }
    val numberOfAvatars = limitedAvatars.size
    val firstAvatar = limitedAvatars.firstOrNull() ?: error("Unsupported number of avatars: 0")
    val size = forcedAvatarSize ?: firstAvatar.size.dp
    when (numberOfAvatars) {
        1 -> {
            InitialOrImageAvatar(
                avatarData = firstAvatar,
                hideAvatarImage = hideAvatarImages,
                avatarShape = avatarType.avatarShape(size),
                forcedAvatarSize = size,
                modifier = modifier,
                contentDescription = contentDescription,
            )
        }
        else -> {
            // A full collage puts a portrait directly under the bridge badge.
            val clusterSize = if (reserveBadgeSpace && numberOfAvatars == MAX_AVATAR_COUNT) size * 0.8f else size
            val angle = 2 * Math.PI / numberOfAvatars
            val offsetRadius = when (numberOfAvatars) {
                2 -> clusterSize.value / 4.2
                3 -> clusterSize.value / 4.0
                4 -> clusterSize.value / 3.1
                else -> error("Unsupported number of heroes: $numberOfAvatars")
            }
            val heroAvatarSize = when (numberOfAvatars) {
                2 -> clusterSize / 2.2f
                3 -> clusterSize / 2.4f
                4 -> clusterSize / 2.2f
                else -> error("Unsupported number of heroes: $numberOfAvatars")
            }
            val angleOffset = when (numberOfAvatars) {
                2 -> PI
                3 -> 7 * PI / 6
                4 -> 13 * PI / 4
                else -> error("Unsupported number of heroes: $numberOfAvatars")
            }
            Box(
                modifier = modifier
                    .size(size)
                    .wrapContentSize(AbsoluteAlignment.TopLeft)
                    .size(clusterSize)
                    .semantics {
                        contentDescription?.let { this.contentDescription = it }
                    },
                contentAlignment = Alignment.Center,
            ) {
                limitedAvatars.forEachIndexed { index, heroAvatar ->
                    val xOffset = (offsetRadius * cos(angle * index.toDouble() + angleOffset)).dp
                    val yOffset = (offsetRadius * sin(angle * index.toDouble() + angleOffset)).dp
                    Box(
                        modifier = Modifier
                            .size(heroAvatarSize)
                            .offset(
                                x = xOffset,
                                y = yOffset,
                            )
                    ) {
                        InitialOrImageAvatar(
                            avatarData = heroAvatar,
                            hideAvatarImage = hideAvatarImages,
                            avatarShape = avatarType.avatarShape(heroAvatarSize),
                            forcedAvatarSize = heroAvatarSize,
                            modifier = Modifier,
                            contentDescription = null,
                        )
                    }
                }
            }
        }
    }
}

@Preview(group = PreviewGroup.Avatars)
@Composable
internal fun AvatarClusterPreview() = ElementThemedPreview {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(
            AvatarType.User,
            AvatarType.Room(),
            AvatarType.Space(),
        ).forEach { avatarType ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (ngOfAvatars in 1..5) {
                    AvatarCluster(
                        avatars = List(ngOfAvatars) { anAvatarData(it) }.toImmutableList(),
                        avatarType = avatarType,
                    )
                }
            }
        }
    }
}

private fun anAvatarData(i: Int) = anAvatarData(
    id = ('A' + i).toString(),
    name = ('A' + i).toString()
)
