/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.room

import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Shares successful writes immediately. The SDK only updates room info on sync and can omit
 * tag-only changes from room list diffs. Observe tags only for rooms edited in this session.
 */
internal class RoomFavorites(
    private val sessionScope: CoroutineScope,
    private val readFavorite: suspend (RoomId) -> Boolean?,
    private val observeTags: (RoomId, (Boolean) -> Unit) -> AutoCloseable?,
) {
    private val rooms = ConcurrentHashMap<RoomId, EditedRoom>()
    private val _overrides = MutableStateFlow(persistentMapOf<RoomId, Boolean>())
    val overrides = _overrides.asStateFlow()

    suspend fun setFavorite(roomId: RoomId, isFavorite: Boolean, write: suspend () -> Unit) {
        rooms.computeIfAbsent(roomId, ::EditedRoom).writeFavorite(isFavorite, write)
    }

    private inner class EditedRoom(private val roomId: RoomId) {
        private val mutex = Mutex()
        private var writeVersion = 0L
        private var observation: Job? = null

        private fun observe() = sessionScope.launch(start = CoroutineStart.UNDISPATCHED) {
            ensureActive()
            val updates = Channel<Boolean>(Channel.CONFLATED)
            try {
                val subscription = observeTags(roomId) { updates.trySend(it) } ?: return@launch
                subscription.use {
                    for (isFavorite in updates) {
                        reconcile(isFavorite)
                    }
                }
            } finally {
                updates.cancel()
            }
        }

        private suspend fun reconcile(syncedFavorite: Boolean) {
            val version = mutex.withLock {
                if (_overrides.value[roomId] == syncedFavorite) return
                writeVersion
            }
            // Tag events include neither a transaction ID nor a revision. A conflicting event
            // could be an old echo or a change from another device. Read the current server state.
            val currentFavorite = readFavorite(roomId) ?: return
            mutex.withLock {
                if (version == writeVersion) {
                    _overrides.update { it.putting(roomId, currentFavorite) }
                }
            }
        }

        suspend fun writeFavorite(isFavorite: Boolean, write: suspend () -> Unit) = mutex.withLock {
            sessionScope.ensureActive()
            if (observation?.isActive != true) observation = observe()
            write()
            writeVersion++
            _overrides.update { it.putting(roomId, isFavorite) }
        }
    }
}
