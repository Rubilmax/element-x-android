/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.call.impl

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.BridgeNetwork
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.BridgeRoomInfo
import io.element.android.libraries.matrix.api.room.resolveNetwork
import org.junit.Test

class BridgeAppLinksTest {
    @Test
    fun `Telegram falls back to the chat when the bridge only exposes a user ID`() {
        val links = bridgeAppLinks(BridgeNetwork.Telegram, null, UserId("@_telegram_123:example.org"), emptyList(), isAudioCall = false)

        assertThat(links.first()).isEqualTo(BridgeAppLink("tg://openmessage?user_id=123", "org.telegram.messenger"))
    }

    @Test
    fun `Instagram opens the thread published by the bridge`() {
        val bridgeInfo = BridgeRoomInfo("instagram", "123456", null, null)

        val links = bridgeAppLinks(BridgeNetwork.Instagram, bridgeInfo, null, emptyList(), isAudioCall = true)

        assertThat(links).containsExactly(BridgeAppLink("https://www.instagram.com/direct/t/123456/", "com.instagram.android"))
    }

    @Test
    fun `an app link from another domain is ignored`() {
        val bridgeInfo = BridgeRoomInfo("discordgo", "123456", null, "https://discord.com.example.org/channels/@me/654321")

        val links = bridgeAppLinks(BridgeNetwork.Discord, bridgeInfo, null, emptyList(), isAudioCall = true)

        assertThat(links).containsExactly(BridgeAppLink("https://discord.com/channels/@me/123456", "com.discord"))
    }

    @Test
    fun `a WhatsApp LID is never treated as a phone number`() {
        val bridgeInfo = BridgeRoomInfo("whatsapp", "12025550123@lid", null, null)
        val userId = UserId("@_whatsapp_12025550123:example.org")

        assertThat(bridgeAppLinks(BridgeNetwork.WhatsApp, bridgeInfo, userId, emptyList(), isAudioCall = true)).isEmpty()
    }

    @Test
    fun `WhatsApp opens the portal phone number if the profile disagrees`() {
        val bridgeInfo = BridgeRoomInfo("whatsapp", "12025550123@s.whatsapp.net", null, "https://wa.me/12025550999")
        val userId = UserId("@_whatsapp_12025550999:example.org")

        val links = bridgeAppLinks(BridgeNetwork.WhatsApp, bridgeInfo, userId, listOf("tel:+12025550999"), isAudioCall = true)

        assertThat(links.map { it.url }.distinct()).containsExactly("whatsapp://send?phone=12025550123", "https://wa.me/12025550123")
    }

    @Test
    fun `Telegram falls back to the portal when the profile belongs to a different contact`() {
        val bridgeInfo = BridgeRoomInfo("telegram", "user:123", null, null)
        val userId = UserId("@_telegram_456:example.org")

        val links = bridgeAppLinks(BridgeNetwork.Telegram, bridgeInfo, userId, listOf("tel:+12025550123"), isAudioCall = true)

        assertThat(links.map { it.url }.distinct()).containsExactly("tg://openmessage?user_id=123")
    }

    @Test
    fun `Telegram honours a legacy numeric DM portal over a conflicting profile`() {
        val bridgeInfo = BridgeRoomInfo("telegram", "123", null, null)
        val userId = UserId("@_telegram_456:example.org")

        val links = bridgeAppLinks(BridgeNetwork.Telegram, bridgeInfo, userId, listOf("tel:+12025550123"), isAudioCall = true)

        assertThat(links.map { it.url }.distinct()).containsExactly("tg://openmessage?user_id=123")
    }

    @Test
    fun `Telegram opens a channel without trying to call a member`() {
        val bridgeInfo = BridgeRoomInfo("telegram", "channel:123", null, "https://t.me/bridged_channel")
        val userId = UserId("@_telegram_456:example.org")

        val links = bridgeAppLinks(BridgeNetwork.Telegram, bridgeInfo, userId, listOf("tel:+12025550123"), isAudioCall = false)

        assertThat(links.map { it.url }.distinct()).containsExactly("https://t.me/bridged_channel")
    }

