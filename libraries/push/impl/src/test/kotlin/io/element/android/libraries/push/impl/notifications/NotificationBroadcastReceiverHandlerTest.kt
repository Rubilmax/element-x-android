/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.notifications

import android.Manifest
import android.app.Application
import android.app.Notification
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.di.DependencyInjectionGraphOwner
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.room.CreateTimelineParams
import io.element.android.libraries.matrix.api.room.IntentionalMention
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.timeline.MsgType
import io.element.android.libraries.matrix.api.timeline.ReceiptType
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.AN_EVENT_ID_3
import io.element.android.libraries.matrix.test.A_MESSAGE
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.FakeMatrixClientProvider
import io.element.android.libraries.matrix.test.core.aBuildMeta
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.aRoomMember
import io.element.android.libraries.matrix.test.timeline.FakeTimeline
import io.element.android.libraries.matrixmedia.test.FakeImageLoader
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import io.element.android.libraries.preferences.api.store.SessionPreferencesStoreFactory
import io.element.android.libraries.preferences.test.FakeSessionPreferencesStoreFactory
import io.element.android.libraries.preferences.test.InMemorySessionPreferencesStore
import io.element.android.libraries.push.api.notifications.NotificationCleaner
import io.element.android.libraries.push.api.notifications.NotificationIdProvider
import io.element.android.libraries.push.impl.notifications.factories.aNotificationAccountParams
import io.element.android.libraries.push.impl.notifications.factories.createNotificationCreator
import io.element.android.libraries.push.impl.notifications.fixtures.aNotifiableMessageEvent
import io.element.android.libraries.push.impl.notifications.model.NotifiableEvent
import io.element.android.libraries.push.impl.notifications.model.NotifiableMessageEvent
import io.element.android.libraries.push.impl.push.FakeOnNotifiableEventReceived
import io.element.android.libraries.push.impl.push.OnNotifiableEventReceived
import io.element.android.libraries.push.test.notifications.FakeNotificationCleaner
import io.element.android.services.appnavstate.api.ActiveRoomsHolder
import io.element.android.services.appnavstate.impl.DefaultActiveRoomsHolder
import io.element.android.services.toolbox.api.strings.StringProvider
import io.element.android.services.toolbox.api.systemclock.SystemClock
import io.element.android.services.toolbox.test.strings.FakeStringProvider
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.lambda.lambdaError
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBroadcastPendingResult
@ExperimentalCoroutinesApi
class NotificationBroadcastReceiverHandlerTest : RobolectricTest() {
    private val actionIds = NotificationActionIds(aBuildMeta())

    @Test
    fun `When no sessionId, nothing happen`() = runTest {
        val sut = createNotificationBroadcastReceiverHandler()
        sut.onReceive(
            createIntent(
                action = actionIds.join,
                sessionId = null
            ),
        )
    }

    @Test
    fun `Test dismiss room without a roomId, nothing happen`() = runTest {
        val sut = createNotificationBroadcastReceiverHandler()
        sut.onReceive(
            createIntent(
                action = actionIds.dismissRoom,
            ),
        )
    }

    @Test
    fun `Test dismiss room`() = runTest {
        val clearMessagesForRoomLambda = lambdaRecorder<SessionId, RoomId, Unit> { _, _ -> }
        val fakeNotificationCleaner = FakeNotificationCleaner(
            clearMessagesForRoomLambda = clearMessagesForRoomLambda,
        )
        val sut = createNotificationBroadcastReceiverHandler(
            notificationCleaner = fakeNotificationCleaner
        )
        sut.onReceive(
            createIntent(
                action = actionIds.dismissRoom,
                roomId = A_ROOM_ID,
            ),
        )
        runCurrent()
        clearMessagesForRoomLambda.assertions()
            .isCalledOnce()
            .with(value(A_SESSION_ID), value(A_ROOM_ID))
    }

