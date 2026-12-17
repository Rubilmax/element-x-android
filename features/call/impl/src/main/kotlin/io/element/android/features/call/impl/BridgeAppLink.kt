/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.call.impl

import io.element.android.libraries.matrix.api.core.BridgeNetwork
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.core.bridgeNetwork
import io.element.android.libraries.matrix.api.room.BridgeRoomInfo

internal data class BridgeAppLink(val url: String, val packageName: String)

internal fun bridgeAppLinks(
    network: BridgeNetwork,
    bridgeInfo: BridgeRoomInfo?,
    directUserId: UserId?,
    identifiers: List<String>,
    isAudioCall: Boolean,
): List<BridgeAppLink> {
    val ghostId = directUserId
        ?.takeIf { it.bridgeNetwork == network }
        ?.extractedDisplayName
        ?.removePrefix("_")
        ?.substringAfter('_', missingDelimiterValue = "")
    val channelId = bridgeInfo?.channelId
    val externalUrl = bridgeInfo?.externalUrl?.takeIf { network.conversationUrl.matches(it) }
    val phone = identifiers
        .filter { it.startsWith("tel:") }
        .map { it.removePrefix("tel:") }
        .filter(INTERNATIONAL_PHONE::matches)
        .distinct()
        .singleOrNull()
    val urls = when (network) {
        BridgeNetwork.Telegram -> {
            val ghostContactId = ghostId?.positiveId()
            val portalContactId = channelId?.takeIf { it.startsWith("user:") || ghostContactId != null }?.removePrefix("user:")?.positiveId()
            val portalChatId = channelId?.takeIf { it.startsWith("chat:") }?.removePrefix("chat:")?.positiveId()
            val contactMatches = ghostContactId != null && (channelId == null || ghostContactId == portalContactId)
            val username = identifiers.firstIdentifier("telegram:", TELEGRAM_USERNAME).takeIf { contactMatches }
            val contactPhone = phone.takeIf { contactMatches }
            // Telegram's Android handler looks up the number and presents a call confirmation.
            val callUrl = contactPhone?.let { "tg://call?phone=${it.removePrefix("+")}&format=${if (isAudioCall) "audio" else "video"}" }
            listOfNotNull(
                callUrl,
                externalUrl,
                username?.let { "https://t.me/$it" },
                contactPhone?.let { "https://t.me/$it" },
                portalChatId?.let { "tg://openmessage?chat_id=$it" },
                (portalContactId ?: ghostContactId.takeIf { channelId == null })?.let { "tg://openmessage?user_id=$it" },
            )
        }
        BridgeNetwork.WhatsApp -> {
            val jidPhone = channelId?.takeIf { it.endsWith("@s.whatsapp.net") }?.substringBefore('@')?.takeIf(PHONE_DIGITS::matches)
            val legacyPhone = ghostId?.takeIf { channelId == null || channelId == it }?.takeIf(PHONE_DIGITS::matches)
            val isDirectPortal = channelId == null || '@' !in channelId || channelId.endsWith("@lid") || jidPhone != null
            val profilePhone = phone?.removePrefix("+")?.takeIf { isDirectPortal }
            val number = jidPhone ?: profilePhone ?: legacyPhone
            val portalUrl = externalUrl?.takeIf { jidPhone == null || it.removeSuffix("/") == "https://wa.me/$jidPhone" }
            listOfNotNull(portalUrl, number?.let { "whatsapp://send?phone=$it" }, number?.let { "https://wa.me/$it" })
        }
        BridgeNetwork.Signal -> listOfNotNull(externalUrl, phone?.let { "https://signal.me/#p/$it" })
        BridgeNetwork.Instagram -> {
            val handle = identifiers.firstIdentifier("instagram:", INSTAGRAM_HANDLE)
            val thread = channelId?.takeIf(NUMERIC_ID::matches)
            listOfNotNull(externalUrl, handle?.let { "https://ig.me/m/$it" }, thread?.let { "https://www.instagram.com/direct/t/$it/" })
        }
        BridgeNetwork.Messenger -> {
            val recipient = ghostId?.takeIf(NUMERIC_ID::matches)
            val thread = channelId?.removePrefix("fb:")?.takeIf(NUMERIC_ID::matches)
            listOfNotNull(externalUrl, thread?.let { "https://www.messenger.com/t/$it" }, recipient?.let { "https://m.me/$it" })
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

private fun List<String>.firstIdentifier(prefix: String, pattern: Regex): String? = asSequence()
    .filter { it.startsWith(prefix) }
    .map { it.removePrefix(prefix) }
    .firstOrNull(pattern::matches)

private fun String.positiveId() = toLongOrNull()?.takeIf { it > 0 }

private val PHONE_DIGITS = Regex("[1-9][0-9]{6,14}")
private val INTERNATIONAL_PHONE = Regex("""\+${PHONE_DIGITS.pattern}""")
private val NUMERIC_ID = Regex("[1-9][0-9]{0,38}")
private val TELEGRAM_USERNAME = Regex("[A-Za-z][A-Za-z0-9_]{3,31}")
private val INSTAGRAM_HANDLE = Regex("[A-Za-z0-9_][A-Za-z0-9_.]{0,29}")
private val SLACK_TEAM = Regex("T[A-Z0-9]+")
private val SLACK_CHANNEL = Regex("[CDG][A-Z0-9]+")

private val BridgeNetwork.conversationUrl: Regex
    get() = when (this) {
        BridgeNetwork.Telegram -> Regex("""https://t\.me/(?:${TELEGRAM_USERNAME.pattern}|${INTERNATIONAL_PHONE.pattern})/?""")
        BridgeNetwork.WhatsApp -> Regex("""https://wa\.me/${PHONE_DIGITS.pattern}/?""")
        BridgeNetwork.Signal -> Regex("""https://signal\.me/#(?:p/${INTERNATIONAL_PHONE.pattern}|eu/[A-Za-z0-9_-]+)""")
        BridgeNetwork.Instagram -> Regex("""https://(?:ig\.me/m/${INSTAGRAM_HANDLE.pattern}|www\.instagram\.com/direct/t/${NUMERIC_ID.pattern})/?""")
        BridgeNetwork.Messenger -> Regex("""https://(?:m\.me/[A-Za-z0-9][A-Za-z0-9.]*|www\.messenger\.com/t/${NUMERIC_ID.pattern})/?""")
        BridgeNetwork.Discord -> Regex("""https://discord\.com/channels/(?:@me|${NUMERIC_ID.pattern})/${NUMERIC_ID.pattern}/?""")
        BridgeNetwork.Slack -> Regex("""https://app\.slack\.com/client/${SLACK_TEAM.pattern}/${SLACK_CHANNEL.pattern}/?""")
        BridgeNetwork.GoogleMessages -> Regex("smsto:${INTERNATIONAL_PHONE.pattern}")
    }

private val BridgeNetwork.packages: List<String>
    get() = when (this) {
        BridgeNetwork.Telegram -> listOf("org.telegram.messenger", "org.telegram.messenger.web")
        BridgeNetwork.WhatsApp -> listOf("com.whatsapp", "com.whatsapp.w4b")
        BridgeNetwork.Signal -> listOf("org.thoughtcrime.securesms")
        BridgeNetwork.Instagram -> listOf("com.instagram.android")
        BridgeNetwork.Messenger -> listOf("com.facebook.orca")
        BridgeNetwork.Discord -> listOf("com.discord")
        BridgeNetwork.Slack -> listOf("com.Slack")
        BridgeNetwork.GoogleMessages -> listOf("com.google.android.apps.messaging")
    }
