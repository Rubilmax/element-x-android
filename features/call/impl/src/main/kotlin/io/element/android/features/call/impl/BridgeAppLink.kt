/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.call.impl

import io.element.android.features.call.api.bridgePhoneNumber
import io.element.android.features.call.api.telegramContactMatchesPortal
import io.element.android.libraries.matrix.api.core.BridgeNetwork
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.core.bridgeNetwork
import io.element.android.libraries.matrix.api.room.BridgeRoomInfo

internal data class BridgeAppLink(
    val url: String?,
    val packageName: String?,
    val whatsAppChatId: String? = null,
    val browserOnly: Boolean = false,
)

internal fun bridgeAppLinks(
    network: BridgeNetwork,
    bridgeInfo: BridgeRoomInfo?,
    directUserId: UserId?,
    identifiers: List<String>,
    isAudioCall: Boolean?,
    isDirect: Boolean = directUserId != null,
): List<BridgeAppLink> {
    val ghostId = directUserId
        ?.takeIf { it.bridgeNetwork == network }
        ?.extractedDisplayName
        ?.removePrefix("_")
        ?.substringAfter('_', missingDelimiterValue = "")
    val channelId = bridgeInfo?.channelId
    val externalUrl = bridgeInfo?.externalUrl?.takeIf { network.conversationUrl.matches(it) }
    val phone = bridgePhoneNumber(identifiers)
    val urls = when (network) {
        BridgeNetwork.Telegram -> {
            val ghostContactId = ghostId?.positiveId()
            val portalContactId = channelId?.takeIf { it.startsWith("user:") || ghostContactId != null }?.removePrefix("user:")?.positiveId()
            val portalChatId = channelId?.takeIf { it.startsWith("chat:") }?.removePrefix("chat:")?.positiveId()
            val contactMatches = directUserId?.takeIf { it.bridgeNetwork == network }?.let { telegramContactMatchesPortal(it, channelId) } == true
            val username = identifiers.firstIdentifier("telegram:", TELEGRAM_USERNAME).takeIf { contactMatches }
            val contactPhone = phone.takeIf { contactMatches }
            // Telegram's Android handler looks up the number and presents a call confirmation.
            val callUrl = if (isAudioCall != null && contactPhone != null) {
                "tg://call?phone=${contactPhone.removePrefix("+")}&format=${if (isAudioCall) "audio" else "video"}"
            } else {
                null
            }
            listOfNotNull(
                callUrl,
                externalUrl,
                username?.let { "https://t.me/$it" },
                contactPhone?.let { "https://t.me/$it" },
                portalChatId?.let { "tg://openmessage?chat_id=$it" },
                (portalContactId ?: ghostContactId.takeIf { channelId == null })?.let { "tg://openmessage?user_id=$it" },
            )
        }
        BridgeNetwork.WhatsApp -> return whatsAppLinks(channelId, externalUrl, ghostId, phone, isDirect)
        BridgeNetwork.Signal -> listOfNotNull(externalUrl, phone?.let { "https://signal.me/#p/$it" })
        BridgeNetwork.Instagram -> {
            val handle = identifiers.firstIdentifier("instagram:", INSTAGRAM_HANDLE).takeIf { isDirect }
            val dmUrl = externalUrl?.takeIf { it.startsWith("https://ig.me/") && isDirect } ?: handle?.let { "https://ig.me/m/$it" }
            val thread = externalUrl?.substringAfter("/direct/t/", "")?.trimEnd('/')?.takeIf(NUMERIC_ID::matches)
                ?: channelId?.takeIf(NUMERIC_ID::matches)
            // The web thread URL can send Android users to the Instagram home screen.
            return listOfNotNull(
                dmUrl?.let { BridgeAppLink(it, "com.instagram.android") },
                thread?.let { BridgeAppLink("ig://direct_v2?id=$it", "com.instagram.android") },
                dmUrl?.let { BridgeAppLink(it, null) },
                thread?.let { BridgeAppLink("https://www.instagram.com/direct/t/$it/", null, browserOnly = true) },
            )
        }
        BridgeNetwork.Messenger -> {
            val thread = externalUrl?.substringAfter("/t/", "")?.trimEnd('/')?.takeIf(NUMERIC_ID::matches)
                ?: channelId?.removePrefix("fb:")?.takeIf(NUMERIC_ID::matches)
            val recipient = (ghostId?.takeIf(NUMERIC_ID::matches) ?: thread).takeIf { isDirect }
            val dmUrl = externalUrl?.takeIf { it.startsWith("https://m.me/") && isDirect } ?: recipient?.let { "https://m.me/$it" }
            val groupInvite = externalUrl?.takeIf { it.startsWith("https://m.me/j/") && !isDirect }
            val webThread = externalUrl?.takeIf { it.contains("facebook.com/messages/") }
                ?: thread?.let { "https://www.facebook.com/messages/t/$it/" }
            return listOfNotNull(
                dmUrl?.let { BridgeAppLink(it, "com.facebook.orca") },
                recipient?.let { BridgeAppLink("fb-messenger://user/$it", "com.facebook.orca") },
                thread?.takeUnless { isDirect }?.let { BridgeAppLink("fb-messenger://groupthreadfbid/$it", "com.facebook.orca") },
                groupInvite?.let { BridgeAppLink(it, "com.facebook.orca") },
                (dmUrl ?: groupInvite)?.let { BridgeAppLink(it, null) },
                webThread?.let { BridgeAppLink(it, null, browserOnly = true) },
            )
        }
        BridgeNetwork.Discord -> {
            val server = bridgeInfo?.networkId ?: "@me"
            val conversation = channelId?.let { "https://discord.com/channels/$server/$it" }?.takeIf(network.conversationUrl::matches)
            listOfNotNull(externalUrl, conversation)
        }
        BridgeNetwork.Slack -> {
            val team = channelId?.substringBefore('-', missingDelimiterValue = "")?.takeIf(SLACK_TEAM::matches)
                ?: bridgeInfo?.networkId?.takeIf(SLACK_TEAM::matches)
            val channel = channelId?.substringAfterLast('-')?.substringAfterLast(':')?.takeIf(SLACK_CHANNEL::matches)
            val deepLink = if (team != null && channel != null) "slack://channel?team=$team&id=$channel" else null
            listOfNotNull(externalUrl, deepLink)
        }
        BridgeNetwork.GoogleMessages -> listOfNotNull(externalUrl, phone?.let { "smsto:$it" })
    }
    return urls.distinct().flatMap { url -> network.packages.map { BridgeAppLink(url, it) } }
}