    @Test
    fun `Test dismiss summary`() = runTest {
        val clearAllMessagesEventsLambda = lambdaRecorder<SessionId, Unit> { _ -> }
        val fakeNotificationCleaner = FakeNotificationCleaner(
            clearAllMessagesEventsLambda = clearAllMessagesEventsLambda,
        )
        val sut = createNotificationBroadcastReceiverHandler(
            notificationCleaner = fakeNotificationCleaner
        )
        sut.onReceive(
            createIntent(
                action = actionIds.dismissSummary,
            ),
        )
        clearAllMessagesEventsLambda.assertions()
            .isCalledOnce()
            .with(value(A_SESSION_ID))
    }

    @Test
    fun `Test dismiss Invite without room`() = runTest {
        val sut = createNotificationBroadcastReceiverHandler()
        sut.onReceive(
            createIntent(
                action = actionIds.dismissInvite,
            ),
        )
    }

    @Test
    fun `Test dismiss Invite`() = runTest {
        val clearMembershipNotificationForRoomLambda = lambdaRecorder<SessionId, RoomId, Unit> { _, _ -> }
        val fakeNotificationCleaner = FakeNotificationCleaner(
            clearMembershipNotificationForRoomLambda = clearMembershipNotificationForRoomLambda,
        )
        val sut = createNotificationBroadcastReceiverHandler(
            notificationCleaner = fakeNotificationCleaner
        )
        sut.onReceive(
            createIntent(
                action = actionIds.dismissInvite,
                roomId = A_ROOM_ID,
            ),
        )
        clearMembershipNotificationForRoomLambda.assertions()
            .isCalledOnce()
            .with(value(A_SESSION_ID), value(A_ROOM_ID))
    }

    @Test
    fun `Test dismiss Event without event`() = runTest {
        val sut = createNotificationBroadcastReceiverHandler()
        sut.onReceive(
            createIntent(
                action = actionIds.dismissEvent,
            ),
        )
    }

    @Test
    fun `Test dismiss Event`() = runTest {
        val clearEventLambda = lambdaRecorder<SessionId, EventId, Unit> { _, _ -> }
        val fakeNotificationCleaner = FakeNotificationCleaner(
            clearEventLambda = clearEventLambda,
        )
        val sut = createNotificationBroadcastReceiverHandler(
            notificationCleaner = fakeNotificationCleaner
        )
        sut.onReceive(
            createIntent(
                action = actionIds.dismissEvent,
                eventId = AN_EVENT_ID,
            ),
        )
        clearEventLambda.assertions()
            .isCalledOnce()
            .with(value(A_SESSION_ID), value(AN_EVENT_ID))
    }

    @Test
    fun `Test mark room as read without room`() = runTest {
        val sut = createNotificationBroadcastReceiverHandler()
        sut.onReceive(
            createIntent(
                action = actionIds.markRoomRead,
            ),
        )
    }

    @Test
    fun `Marking the notification as read clears room unread counts with public receipts`() {
        testMarkRoomAsRead(
            isSendPublicReadReceiptsEnabled = true,
            expectedReceiptType = ReceiptType.READ
        )
    }

    @Test
    fun `Marking the notification as read clears room unread counts with private receipts`() {
        testMarkRoomAsRead(
            isSendPublicReadReceiptsEnabled = false,
            expectedReceiptType = ReceiptType.READ_PRIVATE
        )
    }

