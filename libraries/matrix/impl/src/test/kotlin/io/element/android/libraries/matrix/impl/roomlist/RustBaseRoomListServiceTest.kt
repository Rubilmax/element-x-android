/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */
package io.element.android.libraries.matrix.impl.roomlist

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustRoomInfo
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustRoomMember
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoom
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoomListService
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoomMembersIterator
import io.element.android.libraries.matrix.impl.room.RoomSyncSubscriber
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID_3
import io.element.android.libraries.matrix.test.A_ROOM_ID_4
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.services.analytics.test.FakeAnalyticsService
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.matrix.rustcomponents.sdk.RoomListServiceSyncIndicator
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlin.time.TimeSource
import org.matrix.rustcomponents.sdk.RoomListService as RustRoomListService

@OptIn(ExperimentalCoroutinesApi::class)
class RustBaseRoomListServiceTest {
    @Test
    fun `only visible rooms with missing relevant service membership fetch members`() = runTest {
        var memberSyncs = 0
        var subscribedRooms = emptyList<String>()
        val inspectedRooms = mutableListOf<String>()
        val serviceMembers = listOf(A_USER_ID.value)
        val bridgedDm = FakeFfiRoom(
            roomInfo = aRustRoomInfo(activeMembersCount = 3u, serviceMembers = serviceMembers),
            getMembersNoSync = { FakeFfiRoomMembersIterator() },
            getActiveHumanMemberIds = {
                memberSyncs++
                emptyList()
            },
        )
        val bridgedGroup = FakeFfiRoom(
            roomId = A_ROOM_ID_2,
            roomInfo = aRustRoomInfo(id = A_ROOM_ID_2.value, activeMembersCount = 4u, serviceMembers = serviceMembers),
        )
        val roomWithKnownServiceMember = FakeFfiRoom(
            roomId = A_ROOM_ID_3,
            roomInfo = aRustRoomInfo(id = A_ROOM_ID_3.value, activeMembersCount = 3u, serviceMembers = serviceMembers),
            getMembersNoSync = { FakeFfiRoomMembersIterator(listOf(aRustRoomMember(A_USER_ID, isServiceMember = true))) },
        )
        val rooms = listOf(bridgedDm, bridgedGroup, roomWithKnownServiceMember).associateBy { it.id() }
        val sut = createRustRoomListService(
            FakeFfiRoomListService(
                getRoom = { roomId ->
                    inspectedRooms.add(roomId)
                    rooms.getValue(roomId)
                },
                setRoomSubscriptionsLambda = { subscribedRooms = it },
            )
        )

        val visibleRooms = listOf(A_ROOM_ID, A_ROOM_ID_2, A_ROOM_ID_3)
        sut.subscribeToVisibleRooms(visibleRooms, prefetchRoomIds = listOf(A_ROOM_ID_4))
        runCurrent()

        assertThat(memberSyncs).isEqualTo(1)
        assertThat(inspectedRooms).containsExactlyElementsIn(visibleRooms.map { it.value })
        assertThat(subscribedRooms).containsExactlyElementsIn((visibleRooms + A_ROOM_ID_4).map { it.value })
    }

    @Test
    fun `a viewport change lets the in flight member load finish and skips rooms that scrolled off screen`() = runTest {
        val finishLoad = CompletableDeferred<Unit>()
        var memberSyncs = 0
        val inspectedRooms = mutableListOf<String>()
        val serviceMember = aRustRoomMember(A_USER_ID, isServiceMember = true)
        val room = FakeFfiRoom(
            roomInfo = aRustRoomInfo(activeMembersCount = 3u, serviceMembers = listOf(serviceMember.userId)),
            getMembersNoSync = {
                FakeFfiRoomMembersIterator(if (finishLoad.isCompleted) listOf(serviceMember) else emptyList())
            },
            getActiveHumanMemberIds = {
                memberSyncs++
                finishLoad.await()
                emptyList()
            },
        )
        val sut = createRustRoomListService(FakeFfiRoomListService(getRoom = {
            inspectedRooms.add(it)
            room
        }))

        sut.subscribeToVisibleRooms(listOf(A_ROOM_ID, A_ROOM_ID_2))
        runCurrent()
        assertThat(memberSyncs).isEqualTo(1)

        sut.subscribeToVisibleRooms(listOf(A_ROOM_ID))
        runCurrent()
        finishLoad.complete(Unit)
        runCurrent()

        assertThat(memberSyncs).isEqualTo(1)
        assertThat(inspectedRooms).doesNotContain(A_ROOM_ID_2.value)
    }

    @Test
    fun `failed preview membership syncs can retry after the cooldown`() = runTest {
        val timeSource = TestTimeSource()
        var memberSyncs = 0
        val room = FakeFfiRoom(
            roomInfo = aRustRoomInfo(activeMembersCount = 3u, serviceMembers = listOf(A_USER_ID.value)),
            getMembersNoSync = { FakeFfiRoomMembersIterator() },
            getActiveHumanMemberIds = {
                memberSyncs++
                error("Member load failed")
            },
        )
        val sut = createRustRoomListService(FakeFfiRoomListService(getRoom = { room }), timeSource)

        sut.subscribeToVisibleRooms(listOf(A_ROOM_ID))
        runCurrent()
        timeSource += 29.seconds
        sut.subscribeToVisibleRooms(listOf(A_ROOM_ID))
        runCurrent()
        assertThat(memberSyncs).isEqualTo(1)

        timeSource += 1.seconds
        sut.subscribeToVisibleRooms(listOf(A_ROOM_ID))
        runCurrent()
        assertThat(memberSyncs).isEqualTo(2)
    }

    @Test
    fun `syncIndicator should emit the expected values`() = runTest {
        val roomListService = FakeFfiRoomListService()
        val sut = createRustRoomListService(
            roomListService = roomListService,
        )
        // Give time for mxCallback to setup
        runCurrent()
        sut.syncIndicator.test {
            assertThat(awaitItem()).isEqualTo(RoomListService.SyncIndicator.Hide)
            roomListService.emitRoomListServiceSyncIndicator(RoomListServiceSyncIndicator.SHOW)
            assertThat(awaitItem()).isEqualTo(RoomListService.SyncIndicator.Show)
            roomListService.emitRoomListServiceSyncIndicator(RoomListServiceSyncIndicator.HIDE)
            assertThat(awaitItem()).isEqualTo(RoomListService.SyncIndicator.Hide)
        }
    }
}

private fun TestScope.createRustRoomListService(
    roomListService: RustRoomListService = FakeFfiRoomListService(),
    timeSource: TimeSource = TimeSource.Monotonic,
) = RustRoomListService(
    innerRoomListService = roomListService,
    sessionDispatcher = StandardTestDispatcher(testScheduler),
    roomListFactory = RoomListFactory(
        innerRoomListService = roomListService,
        analyticsService = FakeAnalyticsService(),
    ),
    roomSyncSubscriber = RoomSyncSubscriber(
        roomListService = roomListService,
        dispatchers = testCoroutineDispatchers(),
    ),
    sessionCoroutineScope = backgroundScope,
    timeSource = timeSource,
)
