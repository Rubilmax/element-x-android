/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.media

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.impl.util.mxCallbackFlow
import io.element.android.libraries.preferences.api.store.AppPreferencesStore
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import io.element.android.libraries.preferences.api.store.SessionPreferencesStoreFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.matrix.rustcomponents.sdk.Client
import org.matrix.rustcomponents.sdk.Membership
import org.matrix.rustcomponents.sdk.Room
import org.matrix.rustcomponents.sdk.RoomMessageLikeEvent
import org.matrix.rustcomponents.sdk.RoomMessageLikeEventsListener
import org.matrix.rustcomponents.sdk.use
import timber.log.Timber
import uniffi.ruma_events.MessageLikeEventType

fun interface AutomaticMediaDownloads {
    fun start(sdkClient: Client, matrixClient: MatrixClient)
}

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
class DefaultAutomaticMediaDownloads(
    @ApplicationContext context: Context,
    private val appPreferences: AppPreferencesStore,
    private val sessionPreferencesFactory: SessionPreferencesStoreFactory,
    private val dispatchers: CoroutineDispatchers,
) : AutomaticMediaDownloads {
    private val downloadSlots = Semaphore(3)
    private val storage = AutomaticMediaStorage(context)

    override fun start(sdkClient: Client, matrixClient: MatrixClient) {
        val scope = matrixClient.sessionCoroutineScope
        val preferences = sessionPreferencesFactory.get(matrixClient.sessionId, scope)
        scope.launch(dispatchers.io) {
            val roomJobs = mutableMapOf<RoomId, Job>()
            matrixClient.roomListService.allRooms.summaries
                .map { summaries ->
                    summaries.asSequence()
                        .filter { it.info.currentUserMembership == CurrentUserMembership.JOINED }
                        .map { it.roomId }
                        .toSet()
                }
                .distinctUntilChanged()
                .map { sdkClient.joinedRoomIds() }
                .onStart {
                    // Rooms restored from disk already existed when this session started.
                    val restoredRooms = sdkClient.joinedRoomIds()
                    if (restoredRooms.isNotEmpty()) preferences.initializeAutomaticMediaDownload(restoredRooms, defaultEnabled = true)
                    emit(restoredRooms)
                }
                .distinctUntilChanged()
                .collect { roomIds ->
                    (roomJobs.keys - roomIds).forEach { roomJobs.remove(it)?.cancel() }
                    val newRoomIds = roomIds - roomJobs.keys
                    if (newRoomIds.isEmpty()) return@collect

                    val defaultEnabled = appPreferences.isAutomaticMediaDownloadEnabledForNewRooms().first()
                    preferences.initializeAutomaticMediaDownload(newRoomIds, defaultEnabled)
                    newRoomIds.forEach { roomId ->
                        roomJobs[roomId] = launch {
                            observeRoom(sdkClient, matrixClient, preferences, roomId)
                        }
                    }
                }
        }
    }

    private suspend fun observeRoom(sdkClient: Client, matrixClient: MatrixClient, preferences: SessionPreferencesStore, roomId: RoomId) {
        val enabled = preferences.isAutomaticMediaDownloadEnabled(roomId).distinctUntilChanged()
        enabled.collectLatest { isEnabled ->
            if (isEnabled != true) return@collectLatest
            sdkClient.getRoom(roomId.value)?.use { room ->
                room.incomingMedia(matrixClient.sessionId.value).collect { media ->
                    runCatchingExceptions {
                        downloadSlots.withPermit {
                            if (room.membership() == Membership.JOINED && enabled.first() == true) {
                                storage.save(media, room.displayName(), roomId) {
                                    matrixClient.matrixMediaLoader.downloadMediaFile(
                                        source = media.source,
                                        mimeType = media.mimeType,
                                        filename = null,
                                    ).getOrThrow()
                                }
                            }
                        }
                    }.onFailure {
                        Timber.w("Automatic media download failed for room %s, event %s", roomId, media.eventId)
                    }
                }
            }
        }
    }

    private fun Room.incomingMedia(ownUserId: String) = mxCallbackFlow {
        subscribeToMessageLikeEvents(
            MessageLikeEventType.RoomMessage,
            object : RoomMessageLikeEventsListener {
                override fun onEvent(event: RoomMessageLikeEvent) {
                    if (event.sender == ownUserId) return
                    runCatchingExceptions { IncomingMedia.fromMessage(event.eventId, event.contentJson) }
                        .getOrNull()
                        ?.let { trySend(it) }
                }
            },
        )
    }.buffer(Channel.UNLIMITED)

    private fun Client.joinedRoomIds(): Set<RoomId> = rooms().mapNotNullTo(mutableSetOf()) { room ->
        room.use {
            if (it.membership() == Membership.JOINED && !it.isSpace()) RoomId(it.id()) else null
        }
    }
}