    private fun testMarkRoomAsRead(
        isSendPublicReadReceiptsEnabled: Boolean,
        expectedReceiptType: ReceiptType,
    ) = runTest {
        val getLambda = lambdaRecorder<SessionId, CoroutineScope, SessionPreferencesStore> { _, _ ->
            InMemorySessionPreferencesStore(
                isSendPublicReadReceiptsEnabled = isSendPublicReadReceiptsEnabled
            )
        }
        val sessionPreferencesStore = FakeSessionPreferencesStoreFactory(
            getLambda = getLambda
        )
        val clearMessagesAfterRead = lambdaRecorder<SessionId, RoomId, ThreadId?, String?, Unit> { _, _, _, _ -> }
        val unreadRoomInfo = aRoomInfo(isMarkedUnread = true, numUnreadMessages = 1, numUnreadNotifications = 1)
        val baseRoom = FakeBaseRoom(initialRoomInfo = unreadRoomInfo)
        val sendReadReceipt = lambdaRecorder<EventId, ReceiptType, Result<Unit>> { eventId, _ ->
            if (eventId == AN_EVENT_ID_2) {
                baseRoom.givenRoomInfo(unreadRoomInfo.copy(numUnreadMessages = 0, numUnreadNotifications = 0))
            }
            Result.success(Unit)
        }
        val joinedRoom = FakeJoinedRoom(
            baseRoom = baseRoom,
            liveTimeline = FakeTimeline(
                // The latest message arrived via push and has not reached the live timeline yet.
                getLatestEventIdResult = { Result.success(AN_EVENT_ID) },
                markAsReadResult = { Result.success(Unit) },
                sendReadReceiptLambda = sendReadReceipt,
            ),
        )
        val fakeNotificationCleaner = FakeNotificationCleaner(
            clearMessagesAfterReadLambda = clearMessagesAfterRead,
        )
        val sut = createNotificationBroadcastReceiverHandler(
            sessionPreferencesStore = sessionPreferencesStore,
            joinedRoom = joinedRoom,
            notificationCleaner = fakeNotificationCleaner
        )
        val incomingNotification = createMessageNotification(
            events = listOf(
                aNotifiableMessageEvent(eventId = AN_EVENT_ID, timestamp = 1),
                aNotifiableMessageEvent(eventId = AN_EVENT_ID_2, timestamp = 2),
            ),
        )
        val notification = createMessageNotification(
            events = listOf(aNotifiableMessageEvent(eventId = AN_EVENT_ID_3, timestamp = 3).copy(outGoingMessage = true)),
            existingNotification = incomingNotification,
        )

        assertThat(joinedRoom.info().numUnreadMessages).isEqualTo(1L)
        sut.onReceive(notification.markAsReadIntent())
        runCurrent()

        assertThat(joinedRoom.info().numUnreadMessages).isEqualTo(0L)
        assertThat(joinedRoom.info().numUnreadNotifications).isEqualTo(0L)
        assertThat(baseRoom.setUnreadFlagCalls).containsExactly(false)
        val notificationVersion = notification.extras.getString(NotificationBroadcastReceiver.KEY_NOTIFICATION_VERSION)
        clearMessagesAfterRead.assertions()
            .isCalledOnce()
            .with(value(A_SESSION_ID), value(A_ROOM_ID), value(null), value(notificationVersion))
        sendReadReceipt.assertions().isCalledOnce().with(value(AN_EVENT_ID_2), value(expectedReceiptType))
    }

