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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration.Companion.minutes

internal class BridgeContactAvatarResolver(
    private val client: MatrixClient,
    internal val contactPhotos: DeviceContactPhotos,
    private val diskProfiles: BridgeAvatarProfileCache? = null,
    private val refreshScope: CoroutineScope? = null,
) {
    sealed interface Avatar {
        data class Remote(val url: String) : Avatar
        data class Contact(val photo: DeviceContactPhotos.Photo) : Avatar
    }

    private data class CachedProfile(val profile: BridgeUserProfile?, val expiresAt: Long)

    private val profileCache = LruCache<UserId, CachedProfile>(512)
    private val profileLocks = List(8) { Mutex() }

    suspend fun resolve(data: AvatarData): Avatar? {
        if (!data.url.isNullOrBlank() || !data.thumbnail.isNullOrBlank() || !contactPhotos.canReadContacts()) return null
        val id = data.id
        return when {
            MatrixPatterns.isUserId(id) -> resolveUser(UserId(id))
            MatrixPatterns.isRoomId(id) -> resolveRoom(RoomId(id))
            else -> null
        }
    }

    private suspend fun resolveRoom(roomId: RoomId): Avatar? {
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

    private suspend fun resolveUser(userId: UserId, roomAvatarUrl: String? = null): Avatar? {
        if (userId == client.sessionId) return null
        val isKnownBridgeContact = userId.isBridgeContact()
        val knownAvatar = roomAvatarUrl?.takeIf(String::isNotBlank)
        if (isKnownBridgeContact && knownAvatar != null) return Avatar.Remote(knownAvatar)
        // Custom bridge namespaces may publish the same identifiers as built-in bridges.
        if (!isKnownBridgeContact && '_' !in userId.extractedDisplayName) return null
        val profile = getProfile(userId)
        val remoteIdentifiers = profile?.identifiers.orEmpty()
        if (!isKnownBridgeContact && remoteIdentifiers.isEmpty()) return null
        if (knownAvatar != null) return Avatar.Remote(knownAvatar)
        profile?.avatarUrl?.takeIf { it.startsWith("mxc://") }?.let { return Avatar.Remote(it) }
        return contactPhotos.find(userId.contactIdentifiers(remoteIdentifiers))?.let(Avatar::Contact)
    }

    private suspend fun getProfile(userId: UserId): BridgeUserProfile? {
        val lock = profileLocks[(userId.hashCode() and Int.MAX_VALUE) % profileLocks.size]
        return lock.withLock {
            val cached = profileCache.get(userId)
            if (cached != null && cached.expiresAt > SystemClock.elapsedRealtime()) return@withLock cached.profile

            val stored = diskProfiles?.get(userId)
            if (stored != null) {
                cacheProfile(userId, stored.profile)
                if (stored.needsRefresh) {
                    refreshScope?.launch(Dispatchers.IO) {
                        if (client.isShuttingDown || !contactPhotos.canReadContacts()) return@launch
                        val profile = client.getBridgeUserProfile(userId) ?: return@launch
                        lock.withLock { storeProfile(userId, profile) }
                    }
                }
                return@withLock stored.profile
            }

            val profile = client.getBridgeUserProfile(userId)
            if (profile == null) cacheProfile(userId, null) else storeProfile(userId, profile)
            profile
        }
    }

    private fun storeProfile(userId: UserId, profile: BridgeUserProfile) {
        if (diskProfiles != null && !client.isShuttingDown && contactPhotos.canReadContacts()) {
            diskProfiles.put(userId, profile)
        }
        cacheProfile(userId, profile)
    }

    private fun cacheProfile(userId: UserId, profile: BridgeUserProfile?) {
        val lifetime = if (profile == null) 1.minutes else 5.minutes
        profileCache.put(userId, CachedProfile(profile, SystemClock.elapsedRealtime() + lifetime.inWholeMilliseconds))
    }
}
