/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.call.impl

import com.google.common.truth.Truth.assertThat
import io.element.android.features.call.api.BridgeCallAction
import io.element.android.features.call.api.getBridgeCallAction
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.BridgeRoomInfo
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import kotlinx.coroutines.test.runTest
import org.junit.Test

class BridgeCallActionTest {
    private val telegramContact = UserId("@telegram_123:example.org")
    private val telegramBot = UserId("@telegrambot:example.org")
    private val portal = BridgeRoomInfo("telegram", "user:123", null, null)

    @Test
    fun `a room needs bridge metadata to identify a ghost-owned conversation`() = runTest {
        val info = aRoomInfo(isDm = true, heroes = listOf(MatrixUser(telegramContact)), roomCreators = listOf(telegramContact))
        val client = FakeMatrixClient().apply { roomBridgesResult = { null } }

        assertThat(client.getBridgeCallAction(FakeBaseRoom(initialRoomInfo = info), info)).isNull()
    }

    @Test
    fun `Telegram groups and ambiguous DMs offer a conversation handoff`() = runTest {
        val group = aRoomInfo(roomCreators = listOf(telegramBot))
        val dm = aRoomInfo(isDm = true, heroes = listOf(MatrixUser(telegramContact)), roomCreators = listOf(telegramBot))
        val client = FakeMatrixClient().apply { roomBridgesResult = { listOf(portal) } }

        assertThat(client.getBridgeCallAction(FakeBaseRoom(initialRoomInfo = group), group)).isEqualTo(BridgeCallAction.OpenInOtherApp)
        client.roomBridgesResult = { listOf(portal, portal.copy(channelId = "user:456")) }
        assertThat(client.getBridgeCallAction(FakeBaseRoom(initialRoomInfo = dm), dm)).isEqualTo(BridgeCallAction.OpenInOtherApp)
    }

    @Test
    fun `Telegram offers a conversation handoff without a verified callable contact`() = runTest {
        val client = FakeMatrixClient().apply { roomBridgesResult = { listOf(portal) } }
        val contacts = listOf(null, A_SESSION_ID, UserId("@instagram_123:example.org"), telegramContact, UserId("@telegram_456:example.org"))

        for (contact in contacts) {
            val info = aRoomInfo(isDm = true, heroes = listOfNotNull(contact?.let { MatrixUser(it) }), roomCreators = listOf(telegramBot))
            assertThat(client.getBridgeCallAction(FakeBaseRoom(initialRoomInfo = info), info)).isEqualTo(BridgeCallAction.OpenInOtherApp)
        }
    }

    @Test
    fun `a legacy Telegram DM can call when the bridge exposes its contact phone`() = runTest {
        val info = aRoomInfo(isDm = true, heroes = listOf(MatrixUser(telegramContact)), roomCreators = listOf(telegramBot))
        val client = FakeMatrixClient().apply {
            roomBridgesResult = { emptyList() }
            bridgeUserIdentifiers = listOf("tel:+12025550123")
        }

        assertThat(client.getBridgeCallAction(FakeBaseRoom(initialRoomInfo = info), info)).isEqualTo(BridgeCallAction.Call)
    }
}
