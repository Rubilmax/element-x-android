/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.messages.impl

import android.view.ViewConfiguration
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import io.element.android.emojibasebindings.Emoji
import io.element.android.emojibasebindings.EmojibaseCategory
import io.element.android.features.messages.impl.actionlist.ActionListEvent
import io.element.android.features.messages.impl.actionlist.ActionListState
import io.element.android.features.messages.impl.actionlist.anActionListState
import io.element.android.features.messages.impl.actionlist.model.TimelineItemAction
import io.element.android.features.messages.impl.crypto.sendfailure.VerifiedUserSendFailure
import io.element.android.features.messages.impl.crypto.sendfailure.resolve.aChangedIdentitySendFailure
import io.element.android.features.messages.impl.messagecomposer.ComposerEmojiPicker
import io.element.android.features.messages.impl.messagecomposer.aMessageComposerState
import io.element.android.features.messages.impl.pinned.banner.PinnedMessagesBannerItem
import io.element.android.features.messages.impl.pinned.banner.aLoadedPinnedMessagesBannerState
import io.element.android.features.messages.impl.timeline.FOCUS_ON_PINNED_EVENT_DEBOUNCE_DURATION_IN_MILLIS
import io.element.android.features.messages.impl.timeline.SelectionAction
import io.element.android.features.messages.impl.timeline.SelectionState
import io.element.android.features.messages.impl.timeline.TimelineEvent
import io.element.android.features.messages.impl.timeline.aTimelineItemEvent
import io.element.android.features.messages.impl.timeline.aTimelineItemList
import io.element.android.features.messages.impl.timeline.aTimelineItemReadReceipts
import io.element.android.features.messages.impl.timeline.aTimelineRoomInfo
import io.element.android.features.messages.impl.timeline.aTimelineState
import io.element.android.features.messages.impl.timeline.components.customreaction.CustomReactionBottomSheet
import io.element.android.features.messages.impl.timeline.components.customreaction.CustomReactionEvent
import io.element.android.features.messages.impl.timeline.components.customreaction.CustomReactionState
import io.element.android.features.messages.impl.timeline.components.event.aGalleryItem
import io.element.android.features.messages.impl.timeline.components.event.aTimelineItemGalleryContent
import io.element.android.features.messages.impl.timeline.components.reactionsummary.ReactionSummaryEvent
import io.element.android.features.messages.impl.timeline.components.receipt.aReadReceiptData
import io.element.android.features.messages.impl.timeline.components.receipt.bottomsheet.ReadReceiptBottomSheetEvent
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemImageContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemTextContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemVideoContent
import io.element.android.features.messages.impl.timeline.sendfailure.SendFailureDialogState
import io.element.android.features.roomcall.api.RoomCallState
import io.element.android.features.roomcall.api.aStandByCallState
import io.element.android.features.roomcall.api.anOngoingCallState
import io.element.android.libraries.emoji.impl.picker.DefaultEmojiPickerRenderer
import io.element.android.libraries.emoji.impl.picker.anEmojiPickerState
import io.element.android.libraries.htmlrenderer.api.DocumentNode
import io.element.android.libraries.htmlrenderer.api.ParagraphNode
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.tombstone.SuccessorRoom
import io.element.android.libraries.matrix.api.timeline.item.event.LocalEventSendState
import io.element.android.libraries.matrix.api.timeline.item.event.getAvatarUrl
import io.element.android.libraries.matrix.api.timeline.item.event.getDisplayName
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.testtags.TestTags
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.EnsureCalledOnceWithTwoParamsAndResult
import io.element.android.tests.testutils.EnsureNeverCalled
import io.element.android.tests.testutils.EnsureNeverCalledWithParam
import io.element.android.tests.testutils.EnsureNeverCalledWithThreeParamsAndResult
import io.element.android.tests.testutils.EnsureNeverCalledWithTwoParams
import io.element.android.tests.testutils.EnsureNeverCalledWithTwoParamsAndResult
import io.element.android.tests.testutils.EventsRecorder
import io.element.android.tests.testutils.assertNoNodeWithText
import io.element.android.tests.testutils.clickOn
import io.element.android.tests.testutils.ensureCalledOnce
import io.element.android.tests.testutils.ensureCalledOnceWithParam
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.pressBack
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.setSafeContent
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf
import org.junit.Test
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.milliseconds

