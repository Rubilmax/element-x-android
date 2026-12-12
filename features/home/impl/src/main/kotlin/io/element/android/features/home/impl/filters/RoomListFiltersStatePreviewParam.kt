/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.filters

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.features.home.impl.filters.selection.FilterSelectionState
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap

class RoomListFiltersStatePreviewParam : PreviewParameterProvider<RoomListFiltersState> {
    override val values: Sequence<RoomListFiltersState>
        get() = sequenceOf(
            aRoomListFiltersState(),
            aRoomListFiltersState(
                filterSelectionStates = RoomListFilter.entries.map { FilterSelectionState(it, isSelected = true) }
            ),
            aRoomListFiltersState(roomCounts = sampleRoomCounts),
            aRoomListFiltersState(
                filterSelectionStates = (RoomListFilter.entries - RoomListFilter.Invites).map {
                    FilterSelectionState(it, isSelected = it == RoomListFilter.Unread)
                },
                roomCounts = mapOf(
                    RoomListFilter.Unread to 36,
                    RoomListFilter.People to 3,
                    RoomListFilter.Rooms to 4,
                    RoomListFilter.Favourites to 2,
                ),
            ),
        )
}

fun aRoomListFiltersState(
    filterSelectionStates: List<FilterSelectionState> = RoomListFilter.entries.map { FilterSelectionState(it, isSelected = false) },
    eventSink: (RoomListFiltersEvent) -> Unit = {},
    roomCounts: Map<RoomListFilter, Int> = emptyMap(),
) = RoomListFiltersState(
    filterSelectionStates = filterSelectionStates.toImmutableList(),
    eventSink = eventSink,
    roomCounts = roomCounts.toImmutableMap(),
)

internal val sampleRoomCounts = mapOf(
    RoomListFilter.Unread to 7,
    RoomListFilter.People to 12,
    RoomListFilter.Rooms to 24,
    RoomListFilter.Favourites to 4,
    RoomListFilter.Invites to 1,
)
