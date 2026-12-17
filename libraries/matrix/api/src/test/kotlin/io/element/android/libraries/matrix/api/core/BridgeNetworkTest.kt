/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.core

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.room.BridgeRoomInfo
import io.element.android.libraries.matrix.api.room.resolveNetwork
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

    @Test
    fun `bridge protocol aliases identify the remote app`() {
        val supportedProtocols = mapOf(
            "INSTAGRAMGO" to BridgeNetwork.Instagram,
            "whatsapp" to BridgeNetwork.WhatsApp,
            "signal" to BridgeNetwork.Signal,
            "telegram" to BridgeNetwork.Telegram,
            "slackgo" to BridgeNetwork.Slack,
        )
        for ((protocol, network) in supportedProtocols) {
            assertThat(BridgeRoomInfo(protocol, null, null, null).resolveNetwork(BridgeNetwork.Discord)).isEqualTo(network)
        }
        val meta = BridgeRoomInfo("metago", null, null, null)
        assertThat(meta.resolveNetwork(BridgeNetwork.Instagram)).isEqualTo(BridgeNetwork.Instagram)
        assertThat(meta.resolveNetwork(BridgeNetwork.Messenger)).isEqualTo(BridgeNetwork.Messenger)
        assertThat(meta.resolveNetwork(BridgeNetwork.Discord)).isNull()
        assertThat(meta.copy(protocolId = "unknown").resolveNetwork(BridgeNetwork.Messenger)).isNull()
    }
}
