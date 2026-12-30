/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.datasource

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.features.home.impl.FakeDateTimeObserver
import io.element.android.features.home.impl.filters.RoomListFilter
import io.element.android.features.home.impl.spacefilters.aSpaceServiceFilter
import io.element.android.libraries.androidutils.system.DateTimeObserver
import io.element.android.libraries.dateformatter.test.FakeDateFormatter
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID_3
import io.element.android.libraries.matrix.test.A_ROOM_ID_4
import io.element.android.libraries.matrix.test.notificationsettings.FakeNotificationSettingsService
import io.element.android.libraries.matrix.test.room.aRoomSummary
import io.element.android.libraries.matrix.test.roomlist.FakeDynamicRoomList
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.services.analytics.test.FakeAnalyticsService
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter as MatrixRoomListFilter

class RoomListDataSourceTest {
    @Test
    fun `the unfiltered room list pins favorites including those outside the loaded page`() = runTest {
        val recentRoom = aRoomSummary(roomId = A_ROOM_ID)
        val recentFavorite = aRoomSummary(roomId = A_ROOM_ID_2, isFavorite = true)
        val anotherRoom = aRoomSummary(roomId = A_ROOM_ID_3)
        val oldFavorite = aRoomSummary(roomId = A_ROOM_ID_4, isFavorite = true)
        val loadedPage = listOf(recentRoom, recentFavorite, anotherRoom)
        val allRooms = FakeDynamicRoomList(summaries = MutableStateFlow(loadedPage + oldFavorite))
        val roomListDataSource = createRoomListDataSource(
            roomListService = FakeRoomListService(
                createRoomListLambda = { FakeDynamicRoomList(summaries = MutableStateFlow(loadedPage)) },
                allRooms = allRooms,
            )
        )

        roomListDataSource.roomSummariesFlow.test {
            roomListDataSource.launchIn(backgroundScope)
            assertThat(awaitItem().map { it.roomId }).containsExactly(A_ROOM_ID_2, A_ROOM_ID_4, A_ROOM_ID, A_ROOM_ID_3).inOrder()

            allRooms.summaries.value = loadedPage + oldFavorite.copy(info = oldFavorite.info.copy(isFavorite = false))
            assertThat(awaitItem().map { it.roomId }).containsExactly(A_ROOM_ID_2, A_ROOM_ID, A_ROOM_ID_3).inOrder()

            allRooms.summaries.value = loadedPage + oldFavorite
            assertThat(awaitItem().map { it.roomId }).containsExactly(A_ROOM_ID_2, A_ROOM_ID_4, A_ROOM_ID, A_ROOM_ID_3).inOrder()
        }
    }

    @Test
    fun `switching filters pins only matching favorites including older rooms`() = runTest {
        val recentRoom = aRoomSummary(roomId = A_ROOM_ID, numUnreadNotifications = 1)
        val recentFavorite = aRoomSummary(roomId = A_ROOM_ID_2, isFavorite = true, numUnreadNotifications = 1)
        val olderUnreadRoom = aRoomSummary(roomId = A_ROOM_ID_3, numUnreadNotifications = 1)
        val spaceFavorite = aRoomSummary(roomId = A_ROOM_ID_4, isFavorite = true)
        val space = aSpaceServiceFilter(descendants = listOf(A_ROOM_ID, A_ROOM_ID_2, A_ROOM_ID_4))
        val loadedPage = listOf(recentRoom, recentFavorite)
        val roomList = FakeDynamicRoomList(summaries = MutableStateFlow(loadedPage))
        val allRooms = FakeDynamicRoomList(summaries = MutableStateFlow(loadedPage + listOf(olderUnreadRoom, spaceFavorite)))
        val roomListDataSource = createRoomListDataSource(
            roomListService = FakeRoomListService(
                allRooms = allRooms,
                createRoomListLambda = { roomList },
            )
        )

        roomListDataSource.roomSummariesFlow.test {
            roomListDataSource.launchIn(backgroundScope)
            assertThat(awaitItem().map { it.roomId }).containsExactly(A_ROOM_ID_2, A_ROOM_ID_4, A_ROOM_ID).inOrder()

            roomListDataSource.updateFilter(listOf(RoomListFilter.Unread), spaceFilter = null)
            assertThat(roomList.currentFilter.value).isEqualTo(MatrixRoomListFilter.all(MatrixRoomListFilter.Unread))
            assertThat(awaitItem().map { it.roomId }).containsExactly(A_ROOM_ID_2, A_ROOM_ID).inOrder()

            val olderUnreadFavorite = olderUnreadRoom.copy(info = olderUnreadRoom.info.copy(isFavorite = true))
            allRooms.summaries.value = loadedPage + listOf(olderUnreadFavorite, spaceFavorite)
            assertThat(awaitItem().map { it.roomId }).containsExactly(A_ROOM_ID_2, A_ROOM_ID_3, A_ROOM_ID).inOrder()

            roomListDataSource.updateFilter(emptyList(), spaceFilter = space)
            assertThat(awaitItem().map { it.roomId }).containsExactly(A_ROOM_ID_2, A_ROOM_ID_4, A_ROOM_ID).inOrder()

            roomListDataSource.updateFilter(emptyList(), spaceFilter = null)
            assertThat(awaitItem().map { it.roomId }).containsExactly(A_ROOM_ID_2, A_ROOM_ID_3, A_ROOM_ID_4, A_ROOM_ID).inOrder()
        }
    }

