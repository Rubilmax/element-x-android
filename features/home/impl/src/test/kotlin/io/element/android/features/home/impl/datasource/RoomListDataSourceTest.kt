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
import io.element.android.features.home.impl.model.LatestEvent
import io.element.android.features.home.impl.model.RoomListReadReceiptKey
import io.element.android.features.home.impl.model.readReceiptKey
import io.element.android.features.home.impl.spacefilters.aSpaceServiceFilter
import io.element.android.libraries.androidutils.system.DateTimeObserver
import io.element.android.libraries.dateformatter.test.FakeDateFormatter
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.draft.ComposerDraft
import io.element.android.libraries.matrix.api.room.draft.ComposerDraftType
import io.element.android.libraries.matrix.api.room.tombstone.SuccessorRoom
import io.element.android.libraries.matrix.api.roomlist.LatestEventValue
import io.element.android.libraries.matrix.api.roomlist.RoomListReadReceipts
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID_3
import io.element.android.libraries.matrix.test.A_ROOM_ID_4
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.notificationsettings.FakeNotificationSettingsService
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.aRemoteLatestEvent
import io.element.android.libraries.matrix.test.room.aRoomSummary
import io.element.android.libraries.matrix.test.roomlist.FakeDynamicRoomList
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.libraries.preferences.test.InMemorySessionPreferencesStore
import io.element.android.services.analytics.test.FakeAnalyticsService
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter as MatrixRoomListFilter

