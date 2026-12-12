/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.room

import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.impl.util.mxCallbackFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import org.matrix.rustcomponents.sdk.Membership
import org.matrix.rustcomponents.sdk.MembershipState
import org.matrix.rustcomponents.sdk.Room
import org.matrix.rustcomponents.sdk.RoomInfo
import org.matrix.rustcomponents.sdk.RoomInfoListener
import org.matrix.rustcomponents.sdk.use
import timber.log.Timber

fun RoomInfo.elementHeroes(): List<MatrixUser> {
    return when {
        isDm -> heroes.singleOrNull()?.let { listOf(it.map()) }.orEmpty()
        hasGroupAvatar -> heroes.filterNot { it.userId in serviceMembers }.map { it.map() }.selectAvatarParticipants()
        else -> emptyList()
    }
}

internal suspend fun RoomInfo.elementHeroes(room: Room): List<MatrixUser> {
    val roomHeroes = elementHeroes()
    if (!hasGroupAvatar || membership != Membership.JOINED) return roomHeroes

    // The sync response only includes a sample of the room's members. Fill remaining slots from the local cache.
    if (roomHeroes.size == MAX_AVATAR_PARTICIPANTS && roomHeroes.all { !it.avatarUrl.isNullOrBlank() }) return roomHeroes

    val cachedParticipants = runCatchingExceptions {
        room.membersNoSync().use { iterator ->
            iterator.nextChunk(iterator.len()).orEmpty()
                .filter { !it.isServiceMember && (it.membership == MembershipState.Join || it.membership == MembershipState.Invite) }
                .map { MatrixUser(userId = UserId(it.userId), displayName = it.displayName, avatarUrl = it.avatarUrl) }
        }
    }.onFailure {
        Timber.w(it, "Failed to read avatar participants for room %s", id)
    }.getOrDefault(emptyList())
    return (roomHeroes + cachedParticipants).selectAvatarParticipants()
}

private val RoomInfo.hasGroupAvatar: Boolean
    get() = !isDm && !isSpace && successorRoom == null && activeMembersCount > 1uL && avatarUrl.isNullOrBlank()

private const val MAX_AVATAR_PARTICIPANTS = 4

private fun List<MatrixUser>.selectAvatarParticipants(): List<MatrixUser> =
    sortedWith(compareBy({ it.avatarUrl.isNullOrBlank() }, { it.userId.value }))
        .distinctBy { it.userId }
        .take(MAX_AVATAR_PARTICIPANTS)

/**
 * The room's info now and on every change, for as long as it is collected.
 *
 * The initial value is emitted immediately. The flow is collected on the provided [CoroutineDispatchers.io].
 */
internal fun Room.roomInfoUpdates(dispatchers: CoroutineDispatchers): Flow<RoomInfo> = mxCallbackFlow {
    trySend(roomInfo())
    subscribeToRoomInfoUpdates(
        object : RoomInfoListener {
            override fun call(roomInfo: RoomInfo) {
                trySend(roomInfo)
            }
        }
    )
}.flowOn(dispatchers.io)
