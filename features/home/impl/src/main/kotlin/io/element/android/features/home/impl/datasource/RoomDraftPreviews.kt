/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.datasource

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import timber.log.Timber

@Inject
@SingleIn(SessionScope::class)
class RoomDraftPreviews(
    client: MatrixClient,
    sessionPreferencesStore: SessionPreferencesStore,
    @SessionCoroutineScope sessionCoroutineScope: CoroutineScope,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    internal val previews = sessionPreferencesStore.roomDraftTimestamps()
        .combine(client.roomListService.allRooms.summaries) { timestamps, rooms ->
            buildMap {
                if (timestamps.isNotEmpty()) {
                    for (room in rooms) {
                        if (room.canShowDraft()) {
                            timestamps[room.roomId]?.let { put(room.roomId, it) }
                        }
                    }
                }
            }
        }
        .distinctUntilChanged()
        .mapLatest { timestamps ->
            buildMap {
                for ((roomId, timestamp) in timestamps) {
                    val text = runCatchingExceptions {
                        client.getRoom(roomId, waitForSync = false)?.use { room ->
                            room.loadComposerDraft(threadRoot = null).getOrThrow()?.plainText
                        }
                    }.onFailure { Timber.w(it, "Failed to read draft preview for room $roomId") }.getOrNull()
                    if (!text.isNullOrBlank()) {
                        put(roomId, RoomDraftPreview(text, timestamp))
                    }
                }
            }
        }
        .stateIn(sessionCoroutineScope, SharingStarted.Eagerly, emptyMap())
}

internal data class RoomDraftPreview(val text: String, val timestamp: Long)

internal fun RoomSummary.draftPreview(previews: Map<RoomId, RoomDraftPreview>): RoomDraftPreview? = previews[roomId].takeIf { canShowDraft() }

internal fun RoomSummary.activityTimestamp(draft: RoomDraftPreview?): Long? {
    return if (draft == null) latestEventTimestamp else maxOf(draft.timestamp, latestEventTimestamp ?: draft.timestamp)
}

private fun RoomSummary.canShowDraft(): Boolean = info.currentUserMembership == CurrentUserMembership.JOINED && info.successorRoom == null