private fun whatsAppLinks(
    channelId: String?,
    externalUrl: String?,
    ghostId: String?,
    phone: String?,
    isDirect: Boolean,
): List<BridgeAppLink> {
    val groupId = channelId?.takeIf(WHATSAPP_GROUP::matches)
    val contactId = channelId?.takeIf(WHATSAPP_CONTACT::matches)
    val lid = ghostId?.takeIf { it.startsWith("lid-") }?.removePrefix("lid-")?.takeIf(NUMERIC_ID::matches)
    val legacyPhone = ghostId?.takeIf { channelId == null || channelId == it }?.takeIf(PHONE_DIGITS::matches)
    val directPortal = isDirect && (channelId == null || channelId == ghostId || contactId != null)
    val jidPhone = contactId?.removeSuffix("@s.whatsapp.net")?.takeIf(PHONE_DIGITS::matches)
    val number = if (directPortal) jidPhone ?: phone?.removePrefix("+") ?: legacyPhone else jidPhone
    val chatId = groupId ?: contactId ?: if (directPortal) {
        number?.let { "$it@s.whatsapp.net" } ?: lid?.let { "$it@lid" }
    } else {
        channelId?.takeIf(WHATSAPP_LEGACY_GROUP::matches)?.let { "$it@g.us" }
    }
    val groupInvite = externalUrl?.takeIf { !isDirect && it.startsWith("https://chat.whatsapp.com/") }
    val portalUrl = externalUrl?.takeIf {
        val matchesNumber = number == null || it.trimEnd('/') == "https://wa.me/$number"
        groupId == null && isDirect && it.startsWith("https://wa.me/") && matchesNumber
    }
    val packages = listOf("com.whatsapp", "com.whatsapp.w4b")
    val urls = listOfNotNull(portalUrl, number?.let { "whatsapp://send?phone=$it" }, number?.let { "https://wa.me/$it" }).distinct()
    // The exported Conversation action accepts a JID and opens a chat without composing a message.
    return urls.flatMap { url -> packages.map { BridgeAppLink(url, it) } } +
        chatId?.let { id -> packages.map { BridgeAppLink(null, it, whatsAppChatId = id) } }.orEmpty() +
        groupInvite?.let { invite -> packages.map { BridgeAppLink(invite, it) } }.orEmpty() +
        listOfNotNull(groupInvite?.let { BridgeAppLink(it, null) }) +
        urls.filter { it.startsWith("https://") }.map { BridgeAppLink(it, null) }
}

