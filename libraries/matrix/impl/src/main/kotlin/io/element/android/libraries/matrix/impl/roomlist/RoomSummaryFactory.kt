/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.roomlist

import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.roomlist.LatestEventValue
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.impl.room.RoomInfoMapper
import io.element.android.libraries.matrix.impl.timeline.item.event.TimelineEventContentMapper
import io.element.android.libraries.matrix.impl.timeline.item.event.map
import org.matrix.rustcomponents.sdk.MembershipState
import org.matrix.rustcomponents.sdk.Room
import org.matrix.rustcomponents.sdk.RoomInfo
import org.matrix.rustcomponents.sdk.RoomMember
import org.matrix.rustcomponents.sdk.use
import timber.log.Timber
import uniffi.matrix_sdk_ui.LatestEventValueLocalState
import org.matrix.rustcomponents.sdk.LatestEventValue as RustLatestEventValue

class RoomSummaryFactory(
    private val contentMapper: TimelineEventContentMapper = TimelineEventContentMapper(),
    private val roomInfoMapper: RoomInfoMapper = RoomInfoMapper(),
) {
    suspend fun create(room: Room): RoomSummary {
        val roomInfo = room.roomInfo()
        val latestEvent = room.latestEvent().use { event ->
            when (event) {
                is RustLatestEventValue.None -> LatestEventValue.None
                is RustLatestEventValue.Local -> when (event.state) {
                    LatestEventValueLocalState.IS_SENDING,
                    LatestEventValueLocalState.CANNOT_BE_SENT -> LatestEventValue.Local(
                        timestamp = event.timestamp.toLong(),
                        content = contentMapper.map(event.content),
                        isSending = event.state == LatestEventValueLocalState.IS_SENDING,
                        senderId = UserId(event.sender),
                        senderProfile = event.profile.map(),
                    )
                    // This is the same as a remote event, we just haven't received the local -> remote update yet
                    LatestEventValueLocalState.HAS_BEEN_SENT -> LatestEventValue.Remote(
                        timestamp = event.timestamp.toLong(),
                        content = contentMapper.map(event.content),
                        senderId = UserId(event.sender),
                        senderProfile = event.profile.map(),
                        isOwn = true,
                        isLocalEcho = true,
                    )
                }
                is RustLatestEventValue.Remote -> LatestEventValue.Remote(
                    timestamp = event.timestamp.toLong(),
                    content = contentMapper.map(event.content),
                    senderId = UserId(event.sender),
                    senderProfile = event.profile.map(),
                    isOwn = event.isOwn,
                )
                is RustLatestEventValue.RemoteInvite -> LatestEventValue.RoomInvite(
                    inviterId = event.inviter?.let(::UserId),
                    invitedProfile = event.inviterProfile.map(),
                )
            }
        }
        return RoomSummary(
            info = roomInfoMapper.map(roomInfo, room),
            latestEvent = latestEvent,
            activeServiceMembersCount = countActiveServiceMembers(room, roomInfo),
            latestEventSenderIsServiceMember = latestEvent is LatestEventValue.Remote && latestEvent.senderId.value in roomInfo.serviceMembers,
        )
    }

    private suspend fun countActiveServiceMembers(room: Room, roomInfo: RoomInfo): Long {
        val cachedCount = minOf(roomInfo.activeServiceMembersCount, roomInfo.serviceMembers.size.toULong())
        if (roomInfo.isDm || !roomInfo.serviceMembersCanAffectRoomPreview()) return cachedCount.toLong()

        // The SDK may skip computing its count for rooms without an m.direct entry.
        // Read local memberships to check whether the service accounts are still active.
        return runCatchingExceptions {
            room.knownServiceMembers().count { it.isActive() }.toLong()
        }.onFailure {
            Timber.w(it, "Failed to read service members for room %s", roomInfo.id)
        }.getOrDefault(cachedCount.toLong())
    }
}

// Only inspect membership in rooms where excluding service members could cross the two-member threshold.
internal fun RoomInfo.serviceMembersCanAffectRoomPreview(): Boolean =
    activeMembersCount > 2uL && activeMembersCount <= 2uL + serviceMembers.size.toULong()

internal suspend fun Room.knownServiceMembers(): List<RoomMember> =
    membersNoSync().use { members -> members.nextChunk(members.len()).orEmpty().filter { it.isServiceMember } }

internal fun RoomMember.isActive(): Boolean =
    membership == MembershipState.Join || membership == MembershipState.Invite
