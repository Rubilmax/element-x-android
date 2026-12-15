/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.media

import android.content.Context
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.media.MatrixMediaLoader
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiTaskHandle
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.media.FakeMediaFile
import io.element.android.libraries.matrix.test.room.aRoomSummary
import io.element.android.libraries.matrix.test.roomlist.FakeDynamicRoomList
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.libraries.preferences.test.FakeSessionPreferencesStoreFactory
import io.element.android.libraries.preferences.test.InMemoryAppPreferencesStore
import io.element.android.libraries.preferences.test.InMemorySessionPreferencesStore
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.testCoroutineDispatchers
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.matrix.rustcomponents.sdk.Client
import org.matrix.rustcomponents.sdk.Membership
import org.matrix.rustcomponents.sdk.NoHandle
import org.matrix.rustcomponents.sdk.Room
import org.matrix.rustcomponents.sdk.RoomMessageLikeEvent
import org.matrix.rustcomponents.sdk.RoomMessageLikeEventsListener
import uniffi.ruma_events.MessageLikeEventType
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class AutomaticMediaDownloadsTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `downloads use the room setting and new rooms inherit the current default`() = runTest {
        val roomId = RoomId("!room:example.org")
        val newRoomId = RoomId("!new:example.org")
        val room = TestRoom(roomId)
        val newRoom = TestRoom(newRoomId)
        val sdkClient = object : Client(NoHandle) {
            var joinedRooms = listOf(room)
            override fun rooms(): List<Room> = joinedRooms
            override fun getRoom(roomId: String): Room? = joinedRooms.firstOrNull { it.id() == roomId }
        }
        val appPreferences = InMemoryAppPreferencesStore()
        appPreferences.setAutomaticMediaDownloadEnabledForNewRooms(false)
        val preferences = InMemorySessionPreferencesStore()
        val roomList = FakeDynamicRoomList()
        val tempFile = temporaryFolder.newFile().apply { writeText("media") }
        val loader = mockk<MatrixMediaLoader>()
        coEvery { loader.downloadMediaFile(any(), "application/pdf", null, true) } returns Result.success(FakeMediaFile(tempFile.path))
        coEvery { loader.downloadMediaFile(MediaSource("mxc://example.org/unavailable"), "application/pdf", null, true) } returns
            Result.failure(IOException("Download failed"))
        val matrixClient = FakeMatrixClient(
            sessionCoroutineScope = backgroundScope,
            roomListService = FakeRoomListService(allRooms = roomList),
            matrixMediaLoader = loader,
        )
        val context = mockk<Context> { every { filesDir } returns temporaryFolder.root }
        val service = DefaultAutomaticMediaDownloads(
            context,
            appPreferences,
            FakeSessionPreferencesStoreFactory(getLambda = lambdaRecorder { _, _ -> preferences }),
            testCoroutineDispatchers(),
        )
        service.start(sdkClient, matrixClient)
        runCurrent()

        sdkClient.joinedRooms = listOf(room, newRoom)
        roomList.summaries.value = listOf(aRoomSummary(roomId), aRoomSummary(newRoomId))
        runCurrent()
        assertThat(preferences.isAutomaticMediaDownloadEnabled(newRoomId).first()).isFalse()
        assertThat(preferences.isAutomaticMediaDownloadEnabled(roomId).first()).isTrue()
        assertThat(newRoom.listener).isNull()

        val event = RoomMessageLikeEvent(
            eventType = MessageLikeEventType.RoomMessage,
            eventId = "\$file",
            sender = "@bob:example.org",
            timestamp = 1uL,
            contentJson = """{"msgtype":"m.file","body":"file.pdf","url":"mxc://example.org/file","info":{"mimetype":"application/pdf"}}""",
            encryptionInfo = null,
        )
        val listener = checkNotNull(room.listener)
        listener.onEvent(event.copy(sender = matrixClient.sessionId.value))
        listener.onEvent(event.copy(contentJson = """{"msgtype":"m.text","body":"hello"}"""))
        runCurrent()
        coVerify(exactly = 0) { loader.downloadMediaFile(any(), any(), any(), any()) }

        listener.onEvent(event.copy(contentJson = event.contentJson.replace("/file\"", "/unavailable\"")))
        listener.onEvent(event)
        runCurrent()
        val files = File(temporaryFolder.root, "Element X/Room").listFiles().orEmpty()
        assertThat(files.single().readText()).isEqualTo("media")

        checkNotNull(room.listener).onEvent(event)
        runCurrent()
        coVerify(exactly = 1) { loader.downloadMediaFile(MediaSource("mxc://example.org/file"), any(), any(), any()) }

        appPreferences.setAutomaticMediaDownloadEnabledForNewRooms(true)
        preferences.setAutomaticMediaDownloadEnabled(roomId, false)
        runCurrent()
        assertThat(room.listener).isNull()
        assertThat(newRoom.listener).isNull()

        sdkClient.joinedRooms = listOf(newRoom)
        roomList.summaries.value = listOf(aRoomSummary(newRoomId))
        runCurrent()
        sdkClient.joinedRooms = listOf(room, newRoom)
        roomList.summaries.value = listOf(aRoomSummary(roomId), aRoomSummary(newRoomId))
        runCurrent()
        assertThat(preferences.isAutomaticMediaDownloadEnabled(roomId).first()).isFalse()
        assertThat(room.listener).isNull()
    }

    private class TestRoom(private val roomId: RoomId) : Room(NoHandle) {
        var listener: RoomMessageLikeEventsListener? = null
            private set

        override fun id() = roomId.value
        override fun displayName() = "Room"
        override fun membership() = Membership.JOINED
        override fun isSpace() = false
        override fun close() = Unit

        override fun subscribeToMessageLikeEvents(
            eventType: MessageLikeEventType,
            listener: RoomMessageLikeEventsListener,
        ): FakeFfiTaskHandle {
            check(eventType === MessageLikeEventType.RoomMessage)
            this.listener = listener
            return FakeFfiTaskHandle { this.listener = null }
        }
    }
}