    @Test
    fun `a pending SDK filter reset cannot show rooms outside the selected filter`() = runTest {
        val readRoom = aRoomSummary(roomId = A_ROOM_ID)
        val unreadRoom = aRoomSummary(roomId = A_ROOM_ID_2, numUnreadNotifications = 1)
        val readFavorite = aRoomSummary(roomId = A_ROOM_ID_3, isFavorite = true)
        val summaries = listOf(readRoom, unreadRoom, readFavorite)
        val roomList = FakeDynamicRoomList(summaries = MutableStateFlow(summaries))
        val roomListDataSource = createRoomListDataSource(
            roomListService = FakeRoomListService(createRoomListLambda = { roomList }),
        )

        roomListDataSource.roomSummariesFlow.test {
            roomListDataSource.launchIn(backgroundScope)
            assertThat(awaitItem().map { it.roomId }).containsExactly(A_ROOM_ID_3, A_ROOM_ID, A_ROOM_ID_2).inOrder()

            // The fake records the SDK filter request without sending a filtered page.
            roomListDataSource.updateFilter(listOf(RoomListFilter.Unread), spaceFilter = null)
            assertThat(awaitItem().map { it.roomId }).containsExactly(A_ROOM_ID_2)
        }
    }

    @Test
    fun `favorites filter and pinned order react to favorite changes without a paginated list update`() = runTest {
        val recentRoom = aRoomSummary(roomId = A_ROOM_ID)
        val room = aRoomSummary(roomId = A_ROOM_ID_2)
        val favorite = room.copy(info = room.info.copy(isFavorite = true))
        val loadedPage = listOf(recentRoom, room)
        val allRooms = FakeDynamicRoomList(summaries = MutableStateFlow(loadedPage))
        val roomListDataSource = createRoomListDataSource(
            roomListService = FakeRoomListService(
                createRoomListLambda = { FakeDynamicRoomList(summaries = MutableStateFlow(loadedPage)) },
                allRooms = allRooms,
            ),
        )

        roomListDataSource.roomSummariesFlow.test {
            roomListDataSource.launchIn(backgroundScope)
            assertThat(awaitItem().map { it.roomId }).containsExactly(A_ROOM_ID, A_ROOM_ID_2).inOrder()

            allRooms.summaries.value = listOf(recentRoom, favorite)
            assertThat(awaitItem().map { it.roomId }).containsExactly(A_ROOM_ID_2, A_ROOM_ID).inOrder()

            roomListDataSource.updateFilter(listOf(RoomListFilter.Favourites), spaceFilter = null)
            assertThat(awaitItem().map { it.roomId }).containsExactly(A_ROOM_ID_2)

            allRooms.summaries.value = loadedPage
            assertThat(awaitItem()).isEmpty()

            roomListDataSource.updateFilter(emptyList(), spaceFilter = null)
            assertThat(awaitItem().map { it.roomId }).containsExactly(A_ROOM_ID, A_ROOM_ID_2).inOrder()
        }
    }

