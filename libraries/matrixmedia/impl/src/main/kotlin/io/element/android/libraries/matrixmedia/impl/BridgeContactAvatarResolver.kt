/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrixmedia.impl

import android.os.SystemClock
import android.util.LruCache
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.MatrixPatterns
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.core.bridgeNetwork
import io.element.android.libraries.matrix.api.user.BridgeUserProfile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration.Companion.minutes

internal class BridgeContactAvatarResolver(
    private val client: MatrixClient,
    private val contactPhotos: DeviceContactPhotos,
) {
    private data class CachedProfile(val profile: BridgeUserProfile?, val expiresAt: Long)

    private val profileCache = LruCache<UserId, CachedProfile>(512)
    private val profileLocks = List(8) { Mutex() }

    suspend fun resolve(data: AvatarData): String? {
        if (!data.url.isNullOrBlank() || !data.thumbnail.isNullOrBlank() || !contactPhotos.canReadContacts()) return null
        val id = data.id
        return when {
            MatrixPatterns.isUserId(id) -> resolveUser(UserId(id))
            MatrixPatterns.isRoomId(id) -> resolveRoom(RoomId(id))
            else -> null
        }
    }

    private suspend fun resolveRoom(roomId: RoomId): String? {
        val info = client.getRoomInfo(roomId).getOrNull() ?: return null
        if (!info.isDm) return null
        val roomAvatar = info.avatarUrl?.takeIf(String::isNotBlank)
        val hero = info.heroes.singleOrNull()
        if (hero != null) {
            return resolveUser(hero.userId, roomAvatar ?: hero.avatarUrl)
        }
        // Some direct rooms have no heroes in their room summary.
        if (info.bridgeNetwork == null) return null
        val member = client.getRoom(roomId)?.use { it.getDirectRoomMember() } ?: return null
        return resolveUser(member.userId, roomAvatar ?: member.avatarUrl)
    }

    private suspend fun resolveUser(userId: UserId, roomAvatarUrl: String? = null): String? {
        if (userId == client.sessionId) return null
        val isKnownBridgeContact = userId.isBridgeContact()
        val knownAvatar = roomAvatarUrl?.takeIf(String::isNotBlank)
        if (isKnownBridgeContact && knownAvatar != null) return knownAvatar
        // Custom bridge namespaces may publish the same identifiers as built-in bridges.
        if (!isKnownBridgeContact && '_' !in userId.extractedDisplayName) return null
        val profile = getProfile(userId)
        val remoteIdentifiers = profile?.identifiers.orEmpty()
        if (!isKnownBridgeContact && remoteIdentifiers.isEmpty()) return null
        if (knownAvatar != null) return knownAvatar
        profile?.avatarUrl?.takeIf { it.startsWith("mxc://") }?.let { return it }
        return contactPhotos.find(userId.contactIdentifiers(remoteIdentifiers))
    }

    private suspend fun getProfile(userId: UserId): BridgeUserProfile? {
        val lock = profileLocks[(userId.hashCode() and Int.MAX_VALUE) % profileLocks.size]
        return lock.withLock {
            val cached = profileCache.get(userId)
            if (cached != null && cached.expiresAt > SystemClock.elapsedRealtime()) {
                cached.profile
            } else {
                val profile = client.getBridgeUserProfile(userId)
                val lifetime = if (profile == null) 1.minutes else 5.minutes
                profileCache.put(userId, CachedProfile(profile, SystemClock.elapsedRealtime() + lifetime.inWholeMilliseconds))
                profile
            }
        }
    }
}
