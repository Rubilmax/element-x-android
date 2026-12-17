/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.call.impl

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import dev.zacsweers.metro.Inject
import io.element.android.features.call.api.CallData
import io.element.android.features.call.api.CurrentCall
import io.element.android.features.call.api.CurrentCallService
import io.element.android.libraries.androidutils.system.toast
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.matrix.api.core.BridgeNetwork
import io.element.android.libraries.matrix.api.core.bridgeBotCreatorNetwork
import io.element.android.libraries.matrix.api.core.bridgeNetwork
import io.element.android.libraries.matrix.api.room.BaseRoom
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.resolveNetwork
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

@Inject
class BridgeCallHandoff(
    @ApplicationContext private val context: Context,
    private val matrixClientProvider: MatrixClientProvider,
    private val currentCallService: CurrentCallService,
) {
    /** Returns true once the room has been handled as a bridged conversation. */
    suspend fun open(callData: CallData, currentRoom: BaseRoom?): Boolean {
        val client = matrixClientProvider.getOrNull(callData.sessionId) ?: return true
        if (currentRoom != null && currentRoom.roomId == callData.roomId && currentRoom.sessionId == callData.sessionId) {
            return open(client, currentRoom, callData.isAudioCall)
        }
        val room = withTimeoutOrNull(2.seconds) {
            runCatchingExceptions { client.getRoom(callData.roomId) }.getOrNull()
        } ?: return false
        return room.use { open(client, it, callData.isAudioCall) }
    }

    private suspend fun open(client: MatrixClient, room: BaseRoom, isAudioCall: Boolean): Boolean {
        if (!room.isOpen()) return true
        val info = room.info()
        val networkHint = info.bridgeNetwork ?: return false
        if (room.hasActiveCall()) return false

        val bridges = client.getRoomBridges(info)
        if (!room.isOpen()) return true
        if (room.hasActiveCall()) return false
        if (bridges == null || bridges.size > 1) return unavailable()

        val metadata = bridges.singleOrNull()
        val metadataNetwork = metadata?.resolveNetwork(networkHint)
        val network = metadataNetwork ?: info.bridgeBotCreatorNetwork ?: return false
        val bridgeInfo = metadata.takeIf { metadataNetwork != null }
        val directUserId = if (info.isDm) info.heroes.singleOrNull()?.userId ?: room.getDirectRoomMember()?.userId else null
        val bridgeUserId = directUserId?.takeIf { it != room.sessionId && it.bridgeNetwork == network }
        val identifiers = if (bridgeUserId != null && network == BridgeNetwork.Telegram) client.getBridgeUserIdentifiers(bridgeUserId) else emptyList()
        val links = bridgeAppLinks(network, bridgeInfo, bridgeUserId, identifiers, isAudioCall)
        if (!room.isOpen()) return true
        if (room.hasActiveCall()) return false
        if (links.any(::openLink)) return true

        if (bridgeUserId != null && network.usesProfileForChatLink()) {
            val profileIdentifiers = client.getBridgeUserIdentifiers(bridgeUserId)
            val profileLinks = bridgeAppLinks(network, bridgeInfo, bridgeUserId, profileIdentifiers, isAudioCall)
            if (!room.isOpen()) return true
            if (room.hasActiveCall()) return false
            if (profileLinks.any { it !in links && openLink(it) }) return true
        }
        return unavailable()
    }

    private fun BaseRoom.isOpen() = roomCoroutineScope.isActive && info().currentUserMembership == CurrentUserMembership.JOINED

    private fun BaseRoom.hasActiveCall() = info().hasRoomCall || currentCallService.currentCall.value == CurrentCall.RoomCall(roomId)

    private fun BridgeNetwork.usesProfileForChatLink() = when (this) {
        BridgeNetwork.WhatsApp, BridgeNetwork.Signal, BridgeNetwork.Instagram, BridgeNetwork.GoogleMessages -> true
        BridgeNetwork.Telegram, BridgeNetwork.Messenger, BridgeNetwork.Discord, BridgeNetwork.Slack -> false
    }

    private fun unavailable(): Boolean {
        context.toast(R.string.error_open_bridged_conversation)
        return true
    }

    private fun openLink(link: BridgeAppLink): Boolean {
        val uri = link.url.toUri()
        val action = if (uri.scheme == "smsto") Intent.ACTION_SENDTO else Intent.ACTION_VIEW
        val intent = Intent(action, uri).setPackage(link.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