    @Test
    fun `visible room subscriptions and pagination use the order with favorites pinned`() = runTest {
        val favorites = List(65) { index -> aRoomSummary(roomId = RoomId("!favorite$index:domain"), isFavorite = true) }
        val recentRoom = aRoomSummary(roomId = A_ROOM_ID)
        var pagesLoaded = 0
        var subscribedRoomIds = emptyList<RoomId>()
        val roomList = FakeDynamicRoomList(
            summaries = MutableStateFlow(listOf(recentRoom)),
            loadMoreLambda = { pagesLoaded++ },
        )
        val roomListDataSource = createRoomListDataSource(
            roomListService = FakeRoomListService(
                createRoomListLambda = { roomList },
                allRooms = FakeDynamicRoomList(summaries = MutableStateFlow(listOf(recentRoom) + favorites)),
                subscribeToVisibleRoomsLambda = { subscribedRoomIds = it },
            )
        )

        roomListDataSource.roomSummariesFlow.test {
            roomListDataSource.launchIn(backgroundScope)
            awaitItem()

            roomListDataSource.updateVisibleRange(0..1)
            assertThat(pagesLoaded).isEqualTo(0)
            assertThat(subscribedRoomIds.firstOrNull()).isEqualTo(favorites.first().roomId)

            roomListDataSource.updateVisibleRange(64..65)
            assertThat(pagesLoaded).isEqualTo(1)
        }
    }

    @Test
    fun `when DateTimeObserver gets a date change, the room summaries are refreshed`() = runTest {
        val roomList = FakeDynamicRoomList().apply {
            summaries.emit(listOf(aRoomSummary()))
        }
        val roomListService = FakeRoomListService(
            createRoomListLambda = { roomList }
        ).apply {
            postState(RoomListService.State.Running)
        }
        val dateTimeObserver = FakeDateTimeObserver()
        var dateFormatterResult = "Today"
        val dateFormatter = FakeDateFormatter { _, _, _ -> dateFormatterResult }
        val roomListDataSource = createRoomListDataSource(
            roomListService = roomListService,
            roomListRoomSummaryFactory = aRoomListRoomSummaryFactory(
                dateFormatter = dateFormatter,
            ),
            dateTimeObserver = dateTimeObserver,
        )

        roomListDataSource.roomSummariesFlow.test {
            // Observe room list items changes
            roomListDataSource.launchIn(backgroundScope)
            // Get the initial room list
            val initialRoomList = awaitItem()
            assertThat(initialRoomList).isNotEmpty()
            assertThat(initialRoomList.first().timestamp).isEqualTo("Today")
            dateFormatterResult = "Yesterday"
            // Trigger a date change
            dateTimeObserver.given(DateTimeObserver.Event.DateChanged(Instant.MIN, Instant.now()))
            // Check there is a new list and it's not the same as the previous one
            val newRoomList = awaitItem()
            assertThat(newRoomList).isNotSameInstanceAs(initialRoomList)
            assertThat(newRoomList.first().timestamp).isEqualTo("Yesterday")
        }
    }

    @Test
    fun `when DateTimeObserver gets a time zone change, the room summaries are refreshed`() = runTest {
        val roomList = FakeDynamicRoomList(summaries = MutableStateFlow(listOf(aRoomSummary())))
        val roomListService = FakeRoomListService(
            createRoomListLambda = { roomList }
        ).apply {
            postState(RoomListService.State.Running)
        }
        val dateTimeObserver = FakeDateTimeObserver()
        var dateFormatterResult = "Today"
        val dateFormatter = FakeDateFormatter { _, _, _ -> dateFormatterResult }
        val roomListDataSource = createRoomListDataSource(
            roomListService = roomListService,
            roomListRoomSummaryFactory = aRoomListRoomSummaryFactory(
                dateFormatter = dateFormatter,
            ),
            dateTimeObserver = dateTimeObserver,
        )
        roomListDataSource.roomSummariesFlow.test {
            // Observe room list items changes
            roomListDataSource.launchIn(backgroundScope)
            // Get the initial room list
            val initialRoomList = awaitItem()
            assertThat(initialRoomList).isNotEmpty()
            assertThat(initialRoomList.first().timestamp).isEqualTo("Today")
            dateFormatterResult = "Yesterday"
            // Trigger a timezone change
            dateTimeObserver.given(DateTimeObserver.Event.TimeZoneChanged)
            // Check there is a new list and it's not the same as the previous one
            val newRoomList = awaitItem()
            assertThat(newRoomList).isNotSameInstanceAs(initialRoomList)
            assertThat(newRoomList.first().timestamp).isEqualTo("Yesterday")
        }
    }