class MessagesViewTest : RobolectricTest() {
    @Test
    fun `clicking on back invoke expected callback`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>(expectEvents = false)
        val state = aMessagesState(
            eventSink = eventsRecorder
        )
        ensureCalledOnce { callback ->
            setMessagesView(
                state = state,
                onBackClick = callback,
            )
            pressBack()
        }
    }

    @Test
    fun `clicking on room name invoke expected callback`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>(expectEvents = false)
        val state = aMessagesState(
            eventSink = eventsRecorder
        )
        ensureCalledOnce { callback ->
            setMessagesView(
                state = state,
                onRoomDetailsClick = callback,
            )
            onNodeWithText(state.roomName.orEmpty(), useUnmergedTree = true).performClick()
        }
    }

    @Test
    fun `clicking video call invokes the start callback`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>(expectEvents = false)
        val state = aMessagesState(
            eventSink = eventsRecorder
        )
        ensureCalledOnceWithParam(false) { callback ->
            setMessagesView(
                state = state,
                onStartCallClick = callback,
            )
            val videoCallContentDescription = activity!!.getString(CommonStrings.a11y_start_call)
            onNodeWithContentDescription(videoCallContentDescription).performClick()
        }
    }

    @Test
    fun `clicking voice call invokes the start callback`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>(expectEvents = false)
        val state = aMessagesState(
            eventSink = eventsRecorder,
            roomCallState = aStandByCallState(isDM = true)
        )
        ensureCalledOnceWithParam(true) { callback ->
            setMessagesView(
                state = state,
                onStartCallClick = callback,
            )
            val voiceCallContentDescription = activity!!.getString(CommonStrings.a11y_start_voice_call)
            onNodeWithContentDescription(voiceCallContentDescription).performClick()
        }
    }

    @Test
    fun `a bridged room replaces both call buttons with Open in app`() = runAndroidComposeUiTest {
        val state = aMessagesState(roomCallState = RoomCallState.OpenInOtherApp)
        ensureCalledOnce { callback ->
            setMessagesView(state = state, onOpenInOtherAppClick = callback)
            val context = checkNotNull(activity)
            onNodeWithContentDescription(context.getString(CommonStrings.a11y_start_call)).assertDoesNotExist()
            onNodeWithContentDescription(context.getString(CommonStrings.a11y_start_voice_call)).assertDoesNotExist()
            onNodeWithContentDescription(context.getString(CommonStrings.action_open_in_other_app)).performClick()
        }
    }

    @Test
    fun `clicking Join on an active call invokes the join callback`() = runAndroidComposeUiTest {
        val state = aMessagesState(roomCallState = anOngoingCallState(isAudioCall = true))
        ensureCalledOnceWithParam(true) { callback ->
            setMessagesView(state = state, onJoinCallClick = callback)
            clickOn(CommonStrings.action_join)
        }
    }

    @Test
    fun `clicking on an Event invoke expected callback`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>(expectEvents = false)
        val state = aMessagesState(
            timelineState = aTimelineState(
                timelineItems = aTimelineItemList(aTimelineItemTextContent()),
            ),
            eventSink = eventsRecorder
        )
        val timelineItem = state.timelineState.timelineItems.first()
        val callback = EnsureCalledOnceWithTwoParamsAndResult(
            expectedParam1 = true,
            expectedParam2 = timelineItem,
            result = true,
        )
        setMessagesView(
            state = state,
            onEventClick = callback,
        )
        // Cannot perform click on "Text", it's not detected. Use tag instead
        onAllNodesWithTag(TestTags.messageBubble.value).onFirst().performClick()
        mainClock.advanceTimeBy(ViewConfiguration.getDoubleTapTimeout().toLong() + 1)
        callback.assertSuccess()
    }

    @Test
    fun `clicking on an Event which has not been sent yet invoke expected callback`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>(expectEvents = false)
        val localEcho = aTimelineItemEvent(
            isMine = true,
            content = aTimelineItemTextContent(),
        ).copy(eventId = null)
        val state = aMessagesState(
            timelineState = aTimelineState(
                timelineItems = persistentListOf(localEcho),
            ),
            eventSink = eventsRecorder
        )
        val callback = EnsureCalledOnceWithTwoParamsAndResult(
            expectedParam1 = true,
            expectedParam2 = localEcho,
            result = true,
        )
        setMessagesView(
            state = state,
            onEventClick = callback,
        )
        // Cannot perform click on "Text", it's not detected. Use tag instead
        onAllNodesWithTag(TestTags.messageBubble.value).onFirst().performClick()
        mainClock.advanceTimeBy(ViewConfiguration.getDoubleTapTimeout().toLong() + 1)
        callback.assertSuccess()
    }

    @Test
    fun `double tapping a message toggles a heart reaction`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>()
        val timelineItem = aTimelineItemEvent(canBeRepliedTo = true)
        setMessagesView(
            state = aMessagesState(
                timelineState = aTimelineState(timelineItems = persistentListOf(timelineItem)),
                eventSink = eventsRecorder,
            ),
        )

        onNodeWithTag(TestTags.messageBubble.value).performTouchInput { doubleClick() }

        eventsRecorder.assertSingle(MessagesEvent.ToggleReaction("❤️", timelineItem.eventOrTransactionId, countTowardsRanking = false))
    }

    @Test
    fun `double tapping an editable own message opens the editor even without reaction permission`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>()
        val timelineItem = aTimelineItemEvent(isMine = true, isEditable = true)
        setMessagesView(
            state = aMessagesState(
                timelineState = aTimelineState(
                    timelineItems = persistentListOf(timelineItem),
                    timelineRoomInfo = aTimelineRoomInfo(userHasPermissionToSendReaction = false),
                ),
                userEventPermissions = aUserEventPermissions(canSendReaction = false),
                eventSink = eventsRecorder,
            ),
        )

        onNodeWithTag(TestTags.messageBubble.value).performTouchInput { doubleClick() }

        eventsRecorder.assertSingle(MessagesEvent.HandleAction(TimelineItemAction.Edit, timelineItem))
    }

    @Test
    fun `double tapping a non-editable own message emits no reaction`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>(expectEvents = false)
        setMessagesView(
            state = aMessagesState(
                timelineState = aTimelineState(timelineItems = persistentListOf(aTimelineItemEvent(isMine = true))),
                eventSink = eventsRecorder,
            ),
            onEventClick = { _, _ -> false },
        )

        onNodeWithTag(TestTags.messageBubble.value).performTouchInput { doubleClick() }
    }

    @Test
    fun `double tapping an own message without send permission emits no edit or reaction`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>(expectEvents = false)
        val timelineItem = aTimelineItemEvent(isMine = true, isEditable = true)
        setMessagesView(
            state = aMessagesState(
                timelineState = aTimelineState(
                    timelineItems = persistentListOf(timelineItem),
                    timelineRoomInfo = aTimelineRoomInfo(userHasPermissionToSendMessage = false),
                ),
                userEventPermissions = aUserEventPermissions(canSendMessage = false),
                eventSink = eventsRecorder,
            ),
            onEventClick = { _, _ -> false },
        )

        onNodeWithTag(TestTags.messageBubble.value).performTouchInput { doubleClick() }
    }

    @Test
    fun `double tapping a message without reaction permission emits no reaction`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>(expectEvents = false)
        setMessagesView(
            state = aMessagesState(
                timelineState = aTimelineState(
                    timelineItems = persistentListOf(aTimelineItemEvent()),
                    timelineRoomInfo = aTimelineRoomInfo(userHasPermissionToSendReaction = false),
                ),
                eventSink = eventsRecorder,
            ),
            onEventClick = { _, _ -> false },
        )

        onNodeWithTag(TestTags.messageBubble.value).performTouchInput { doubleClick() }
    }

    @Test
    fun `tapping a message opens the collapsed reaction sheet`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<ActionListEvent>()
        val timelineItem = aTimelineItemEvent(content = aTimelineItemTextContent())
        val state = aMessagesState(
            timelineState = aTimelineState(timelineItems = persistentListOf(timelineItem)),
            actionListState = anActionListState(eventSink = eventsRecorder),
        )
        setMessagesView(state = state, onEventClick = { _, _ -> false })

        onAllNodesWithTag(TestTags.messageBubble.value).onFirst().performTouchInput { click() }
        mainClock.advanceTimeBy(ViewConfiguration.getDoubleTapTimeout().toLong() + 1)

        eventsRecorder.assertSingle(
            ActionListEvent.ComputeForMessage(
                event = timelineItem,
                userEventPermissions = state.userEventPermissions,
                startCollapsed = true,
            )
        )
    }

    @Test
    fun `tapping an image caption opens reactions and tapping the image opens the viewer`() = runAndroidComposeUiTest {
        val caption = "Photo caption"
        val image = aTimelineItemImageContent(caption = caption, aspectRatio = 1.5f).copy(
            captionTree = DocumentNode(persistentListOf(ParagraphNode(AnnotatedString(caption)))),
        )
        assertMediaTapTargets(
            event = aTimelineItemEvent(content = image),
            messageText = caption,
            mediaLabel = CommonStrings.common_image,
            caption = caption,
        )
    }

    @Test
    fun `tapping an uncaptioned video's timestamp opens reactions and tapping the video opens the viewer`() = runAndroidComposeUiTest {
        val timestamp = "12:34"
        assertMediaTapTargets(
            event = aTimelineItemEvent(content = aTimelineItemVideoContent()).copy(sentTime = timestamp),
            messageText = timestamp,
            mediaLabel = CommonStrings.common_video,
        )
    }

    @Test
    fun `double tapping an image reacts without opening the media viewer`() = runAndroidComposeUiTest {
        val events = EventsRecorder<MessagesEvent>()
        val event = aTimelineItemEvent(content = aTimelineItemImageContent())
        setMessagesView(
            state = aMessagesState(
                timelineState = aTimelineState(timelineItems = persistentListOf(event)),
                eventSink = events,
            ),
        )

        val label = checkNotNull(activity).getString(CommonStrings.common_image)
        onNodeWithContentDescription(label, useUnmergedTree = true).performTouchInput { doubleClick() }
        mainClock.advanceTimeBy(ViewConfiguration.getDoubleTapTimeout().toLong() + 1)

        events.assertSingle(MessagesEvent.ToggleReaction("❤️", event.eventOrTransactionId, countTowardsRanking = false))
    }

    @Test
    fun `double tapping an editable own video opens the caption editor`() = runAndroidComposeUiTest {
        val events = EventsRecorder<MessagesEvent>()
        val event = aTimelineItemEvent(isMine = true, isEditable = true, content = aTimelineItemVideoContent())
        setMessagesView(
            state = aMessagesState(
                timelineState = aTimelineState(timelineItems = persistentListOf(event)),
                eventSink = events,
            ),
        )

        val label = checkNotNull(activity).getString(CommonStrings.common_video)
        onNodeWithContentDescription(label, useUnmergedTree = true).performTouchInput { doubleClick() }
        mainClock.advanceTimeBy(ViewConfiguration.getDoubleTapTimeout().toLong() + 1)

        events.assertSingle(MessagesEvent.HandleAction(TimelineItemAction.AddCaption, event))
    }

    @Test
    fun `double tapping a gallery thumbnail reacts without opening the gallery`() = runAndroidComposeUiTest {
        val events = EventsRecorder<MessagesEvent>()
        val thumbnail = aGalleryItem(filename = "second.jpg")
        val event = aTimelineItemEvent(content = aTimelineItemGalleryContent(items = listOf(aGalleryItem(), thumbnail)))
        setMessagesView(
            state = aMessagesState(
                timelineState = aTimelineState(timelineItems = persistentListOf(event)),
                eventSink = events,
            ),
        )

        onNodeWithContentDescription(thumbnail.filename, useUnmergedTree = true).performTouchInput { doubleClick() }
        mainClock.advanceTimeBy(ViewConfiguration.getDoubleTapTimeout().toLong() + 1)

        events.assertSingle(MessagesEvent.ToggleReaction("❤️", event.eventOrTransactionId, countTowardsRanking = false))
    }

    @Test
    fun `long clicking on an Event emits the expected Event userHasPermissionToSendMessage`() {
        `long clicking on an Event emits the expected Event`(userHasPermissionToSendMessage = true)
    }

    @Test
    fun `long clicking on an Event emits the expected Event userHasPermissionToRedactOwn`() {
        `long clicking on an Event emits the expected Event`(userHasPermissionToRedactOwn = true)
    }

    @Test
    fun `long clicking on an Event emits the expected Event userHasPermissionToRedactOther`() {
        `long clicking on an Event emits the expected Event`(userHasPermissionToRedactOther = true)
    }

    @Test
    fun `long clicking on an Event emits the expected Event userHasPermissionToSendReaction`() {
        `long clicking on an Event emits the expected Event`(userHasPermissionToSendReaction = true)
    }

    private fun `long clicking on an Event emits the expected Event`(
        userHasPermissionToSendMessage: Boolean = false,
        userHasPermissionToRedactOwn: Boolean = false,
        userHasPermissionToRedactOther: Boolean = false,
        userHasPermissionToSendReaction: Boolean = false,
        userCanPinEvent: Boolean = false,
    ) = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<ActionListEvent>()
        val state = aMessagesState(
            actionListState = anActionListState(
                eventSink = eventsRecorder
            ),
            userEventPermissions = UserEventPermissions(
                canSendMessage = userHasPermissionToSendMessage,
                canRedactOwn = userHasPermissionToRedactOwn,
                canRedactOther = userHasPermissionToRedactOther,
                canSendReaction = userHasPermissionToSendReaction,
                canPinUnpin = userCanPinEvent,
            ),
            timelineState = aTimelineState(
                timelineItems = aTimelineItemList(aTimelineItemTextContent()),
            ),
        )
        val timelineItem = state.timelineState.timelineItems.first() as TimelineItem.Event
        setMessagesView(
            state = state,
        )
        // Cannot perform click on "Text", it's not detected. Use tag instead
        onAllNodesWithTag(TestTags.messageBubble.value).onFirst().performTouchInput { longClick() }
        eventsRecorder.assertSingle(
            ActionListEvent.ComputeForMessage(
                event = timelineItem,
                userEventPermissions = state.userEventPermissions,
            )
        )
    }

    @Test
    @Config(qualifiers = "h1024dp")
    fun `clicking on a read receipt list emits the expected Event`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<ReadReceiptBottomSheetEvent>()
        val state = aMessagesState(
            timelineState = aTimelineState(
                timelineItems = persistentListOf(
                    aTimelineItemEvent(
                        readReceiptState = aTimelineItemReadReceipts(
                            receipts = listOf(
                                aReadReceiptData(0),
                            ),
                        ),
                    ),
                ),
            ),
            readReceiptBottomSheetState = aReadReceiptBottomSheetState(
                eventSink = eventsRecorder
            ),
        )
        val timelineItem = state.timelineState.timelineItems.first() as TimelineItem.Event
        setMessagesView(
            state = state,
        )
        onNodeWithTag(TestTags.messageReadReceipts.value, useUnmergedTree = true).performClick()
        eventsRecorder.assertSingle(ReadReceiptBottomSheetEvent.EventSelected(timelineItem))
    }

    @Test
    fun `swiping on an Event emits the expected Event`() {
        swipeTest(userHasPermissionToSendMessage = true)
    }

    @Test
    fun `swiping on an Event emits no Event if user does not have permission to send message`() {
        swipeTest(userHasPermissionToSendMessage = false)
    }

    private fun swipeTest(userHasPermissionToSendMessage: Boolean) = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>()
        val canBeRepliedEvent = aTimelineItemEvent(canBeRepliedTo = true)
        val cannotBeRepliedEvent = aTimelineItemEvent(canBeRepliedTo = false)
        val state = aMessagesState(
            timelineState = aTimelineState(
                timelineItems = persistentListOf(canBeRepliedEvent, cannotBeRepliedEvent),
                timelineRoomInfo = aTimelineRoomInfo(
                    userHasPermissionToSendMessage = userHasPermissionToSendMessage
                ),
            ),
            eventSink = eventsRecorder,
        )
        setMessagesView(
            state = state,
        )
        onAllNodesWithTag(TestTags.messageBubble.value).apply {
            onFirst().performTouchInput { swipeRight(endX = 200f) }
            onLast().performTouchInput { swipeRight(endX = 200f) }
        }
        if (userHasPermissionToSendMessage) {
            eventsRecorder.assertSingle(MessagesEvent.HandleAction(TimelineItemAction.Reply, canBeRepliedEvent))
        } else {
            eventsRecorder.assertEmpty()
        }
    }

    @Test
    fun `clicking on send location invoke expected callback`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>(expectEvents = false)
        val state = aMessagesState(
            composerState = aMessageComposerState(
                showAttachmentSourcePicker = true
            ),
            eventSink = eventsRecorder
        )
        ensureCalledOnce { callback ->
            setMessagesView(
                state = state,
                onSendLocationClick = callback,
            )
            clickOn(R.string.screen_room_attachment_source_location)
        }
    }

    @Test
    fun `clicking on create poll invoke expected callback`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>(expectEvents = false)
        val state = aMessagesState(
            composerState = aMessageComposerState(
                showAttachmentSourcePicker = true
            ),
            eventSink = eventsRecorder
        )
        ensureCalledOnce { callback ->
            setMessagesView(
                state = state,
                onCreatePollClick = callback,
            )
            // Then click on the poll action
            clickOn(R.string.screen_room_attachment_source_poll)
        }
    }

    @Test
    @Config(qualifiers = "h1024dp")
    fun `clicking on the avatar of the sender of an Event emits the expected event`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>()
        val state = aMessagesState(
            eventSink = eventsRecorder
        )
        val timelineEvent = state.timelineState.timelineItems.filterIsInstance<TimelineItem.Event>().first()
        setMessagesView(state = state)
        onNodeWithTag(TestTags.timelineItemSenderAvatar.value, useUnmergedTree = true).performClick()
        eventsRecorder.assertSingle(
            MessagesEvent.OnUserClicked(
                MatrixUser(
                    userId = timelineEvent.senderId,
                    displayName = timelineEvent.senderProfile.getDisplayName(),
                    avatarUrl = timelineEvent.senderProfile.getAvatarUrl()
                )
            )
        )
    }

    @Test
    @Config(qualifiers = "h1024dp")
    fun `clicking on the display name of the sender of an Event emits expected event`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>()
        val state = aMessagesState(eventSink = eventsRecorder)
        val timelineEvent = state.timelineState.timelineItems.filterIsInstance<TimelineItem.Event>().first()
        setMessagesView(state = state)
        onNodeWithTag(TestTags.timelineItemSenderAvatar.value, useUnmergedTree = true).performClick()
        eventsRecorder.assertSingle(
            MessagesEvent.OnUserClicked(
                MatrixUser(
                    userId = timelineEvent.senderId,
                    displayName = timelineEvent.senderProfile.getDisplayName(),
                    avatarUrl = timelineEvent.senderProfile.getAvatarUrl()
                )
            )
        )
    }

    @Test
    fun `selecting an action on a message emits the expected Event`() {
        selectMessageAction(startCollapsed = false)
    }

    @Test
    fun `swiping the reaction sheet up reveals message actions`() {
        selectMessageAction(startCollapsed = true)
    }

    private fun selectMessageAction(startCollapsed: Boolean) = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>()
        val state = aMessagesState(
            eventSink = eventsRecorder
        )
        val timelineItem = state.timelineState.timelineItems.first() as TimelineItem.Event
        val stateWithMessageAction = state.copy(
            actionListState = anActionListState(
                target = ActionListState.Target.Success(
                    event = timelineItem,
                    sentTimeFull = "",
                    displayEmojiReactions = true,
                    actions = persistentListOf(TimelineItemAction.Edit),
                    verifiedUserSendFailure = VerifiedUserSendFailure.None,
                    recentEmojis = persistentListOf("🔥"),
                    startCollapsed = startCollapsed,
                )
            ),
        )
        setMessagesView(
            state = stateWithMessageAction,
        )
        if (startCollapsed) {
            assertNoNodeWithText(CommonStrings.action_edit)
            onNodeWithText("🔥").assertIsDisplayed()
            onNodeWithContentDescription(checkNotNull(activity).getString(CommonStrings.a11y_react_with_other_emojis)).assertIsDisplayed()
            onNodeWithContentDescription(checkNotNull(activity).getString(CommonStrings.common_message_actions))
                .performTouchInput { swipeUp() }
        }
        clickOn(CommonStrings.action_edit)
        // Give time for the close animation to complete
        mainClock.advanceTimeBy(milliseconds = 1_000)
        eventsRecorder.assertSingle(MessagesEvent.HandleAction(TimelineItemAction.Edit, timelineItem))
    }

    @Test
    fun `clicking on a reaction emits the expected Event`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>()
        val state = aMessagesState(
            timelineState = aTimelineState(
                timelineItems = aTimelineItemList(aTimelineItemTextContent()),
            ),
            eventSink = eventsRecorder,
        )
        val timelineItem = state.timelineState.timelineItems.first() as TimelineItem.Event
        setMessagesView(
            state = state,
        )
        onAllNodesWithText(
            text = "👍️",
            useUnmergedTree = true,
        ).onFirst().performClick()
        eventsRecorder.assertSingle(MessagesEvent.ToggleReaction("👍️", timelineItem.eventOrTransactionId))
    }

    @Test
    fun `long clicking on a reaction emits the expected Event`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<ReactionSummaryEvent>()
        val state = aMessagesState(
            timelineState = aTimelineState(
                timelineItems = aTimelineItemList(aTimelineItemTextContent()),
            ),
            reactionSummaryState = aReactionSummaryState(
                target = null,
                eventSink = eventsRecorder,
            ),
        )
        val timelineItem = state.timelineState.timelineItems.first() as TimelineItem.Event
        setMessagesView(
            state = state,
        )
        onAllNodesWithText(
            text = "👍️",
            useUnmergedTree = true,
        ).onFirst().performTouchInput { longClick() }
        eventsRecorder.assertSingle(ReactionSummaryEvent.ShowReactionSummary(timelineItem.eventId!!, timelineItem.reactionsState.reactions, "👍️"))
    }

    @Test
    fun `clicking on more reaction emits the expected Event`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<CustomReactionEvent>()
        val state = aMessagesState(
            timelineState = aTimelineState(
                timelineItems = aTimelineItemList(aTimelineItemTextContent()),
            ),
            customReactionState = aCustomReactionState(
                eventSink = eventsRecorder,
            ),
        )
        val timelineItem = state.timelineState.timelineItems.first() as TimelineItem.Event
        setMessagesView(
            state = state,
        )
        val moreReactionContentDescription = activity!!.getString(R.string.screen_room_timeline_add_reaction)
        onAllNodesWithContentDescription(moreReactionContentDescription).onFirst().performClick()
        eventsRecorder.assertSingle(CustomReactionEvent.ShowCustomReactionSheet(timelineItem))
    }

    @Test
    fun `clicking on more reaction from action list emits the expected Event`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<CustomReactionEvent>()
        val state = aMessagesState(
            timelineState = aTimelineState(
                timelineItems = aTimelineItemList(aTimelineItemTextContent()),
            ),
        )
        val timelineItem = state.timelineState.timelineItems.first() as TimelineItem.Event
        val stateWithActionListState = state.copy(
            actionListState = anActionListState(
                target = ActionListState.Target.Success(
                    event = timelineItem,
                    sentTimeFull = "",
                    displayEmojiReactions = true,
                    verifiedUserSendFailure = VerifiedUserSendFailure.None,
                    actions = persistentListOf(TimelineItemAction.Edit),
                    recentEmojis = persistentListOf(),
                    startCollapsed = true,
                ),
            ),
            customReactionState = aCustomReactionState(
                eventSink = eventsRecorder
            ),
        )
        setMessagesView(
            state = stateWithActionListState,
        )
        val moreReactionContentDescription = activity!!.getString(CommonStrings.a11y_react_with_other_emojis)
        onNodeWithContentDescription(moreReactionContentDescription).performClick()
        // Give time for the close animation to complete
        mainClock.advanceTimeBy(milliseconds = 1_000)
        eventsRecorder.assertSingle(CustomReactionEvent.ShowCustomReactionSheet(timelineItem))
    }

    @Test
    fun `clicking on verified user send failure from action list emits the expected Event`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<TimelineEvent>()
        val state = aMessagesState()
        val timelineItem = state.timelineState.timelineItems.first() as TimelineItem.Event
        val stateWithActionListState = state.copy(
            actionListState = anActionListState(
                target = ActionListState.Target.Success(
                    event = timelineItem,
                    sentTimeFull = "",
                    displayEmojiReactions = true,
                    verifiedUserSendFailure = aChangedIdentitySendFailure(),
                    actions = persistentListOf(),
                    recentEmojis = persistentListOf(),
                ),
            ),
            timelineState = aTimelineState(eventSink = eventsRecorder)
        )
        setMessagesView(
            state = stateWithActionListState,
        )
        // Clear initial 'LoadMore' event emitted when setting the state
        eventsRecorder.clear()

        val verifiedUserSendFailure = activity!!.getString(R.string.screen_timeline_item_menu_send_failure_changed_identity, "Alice")
        onNodeWithText(verifiedUserSendFailure).performClick()
        // Give time for the close animation to complete
        mainClock.advanceTimeBy(milliseconds = 1_000)
        eventsRecorder.assertSingle(TimelineEvent.ComputeVerifiedUserSendFailure(timelineItem))
    }

    @Test
    fun `clicking on retry in the send failure dialog emits the expected Events`() = runAndroidComposeUiTest {
        val messagesEventsRecorder = EventsRecorder<MessagesEvent>()
        val timelineEventsRecorder = EventsRecorder<TimelineEvent>()
        val timelineItem = aTimelineItemEvent(sendState = LocalEventSendState.Failed.Unknown("Error", isRecoverable = false))
        setMessagesView(
            state = aMessagesState(
                timelineState = aTimelineState(
                    sendFailureDialogState = SendFailureDialogState.Show(
                        event = timelineItem,
                        sendFailureType = SendFailureDialogState.SendFailureType.Error("Error"),
                    ),
                    eventSink = timelineEventsRecorder,
                ),
                eventSink = messagesEventsRecorder,
            ),
        )
        // Clear initial 'LoadMore' event emitted when setting the state
        timelineEventsRecorder.clear()

        clickOn(CommonStrings.action_retry)
        messagesEventsRecorder.assertSingle(MessagesEvent.HandleAction(TimelineItemAction.RetrySending, timelineItem))
        timelineEventsRecorder.assertSingle(TimelineEvent.HideSendFailureDialog)
    }

    @Test
    fun `clicking on remove message in the send failure dialog emits the expected Events`() = runAndroidComposeUiTest {
        val messagesEventsRecorder = EventsRecorder<MessagesEvent>()
        val timelineEventsRecorder = EventsRecorder<TimelineEvent>()
        val timelineItem = aTimelineItemEvent(sendState = LocalEventSendState.Failed.Unknown("Error", isRecoverable = false))
        setMessagesView(
            state = aMessagesState(
                timelineState = aTimelineState(
                    sendFailureDialogState = SendFailureDialogState.Show(
                        event = timelineItem,
                        sendFailureType = SendFailureDialogState.SendFailureType.Error("Error"),
                    ),
                    eventSink = timelineEventsRecorder,
                ),
                eventSink = messagesEventsRecorder,
            ),
        )
        // Clear initial 'LoadMore' event emitted when setting the state
        timelineEventsRecorder.clear()

        clickOn(CommonStrings.action_remove_message)
        messagesEventsRecorder.assertSingle(MessagesEvent.HandleAction(TimelineItemAction.AbortSending, timelineItem))
        timelineEventsRecorder.assertSingle(TimelineEvent.HideSendFailureDialog)
    }

    @Test
    fun `cancelling the send failure dialog emits the expected Event`() = runAndroidComposeUiTest {
        val messagesEventsRecorder = EventsRecorder<MessagesEvent>(expectEvents = false)
        val timelineEventsRecorder = EventsRecorder<TimelineEvent>()
        val timelineItem = aTimelineItemEvent(sendState = LocalEventSendState.Failed.Unknown("Error", isRecoverable = false))
        setMessagesView(
            state = aMessagesState(
                timelineState = aTimelineState(
                    sendFailureDialogState = SendFailureDialogState.Show(
                        event = timelineItem,
                        sendFailureType = SendFailureDialogState.SendFailureType.Error("Error"),
                    ),
                    eventSink = timelineEventsRecorder,
                ),
                eventSink = messagesEventsRecorder,
            ),
        )
        // Clear initial 'LoadMore' event emitted when setting the state
        timelineEventsRecorder.clear()

        clickOn(CommonStrings.action_cancel)
        timelineEventsRecorder.assertSingle(TimelineEvent.HideSendFailureDialog)
    }

    @Test
    fun `clicking on a custom emoji emits the expected Events`() = runAndroidComposeUiTest {
        val aUnicode = "🙈"
        val customReactionStateEventsRecorder = EventsRecorder<CustomReactionEvent>()
        val eventsRecorder = EventsRecorder<MessagesEvent>()
        val state = aMessagesState(
            eventSink = eventsRecorder,
        )
        val timelineItem = state.timelineState.timelineItems.first() as TimelineItem.Event
        val emojisByCategory = persistentMapOf(
            EmojibaseCategory.People to persistentListOf(
                Emoji(
                    hexcode = "",
                    label = "",
                    tags = persistentListOf(),
                    shortcodes = persistentListOf(),
                    unicode = aUnicode,
                    skins = null,
                )
            )
        )
        val stateWithCustomReactionState = state.copy(
            customReactionState = aCustomReactionState(
                target = CustomReactionState.Target.Success(
                    event = timelineItem,
                    emojiPickerState = anEmojiPickerState(emojis = emojisByCategory),
                ),
                eventSink = customReactionStateEventsRecorder
            ),
        )
        setMessagesView(
            state = stateWithCustomReactionState,
        )
        onNodeWithText(aUnicode, useUnmergedTree = true).performClick()
        // Give time for the close animation to complete
        mainClock.advanceTimeBy(milliseconds = 1_000)
        customReactionStateEventsRecorder.assertSingle(CustomReactionEvent.DismissCustomReactionSheet)
        eventsRecorder.assertSingle(MessagesEvent.ToggleReaction(aUnicode, timelineItem.eventOrTransactionId))
    }

    @Test
    fun `clicking on pinned messages banner emits the expected Event`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<TimelineEvent>()
        val state = aMessagesState(
            timelineState = aTimelineState(eventSink = eventsRecorder),
            pinnedMessagesBannerState = aLoadedPinnedMessagesBannerState(
                knownPinnedMessagesCount = 2,
                currentPinnedMessageIndex = 0,
                currentPinnedMessage = PinnedMessagesBannerItem(
                    eventId = AN_EVENT_ID,
                    formatted = AnnotatedString("This is a pinned message")
                ),
            ),
        )
        setMessagesView(state = state)
        // Clear initial 'LoadMore' event emitted when setting the state
        eventsRecorder.clear()

        onNodeWithText("This is a pinned message").performClick()
        eventsRecorder.assertSingle(TimelineEvent.FocusOnEvent(AN_EVENT_ID, debounce = FOCUS_ON_PINNED_EVENT_DEBOUNCE_DURATION_IN_MILLIS.milliseconds))
    }

    @Test
    fun `clicking on successor room button emits expected event`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<TimelineEvent>()
        val successorRoomId = RoomId("!successor:server.org")
        val state = aMessagesState(
            successorRoom = SuccessorRoom(
                roomId = successorRoomId,
                reason = "This room has been upgraded"
            ),
            timelineState = aTimelineState(eventSink = eventsRecorder)
        )
        setMessagesView(state = state)
        // Clear initial 'LoadMore' event emitted when setting the state
        eventsRecorder.clear()

        val text = activity!!.getString(R.string.screen_room_timeline_tombstoned_room_action)
        // The bottomsheet subcompose seems to make the node to appear twice
        onAllNodesWithText(text).onFirst().performClick()
        eventsRecorder.assertSingle(TimelineEvent.NavigateToPredecessorOrSuccessorRoom(successorRoomId))
    }

    @Test
    fun `clicking on threads list button calls the expected function`() = runAndroidComposeUiTest {
        val state = aMessagesState(
            threads = MessagesState.Threads(
                hasThreads = true,
                hasUnreadThreads = false,
            )
        )
        val onThreadsListClicked = lambdaRecorder<Unit> {}
        setMessagesView(
            state = state,
            onThreadsListClicked = onThreadsListClicked,
        )
        onNodeWithContentDescription("Threads").performClick()
        onThreadsListClicked.assertions().isCalledOnce()
    }

    @Test
    fun `no banner shown when there is no successor room`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>(expectEvents = false)
        val state = aMessagesState(
            successorRoom = null,
            eventSink = eventsRecorder
        )
        setMessagesView(state = state)
        assertNoNodeWithText(R.string.screen_room_timeline_tombstoned_room_message)
        assertNoNodeWithText(R.string.screen_room_timeline_tombstoned_room_action)
    }

    @Test
    fun `live location banner is visible when current room is sharing`() = runAndroidComposeUiTest {
        val state = aMessagesState(isCurrentlySharingLiveLocationInRoom = true)
        setMessagesView(state = state)
        onNodeWithText(activity!!.getString(CommonStrings.screen_room_live_location_banner)).assertExists()
    }

    @Test
    fun `live location banner is hidden when current room is not sharing`() = runAndroidComposeUiTest {
        val state = aMessagesState(isCurrentlySharingLiveLocationInRoom = false)
        setMessagesView(state = state)
        onNodeWithText(activity!!.getString(CommonStrings.screen_room_live_location_banner)).assertDoesNotExist()
    }

    @Test
    fun `clicking stop on live location banner emits expected event`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>()
        val state = aMessagesState(
            isCurrentlySharingLiveLocationInRoom = true,
            eventSink = eventsRecorder,
        )
        setMessagesView(state = state)
        clickOn(CommonStrings.action_stop)
        eventsRecorder.assertSingle(MessagesEvent.StopLiveLocationShare)
    }

    @Test
    fun `clicking live location banner emit expected event`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<MessagesEvent>()
        val state = aMessagesState(
            isCurrentlySharingLiveLocationInRoom = true,
            eventSink = eventsRecorder,
        )
        setMessagesView(state = state)
        clickOn(CommonStrings.screen_room_live_location_banner)
        eventsRecorder.assertSingle(MessagesEvent.ShowLiveLocationShare)
    }

    @Test
    fun `the knock requests banner is hidden in selection mode`() = runAndroidComposeUiTest {
        val state = aMessagesState(
            timelineState = aTimelineState(
                selectionState = SelectionState.Active(SelectionAction.Forward, persistentSetOf(AN_EVENT_ID)),
            ),
        )
        setMessagesView(
            state = state,
            knockRequestsBannerView = { Text("Knock requests banner") },
        )
        onNodeWithText("Knock requests banner").assertDoesNotExist()
    }

    @Test
    fun `the knock requests banner is visible outside of selection mode`() = runAndroidComposeUiTest {
        val state = aMessagesState()
        setMessagesView(
            state = state,
            knockRequestsBannerView = { Text("Knock requests banner") },
        )
        onNodeWithText("Knock requests banner").assertExists()
    }
}