    @Test
    fun `An older tap leaves newer notification versions visible`() = runTest {
        val context = RuntimeEnvironment.getApplication()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val manager = NotificationManagerCompat.from(context)
        val displayer = DefaultNotificationDisplayer(context, manager)
        val cleaner = createDefaultNotificationDrawerManager(notificationDisplayer = displayer)
        val pendingRead = CompletableDeferred<Unit>()
        val receipts = mutableListOf<EventId>()
        val timeline = object : Timeline by FakeTimeline() {
            override suspend fun sendReadReceipt(eventId: EventId, receiptType: ReceiptType): Result<Unit> {
                receipts.add(eventId)
                if (eventId == AN_EVENT_ID) pendingRead.await()
                return Result.success(Unit)
            }
        }
        val baseRoom = FakeBaseRoom()
        val sut = createNotificationBroadcastReceiverHandler(
            joinedRoom = FakeJoinedRoom(liveTimeline = timeline, baseRoom = baseRoom),
            notificationCleaner = cleaner,
        )
        val notificationId = NotificationIdProvider.getRoomMessagesNotificationId(A_SESSION_ID)
        val older = createMessageNotification(listOf(aNotifiableMessageEvent(eventId = AN_EVENT_ID, timestamp = 1)))
        val newer = createMessageNotification(listOf(aNotifiableMessageEvent(eventId = AN_EVENT_ID_2, timestamp = 2)), older)
        displayer.showNotification(A_ROOM_ID.value, notificationId, older)
        val olderJob = checkNotNull(sut.onReceive(older.markAsReadIntent()))
        runCurrent()
        assertThat(receipts).containsExactly(AN_EVENT_ID)
        assertThat(olderJob.isCompleted).isFalse()
        assertThat(manager.activeNotifications).hasSize(1)

        displayer.showNotification(A_ROOM_ID.value, notificationId, newer)
        baseRoom.givenRoomInfo(baseRoom.info().copy(isMarkedUnread = true))
        pendingRead.complete(Unit)
        olderJob.join()

        assertThat(manager.activeNotifications.single().notification.markAsReadIntent().getStringExtra(NotificationBroadcastReceiver.KEY_EVENT_ID))
            .isEqualTo(AN_EVENT_ID_2.value)
        assertThat(baseRoom.setUnreadFlagCalls).isEmpty()

        val updated = createMessageNotification(
            listOf(aNotifiableMessageEvent(eventId = AN_EVENT_ID_3, timestamp = 3).copy(outGoingMessage = true)),
            newer,
        )
        displayer.showNotification(A_ROOM_ID.value, notificationId, updated)
        // A notification can be updated while its read receipt target stays the same.
        checkNotNull(sut.onReceive(newer.markAsReadIntent())).join()
        assertThat(manager.activeNotifications.single().notification.extras.getString(NotificationBroadcastReceiver.KEY_NOTIFICATION_VERSION))
            .isEqualTo(updated.extras.getString(NotificationBroadcastReceiver.KEY_NOTIFICATION_VERSION))

        checkNotNull(sut.onReceive(updated.markAsReadIntent())).join()
        assertThat(receipts).containsExactly(AN_EVENT_ID, AN_EVENT_ID_2, AN_EVENT_ID_2).inOrder()
        assertThat(manager.activeNotifications).isEmpty()
    }

    @Test
    fun `A failed receipt leaves the notification available to retry`() = runTest {
        val baseRoom = FakeBaseRoom(initialRoomInfo = aRoomInfo(isMarkedUnread = true))
        val timeline = FakeTimeline(sendReadReceiptLambda = { _, _ -> Result.failure(IllegalStateException("Receipt failed")) })
        val clearMessagesAfterRead = lambdaRecorder<SessionId, RoomId, ThreadId?, String?, Unit> { _, _, _, _ -> }
        val sut = createNotificationBroadcastReceiverHandler(
            joinedRoom = FakeJoinedRoom(liveTimeline = timeline, baseRoom = baseRoom),
            notificationCleaner = FakeNotificationCleaner(clearMessagesAfterReadLambda = clearMessagesAfterRead),
        )

        checkNotNull(sut.onReceive(createIntent(action = actionIds.markRoomRead, roomId = A_ROOM_ID, eventId = AN_EVENT_ID))).join()

        clearMessagesAfterRead.assertions().isNeverCalled()
        assertThat(baseRoom.setUnreadFlagCalls).isEmpty()
        baseRoom.assertDestroyed()
    }

