/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.draft

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.draft.ComposerDraft
import io.element.android.libraries.matrix.api.room.draft.ComposerDraftType
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import io.element.android.libraries.preferences.test.InMemorySessionPreferencesStore
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class MatrixComposerDraftStoreTest {
    @Test
    fun `draft timestamp changes when the draft is edited and clears with the draft`() = runTest {
        var storedDraft: ComposerDraft? = null
        val room = FakeBaseRoom(
            saveComposerDraftLambda = { draft ->
                storedDraft = draft
                Result.success(Unit)
            },
            loadComposerDraftLambda = { Result.success(storedDraft) },
            clearComposerDraftLambda = {
                storedDraft = null
                Result.success(Unit)
            },
        )
        val client = FakeMatrixClient().apply { givenGetRoomResult(A_ROOM_ID, room) }
        val preferences = InMemorySessionPreferencesStore()
        var failTimestampWrite = false
        val preferenceStore = object : SessionPreferencesStore by preferences {
            override suspend fun setRoomDraftTimestamp(roomId: RoomId, timestamp: Long?) {
                if (failTimestampWrite) throw IOException("Timestamp write failed")
                preferences.setRoomDraftTimestamp(roomId, timestamp)
            }
        }
        val clock = FakeSystemClock(100)
        val draftStore = MatrixComposerDraftStore(client, preferenceStore, clock)
        val draft = ComposerDraft("Hello", null, ComposerDraftType.NewMessage)

        draftStore.updateDraft(A_ROOM_ID, threadRoot = null, draft)
        assertThat(preferences.roomDraftTimestamps().first()).containsEntry(A_ROOM_ID, 100L)

        clock.epochMillisResult = 200
        assertThat(draftStore.loadDraft(A_ROOM_ID, threadRoot = null)).isEqualTo(draft)
        assertThat(storedDraft).isEqualTo(draft)
        draftStore.updateDraft(A_ROOM_ID, threadRoot = null, draft)
        assertThat(preferences.roomDraftTimestamps().first()).containsEntry(A_ROOM_ID, 100L)

        val editedDraft = draft.copy(plainText = "Hello again")
        draftStore.updateDraft(A_ROOM_ID, threadRoot = null, editedDraft)
        assertThat(preferences.roomDraftTimestamps().first()).containsEntry(A_ROOM_ID, 200L)
        assertThat(storedDraft).isEqualTo(editedDraft)

        val secondEdit = draft.copy(plainText = "Hello a third time")
        failTimestampWrite = true
        draftStore.updateDraft(A_ROOM_ID, threadRoot = null, secondEdit)
        assertThat(storedDraft).isEqualTo(secondEdit)
        assertThat(preferences.roomDraftTimestamps().first()).containsEntry(A_ROOM_ID, 200L)

        failTimestampWrite = false
        clock.epochMillisResult = 300
        draftStore.updateDraft(A_ROOM_ID, threadRoot = null, secondEdit)
        assertThat(preferences.roomDraftTimestamps().first()).containsEntry(A_ROOM_ID, 201L)

        draftStore.updateDraft(A_ROOM_ID, threadRoot = null, draft = null)
        assertThat(preferences.roomDraftTimestamps().first()).isEmpty()
        assertThat(storedDraft).isNull()
    }
}
