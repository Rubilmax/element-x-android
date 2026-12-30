/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.room

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.test.A_ROOM_ID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RoomFavoritesTest {
    @Test
    fun `rapid writes ignore stale echoes and still accept a remote change`() = runTest {
        lateinit var onTag: (Boolean) -> Unit
        var observers = 0
        var serverFavorite = false
        var reads = 0
        val favorites = RoomFavorites(backgroundScope, readFavorite = {
            reads++
            serverFavorite
        }) { _, listener ->
            observers++
            onTag = listener
            AutoCloseable {}
        }

        favorites.overrides.test {
            assertThat(awaitItem()).isEmpty()
            favorites.setFavorite(A_ROOM_ID, true) { serverFavorite = true }
            assertThat(awaitItem()[A_ROOM_ID]).isTrue()
            favorites.setFavorite(A_ROOM_ID, false) { serverFavorite = false }
            assertThat(awaitItem()[A_ROOM_ID]).isFalse()
            favorites.setFavorite(A_ROOM_ID, true) { serverFavorite = true }
            assertThat(awaitItem()[A_ROOM_ID]).isTrue()
            assertThat(observers).isEqualTo(1)

            onTag(true)
            runCurrent()
            assertThat(reads).isEqualTo(0)
            onTag(false)
            runCurrent()
            assertThat(reads).isEqualTo(1)
            expectNoEvents()

            serverFavorite = false
            onTag(false)
            assertThat(awaitItem()[A_ROOM_ID]).isFalse()
        }
    }

    @Test
    fun `a lookup started before a newer write cannot overwrite it`() = runTest {
        lateinit var onTag: (Boolean) -> Unit
        val readStarted = CompletableDeferred<Unit>()
        val serverResponse = CompletableDeferred<Boolean>()
        val favorites = RoomFavorites(backgroundScope, readFavorite = {
            readStarted.complete(Unit)
            serverResponse.await()
        }) { _, listener ->
            onTag = listener
            AutoCloseable {}
        }

        favorites.overrides.test {
            assertThat(awaitItem()).isEmpty()
            favorites.setFavorite(A_ROOM_ID, true) {}
            assertThat(awaitItem()[A_ROOM_ID]).isTrue()
            onTag(false)
            readStarted.await()

            favorites.setFavorite(A_ROOM_ID, false) {}
            assertThat(awaitItem()[A_ROOM_ID]).isFalse()
            favorites.setFavorite(A_ROOM_ID, true) {}
            assertThat(awaitItem()[A_ROOM_ID]).isTrue()

            serverResponse.complete(false)
            runCurrent()
            expectNoEvents()
        }
    }

    @Test
    fun `failed writes preserve the last successful favorite state`() = runTest {
        val favorites = RoomFavorites(backgroundScope, readFavorite = { null }) { _, _ -> null }

        favorites.overrides.test {
            assertThat(awaitItem()).isEmpty()
            favorites.setFavorite(A_ROOM_ID, true) {}
            assertThat(awaitItem()[A_ROOM_ID]).isTrue()

            val result = runCatchingExceptions {
                favorites.setFavorite(A_ROOM_ID, false) { error("Favorite write failed") }
            }
            assertThat(result.isFailure).isTrue()
            expectNoEvents()
        }
    }
}