private fun AndroidComposeUiTest<ComponentActivity>.assertMediaTapTargets(
    event: TimelineItem.Event,
    messageText: String,
    mediaLabel: Int,
    caption: String? = null,
) {
    val events = EventsRecorder<ActionListEvent>()
    val mediaOpens = EventsRecorder<Pair<Boolean, TimelineItem.Event>>()
    val state = aMessagesState(
        timelineState = aTimelineState(timelineItems = persistentListOf(event), useNewTimelineEventRenderer = true),
        actionListState = anActionListState(eventSink = events),
    )
    setMessagesView(
        state = state,
        onEventClick = { isLive, clickedEvent ->
            mediaOpens(isLive to clickedEvent)
            true
        },
    )

    val label = checkNotNull(activity).getString(mediaLabel)
    val mediaDescription = caption?.let { "$label: $it" } ?: label
    // The aligned timestamp layout can also compose a copy to measure offscreen.
    onAllNodesWithText(messageText, useUnmergedTree = true).onFirst().assertIsDisplayed().performTouchInput { click() }
    val doubleTapTimeout = ViewConfiguration.getDoubleTapTimeout().toLong()
    mainClock.advanceTimeBy(doubleTapTimeout + 1)
    mainClock.autoAdvance = false
    onAllNodesWithContentDescription(mediaDescription, useUnmergedTree = true).onFirst().assertIsDisplayed().performTouchInput { click() }
    mainClock.advanceTimeBy(doubleTapTimeout / 2)
    runOnIdle { mediaOpens.assertEmpty() }
    mainClock.advanceTimeBy(doubleTapTimeout + 1)

    runOnIdle { mediaOpens.assertSingle(true to event) }
    events.assertSingle(ActionListEvent.ComputeForMessage(event, state.userEventPermissions, startCollapsed = true))
}

