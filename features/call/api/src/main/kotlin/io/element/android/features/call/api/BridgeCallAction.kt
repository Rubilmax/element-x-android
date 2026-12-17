/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.call.api

import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.BridgeNetwork
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.core.bridgeBotCreatorNetwork
import io.element.android.libraries.matrix.api.core.bridgeNetwork
import io.element.android.libraries.matrix.api.room.BaseRoom
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.room.resolveNetwork

enum class BridgeCallAction {
    Call,
    OpenInOtherApp,
}

suspend fun MatrixClient.getBridgeCallAction(room: BaseRoom, info: RoomInfo): BridgeCallAction? {
    val hint = info.bridgeNetwork ?: return null
    val creatorNetwork = info.bridgeBotCreatorNetwork
    if (creatorNetwork != null && creatorNetwork != BridgeNetwork.Telegram) return BridgeCallAction.OpenInOtherApp
    val bridges = getRoomBridges(info)
    val bridge = bridges?.singleOrNull()
    val network = bridge?.resolveNetwork(hint) ?: creatorNetwork ?: return null
    val unambiguousBridge = bridges != null && bridges.size <= 1
    if (network != BridgeNetwork.Telegram || !info.isDm || !unambiguousBridge) {
        return BridgeCallAction.OpenInOtherApp
    }

    val userId = info.heroes.singleOrNull()?.userId ?: room.getDirectRoomMember()?.userId
    val contact = userId?.takeIf { it != room.sessionId && it.bridgeNetwork == BridgeNetwork.Telegram }
    if (contact != null && telegramContactMatchesPortal(contact, bridge?.channelId) && bridgePhoneNumber(getBridgeUserIdentifiers(contact)) != null) {
        return BridgeCallAction.Call
    }
    return BridgeCallAction.OpenInOtherApp
}

fun telegramContactMatchesPortal(userId: UserId, channelId: String?): Boolean {
    val contactId = userId.extractedDisplayName.removePrefix("_").removePrefix("telegram_").toLongOrNull()?.takeIf { it > 0 }
    val portalId = channelId?.removePrefix("user:")?.toLongOrNull()
    return contactId != null && (channelId == null || contactId == portalId)
}

fun bridgePhoneNumber(identifiers: List<String>): String? = identifiers.asSequence()
    .filter { it.startsWith("tel:") }
    .map { it.removePrefix("tel:") }
    .filter(INTERNATIONAL_PHONE::matches)
    .distinct()
    .toList()
    .singleOrNull()

private val INTERNATIONAL_PHONE = Regex("""\+[1-9][0-9]{6,14}""")
