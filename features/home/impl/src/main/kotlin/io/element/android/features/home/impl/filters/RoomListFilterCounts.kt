/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.filters

import io.element.android.features.home.impl.filters.selection.FilterSelectionState
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.api.spaces.SpaceServiceFilter
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableMap

internal data class RoomListFilterCounts(
    val chips: ImmutableMap<RoomListFilter, Int> = persistentMapOf(),
    val spaces: ImmutableMap<RoomId, Int> = persistentMapOf(),
)

internal fun countRoomListFilters(
    rooms: List<RoomSummary>,
    chips: List<FilterSelectionState>,
    selectedSpace: SpaceServiceFilter?,
    spaces: List<SpaceServiceFilter>,
): RoomListFilterCounts {
    val selectedChips = chips.filter { it.isSelected }.map { it.filter }
    val selectedSpaceRoomIds = selectedSpace?.descendants?.toHashSet()
    val roomsInSelectedSpace = selectedSpaceRoomIds?.let { roomIds ->
        rooms.filter { it.roomId in roomIds }
    } ?: rooms
    val chipCounts = chips.associate { (filter, isSelected) ->
        val filtersAfterClick = if (isSelected) selectedChips - filter else selectedChips + filter
        filter to roomsInSelectedSpace.count { room -> filtersAfterClick.all { it.matches(room.info) } }
    }

    val matchingRoomIds = if (spaces.isEmpty()) {
        emptySet()
    } else {
        rooms.asSequence()
            .filter { room -> selectedChips.all { it.matches(room.info) } }
            .map { it.roomId }
            .toHashSet()
    }
    val spaceCounts = spaces.associate { space ->
        space.spaceRoom.roomId to space.descendants.toSet().count { it in matchingRoomIds }
    }
    return RoomListFilterCounts(chipCounts.toImmutableMap(), spaceCounts.toImmutableMap())
}

// Match the predicates used by the SDK filters in RoomListFilter.into().
internal fun RoomListFilter.matches(info: RoomInfo): Boolean = when (this) {
    RoomListFilter.Unread -> info.numUnreadNotifications > 0 || info.isMarkedUnread
    RoomListFilter.People -> info.isDm
    RoomListFilter.Rooms -> !info.isDm
    RoomListFilter.Favourites -> info.isFavorite
    RoomListFilter.Invites -> info.currentUserMembership == CurrentUserMembership.INVITED
}