    @Test
    fun `Slack opens a DM using the team and channel from the portal ID`() {
        val bridgeInfo = BridgeRoomInfo("slack", "T123-D456", null, null)

        val links = bridgeAppLinks(BridgeNetwork.Slack, bridgeInfo, null, emptyList(), isAudioCall = true)

        assertThat(links).containsExactly(BridgeAppLink("slack://channel?team=T123&id=D456", "com.Slack"))
    }

    @Test
    fun `Google Messages recognises the SMS and RCS protocol IDs`() {
        val smsBridge = BridgeRoomInfo("gmessages-sms", "1", null, null)
        val rcsBridge = BridgeRoomInfo("gmessages-rcs", "1", null, null)

        assertThat(smsBridge.resolveNetwork(BridgeNetwork.GoogleMessages)).isEqualTo(BridgeNetwork.GoogleMessages)
        assertThat(rcsBridge.resolveNetwork(BridgeNetwork.GoogleMessages)).isEqualTo(BridgeNetwork.GoogleMessages)
    }

    @Test
    fun `explicit Messenger protocol takes precedence over an Instagram hint`() {
        val bridge = BridgeRoomInfo("facebook", "123456", null, null)

        assertThat(bridge.resolveNetwork(BridgeNetwork.Instagram)).isEqualTo(BridgeNetwork.Messenger)
    }

    @Test
    fun `Messenger prefers the portal links and falls back to the remote recipient`() {
        val bridge = BridgeRoomInfo("facebook", "fb:123456", null, "https://m.me/alice")
        val user = UserId("@_facebook_654321:example.org")

        assertThat(bridgeAppLinks(BridgeNetwork.Messenger, bridge, user, emptyList(), isAudioCall = false)).containsExactly(
            BridgeAppLink("https://m.me/alice", "com.facebook.orca"),
            BridgeAppLink("https://www.messenger.com/t/123456", "com.facebook.orca"),
            BridgeAppLink("https://m.me/654321", "com.facebook.orca"),
        ).inOrder()
        assertThat(bridgeAppLinks(BridgeNetwork.Messenger, null, null, emptyList(), isAudioCall = false)).isEmpty()
        val malformed = bridge.copy(channelId = "fb:invalid", externalUrl = "https://m.me.evil.example/alice")
        assertThat(bridgeAppLinks(BridgeNetwork.Messenger, malformed, UserId("@_telegram_123:example.org"), emptyList(), isAudioCall = false)).isEmpty()
    }

    @Test
    fun `Instagram accepts verified thread and profile links when there is no numeric thread ID`() {
        val bridge = BridgeRoomInfo("instagram", "non-numeric", null, "https://www.instagram.com/direct/t/123456/")
        val links = bridgeAppLinks(BridgeNetwork.Instagram, bridge, null, listOf("instagram:element.x"), isAudioCall = true)

        assertThat(links).containsExactly(
            BridgeAppLink("https://www.instagram.com/direct/t/123456/", "com.instagram.android"),
            BridgeAppLink("https://ig.me/m/element.x", "com.instagram.android"),
        ).inOrder()
        assertThat(bridgeAppLinks(BridgeNetwork.Instagram, null, null, emptyList(), isAudioCall = true)).isEmpty()
    }

    @Test
    fun `Signal accepts bridge links and unambiguous international numbers`() {
        val bridge = BridgeRoomInfo("signal", null, null, "https://signal.me/#eu/remote-user")
        val links = bridgeAppLinks(BridgeNetwork.Signal, bridge, null, listOf("tel:+12025550123"), isAudioCall = true)

        assertThat(links).containsExactly(
            BridgeAppLink("https://signal.me/#eu/remote-user", "org.thoughtcrime.securesms"),
            BridgeAppLink("https://signal.me/#p/+12025550123", "org.thoughtcrime.securesms"),
        ).inOrder()
        assertThat(bridgeAppLinks(BridgeNetwork.Signal, null, null, listOf("tel:+12025550123", "tel:+12025550999"), isAudioCall = true)).isEmpty()
    }

    @Test
    fun `Google Messages accepts a verified SMS destination and rejects raw domestic numbers`() {
        val bridge = BridgeRoomInfo("gmessages-rcs", null, null, "smsto:+12025550123")

        assertThat(bridgeAppLinks(BridgeNetwork.GoogleMessages, bridge, null, listOf("tel:+12025550123"), isAudioCall = false))
            .containsExactly(BridgeAppLink("smsto:+12025550123", "com.google.android.apps.messaging"))
        assertThat(bridgeAppLinks(BridgeNetwork.GoogleMessages, null, null, listOf("tel:2025550123"), isAudioCall = false)).isEmpty()
    }