private fun AndroidComposeUiTest<ComponentActivity>.setMessagesView(
    state: MessagesState,
    onBackClick: () -> Unit = EnsureNeverCalled(),
    onRoomDetailsClick: () -> Unit = EnsureNeverCalled(),
    onEventClick: (isLive: Boolean, event: TimelineItem.Event) -> Boolean = EnsureNeverCalledWithTwoParamsAndResult(),
    onGalleryEventItemClick: (isLive: Boolean, event: TimelineItem.Event, index: Int) -> Boolean = EnsureNeverCalledWithThreeParamsAndResult(),
    onUserDataClick: (UserId) -> Unit = EnsureNeverCalledWithParam(),
    onLinkClick: (String, Boolean) -> Unit = EnsureNeverCalledWithTwoParams(),
    onSendLocationClick: () -> Unit = EnsureNeverCalled(),
    onCreatePollClick: () -> Unit = EnsureNeverCalled(),
    onJoinCallClick: (Boolean) -> Unit = EnsureNeverCalledWithParam(),
    onStartCallClick: (Boolean) -> Unit = EnsureNeverCalledWithParam(),
    onOpenInOtherAppClick: () -> Unit = EnsureNeverCalled(),
    onViewAllPinnedMessagesClick: () -> Unit = EnsureNeverCalled(),
    onThreadsListClicked: () -> Unit = EnsureNeverCalled(),
    knockRequestsBannerView: @Composable () -> Unit = {},
) {
    val emojiPickerRenderer = DefaultEmojiPickerRenderer()
    setSafeContent {
        // Cannot use the RichTextEditor, so simulate a LocalInspectionMode
        CompositionLocalProvider(LocalInspectionMode provides true) {
            MessagesView(
                state = state,
                onBackClick = onBackClick,
                onRoomDetailsClick = onRoomDetailsClick,
                onEventContentClick = onEventClick,
                onGalleryEventItemClick = onGalleryEventItemClick,
                onUserDataClick = onUserDataClick,
                onLinkClick = onLinkClick,
                onSendLocationClick = onSendLocationClick,
                onCreatePollClick = onCreatePollClick,
                onJoinCallClick = onJoinCallClick,
                onStartCallClick = onStartCallClick,
                onOpenInOtherAppClick = onOpenInOtherAppClick,
                onViewAllPinnedMessagesClick = onViewAllPinnedMessagesClick,
                knockRequestsBannerView = knockRequestsBannerView,
                customReactionBottomSheet = {
                    CustomReactionBottomSheet(
                        state = state.customReactionState,
                        onSelectEmoji = { uniqueId, emoji ->
                            state.eventSink(MessagesEvent.ToggleReaction(emoji.unicode, uniqueId))
                        },
                        emojiPickerRenderer = emojiPickerRenderer,
                    )
                },
                composerEmojiPicker = { height ->
                    ComposerEmojiPicker(
                        state = state.composerState,
                        emojiPickerRenderer = emojiPickerRenderer,
                        height = height,
                    )
                },
                onThreadsListClick = onThreadsListClicked,
            )
        }
    }
}