    @Config(application = NotificationReceiverTestApplication::class)
    @Test
    fun `A stalled receipt keeps the broadcast active until timeout and releases the room`() = runTest {
        val timeline = object : Timeline by FakeTimeline() {
            override suspend fun sendReadReceipt(eventId: EventId, receiptType: ReceiptType): Result<Unit> = awaitCancellation()
        }
        val baseRoom = FakeBaseRoom()
        val application = RuntimeEnvironment.getApplication() as NotificationReceiverTestApplication
        application.handler = createNotificationBroadcastReceiverHandler(joinedRoom = FakeJoinedRoom(liveTimeline = timeline, baseRoom = baseRoom))
        val receiver = NotificationBroadcastReceiver()
        ContextCompat.registerReceiver(application, receiver, IntentFilter(actionIds.markRoomRead), ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            application.sendBroadcast(createIntent(action = actionIds.markRoomRead, roomId = A_ROOM_ID, eventId = AN_EVENT_ID))
            shadowOf(Looper.getMainLooper()).idle()
            val shadowReceiver = shadowOf(receiver)
            assertThat(shadowReceiver.wentAsync()).isTrue()
            val pendingResult = Shadow.extract<ShadowBroadcastPendingResult>(shadowReceiver.originalPendingResult)
            runCurrent()
            assertThat(pendingResult.future.isDone).isFalse()

            advanceUntilIdle()

            assertThat(pendingResult.future.isDone).isTrue()
            baseRoom.assertDestroyed()
        } finally {
            application.unregisterReceiver(receiver)
        }
    }

    private suspend fun createMessageNotification(
        events: List<NotifiableMessageEvent>,
        existingNotification: Notification? = null,
    ) = createNotificationCreator().createMessagesListNotification(
        notificationAccountParams = aNotificationAccountParams(),
        roomInfo = RoomEventGroupInfo(A_SESSION_ID, A_ROOM_ID, "Room"),
        threadId = null,
        largeIcon = null,
        lastMessageTimestamp = events.last().timestamp,
        tickerText = "",
        existingNotification = existingNotification,
        imageLoader = FakeImageLoader(),
        events = events,
    )

    private fun Notification.markAsReadIntent(): Intent {
        val action = actions.single { it.semanticAction == NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ }
        return shadowOf(action.actionIntent).savedIntent
    }

    @Test
    fun `Marking a notification without an event ID as read uses the live timeline`() = runTest {
        val markAsRead = lambdaRecorder<ReceiptType, Result<Unit>> { Result.success(Unit) }
        val sut = createNotificationBroadcastReceiverHandler(
            joinedRoom = FakeJoinedRoom(liveTimeline = FakeTimeline(markAsReadResult = markAsRead)),
            notificationCleaner = FakeNotificationCleaner(clearMessagesAfterReadLambda = { _, _, _, _ -> }),
        )
        sut.onReceive(
            createIntent(
                action = actionIds.markRoomRead,
                roomId = A_ROOM_ID,
            ),
        )
        runCurrent()
        markAsRead.assertions().isCalledOnce().with(value(ReceiptType.READ))
    }

    @Test
    fun `Marking a thread notification as read sends the receipt on the thread timeline`() = runTest {
        val sendReadReceipt = lambdaRecorder<EventId, ReceiptType, Result<Unit>> { _, _ -> Result.success(Unit) }
        val threadTimeline = FakeTimeline(
            mode = Timeline.Mode.Thread(A_THREAD_ID),
            sendReadReceiptLambda = sendReadReceipt,
        )
        val createTimeline = lambdaRecorder<CreateTimelineParams, Result<Timeline>> { Result.success(threadTimeline) }
        val clearMessagesAfterRead = lambdaRecorder<SessionId, RoomId, ThreadId?, String?, Unit> { _, _, _, _ -> }
        val baseRoom = FakeBaseRoom(initialRoomInfo = aRoomInfo(isMarkedUnread = true))
        val sut = createNotificationBroadcastReceiverHandler(
            joinedRoom = FakeJoinedRoom(baseRoom = baseRoom, createTimelineResult = createTimeline),
            notificationCleaner = FakeNotificationCleaner(clearMessagesAfterReadLambda = clearMessagesAfterRead),
        )
        sut.onReceive(
            createIntent(
                action = actionIds.markRoomRead,
                roomId = A_ROOM_ID,
                eventId = AN_EVENT_ID,
                threadId = A_THREAD_ID,
            ),
        )
        advanceUntilIdle()

        createTimeline.assertions().isCalledOnce().with(value(CreateTimelineParams.Threaded(A_THREAD_ID)))
        sendReadReceipt.assertions().isCalledOnce().with(value(AN_EVENT_ID), value(ReceiptType.READ))
        clearMessagesAfterRead.assertions()
            .isCalledOnce()
            .with(value(A_SESSION_ID), value(A_ROOM_ID), value(A_THREAD_ID), value(null))
        assertThat(baseRoom.setUnreadFlagCalls).isEmpty()
        assertThat(threadTimeline.closeCounter).isEqualTo(1)
    }