    /**
     * Tracking issue #4182: rooms duplicated in the room list around midnight.
     *
     * If the SDK ever leaks a list containing the same roomId twice (the suspected cause of #4182),
     * the UI mapper's `distinctBy` safety net in [RoomListDataSource.buildAndEmitAllRooms] must
     * remove the duplicate AND `analyticsService.trackError` must fire so the team can root-cause
     * it via Sentry.
     */
    @Test
    fun `when SDK summaries source contains duplicate roomIds, UI layer dedupes and reports trackError`() = runTest {
        val analyticsService = FakeAnalyticsService()
        val duplicatedSummaries = listOf(
            aRoomSummary(roomId = A_ROOM_ID),
            aRoomSummary(roomId = A_ROOM_ID),
            aRoomSummary(roomId = A_ROOM_ID_2),
        )
        val roomList = FakeDynamicRoomList(summaries = MutableStateFlow(duplicatedSummaries))
        val roomListService = FakeRoomListService(
            createRoomListLambda = { roomList }
        ).apply {
            postState(RoomListService.State.Running)
        }
        val roomListDataSource = createRoomListDataSource(
            roomListService = roomListService,
            analyticsService = analyticsService,
        )

        roomListDataSource.roomSummariesFlow.test {
            roomListDataSource.launchIn(backgroundScope)
            val list = awaitItem()
            assertThat(list.map { it.roomId }).containsExactly(A_ROOM_ID, A_ROOM_ID_2).inOrder()
            assertThat(analyticsService.trackedErrors).hasSize(1)
        }
    }

    /**
     * Tracking issue #4182.
     *
     * Targeted scenario: a `DateChanged` tick fires after an initial SDK emit, then a follow-up
     * SDK emit lands (mimicking "midnight, then a new message arrives"). Even though the diffCache
     * is bypassed during the rebuild (`useCache = false`), the final state must contain each
     * roomId exactly once and trackError must not fire on a happy path.
     */
    @Test
    fun `interleaved date change and SDK update with overlapping content does not produce duplicates`() = runTest {
        val analyticsService = FakeAnalyticsService()
        val summariesFlow = MutableStateFlow(
            listOf(
                aRoomSummary(roomId = A_ROOM_ID),
                aRoomSummary(roomId = A_ROOM_ID_2),
            )
        )
        val roomList = FakeDynamicRoomList(summaries = summariesFlow)
        val roomListService = FakeRoomListService(
            createRoomListLambda = { roomList }
        ).apply {
            postState(RoomListService.State.Running)
        }
        val dateTimeObserver = FakeDateTimeObserver()
        val roomListDataSource = createRoomListDataSource(
            roomListService = roomListService,
            dateTimeObserver = dateTimeObserver,
            analyticsService = analyticsService,
        )

        roomListDataSource.roomSummariesFlow.test {
            roomListDataSource.launchIn(backgroundScope)
            val initial = awaitItem()
            assertThat(initial.map { it.roomId }).containsExactly(A_ROOM_ID, A_ROOM_ID_2).inOrder()

            // Midnight ticks while the cache holds [A_ROOM_ID, A_ROOM_ID_2]
            dateTimeObserver.given(DateTimeObserver.Event.DateChanged(Instant.MIN, Instant.now()))
            val afterMidnight = awaitItem()
            assertThat(afterMidnight.map { it.roomId }).containsExactly(A_ROOM_ID, A_ROOM_ID_2).inOrder()

            // A new message bumps A_ROOM_ID — different unread count makes the StateFlow see this
            // as a new value
            summariesFlow.value = listOf(
                aRoomSummary(roomId = A_ROOM_ID, numUnreadMessages = 1),
                aRoomSummary(roomId = A_ROOM_ID_2),
            )
            val afterMessage = awaitItem()
            assertThat(afterMessage.map { it.roomId }).containsExactly(A_ROOM_ID, A_ROOM_ID_2).inOrder()
            assertThat(afterMessage.map { it.roomId }.toSet()).hasSize(afterMessage.size)

            // Second midnight rebuild after the new message
            dateTimeObserver.given(DateTimeObserver.Event.DateChanged(Instant.MIN, Instant.now()))
            val afterSecondMidnight = awaitItem()
            assertThat(afterSecondMidnight.map { it.roomId }).containsExactly(A_ROOM_ID, A_ROOM_ID_2).inOrder()
            assertThat(afterSecondMidnight.map { it.roomId }.toSet()).hasSize(afterSecondMidnight.size)

            assertThat(analyticsService.trackedErrors).isEmpty()
        }
    }