private fun List<String>.firstIdentifier(prefix: String, pattern: Regex): String? = asSequence()
    .filter { it.startsWith(prefix) }
    .map { it.removePrefix(prefix) }
    .firstOrNull(pattern::matches)

private fun String.positiveId() = toLongOrNull()?.takeIf { it > 0 }

private val PHONE_DIGITS = Regex("[1-9][0-9]{6,14}")
private val INTERNATIONAL_PHONE = Regex("""\+${PHONE_DIGITS.pattern}""")
private val NUMERIC_ID = Regex("[1-9][0-9]{0,38}")
private val WHATSAPP_CONTACT = Regex("""(?:${PHONE_DIGITS.pattern}@s\.whatsapp\.net|${NUMERIC_ID.pattern}@lid)""")
private val WHATSAPP_LEGACY_GROUP = Regex("[1-9][0-9]{4,19}(?:-[0-9]{5,19})?")
private val WHATSAPP_GROUP = Regex("""${WHATSAPP_LEGACY_GROUP.pattern}@g\.us""")
private val TELEGRAM_USERNAME = Regex("[A-Za-z][A-Za-z0-9_]{3,31}")
private val INSTAGRAM_HANDLE = Regex("[A-Za-z0-9_][A-Za-z0-9_.]{0,29}")
private val SLACK_TEAM = Regex("T[A-Z0-9]+")
private val SLACK_CHANNEL = Regex("[CDG][A-Z0-9]+")

private val BridgeNetwork.conversationUrl: Regex
    get() = when (this) {
        BridgeNetwork.Telegram -> Regex("""https://t\.me/(?:${TELEGRAM_USERNAME.pattern}|${INTERNATIONAL_PHONE.pattern})/?""")
        BridgeNetwork.WhatsApp -> Regex("""https://(?:wa\.me/${PHONE_DIGITS.pattern}|chat\.whatsapp\.com/[A-Za-z0-9_-]+)/?""")
        BridgeNetwork.Signal -> Regex("""https://signal\.me/#(?:p/${INTERNATIONAL_PHONE.pattern}|eu/[A-Za-z0-9_-]+)""")
        BridgeNetwork.Instagram -> Regex("""https://(?:ig\.me/m/${INSTAGRAM_HANDLE.pattern}|(?:www\.)?instagram\.com/direct/t/${NUMERIC_ID.pattern})/?""")
        BridgeNetwork.Messenger -> Regex(
            """https://(?:m\.me/(?:[A-Za-z0-9][A-Za-z0-9.]*|j/[A-Za-z0-9_-]+)|(?:www\.)?messenger\.com/t/${NUMERIC_ID.pattern}|""" +
                """(?:www\.)?facebook\.com/messages/(?:e2ee/)?t/${NUMERIC_ID.pattern})/?"""
        )
        BridgeNetwork.Discord -> Regex("""https://discord\.com/channels/(?:@me|${NUMERIC_ID.pattern})/${NUMERIC_ID.pattern}/?""")
        BridgeNetwork.Slack -> Regex("""https://app\.slack\.com/client/${SLACK_TEAM.pattern}/${SLACK_CHANNEL.pattern}/?""")
        BridgeNetwork.GoogleMessages -> Regex("smsto:${INTERNATIONAL_PHONE.pattern}")
    }

private val BridgeNetwork.packages: List<String>
    get() = when (this) {
        BridgeNetwork.Telegram -> listOf("org.telegram.messenger", "org.telegram.messenger.web")
        BridgeNetwork.WhatsApp, BridgeNetwork.Instagram, BridgeNetwork.Messenger -> error("Links specify their own package")
        BridgeNetwork.Signal -> listOf("org.thoughtcrime.securesms")
        BridgeNetwork.Discord -> listOf("com.discord")
        BridgeNetwork.Slack -> listOf("com.Slack")
        BridgeNetwork.GoogleMessages -> listOf("com.google.android.apps.messaging")
    }
