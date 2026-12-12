/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.filters

import com.google.common.truth.Truth.assertThat
import io.element.android.features.home.impl.filters.selection.DefaultFilterSelectionStrategy
import io.element.android.features.home.impl.spacefilters.aSpaceServiceFilter
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID_3
import io.element.android.libraries.matrix.test.A_ROOM_ID_4
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.aRoomSummary
import org.junit.Test

class RoomListFilterCountsTest {
    private val messagesOnlyId = RoomId("!messagesOnly:domain")
    private val rooms = listOf(
        aRoomSummary(info = aRoomInfo(id = A_ROOM_ID, isDm = true, isMarkedUnread = true)),
        aRoomSummary(roomId = A_ROOM_ID_2, isFavorite = true),
        aRoomSummary(roomId = A_ROOM_ID_3, isFavorite = true, numUnreadNotifications = 2),
        aRoomSummary(roomId = A_ROOM_ID_4, currentUserMembership = CurrentUserMembership.INVITED),
        aRoomSummary(roomId = messagesOnlyId, numUnreadMessages = 2),
    )
    private val selection = DefaultFilterSelectionStrategy()

    @Test
    fun `each chip counts the rooms it will show`() {
        val counts = countRoomListFilters(rooms, selection.filterSelectionStates.value.toList(), selectedSpace = null, spaces = emptyList())
        assertThat(counts.chips).isEqualTo(
            mapOf(
                RoomListFilter.Unread to 2,
                RoomListFilter.People to 1,
                RoomListFilter.Rooms to 4,
                RoomListFilter.Favourites to 2,
                RoomListFilter.Invites to 1,
            )
        )
    }

    @Test
    fun `chip toggles and spaces respect the other active filters`() {
        val work = aSpaceServiceFilter(
            descendants = listOf(A_ROOM_ID, A_ROOM_ID_2, A_ROOM_ID, messagesOnlyId, RoomId("!unavailable:domain")),
        )
        val personal = aSpaceServiceFilter(
            roomId = RoomId("!personal:domain"),
            descendants = listOf(A_ROOM_ID_3, A_ROOM_ID_4),
        )
        selection.select(RoomListFilter.Unread)
        val counts = countRoomListFilters(rooms, selection.filterSelectionStates.value.toList(), work, listOf(work, personal))
        assertThat(counts.chips).isEqualTo(
            mapOf(
                RoomListFilter.Unread to 3,
                RoomListFilter.People to 1,
                RoomListFilter.Rooms to 0,
                RoomListFilter.Favourites to 0,
            )
        )
        assertThat(counts.spaces).containsExactly(work.spaceRoom.roomId, 1, personal.spaceRoom.roomId, 1)
    }
}
