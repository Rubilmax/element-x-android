/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.room

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustRoomHero
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustRoomInfo
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoom
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Test

class RoomInfoExtTest {
    @Test
    fun `get non empty element Heroes`() {
        val result = aRustRoomInfo(
            isDm = true,
            heroes = listOf(aRustRoomHero())
        ).elementHeroes()
        assertThat(result).isEqualTo(
            listOf(
                MatrixUser(
                    userId = UserId(A_USER_ID.value),
                    displayName = "displayName",
                    avatarUrl = "avatarUrl",
                )
            )
        )
    }

    @Test
    fun `too many heroes and element Heroes is empty`() {
        val result = aRustRoomInfo(
            isDm = true,
            heroes = listOf(aRustRoomHero(), aRustRoomHero())
        ).elementHeroes()
        assertThat(result).isEmpty()
    }

    @Test
    fun `a room with one participant keeps its room initial`() {
        val result = aRustRoomInfo(
            isDm = false,
            activeMembersCount = 1u,
            heroes = listOf(aRustRoomHero())
        ).elementHeroes()
        assertThat(result).isEmpty()
    }

    @Test
    fun `four photos from sync fill the group avatar without reading cached members`() = runTest {
        val userIds = (1..4).map { UserId("@person$it:example.org") }
        val roomInfo = aRustRoomInfo(activeMembersCount = 5u, heroes = userIds.reversed().map { aRustRoomHero(it) })
        val room = FakeFfiRoom(roomInfo = roomInfo)

        assertThat(roomInfo.elementHeroes(room).map { it.userId }).containsExactlyElementsIn(userIds).inOrder()
    }

    @Test
    fun `group avatar keeps synced photos when the member cache is unavailable`() = runTest {
        val roomInfo = aRustRoomInfo(activeMembersCount = 3u, heroes = listOf(aRustRoomHero(A_USER_ID)))
        val room = FakeFfiRoom(
            roomInfo = roomInfo,
            getMembersNoSync = { error("Member cache unavailable") },
        )

        assertThat(roomInfo.elementHeroes(room).map { it.userId }).containsExactly(A_USER_ID)
    }

    @Test
    fun `roomInfoUpdates returns the current value and then updates`() = runTest {
        val roomInfo = aRustRoomInfo(isDm = true)
        val room = FakeFfiRoom(roomInfo = roomInfo, testScope = backgroundScope)

        room.roomInfoUpdates(dispatchers = testCoroutineDispatchers()).test {
            assertThat(awaitItem()).isEqualTo(roomInfo)

            val newRoomInfo = aRustRoomInfo(isDm = false)
            room.givenRoomInfoUpdate(newRoomInfo)

            assertThat(awaitItem()).isEqualTo(newRoomInfo)
        }
    }
}
