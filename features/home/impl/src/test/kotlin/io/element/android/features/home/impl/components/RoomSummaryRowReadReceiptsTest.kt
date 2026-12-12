/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.home.impl.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import com.google.common.truth.Truth.assertThat
import io.element.android.features.home.impl.model.LatestEvent
import io.element.android.features.home.impl.model.aRoomListRoomSummary
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.matrix.api.core.BridgeNetwork
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.roomlist.RoomListReadReceipts
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.ui.model.avatarBadge
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import org.robolectric.annotation.Config

class RoomSummaryRowReadReceiptsTest : RobolectricTest() {
    @Test
    @Config(qualifiers = "en")
    fun `shows the readers of the latest outgoing message`() = runAndroidComposeUiTest<ComponentActivity> {
        val room = aRoomListRoomSummary(
            latestEvent = LatestEvent.Synced("See you tomorrow!", isOwnMessage = true, readReceiptEventTimestamp = 42L),
            avatarData = AvatarData(
                id = "!room:example.org",
                name = "Room",
                size = AvatarSize.RoomListItem,
                badge = BridgeNetwork.WhatsApp.avatarBadge,
            ),
        )
        val alice = MatrixUser(UserId("@instagram_123:example.org"), displayName = "Alice")
        val bob = MatrixUser(UserId("@bob:example.org"), displayName = "Bob")
        val receipts = MutableStateFlow(RoomListReadReceipts(listOf(alice), totalCount = 1))
        val requests = mutableListOf<Triple<RoomId, Long, Int>>()

        setContent {
            RoomSummaryRow(
                room = room,
                hideInviteAvatars = false,
                isInviteSeen = false,
                onClick = {},
                observeReadReceipts = { roomId, timestamp, maxProfiles ->
                    requests += Triple(roomId, timestamp, maxProfiles)
                    receipts
                },
                eventSink = {},
            )
        }

        onNodeWithContentDescription("WhatsApp").assertIsDisplayed()
        onNodeWithContentDescription("Instagram", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithContentDescription("Previous message read by Alice").assertIsDisplayed()

        runOnIdle { receipts.value = RoomListReadReceipts(listOf(alice, bob), totalCount = 2) }
        onNodeWithContentDescription("Previous message read by Alice and Bob").assertIsDisplayed()

        runOnIdle { receipts.value = RoomListReadReceipts(listOf(alice, bob), totalCount = 3) }
        onNodeWithContentDescription("Previous message read by Alice and 2 others").assertIsDisplayed()

        assertThat(requests).containsExactly(Triple(room.roomId, 42L, MAX_ROOM_LIST_RECEIPT_AVATARS))
    }
}