    @Test
    fun `Telegram opens group chats without looking up a user call`() {
        val bridge = BridgeRoomInfo("telegram", "chat:123456", null, null)

        assertThat(bridgeAppLinks(BridgeNetwork.Telegram, bridge, null, emptyList(), isAudioCall = false).map { it.url }.distinct())
            .containsExactly("tg://openmessage?chat_id=123456")
        assertThat(bridgeAppLinks(BridgeNetwork.Telegram, bridge.copy(channelId = "chat:0"), null, emptyList(), isAudioCall = false)).isEmpty()
        assertThat(bridgeAppLinks(BridgeNetwork.Telegram, bridge.copy(channelId = "chat:invalid"), null, emptyList(), isAudioCall = false)).isEmpty()
    }

    @Test
    fun `Discord builds a server channel link only with a valid channel`() {
        val bridge = BridgeRoomInfo("discordgo", "123456", "222222", null)

        assertThat(bridgeAppLinks(BridgeNetwork.Discord, bridge, null, emptyList(), isAudioCall = true))
            .containsExactly(BridgeAppLink("https://discord.com/channels/222222/123456", "com.discord"))
        assertThat(bridgeAppLinks(BridgeNetwork.Discord, bridge.copy(networkId = "invalid"), null, emptyList(), isAudioCall = true)).isEmpty()
        assertThat(bridgeAppLinks(BridgeNetwork.Discord, null, null, emptyList(), isAudioCall = true)).isEmpty()
    }

    @Test
    fun `Slack takes the team from bridge metadata for a bare channel ID`() {
        val bridge = BridgeRoomInfo("slack", "D456", "T123", "https://app.slack.com/client/T123/D456/")

        assertThat(bridgeAppLinks(BridgeNetwork.Slack, bridge, null, emptyList(), isAudioCall = false)).containsExactly(
            BridgeAppLink("https://app.slack.com/client/T123/D456/", "com.Slack"),
            BridgeAppLink("slack://channel?team=T123&id=D456", "com.Slack"),
        ).inOrder()
        assertThat(bridgeAppLinks(BridgeNetwork.Slack, bridge.copy(channelId = "bad", networkId = "bad", externalUrl = null), null, emptyList(), false))
            .isEmpty()
        assertThat(bridgeAppLinks(BridgeNetwork.Slack, bridge.copy(channelId = "bad", externalUrl = null), null, emptyList(), isAudioCall = false))
            .isEmpty()
        assertThat(bridgeAppLinks(BridgeNetwork.Slack, null, null, emptyList(), isAudioCall = false)).isEmpty()
    }

    @Test
    fun `WhatsApp opens legacy or profile phone numbers only for direct chats`() {
        val user = UserId("@_whatsapp_12025550123:example.org")
        val group = BridgeRoomInfo("whatsapp", "123456@g.us", null, null)
        val profile = listOf("tel:+12025550999")

        assertThat(bridgeAppLinks(BridgeNetwork.WhatsApp, null, user, emptyList(), isAudioCall = true).map { it.url }.distinct())
            .containsExactly("whatsapp://send?phone=12025550123", "https://wa.me/12025550123")
        assertThat(bridgeAppLinks(BridgeNetwork.WhatsApp, group.copy(channelId = "34@lid"), user, profile, isAudioCall = false).map { it.url }.distinct())
            .containsExactly("whatsapp://send?phone=12025550999", "https://wa.me/12025550999")
        assertThat(bridgeAppLinks(BridgeNetwork.WhatsApp, group, user, profile, isAudioCall = true)).isEmpty()
        val matchingPortal = group.copy(channelId = "12025550123@s.whatsapp.net", externalUrl = "https://wa.me/12025550123/")
        assertThat(bridgeAppLinks(BridgeNetwork.WhatsApp, matchingPortal, user, profile, isAudioCall = true).first())
            .isEqualTo(BridgeAppLink("https://wa.me/12025550123/", "com.whatsapp"))
    }
}
