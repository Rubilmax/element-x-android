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

        assertThat(links).containsExactly(
            BridgeAppLink("ig://direct_v2?id=123456", "com.instagram.android"),
            BridgeAppLink("https://www.instagram.com/direct/t/123456/", null, browserOnly = true),
        ).inOrder()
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

        assertThat(bridgeAppLinks(BridgeNetwork.WhatsApp, bridgeInfo, userId, emptyList(), isAudioCall = null)).containsExactly(
            BridgeAppLink(null, "com.whatsapp", whatsAppChatId = "12025550123@lid"),
            BridgeAppLink(null, "com.whatsapp.w4b", whatsAppChatId = "12025550123@lid"),
        ).inOrder()
    }

    @Test
    fun `WhatsApp opens the portal phone number if the profile disagrees`() {
        val bridgeInfo = BridgeRoomInfo("whatsapp", "12025550123@s.whatsapp.net", null, "https://wa.me/12025550999")
        val userId = UserId("@_whatsapp_12025550999:example.org")

        val links = bridgeAppLinks(BridgeNetwork.WhatsApp, bridgeInfo, userId, listOf("tel:+12025550999"), isAudioCall = true)

        assertThat(links.mapNotNull { it.url }.distinct()).containsExactly("whatsapp://send?phone=12025550123", "https://wa.me/12025550123")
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
    fun `opening a Telegram DM with a phone number never starts a call`() {
        val bridge = BridgeRoomInfo("telegram", "user:123", null, null)
        val user = UserId("@_telegram_123:example.org")
        val links = bridgeAppLinks(BridgeNetwork.Telegram, bridge, user, listOf("tel:+12025550123"), isAudioCall = null)

        assertThat(links.map { it.url }.distinct()).containsExactly("https://t.me/+12025550123", "tg://openmessage?user_id=123").inOrder()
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
    fun `Messenger uses the portal and opens the recipient when no portal ID exists`() {
        val bridge = BridgeRoomInfo("facebook", "fb:123456", null, "https://m.me/alice")
        val user = UserId("@_facebook_654321:example.org")

        assertThat(bridgeAppLinks(BridgeNetwork.Messenger, bridge, user, emptyList(), isAudioCall = false)).containsExactly(
            BridgeAppLink("https://m.me/alice", "com.facebook.orca"),
            BridgeAppLink("fb-messenger://user/654321", "com.facebook.orca"),
            BridgeAppLink("https://m.me/alice", null),
            BridgeAppLink("https://www.facebook.com/messages/t/123456/", null, browserOnly = true),
        ).inOrder()
        assertThat(bridgeAppLinks(BridgeNetwork.Messenger, null, user, emptyList(), isAudioCall = null).first())
            .isEqualTo(BridgeAppLink("https://m.me/654321", "com.facebook.orca"))
        assertThat(bridgeAppLinks(BridgeNetwork.Messenger, null, null, emptyList(), isAudioCall = false)).isEmpty()
        val malformed = bridge.copy(channelId = "fb:invalid", externalUrl = "https://m.me.evil.example/alice")
        assertThat(bridgeAppLinks(BridgeNetwork.Messenger, malformed, UserId("@_telegram_123:example.org"), emptyList(), isAudioCall = false)).isEmpty()
    }

    @Test
    fun `Instagram DMs prefer the bridge contact handle and fall back to the thread link`() {
        val bridge = BridgeRoomInfo("instagram", "non-numeric", null, "https://www.instagram.com/direct/t/123456/")
        val user = UserId("@_instagram_654321:example.org")
        val links = bridgeAppLinks(BridgeNetwork.Instagram, bridge, user, listOf("instagram:element.x"), isAudioCall = null)

        assertThat(links).containsExactly(
            BridgeAppLink("https://ig.me/m/element.x", "com.instagram.android"),
            BridgeAppLink("ig://direct_v2?id=123456", "com.instagram.android"),
            BridgeAppLink("https://ig.me/m/element.x", null),
            BridgeAppLink("https://www.instagram.com/direct/t/123456/", null, browserOnly = true),
        ).inOrder()
        assertThat(bridgeAppLinks(BridgeNetwork.Instagram, null, null, emptyList(), isAudioCall = true)).isEmpty()
    }

    @Test
    fun `Instagram uses a direct message URL supplied by the bridge`() {
        val url = "https://ig.me/m/element.x"
        val bridge = BridgeRoomInfo("instagram", null, null, url)
        assertThat(bridgeAppLinks(BridgeNetwork.Instagram, bridge, null, emptyList(), isAudioCall = null, isDirect = true)).containsExactly(
            BridgeAppLink(url, "com.instagram.android"),
            BridgeAppLink(url, null),
        ).inOrder()
        assertThat(bridgeAppLinks(BridgeNetwork.Instagram, bridge, null, emptyList(), isAudioCall = null, isDirect = false)).isEmpty()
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

        assertThat(bridgeAppLinks(BridgeNetwork.WhatsApp, null, user, emptyList(), isAudioCall = true).mapNotNull { it.url }.distinct())
            .containsExactly("whatsapp://send?phone=12025550123", "https://wa.me/12025550123")
        val lidLinks = bridgeAppLinks(BridgeNetwork.WhatsApp, group.copy(channelId = "34@lid"), user, profile, isAudioCall = false)
        assertThat(lidLinks.mapNotNull { it.url }.distinct())
            .containsExactly("whatsapp://send?phone=12025550999", "https://wa.me/12025550999")
        assertThat(bridgeAppLinks(BridgeNetwork.WhatsApp, group, user, profile, isAudioCall = null, isDirect = false)).containsExactly(
            BridgeAppLink(null, "com.whatsapp", whatsAppChatId = "123456@g.us"),
            BridgeAppLink(null, "com.whatsapp.w4b", whatsAppChatId = "123456@g.us"),
        ).inOrder()
        val matchingPortal = group.copy(channelId = "12025550123@s.whatsapp.net", externalUrl = "https://wa.me/12025550123/")
        assertThat(bridgeAppLinks(BridgeNetwork.WhatsApp, matchingPortal, user, profile, isAudioCall = true).first())
            .isEqualTo(BridgeAppLink("https://wa.me/12025550123/", "com.whatsapp"))
    }

    @Test
    fun `WhatsApp restores the JID for legacy LID contacts and numeric group IDs`() {
        val contact = UserId("@whatsapp_lid-12025550123:example.org")
        val group = BridgeRoomInfo("whatsapp", "120363012345678901", null, null)
        assertThat(bridgeAppLinks(BridgeNetwork.WhatsApp, null, contact, emptyList(), isAudioCall = null).first().whatsAppChatId)
            .isEqualTo("12025550123@lid")
        assertThat(bridgeAppLinks(BridgeNetwork.WhatsApp, group, null, emptyList(), isAudioCall = null).first().whatsAppChatId)
            .isEqualTo("120363012345678901@g.us")
    }

    @Test
    fun `WhatsApp uses group invite links when the bridge has no group ID`() {
        val url = "https://chat.whatsapp.com/ExampleGroupInvite"
        val group = BridgeRoomInfo("whatsapp", null, null, url)
        assertThat(bridgeAppLinks(BridgeNetwork.WhatsApp, group, null, emptyList(), isAudioCall = null)).containsExactly(
            BridgeAppLink(url, "com.whatsapp"),
            BridgeAppLink(url, "com.whatsapp.w4b"),
            BridgeAppLink(url, null),
        ).inOrder()
    }

    @Test
    fun `Messenger opens a direct chat by portal ID without a contact profile`() {
        val bridge = BridgeRoomInfo("facebook", "123456", null, null)

        assertThat(bridgeAppLinks(BridgeNetwork.Messenger, bridge, null, emptyList(), isAudioCall = null, isDirect = true)).containsExactly(
            BridgeAppLink("https://m.me/123456", "com.facebook.orca"),
            BridgeAppLink("fb-messenger://user/123456", "com.facebook.orca"),
            BridgeAppLink("https://m.me/123456", null),
            BridgeAppLink("https://www.facebook.com/messages/t/123456/", null, browserOnly = true),
        ).inOrder()
    }

    @Test
    fun `Messenger uses a group invite supplied by the bridge when there is no thread ID`() {
        val invite = "https://m.me/j/ExampleGroupInvite"
        val bridge = BridgeRoomInfo("facebook", null, null, invite)

        assertThat(bridgeAppLinks(BridgeNetwork.Messenger, bridge, null, emptyList(), isAudioCall = null)).containsExactly(
            BridgeAppLink(invite, "com.facebook.orca"),
            BridgeAppLink(invite, null),
        ).inOrder()
    }

    @Test
    fun `Messenger opens the group thread with a matching web fallback`() {
        val bridge = BridgeRoomInfo("facebook", "fb:123456", null, "https://www.messenger.com/t/123456")
        val member = UserId("@_facebook_654321:example.org")
        assertThat(bridgeAppLinks(BridgeNetwork.Messenger, bridge, member, emptyList(), isAudioCall = null, isDirect = false)).containsExactly(
            BridgeAppLink("fb-messenger://groupthreadfbid/123456", "com.facebook.orca"),
            BridgeAppLink("https://www.facebook.com/messages/t/123456/", null, browserOnly = true),
        ).inOrder()
    }

    @Test
    fun `Messenger preserves the bridge URL for encrypted web threads`() {
        val url = "https://www.facebook.com/messages/e2ee/t/123456/"
        val bridge = BridgeRoomInfo("facebook", null, null, url)

        assertThat(bridgeAppLinks(BridgeNetwork.Messenger, bridge, null, emptyList(), isAudioCall = null)).containsExactly(
            BridgeAppLink("fb-messenger://groupthreadfbid/123456", "com.facebook.orca"),
            BridgeAppLink(url, null, browserOnly = true),
        ).inOrder()
    }
}