    @Test
    fun `Test join room without room`() = runTest {
        val sut = createNotificationBroadcastReceiverHandler()
        sut.onReceive(
            createIntent(
                action = actionIds.join,
            ),
        )
    }

    @Test
    fun `Test join room`() = runTest {
        val joinRoom = lambdaRecorder<RoomId, Result<RoomInfo?>> { _ -> Result.success(null) }
        val clearMembershipNotificationForRoomLambda = lambdaRecorder<SessionId, RoomId, Unit> { _, _ -> }
        val fakeNotificationCleaner = FakeNotificationCleaner(
            clearMembershipNotificationForRoomLambda = clearMembershipNotificationForRoomLambda,
        )
        val sut = createNotificationBroadcastReceiverHandler(
            joinRoom = joinRoom,
            notificationCleaner = fakeNotificationCleaner,
        )
        sut.onReceive(
            createIntent(
                action = actionIds.join,
                roomId = A_ROOM_ID,
            ),
        )
        runCurrent()
        joinRoom.assertions()
            .isCalledOnce()
            .with(value(A_ROOM_ID))
        clearMembershipNotificationForRoomLambda.assertions()
            .isCalledOnce()
            .with(value(A_SESSION_ID), value(A_ROOM_ID))
    }

    @Test
    fun `Test reject room without room`() = runTest {
        val sut = createNotificationBroadcastReceiverHandler()
        sut.onReceive(
            createIntent(
                action = actionIds.reject,
            ),
        )
    }

    @Test
    fun `Test reject room`() = runTest {
        val leaveRoom = lambdaRecorder<Result<Unit>> { Result.success(Unit) }
        val joinedRoom = FakeJoinedRoom(
            baseRoom = FakeBaseRoom(leaveRoomLambda = leaveRoom),
        )
        val clearMembershipNotificationForRoomLambda = lambdaRecorder<SessionId, RoomId, Unit> { _, _ -> }
        val fakeNotificationCleaner = FakeNotificationCleaner(
            clearMembershipNotificationForRoomLambda = clearMembershipNotificationForRoomLambda,
        )
        val sut = createNotificationBroadcastReceiverHandler(
            joinedRoom = joinedRoom,
            notificationCleaner = fakeNotificationCleaner
        )
        sut.onReceive(
            createIntent(
                action = actionIds.reject,
                roomId = A_ROOM_ID,
            ),
        )
        runCurrent()
        clearMembershipNotificationForRoomLambda.assertions()
            .isCalledOnce()
            .with(value(A_SESSION_ID), value(A_ROOM_ID))

        advanceUntilIdle()

        leaveRoom.assertions()
            .isCalledOnce()
            .with()
    }

    @Test
    fun `Test send reply without room`() = runTest {
        val sut = createNotificationBroadcastReceiverHandler()
        sut.onReceive(
            createIntent(
                action = actionIds.smartReply,
            ),
        )
    }

