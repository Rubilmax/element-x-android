/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.core

import io.element.android.libraries.matrix.api.room.RoomInfo

enum class BridgeNetwork {
    Instagram,
    WhatsApp,
    Messenger,
    Signal,
    Telegram,
    Discord,
    Slack,
    GoogleMessages,
}

/** Recognises the conventional Matrix IDs used by bridge bots and their remote contacts. */
val UserId.bridgeNetwork: BridgeNetwork?
    get() {
        val localpart = extractedDisplayName.removePrefix("_")
        val service = localpart.substringBefore('_', missingDelimiterValue = localpart.removeSuffix("bot"))
        val remoteId = localpart.substringAfter('_', missingDelimiterValue = "")
        val isBot = localpart.isBridgeBotLocalpart()
        val isNumeric = remoteId.isNotEmpty() && remoteId.all { it in '0'..'9' }
        return when (service) {
            "instagram" -> BridgeNetwork.Instagram.takeIf { isBot || isNumeric }
            "whatsapp" -> BridgeNetwork.WhatsApp.takeIf { isBot || isNumeric || WHATSAPP_LID.matches(remoteId) }
            "facebook", "messenger", "meta" -> BridgeNetwork.Messenger.takeIf { isBot || isNumeric }
            "signal" -> BridgeNetwork.Signal.takeIf { isBot || remoteId.isNotEmpty() }
            "telegram" -> BridgeNetwork.Telegram.takeIf { isBot || isNumeric }
            "discord" -> BridgeNetwork.Discord.takeIf { isBot || isNumeric }
            "slack" -> BridgeNetwork.Slack.takeIf { isBot || remoteId.isNotEmpty() }
            "gmessages" -> BridgeNetwork.GoogleMessages.takeIf { isBot || remoteId.isNotEmpty() }
            else -> null
        }
    }

private val WHATSAPP_LID = Regex("lid-[0-9]+")

private fun String.isBridgeBotLocalpart() = if ('_' in this) substringAfter('_') == "bot" else endsWith("bot")

/** Identifies bridge-owned portals when bridge state is unavailable. */
val RoomInfo.bridgeBotCreatorNetwork: BridgeNetwork?
    get() = creators.asSequence()
        .filter { it.extractedDisplayName.removePrefix("_").isBridgeBotLocalpart() }
        .mapNotNull { it.bridgeNetwork }
        .distinct()
        .toList()
        .singleOrNull()

val RoomInfo.bridgeNetwork: BridgeNetwork?
    get() = heroes.singleOrNull()?.takeIf { isDm }?.userId?.bridgeNetwork
        ?: creators.mapNotNull { it.bridgeNetwork }.distinct().singleOrNull()
        ?: inviter?.userId?.bridgeNetwork?.takeIf { isDirect }
