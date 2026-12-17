/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.room

import io.element.android.libraries.matrix.api.core.BridgeNetwork

data class BridgeRoomInfo(
    val protocolId: String,
    val channelId: String?,
    val networkId: String?,
    val externalUrl: String?,
)

fun BridgeRoomInfo.resolveNetwork(hint: BridgeNetwork): BridgeNetwork? = when (protocolId.lowercase()) {
    "instagram", "instagramgo" -> BridgeNetwork.Instagram
    "facebook", "facebookgo", "messenger" -> BridgeNetwork.Messenger
    "meta", "metago" -> hint.takeIf { it == BridgeNetwork.Messenger || it == BridgeNetwork.Instagram }
    "whatsapp" -> BridgeNetwork.WhatsApp
    "signal" -> BridgeNetwork.Signal
    "telegram" -> BridgeNetwork.Telegram
    "discord", "discordgo" -> BridgeNetwork.Discord
    "slack", "slackgo" -> BridgeNetwork.Slack
    "gmessages", "gmessages-rcs", "gmessages-sms" -> BridgeNetwork.GoogleMessages
    else -> null
}
