/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.roomlist

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustRoomHero
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustRoomInfo
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustRoomMember
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoom
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoomMembersIterator
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.test.A_USER_ID_3
import io.element.android.libraries.matrix.test.A_USER_ID_4
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.matrix.rustcomponents.sdk.LatestEventValue
import org.matrix.rustcomponents.sdk.MembershipState

class RoomSummaryFactoryTest {
    @Test
    fun `group avatar uses photos from sync and cached active participants before initials`() = runTest {
        val alice = UserId("@alice:example.org")
        val bob = UserId("@bob:example.org")
        val carol = UserId("@carol:example.org")
        val dave = UserId("@dave:example.org")
        val eve = UserId("@eve:example.org")
        val members = listOf(
            aRustRoomMember(eve, avatarUrl = "mxc://example.org/eve"),
            aRustRoomMember(dave, avatarUrl = "mxc://example.org/dave"),
            aRustRoomMember(carol, avatarUrl = "mxc://example.org/carol"),
            aRustRoomMember(bob),
            aRustRoomMember(alice, avatarUrl = ""),
            aRustRoomMember(A_USER_ID, avatarUrl = "mxc://example.org/left", membership = MembershipState.Leave),
            aRustRoomMember(UserId("@bridge:example.org"), avatarUrl = "mxc://example.org/bridge", isServiceMember = true),
        )
        for (cachedMembers in listOf(members, members.reversed())) {
            val room = FakeFfiRoom(
                roomInfo = aRustRoomInfo(
                    activeMembersCount = 5u,
                    heroes = listOf(aRustRoomHero(eve), aRustRoomHero(bob).copy(avatarUrl = null)),
                ),
                getMembersNoSync = { FakeFfiRoomMembersIterator(cachedMembers) },
                latestEventLambda = { LatestEventValue.None },
            )

            val selected = RoomSummaryFactory().create(room).info.heroes

            assertThat(selected.map { it.userId }).containsExactly(carol, dave, eve, alice).inOrder()
        }
    }

    @Test
    fun `group avatar uses the room picture when set`() = runTest {
        val url = "mxc://example.org/room"
        val room = FakeFfiRoom(
            roomInfo = aRustRoomInfo(activeMembersCount = 5u, avatarUrl = url, heroes = listOf(aRustRoomHero())),
            latestEventLambda = { LatestEventValue.None },
        )

        val info = RoomSummaryFactory().create(room).info

        assertThat(info.avatarUrl).isEqualTo(url)
        assertThat(info.heroes).isEmpty()
    }

    @Test
    fun `only joined and invited service members reduce the active participant count`() = runTest {
        val room = FakeFfiRoom(
            roomInfo = aRustRoomInfo(
                activeMembersCount = 4u,
                serviceMembers = listOf(A_USER_ID.value, A_USER_ID_2.value, A_USER_ID_3.value),
            ),
            getMembersNoSync = {
                FakeFfiRoomMembersIterator(
                    listOf(
                        aRustRoomMember(A_USER_ID, membership = MembershipState.Join, isServiceMember = true),
                        aRustRoomMember(A_USER_ID_2, membership = MembershipState.Invite, isServiceMember = true),
                        aRustRoomMember(A_USER_ID_3, membership = MembershipState.Leave, isServiceMember = true),
                        aRustRoomMember(A_USER_ID_4),
                    ),
                )
            },
            latestEventLambda = { LatestEventValue.None },
        )

        val summary = RoomSummaryFactory().create(room)

        assertThat(summary.activeNonServiceMembersCount).isEqualTo(2L)
    }

    @Test
    fun `a service account with unknown membership does not reduce the count`() = runTest {
        val room = FakeFfiRoom(
            roomInfo = aRustRoomInfo(activeMembersCount = 3u, serviceMembers = listOf(A_USER_ID.value)),
            getMembersNoSync = { FakeFfiRoomMembersIterator(listOf(aRustRoomMember(A_USER_ID_2))) },
            latestEventLambda = { LatestEventValue.None },
        )

        val summary = RoomSummaryFactory().create(room)

        assertThat(summary.activeNonServiceMembersCount).isEqualTo(3L)
    }
}
