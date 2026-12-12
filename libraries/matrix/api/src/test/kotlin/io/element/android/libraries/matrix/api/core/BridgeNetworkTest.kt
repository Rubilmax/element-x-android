/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.core

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.test.room.aRoomInfo
import org.junit.Test

class BridgeNetworkTest {
    @Test
    fun `recognises bridge user ids and bots`() {
        val users = mapOf(
            "instagram_123" to BridgeNetwork.Instagram,
            "whatsapp_123" to BridgeNetwork.WhatsApp,
            "_whatsapp_lid-456" to BridgeNetwork.WhatsApp,
            "facebook_123" to BridgeNetwork.Messenger,
            "messenger_123" to BridgeNetwork.Messenger,
            "_meta_123" to BridgeNetwork.Messenger,
            "metabot" to BridgeNetwork.Messenger,
            "signal_1234abcd" to BridgeNetwork.Signal,
            "telegram_123" to BridgeNetwork.Telegram,
            "discord_123" to BridgeNetwork.Discord,
            "slack_123" to BridgeNetwork.Slack,
            "gmessages_123" to BridgeNetwork.GoogleMessages,
            "instagrambot" to BridgeNetwork.Instagram,
            "whatsappbot" to BridgeNetwork.WhatsApp,
            "facebookbot" to BridgeNetwork.Messenger,
        )
        for ((localpart, expectedNetwork) in users) {
            assertThat(UserId("@$localpart:example.org").bridgeNetwork).isEqualTo(expectedNetwork)
        }
    }

    @Test
    fun `leaves native and ambiguous ids unbadged`() {
        for (localpart in listOf("alice", "instagram_fan", "whatsapp_", "whatsapp_lid-", "meta_fan")) {
            assertThat(UserId("@$localpart:example.org").bridgeNetwork).isNull()
        }
    }

    @Test
    fun `identifies a bridge from the room creator or direct chat contact`() {
        val portal = aRoomInfo(roomCreators = listOf(UserId("@whatsappbot:example.org")))
        assertThat(portal.bridgeNetwork).isEqualTo(BridgeNetwork.WhatsApp)
        val directChat = aRoomInfo(
            isDm = true,
            heroes = listOf(MatrixUser(userId = UserId("@instagram_123:example.org"))),
        )
        assertThat(directChat.bridgeNetwork).isEqualTo(BridgeNetwork.Instagram)
        assertThat(directChat.copy(isDm = false).bridgeNetwork).isNull()
        val messengerPortal = aRoomInfo(roomCreators = listOf(UserId("@metabot:example.org")))
        assertThat(messengerPortal.bridgeNetwork).isEqualTo(BridgeNetwork.Messenger)
        assertThat(aRoomInfo().bridgeNetwork).isNull()
    }
}
