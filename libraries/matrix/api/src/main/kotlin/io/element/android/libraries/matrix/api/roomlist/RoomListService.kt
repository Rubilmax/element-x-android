/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.roomlist

import androidx.compose.runtime.Immutable
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.user.MatrixUser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterIsInstance

/**
 * Entry point for the room list api.
 * This service will provide different sets of rooms (all, invites, etc.).
 * It requires the SyncService to be started to receive updates.
 */
interface RoomListService {
    @Immutable
    sealed interface State {
        data object Idle : State
        data object Running : State
        data object Error : State
        data object Terminated : State
    }

    @Immutable
    sealed interface SyncIndicator {
        data object Show : SyncIndicator
        data object Hide : SyncIndicator
    }

    /**
     * Indicates whether the initial sliding sync request is done or not.
     */
    val isInitialSyncDone: Boolean

    /**
     * Creates a room list that can be used to load more rooms and filter them dynamically.
     * @param pageSize the number of rooms to load at once.
     * @param source the source of the rooms, either all rooms or invites.
     * @param coroutineScope the coroutine scope to use for the room list operations.
     * @param initialFilter the filter to apply before exposing the first room summaries.
     */
    fun createRoomList(
        pageSize: Int,
        source: RoomList.Source,
        coroutineScope: CoroutineScope,
        initialFilter: RoomListFilter = RoomListFilter.all(),
    ): DynamicRoomList

    /**
     * Subscribes to sync requests for the visible rooms and nearby rooms.
     * @param roomIds the list of visible room ids to subscribe to.
     * @param prefetchRoomIds nearby rooms to include in normal sync, without loading their member lists.
     */
    suspend fun subscribeToVisibleRooms(roomIds: List<RoomId>, prefetchRoomIds: List<RoomId> = emptyList())

    /**
     * Observes who has read the outgoing room preview identified by [eventTimestamp].
     * Only the first [maxProfiles] readers need profiles. Collect for visible or nearby rooms.
     */
    fun observeReadReceipts(roomId: RoomId, eventTimestamp: Long, maxProfiles: Int): Flow<RoomListReadReceipts> = emptyFlow()

    /**
     * Returns a [RoomList] object with all rooms locally known.
     * If you want to get a filtered room list, consider using [createRoomList].
     */
    val allRooms: RoomList

    /**
     * The sync indicator as a flow.
     */
    val syncIndicator: StateFlow<SyncIndicator>

    /**
     * The state of the service as a flow.
     */
    val state: StateFlow<State>
}

data class RoomListReadReceipts(
    val readers: List<MatrixUser>,
    val totalCount: Int,
)

fun RoomList.loadedStateFlow(): Flow<RoomList.LoadingState.Loaded> {
    return loadingState.filterIsInstance()
}