class RoomListDataSourceTest {
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `initial rooms have receipts before being displayed and nearby rooms are already observed`() = runTest {
        val rooms = List(25) { aRoomWithOutgoingPreview(it) }
        val initialReceipts = MutableSharedFlow<RoomListReadReceipts>(replay = 1)
        val receipts = RoomListReadReceipts(listOf(MatrixUser(A_USER_ID)), 1)
        val roomListDataSource = createRoomListDataSource(
            roomListService = FakeRoomListService(
                createRoomListLambda = { FakeDynamicRoomList(summaries = MutableStateFlow(rooms)) },
                observeReadReceiptsLambda = { roomId, _, _ ->
                    if (roomId == rooms.first().roomId) initialReceipts else MutableStateFlow(receipts)
                },
            )
        )

        roomListDataSource.roomSummariesFlow.test {
            roomListDataSource.launchIn(backgroundScope)
            runCurrent()
            expectNoEvents()

            initialReceipts.emit(receipts)
            val summaries = awaitItem()
            assertThat(roomListDataSource.readReceipts.value[checkNotNull(summaries.first().readReceiptKey)]).isEqualTo(receipts)
            assertThat(roomListDataSource.readReceipts.value[checkNotNull(summaries.last().readReceiptKey)]).isEqualTo(receipts)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `startup waits for the current preview when a message changes while receipts load`() = runTest {
        val firstPreview = aRoomWithOutgoingPreview(index = 0, timestamp = 42L)
        val newPreview = aRoomWithOutgoingPreview(index = 0, timestamp = 43L)
        val summaries = MutableStateFlow(listOf(firstPreview))
        val receipts = RoomListReadReceipts(listOf(MatrixUser(A_USER_ID)), 1)
        val roomListDataSource = createRoomListDataSource(
            roomListService = FakeRoomListService(
                createRoomListLambda = { FakeDynamicRoomList(summaries = summaries) },
                observeReadReceiptsLambda = { _, timestamp, _ ->
                    if (timestamp == 42L) MutableSharedFlow() else MutableStateFlow(receipts)
                },
            )
        )

        roomListDataSource.roomSummariesFlow.test {
            roomListDataSource.launchIn(backgroundScope)
            runCurrent()
            expectNoEvents()

            summaries.value = listOf(newPreview)
            runCurrent()
            val key = RoomListReadReceiptKey(newPreview.roomId, 43L)
            assertThat(expectMostRecentItem().single().readReceiptKey).isEqualTo(key)
            assertThat(roomListDataSource.readReceipts.value[key]).isEqualTo(receipts)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `slow receipt loads release the newest rooms when the startup wait expires`() = runTest {
        val firstPreview = aRoomWithOutgoingPreview(index = 0, timestamp = 42L)
        val newPreview = aRoomWithOutgoingPreview(index = 0, timestamp = 43L)
        val summaries = MutableStateFlow(listOf(firstPreview))
        val roomListDataSource = createRoomListDataSource(
            roomListService = FakeRoomListService(
                createRoomListLambda = { FakeDynamicRoomList(summaries = summaries) },
                observeReadReceiptsLambda = { _, _, _ -> MutableSharedFlow() },
            )
        )

        roomListDataSource.roomSummariesFlow.test {
            roomListDataSource.launchIn(backgroundScope)
            advanceTimeBy(200)
            expectNoEvents()

            summaries.value = listOf(newPreview)
            advanceTimeBy(51)
            assertThat(expectMostRecentItem().single().readReceiptKey).isEqualTo(RoomListReadReceiptKey(newPreview.roomId, 43L))
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `receipts update live around the viewport and survive scrolling away`() = runTest {
        val rooms = List(70) { aRoomWithOutgoingPreview(it) }
        val summaries = MutableStateFlow(rooms)
        val originalReceipts = RoomListReadReceipts(listOf(MatrixUser(A_USER_ID)), 1)
        val updatedReceipts = RoomListReadReceipts(listOf(MatrixUser(A_USER_ID), MatrixUser(A_USER_ID_2)), 2)
        val sources = rooms.associate { it.roomId to MutableStateFlow(originalReceipts) }
        val active = mutableSetOf<RoomListReadReceiptKey>()
        val requests = mutableListOf<RoomListReadReceiptKey>()
        val roomListDataSource = createRoomListDataSource(
            roomListService = FakeRoomListService(
                createRoomListLambda = { FakeDynamicRoomList(summaries = summaries) },
                observeReadReceiptsLambda = { roomId, timestamp, _ ->
                    flow {
                        val key = RoomListReadReceiptKey(roomId, timestamp)
                        active.add(key)
                        requests.add(key)
                        try {
                            emitAll(sources.getValue(roomId))
                        } finally {
                            active.remove(key)
                        }
                    }
                },
            )
        )

        roomListDataSource.launchIn(backgroundScope)
        runCurrent()
        val firstRoom = RoomListReadReceiptKey(rooms[0].roomId, 42L)
        val above = RoomListReadReceiptKey(rooms[10].roomId, 42L)
        val visible = RoomListReadReceiptKey(rooms[32].roomId, 42L)
        val below = RoomListReadReceiptKey(rooms[54].roomId, 42L)
        assertThat(active).contains(visible)

        roomListDataSource.updateVisibleRange(30..34, backgroundScope)
        runCurrent()
        assertThat(active).containsAtLeast(above, visible, below)
        assertThat(active).doesNotContain(firstRoom)
        assertThat(requests.count { it == visible }).isEqualTo(1)
        assertThat(roomListDataSource.readReceipts.value[firstRoom]).isEqualTo(originalReceipts)

        listOf(above, visible, below).forEach { sources.getValue(it.roomId).value = updatedReceipts }
        runCurrent()
        listOf(above, visible, below).forEach { assertThat(roomListDataSource.readReceipts.value[it]).isEqualTo(updatedReceipts) }

        val newerMessage = aRoomWithOutgoingPreview(index = 32, timestamp = 43L)
        val newPreview = visible.copy(eventTimestamp = 43L)
        summaries.value = rooms.toMutableList().apply { set(32, newerMessage) }
        runCurrent()
        assertThat(active).doesNotContain(visible)
        assertThat(active).contains(newPreview)
        assertThat(roomListDataSource.readReceipts.value[newPreview]).isEqualTo(updatedReceipts)

        roomListDataSource.onRoomListHidden()
        runCurrent()
        assertThat(active).isEmpty()
        assertThat(roomListDataSource.readReceipts.value[newPreview]).isEqualTo(updatedReceipts)

        roomListDataSource.updateVisibleRange(30..34, backgroundScope)
        runCurrent()
        assertThat(active).contains(newPreview)
    }

    @Test
    fun `a draft outside the loaded page sorts by its timestamp below pinned favorites`() = runTest {
        val favorite = aRoomSummary(roomId = A_ROOM_ID, isFavorite = true)
        val recent = aRoomSummary(roomId = A_ROOM_ID_2, latestEvent = aRemoteLatestEvent(timestamp = 20))
        val older = aRoomSummary(roomId = A_ROOM_ID_3, latestEvent = aRemoteLatestEvent(timestamp = 5))
        val unknown = aRoomSummary(roomId = A_ROOM_ID_4, latestEvent = LatestEventValue.None)
        val loadedPage = listOf(unknown, recent, favorite)
        val roomList = FakeDynamicRoomList(summaries = MutableStateFlow(loadedPage))
        val allRooms = FakeDynamicRoomList(summaries = MutableStateFlow(loadedPage + older))
        val roomListService = FakeRoomListService(createRoomListLambda = { roomList }, allRooms = allRooms)
        val preferences = InMemorySessionPreferencesStore()
        preferences.setRoomDraftTimestamp(RoomId("!forgotten:example.org"), 10)
        var draftText = "See you tomorrow"
        val oldRoom = FakeBaseRoom(
            roomId = older.roomId,
            loadComposerDraftLambda = { Result.success(ComposerDraft(draftText, null, ComposerDraftType.NewMessage)) },
        )
        val client = FakeMatrixClient(roomListService = roomListService).apply { givenGetRoomResult(older.roomId, oldRoom) }
        val roomListDataSource = createRoomListDataSource(
            roomListService = roomListService,
            roomListRoomSummaryFactory = aRoomListRoomSummaryFactory(dateFormatter = FakeDateFormatter { timestamp, _, _ -> timestamp.toString() }),
            roomDraftPreviews = RoomDraftPreviews(client, preferences, backgroundScope),
        )

        roomListDataSource.roomSummariesFlow.test {
            roomListDataSource.launchIn(backgroundScope)
            val initialList = awaitItem()
            assertThat(initialList.map { it.roomId }).containsExactly(favorite.roomId, unknown.roomId, recent.roomId).inOrder()

            preferences.setRoomDraftTimestamp(older.roomId, 15)
            val olderDraft = awaitItem()
            assertThat(olderDraft.map { it.roomId }).containsExactly(favorite.roomId, unknown.roomId, recent.roomId, older.roomId).inOrder()
            assertThat(olderDraft.last().latestEvent).isEqualTo(LatestEvent.Draft(draftText))
            assertThat(olderDraft.last().timestamp).isEqualTo("15")

            draftText = "See you next week"
            preferences.setRoomDraftTimestamp(older.roomId, 30)
            val editedDraft = awaitItem()
            assertThat(editedDraft.map { it.roomId }).containsExactly(favorite.roomId, older.roomId, unknown.roomId, recent.roomId).inOrder()
            assertThat(editedDraft[1].latestEvent).isEqualTo(LatestEvent.Draft(draftText))

            allRooms.summaries.value = loadedPage + older.copy(latestEvent = aRemoteLatestEvent(timestamp = 40))
            val incomingMessage = awaitItem()
            assertThat(incomingMessage[1].timestamp).isEqualTo("40")
            assertThat(incomingMessage[1].latestEvent).isEqualTo(LatestEvent.Draft(draftText))

            preferences.setRoomDraftTimestamp(older.roomId, null)
            assertThat(awaitItem()).isEqualTo(initialList)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `draft previews recover from a failed read and disappear when the room cannot show a draft`() = runTest {
        val joined = aRoomSummary(roomId = A_ROOM_ID)
        val invited = aRoomSummary(roomId = A_ROOM_ID_2).let {
            it.copy(info = it.info.copy(currentUserMembership = CurrentUserMembership.INVITED))
        }
        val allRooms = FakeDynamicRoomList(summaries = MutableStateFlow(listOf(joined, invited)))
        val preferences = InMemorySessionPreferencesStore()
        val client = FakeMatrixClient(roomListService = FakeRoomListService(allRooms = allRooms))
        var storedDraft: Result<ComposerDraft?> = Result.failure(IllegalStateException("Draft data unavailable"))
        client.givenGetRoomResult(joined.roomId, FakeBaseRoom(roomId = joined.roomId, loadComposerDraftLambda = { storedDraft }))

        val previews = RoomDraftPreviews(client, preferences, backgroundScope).previews
        preferences.setRoomDraftTimestamp(joined.roomId, 10)
        preferences.setRoomDraftTimestamp(invited.roomId, 11)
        runCurrent()
        assertThat(previews.value).isEmpty()

        storedDraft = Result.success(ComposerDraft("New draft", null, ComposerDraftType.NewMessage))
        preferences.setRoomDraftTimestamp(joined.roomId, 12)
        runCurrent()
        assertThat(previews.value).containsExactly(joined.roomId, RoomDraftPreview("New draft", 12))

        storedDraft = Result.success(ComposerDraft("  ", null, ComposerDraftType.NewMessage))
        preferences.setRoomDraftTimestamp(joined.roomId, 13)
        runCurrent()
        assertThat(previews.value).isEmpty()

        storedDraft = Result.success(ComposerDraft("Another draft", null, ComposerDraftType.NewMessage))
        preferences.setRoomDraftTimestamp(joined.roomId, 14)
        runCurrent()
        assertThat(previews.value).containsKey(joined.roomId)

        val replaced = joined.copy(info = joined.info.copy(successorRoom = SuccessorRoom(A_ROOM_ID_3, null)))
        allRooms.summaries.value = listOf(replaced, invited)
        runCurrent()
        assertThat(previews.value).isEmpty()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `drafts respect the active filter and matching favorites stay pinned`() = runTest {
        val pagedRoom = aRoomSummary(roomId = A_ROOM_ID, numUnreadNotifications = 1, latestEvent = aRemoteLatestEvent(timestamp = 20))
        val favorite = aRoomSummary(roomId = A_ROOM_ID_2, isFavorite = true, numUnreadNotifications = 1)
        val older = aRoomSummary(roomId = A_ROOM_ID_3, numUnreadNotifications = 1, latestEvent = aRemoteLatestEvent(timestamp = 5))
        val readRoom = aRoomSummary(roomId = A_ROOM_ID_4)
        val roomList = FakeDynamicRoomList(summaries = MutableStateFlow(listOf(pagedRoom)))
        val roomListService = FakeRoomListService(
            allRooms = FakeDynamicRoomList(summaries = MutableStateFlow(listOf(favorite, pagedRoom, older, readRoom))),
            createRoomListLambda = { roomList },
        )
        val draft = ComposerDraft("Draft text", null, ComposerDraftType.NewMessage)
        val client = FakeMatrixClient(roomListService = roomListService).apply {
            givenGetRoomResult(older.roomId, FakeBaseRoom(roomId = older.roomId, loadComposerDraftLambda = { Result.success(draft) }))
            givenGetRoomResult(readRoom.roomId, FakeBaseRoom(roomId = readRoom.roomId, loadComposerDraftLambda = { Result.success(draft) }))
        }
        val preferences = InMemorySessionPreferencesStore()
        val roomListDataSource = createRoomListDataSource(
            roomListService = roomListService,
            roomDraftPreviews = RoomDraftPreviews(client, preferences, backgroundScope),
        )
        roomListDataSource.updateFilter(listOf(RoomListFilter.Unread), spaceFilter = null)

        roomListDataSource.roomSummariesFlow.test {
            roomListDataSource.launchIn(backgroundScope)
            assertThat(awaitItem().map { it.roomId }).containsExactly(favorite.roomId, pagedRoom.roomId).inOrder()

            preferences.setRoomDraftTimestamp(readRoom.roomId, 35)
            runCurrent()
            expectNoEvents()

            preferences.setRoomDraftTimestamp(older.roomId, 30)
            assertThat(awaitItem().map { it.roomId }).containsExactly(favorite.roomId, older.roomId, pagedRoom.roomId).inOrder()

            preferences.setRoomDraftTimestamp(older.roomId, null)
            assertThat(awaitItem().map { it.roomId }).containsExactly(favorite.roomId, pagedRoom.roomId).inOrder()
        }
    }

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

    @OptIn(ExperimentalCoroutinesApi::class)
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

            roomListDataSource.updateVisibleRange(0..1, backgroundScope)
            advanceTimeBy(301)
            assertThat(pagesLoaded).isEqualTo(0)
            assertThat(subscribedRoomIds.firstOrNull()).isEqualTo(favorites.first().roomId)

            roomListDataSource.updateVisibleRange(64..65, backgroundScope)
            advanceTimeBy(301)
            assertThat(pagesLoaded).isEqualTo(1)
            assertThat(subscribedRoomIds).containsExactlyElementsIn(
                listOf(favorites.last().roomId, recentRoom.roomId) + favorites.subList(44, 64).map { it.roomId }
            ).inOrder()

            val lastSubscription = subscribedRoomIds
            roomList.summaries.value = listOf(aRoomSummary(roomId = A_ROOM_ID_2))
            advanceTimeBy(301)
            assertThat(awaitItem().last().roomId).isEqualTo(A_ROOM_ID_2)
            assertThat(subscribedRoomIds).isEqualTo(lastSubscription)

            roomListDataSource.updateVisibleRange(20..22, backgroundScope)
            runCurrent()
            roomListDataSource.onRoomListHidden()
            advanceTimeBy(301)
            assertThat(subscribedRoomIds).isEqualTo(lastSubscription)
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

    private fun aRoomWithOutgoingPreview(index: Int, timestamp: Long = 42L) = aRoomSummary(
        roomId = RoomId("!room$index:example.org"),
        latestEvent = aRemoteLatestEvent(timestamp = timestamp, isOwn = true),
    )

    private fun TestScope.createRoomListDataSource(
        roomListService: FakeRoomListService = FakeRoomListService(),
        roomListRoomSummaryFactory: RoomListRoomSummaryFactory = aRoomListRoomSummaryFactory(),
        notificationSettingsService: FakeNotificationSettingsService = FakeNotificationSettingsService(),
        dateTimeObserver: FakeDateTimeObserver = FakeDateTimeObserver(),
        analyticsService: FakeAnalyticsService = FakeAnalyticsService(),
        roomDraftPreviews: RoomDraftPreviews = RoomDraftPreviews(FakeMatrixClient(), InMemorySessionPreferencesStore(), backgroundScope),
    ) = RoomListDataSource(
        roomListService = roomListService,
        roomListRoomSummaryFactory = roomListRoomSummaryFactory,
        roomDraftPreviews = roomDraftPreviews,
        coroutineDispatchers = testCoroutineDispatchers(),
        notificationSettingsService = notificationSettingsService,
        sessionCoroutineScope = backgroundScope,
        dateTimeObserver = dateTimeObserver,
        analyticsService = analyticsService,
    )
}