    @Test
    fun `regression test for race with DateTimeObserver and new items`() = runTest {
        val roomList = FakeDynamicRoomList(summaries = MutableStateFlow(listOf(aRoomSummary(), aRoomSummary(A_ROOM_ID_2))))
        val roomListService = FakeRoomListService(
            createRoomListLambda = { roomList }
        ).apply {
            postState(RoomListService.State.Running)
        }
        val dateTimeObserver = FakeDateTimeObserver()
        var dateFormatterResult = "Today"
        val dateFormatter = FakeDateFormatter { _, _, _ -> dateFormatterResult }
        val roomListDataSource = createRoomListDataSource(
            roomListService = roomListService,
            roomListRoomSummaryFactory = aRoomListRoomSummaryFactory(
                dateFormatter = dateFormatter,
            ),
            dateTimeObserver = dateTimeObserver,
        )
        roomListDataSource.roomSummariesFlow.test {
            // Observe room list items changes
            val job = roomListDataSource.launchIn(backgroundScope)
            // Get the initial room list
            val initialRoomList = awaitItem()
            assertThat(initialRoomList).hasSize(2)
            assertThat(initialRoomList[0].roomId).isEqualTo(A_ROOM_ID)
            assertThat(initialRoomList[0].timestamp).isEqualTo(dateFormatterResult)
            assertThat(initialRoomList[1].roomId).isEqualTo(A_ROOM_ID_2)
            assertThat(initialRoomList[1].timestamp).isEqualTo(dateFormatterResult)

            // Stop processing room list updates so we can force a race condition with the date time observer updates
            job.cancel()

            // Trigger a date change and a new item at the same time
            dateFormatterResult = "Yesterday"
            roomList.summaries.tryEmit(listOf(aRoomSummary(roomId = A_ROOM_ID), aRoomSummary(roomId = A_ROOM_ID_3), aRoomSummary(roomId = A_ROOM_ID_2)))
            dateTimeObserver.given(DateTimeObserver.Event.DateChanged(Instant.MIN, Instant.now()))

            // The race condition would have caused the cache indices to be corrupted and only 2 items would be emitted
            val rebuiltRoomList = awaitItem()
            assertThat(rebuiltRoomList).hasSize(3)
            assertThat(rebuiltRoomList[0].roomId).isEqualTo(A_ROOM_ID)
            assertThat(rebuiltRoomList[0].timestamp).isEqualTo(dateFormatterResult)
            assertThat(rebuiltRoomList[1].roomId).isEqualTo(A_ROOM_ID_3)
            assertThat(rebuiltRoomList[1].timestamp).isEqualTo(dateFormatterResult)
            assertThat(rebuiltRoomList[2].roomId).isEqualTo(A_ROOM_ID_2)
            assertThat(rebuiltRoomList[2].timestamp).isEqualTo(dateFormatterResult)

            // Restart processing room list updates
            roomListDataSource.launchIn(backgroundScope)

            // Check there is a new list and it's not the same as the previous one
            val newRoomList = awaitItem()
            assertThat(newRoomList).hasSize(3)
            assertThat(newRoomList[0].roomId).isEqualTo(A_ROOM_ID)
            assertThat(newRoomList[0].timestamp).isEqualTo(dateFormatterResult)
            assertThat(newRoomList[1].roomId).isEqualTo(A_ROOM_ID_3)
            assertThat(newRoomList[1].timestamp).isEqualTo(dateFormatterResult)
            assertThat(newRoomList[2].roomId).isEqualTo(A_ROOM_ID_2)
            assertThat(newRoomList[2].timestamp).isEqualTo(dateFormatterResult)
        }
    }

    private fun TestScope.createRoomListDataSource(
        roomListService: FakeRoomListService = FakeRoomListService(),
        roomListRoomSummaryFactory: RoomListRoomSummaryFactory = aRoomListRoomSummaryFactory(),
        notificationSettingsService: FakeNotificationSettingsService = FakeNotificationSettingsService(),
        dateTimeObserver: FakeDateTimeObserver = FakeDateTimeObserver(),
        analyticsService: FakeAnalyticsService = FakeAnalyticsService(),
    ) = RoomListDataSource(
        roomListService = roomListService,
        roomListRoomSummaryFactory = roomListRoomSummaryFactory,
        coroutineDispatchers = testCoroutineDispatchers(),
        notificationSettingsService = notificationSettingsService,
        sessionCoroutineScope = backgroundScope,
        dateTimeObserver = dateTimeObserver,
        analyticsService = analyticsService,
    )
}
