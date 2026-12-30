/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.preferences.impl.store

import android.content.Context
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

class DefaultSessionPreferencesStoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `room draft timestamps survive reopening and can be cleared independently`() = runTest {
        val context = mockk<Context>()
        every { context.applicationContext } returns context
        every { context.filesDir } returns temporaryFolder.root
        val sessionId = UserId("@alice:example.org")
        val storeJob = Job(backgroundScope.coroutineContext.job)
        val store = DefaultSessionPreferencesStore(context, sessionId, CoroutineScope(backgroundScope.coroutineContext + storeJob))
        val roomId = RoomId("!room:example.org")
        val otherRoomId = RoomId("!other:example.org")

        store.setRoomDraftTimestamp(roomId, 100)
        store.setRoomDraftTimestamp(otherRoomId, 200)
        store.setRoomDraftTimestamp(roomId, null)
        storeJob.cancelAndJoin()

        val reopened = DefaultSessionPreferencesStore(context, sessionId, backgroundScope)
        assertThat(reopened.roomDraftTimestamps().first()).containsExactly(otherRoomId, 200L)
    }

    @Test
    fun `room download settings survive reopening and changes to the new room default`() = runTest {
        val context = mockk<Context>()
        every { context.applicationContext } returns context
        every { context.filesDir } returns temporaryFolder.root
        val sessionId = UserId("@alice:example.org")
        val storeJob = Job(backgroundScope.coroutineContext.job)
        val store = DefaultSessionPreferencesStore(context, sessionId, CoroutineScope(backgroundScope.coroutineContext + storeJob))
        val disabledRoom = RoomId("!disabled:example.org")
        val enabledRoom = RoomId("!enabled:example.org")
        val newRoom = RoomId("!new:example.org")

        store.initializeAutomaticMediaDownload(setOf(disabledRoom, enabledRoom), defaultEnabled = true)
        store.setAutomaticMediaDownloadEnabled(disabledRoom, false)
        store.initializeAutomaticMediaDownload(setOf(disabledRoom), defaultEnabled = true)
        storeJob.cancelAndJoin()

        val reopened = DefaultSessionPreferencesStore(context, sessionId, backgroundScope)
        reopened.initializeAutomaticMediaDownload(setOf(disabledRoom, enabledRoom, newRoom), defaultEnabled = false)

        assertThat(reopened.isAutomaticMediaDownloadEnabled(disabledRoom).first()).isFalse()
        assertThat(reopened.isAutomaticMediaDownloadEnabled(enabledRoom).first()).isTrue()
        assertThat(reopened.isAutomaticMediaDownloadEnabled(newRoom).first()).isFalse()
    }

    @Test
    fun `rolling reaction rankings survive reopening and retain expired history`() = runTest {
        val context = mockk<Context>()
        every { context.applicationContext } returns context
        every { context.filesDir } returns temporaryFolder.root
        val sessionId = UserId("@alice:example.org")
        val start = Instant.parse("2026-01-01T10:00:00Z")
        var currentTime = start
        val clock = object : Clock {
            override fun now() = currentTime
        }
        val storeJob = Job(backgroundScope.coroutineContext.job)
        val store = DefaultSessionPreferencesStore(context, sessionId, CoroutineScope(backgroundScope.coroutineContext + storeJob), clock)

        assertThat(store.getFrequentReactions().first()).isEmpty()
        store.recordReaction("🎉")
        currentTime = start + 1.days
        repeat(2) { store.recordReaction("🔥") }
        currentTime = start + 27.days
        repeat(2) { store.recordReaction("🚀") }
        currentTime = start + 30.days
        store.recordReaction("👍")
        store.recordReaction("❤️", countTowardsRanking = false)
        storeJob.cancelAndJoin()

        val reopenedStore = DefaultSessionPreferencesStore(context, sessionId, backgroundScope, clock)
        assertThat(reopenedStore.getFrequentReactions().first()).containsExactly("👍")
        assertThat(reopenedStore.getReactionHistory().first()).containsExactly("🚀", "🔥", "👍", "🎉", "❤️").inOrder()

        currentTime += 1.days
        assertThat(reopenedStore.getReactionHistory().first()).containsExactly("🚀", "👍", "🔥", "🎉", "❤️").inOrder()
    }
}
