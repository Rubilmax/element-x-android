/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.model

import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.matrix.api.core.BridgeNetwork
import io.element.android.libraries.matrix.ui.R

val BridgeNetwork.avatarBadge: AvatarData.Badge
    get() = when (this) {
        BridgeNetwork.Instagram -> AvatarData.Badge(R.drawable.ic_bridge_instagram, "Instagram")
        BridgeNetwork.WhatsApp -> AvatarData.Badge(R.drawable.ic_bridge_whatsapp, "WhatsApp")
        BridgeNetwork.Messenger -> AvatarData.Badge(R.drawable.ic_bridge_messenger, "Messenger")
        BridgeNetwork.Signal -> AvatarData.Badge(R.drawable.ic_bridge_signal, "Signal")
        BridgeNetwork.Telegram -> AvatarData.Badge(R.drawable.ic_bridge_telegram, "Telegram")
        BridgeNetwork.Discord -> AvatarData.Badge(R.drawable.ic_bridge_discord, "Discord")
        BridgeNetwork.Slack -> AvatarData.Badge(R.drawable.ic_bridge_slack, "Slack")
        BridgeNetwork.GoogleMessages -> AvatarData.Badge(R.drawable.ic_bridge_googlemessages, "Google Messages")
    }