    @Test
    fun `Test send reply`() = runTest {
        val sendMessage = lambdaRecorder<String, String?, List<IntentionalMention>, MsgType, Boolean, Result<Unit>> { _, _, _, _, _ -> Result.success(Unit) }
        val replyMessage =
            lambdaRecorder<EventId?, String, String?, List<IntentionalMention>, Boolean, MsgType, Result<Unit>> { _, _, _, _, _, _ -> Result.success(Unit) }
        val liveTimeline = FakeTimeline().apply {
            sendMessageLambda = sendMessage
            replyMessageLambda = replyMessage
        }
        val joinedRoom = FakeJoinedRoom(
            liveTimeline = liveTimeline,
            baseRoom = FakeBaseRoom(getUpdatedMemberResult = { Result.success(aRoomMember()) }),
        ).apply {
            givenRoomInfo(
                aRoomInfo(
                    isDirect = true,
                    activeMembersCount = 2,
                )
            )
        }
        val onNotifiableEventsReceivedResult = lambdaRecorder<List<NotifiableEvent>, Unit> { _ -> }
        val onNotifiableEventReceived = FakeOnNotifiableEventReceived(onNotifiableEventsReceivedResult = onNotifiableEventsReceivedResult)
        val sut = createNotificationBroadcastReceiverHandler(
            joinedRoom = joinedRoom,
            onNotifiableEventReceived = onNotifiableEventReceived,
            replyMessageExtractor = FakeReplyMessageExtractor(A_MESSAGE)
        )
        sut.onReceive(
            createIntent(
                action = actionIds.smartReply,
                roomId = A_ROOM_ID,
            ),
        )
        advanceUntilIdle()
        sendMessage.assertions()
            .isCalledOnce()
            .with(
                value(A_MESSAGE),
                value(null),
                value(emptyList<IntentionalMention>()),
                value(MsgType.MSG_TYPE_TEXT),
                value(false),
            )
        onNotifiableEventsReceivedResult.assertions()
            .isCalledOnce()
        replyMessage.assertions()
            .isNeverCalled()
    }

    @Test
    fun `Test send reply blank message`() = runTest {
        val sendMessage = lambdaRecorder<String, String?, List<IntentionalMention>, MsgType, Boolean, Result<Unit>> { _, _, _, _, _ -> Result.success(Unit) }
        val liveTimeline = FakeTimeline().apply {
            sendMessageLambda = sendMessage
        }
        val joinedRoom = FakeJoinedRoom(
            liveTimeline = liveTimeline
        )
        val sut = createNotificationBroadcastReceiverHandler(
            joinedRoom = joinedRoom,
            replyMessageExtractor = FakeReplyMessageExtractor("   "),
        )
        sut.onReceive(
            createIntent(
                action = actionIds.smartReply,
                roomId = A_ROOM_ID,
            ),
        )
        runCurrent()
        sendMessage.assertions()
            .isNeverCalled()
    }

    @Test
    fun `Test send reply to thread`() = runTest {
        val sendMessage = lambdaRecorder<String, String?, List<IntentionalMention>, MsgType, Boolean, Result<Unit>> { _, _, _, _, _ -> Result.success(Unit) }
        val replyMessage =
            lambdaRecorder<EventId?, String, String?, List<IntentionalMention>, Boolean, MsgType, Result<Unit>> { _, _, _, _, _, _ -> Result.success(Unit) }
        val liveTimeline = FakeTimeline().apply {
            sendMessageLambda = sendMessage
            replyMessageLambda = replyMessage
        }
        val joinedRoom = FakeJoinedRoom(
            liveTimeline = liveTimeline,
            baseRoom = FakeBaseRoom(getUpdatedMemberResult = { Result.success(aRoomMember()) }),
        ).apply {
            givenRoomInfo(
                aRoomInfo(
                    isDirect = true,
                    activeMembersCount = 2,
                )
            )
        }
        val onNotifiableEventsReceivedResult = lambdaRecorder<List<NotifiableEvent>, Unit> { _ -> }
        val onNotifiableEventReceived = FakeOnNotifiableEventReceived(onNotifiableEventsReceivedResult = onNotifiableEventsReceivedResult)
        val sut = createNotificationBroadcastReceiverHandler(
            joinedRoom = joinedRoom,
            onNotifiableEventReceived = onNotifiableEventReceived,
            replyMessageExtractor = FakeReplyMessageExtractor(A_MESSAGE)
        )
        sut.onReceive(
            createIntent(
                action = actionIds.smartReply,
                roomId = A_ROOM_ID,
                eventId = AN_EVENT_ID,
                threadId = A_THREAD_ID,
            ),
        )
        runCurrent()
        sendMessage.assertions()
            .isNeverCalled()
        onNotifiableEventsReceivedResult.assertions()
            .isCalledOnce()
        replyMessage.assertions()
            .isCalledOnce()
            .with(
                value(AN_EVENT_ID),
                value(A_MESSAGE),
                value(null),
                value(emptyList<IntentionalMention>()),
                value(true),
                value(MsgType.MSG_TYPE_TEXT),
            )
    }

