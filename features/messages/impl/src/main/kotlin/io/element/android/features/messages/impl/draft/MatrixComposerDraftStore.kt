/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.draft

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.room.draft.ComposerDraft
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

/**
 * A draft store that persists drafts in the room state.
 * It can be used to store drafts that should be persisted across app restarts.
 */
@Inject
@SingleIn(SessionScope::class)
class MatrixComposerDraftStore(
    private val client: MatrixClient,
    private val sessionPreferencesStore: SessionPreferencesStore,
    private val clock: SystemClock,
) : ComposerDraftStore {
    private val mutex = Mutex()

    // Keep the edit time if the SDK write succeeds and recording its timestamp needs a retry.
    private val pendingTimestamps = mutableMapOf<RoomId, Long>()

    override suspend fun loadDraft(roomId: RoomId, threadRoot: ThreadId?): ComposerDraft? = mutex.withLock {
        runCatchingExceptions {
            client.getRoom(roomId, waitForSync = false)?.use { room ->
                room.loadComposerDraft(threadRoot).getOrThrow().also { draft ->
                    if (draft != null && threadRoot != null) {
                        room.clearComposerDraft(threadRoot)
                    }
                }
            }
        }.onFailure { Timber.e(it, "Failed to load composer draft for room $roomId") }.getOrNull()
    }

    override suspend fun updateDraft(roomId: RoomId, threadRoot: ThreadId?, draft: ComposerDraft?) {
        val timestamp = clock.epochMillis()
        mutex.withLock {
            runCatchingExceptions {
                client.getRoom(roomId, waitForSync = false)?.use { room ->
                    when {
                        draft == null -> {
                            room.clearComposerDraft(threadRoot).getOrThrow()
                            if (threadRoot == null) {
                                pendingTimestamps.remove(roomId)
                                sessionPreferencesStore.setRoomDraftTimestamp(roomId, null)
                            }
                        }
                        threadRoot != null -> room.saveComposerDraft(draft, threadRoot).getOrThrow()
                        else -> {
                            val unchanged = room.loadComposerDraft(null).getOrNull() == draft
                            if (!unchanged) {
                                room.saveComposerDraft(draft, threadRoot).getOrThrow()
                                pendingTimestamps[roomId] = timestamp
                            }
                            val previousTimestamp = sessionPreferencesStore.roomDraftTimestamps().first()[roomId]
                            val pendingTimestamp = pendingTimestamps[roomId]
                            if (pendingTimestamp != null || previousTimestamp == null) {
                                // Publish a change even when two edits have the same wall-clock time.
                                val updatedTimestamp = pendingTimestamp ?: timestamp
                                sessionPreferencesStore.setRoomDraftTimestamp(
                                    roomId,
                                    if (updatedTimestamp == previousTimestamp) updatedTimestamp + 1 else updatedTimestamp,
                                )
                                pendingTimestamps.remove(roomId)
                            }
                        }
                    }
                }
            }.onFailure { Timber.e(it, "Failed to update composer draft for room $roomId") }
        }
    }
}