    private fun createIntent(
        action: String,
        sessionId: SessionId? = A_SESSION_ID,
        roomId: RoomId? = null,
        eventId: EventId? = null,
        threadId: ThreadId? = null,
    ) = Intent(action).apply {
        putExtra(NotificationBroadcastReceiver.KEY_SESSION_ID, sessionId?.value)
        putExtra(NotificationBroadcastReceiver.KEY_ROOM_ID, roomId?.value)
        putExtra(NotificationBroadcastReceiver.KEY_THREAD_ID, threadId?.value)
        putExtra(NotificationBroadcastReceiver.KEY_EVENT_ID, eventId?.value)
    }

    private fun TestScope.createNotificationBroadcastReceiverHandler(
        joinedRoom: FakeJoinedRoom? = FakeJoinedRoom(),
        joinRoom: (RoomId) -> Result<RoomInfo?> = { lambdaError() },
        matrixClient: MatrixClient? = FakeMatrixClient().apply {
            givenGetRoomResult(A_ROOM_ID, joinedRoom)
            joinRoomLambda = joinRoom
        },
        sessionPreferencesStore: SessionPreferencesStoreFactory = FakeSessionPreferencesStoreFactory(
            getLambda = lambdaRecorder { _, _ -> InMemorySessionPreferencesStore() },
        ),
        notificationCleaner: NotificationCleaner = FakeNotificationCleaner(),
        systemClock: SystemClock = FakeSystemClock(),
        onNotifiableEventReceived: OnNotifiableEventReceived = FakeOnNotifiableEventReceived(),
        stringProvider: StringProvider = FakeStringProvider(),
        replyMessageExtractor: ReplyMessageExtractor = FakeReplyMessageExtractor(),
        activeRoomsHolder: ActiveRoomsHolder = DefaultActiveRoomsHolder(),
    ): NotificationBroadcastReceiverHandler {
        return NotificationBroadcastReceiverHandler(
            appCoroutineScope = this,
            matrixClientProvider = FakeMatrixClientProvider {
                if (matrixClient == null) {
                    Result.failure(Exception("No matrix client"))
                } else {
                    Result.success(matrixClient)
                }
            },
            sessionPreferencesStore = sessionPreferencesStore,
            notificationCleaner = notificationCleaner,
            actionIds = actionIds,
            systemClock = systemClock,
            onNotifiableEventReceived = onNotifiableEventReceived,
            stringProvider = stringProvider,
            replyMessageExtractor = replyMessageExtractor,
            activeRoomsHolder = activeRoomsHolder,
        )
    }
}

class NotificationReceiverTestApplication : Application(), DependencyInjectionGraphOwner, NotificationBroadcastReceiverBindings {
    lateinit var handler: NotificationBroadcastReceiverHandler

    override val graph: Any get() = this

    override fun inject(receiver: NotificationBroadcastReceiver) {
        receiver.notificationBroadcastReceiverHandler = handler
    }
}
