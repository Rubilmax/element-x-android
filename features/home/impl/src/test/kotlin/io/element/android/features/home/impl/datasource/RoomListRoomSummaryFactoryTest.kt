/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.datasource

import com.google.common.truth.Truth.assertThat
import io.element.android.features.home.impl.model.LatestEvent
import io.element.android.libraries.dateformatter.api.DateFormatter
import io.element.android.libraries.dateformatter.test.FakeDateFormatter
import io.element.android.libraries.eventformatter.api.RoomLatestEventFormatter
import io.element.android.libraries.eventformatter.test.FakeRoomLatestEventFormatter
import io.element.android.libraries.matrix.api.core.BridgeNetwork
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.timeline.item.event.FileMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.GalleryItemType
import io.element.android.libraries.matrix.api.timeline.item.event.GalleryMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.ImageMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.UnknownContent
import io.element.android.libraries.matrix.api.timeline.item.event.VideoMessageType
import io.element.android.libraries.matrix.test.room.aLocalLatestEvent
import io.element.android.libraries.matrix.test.room.aRemoteLatestEvent
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.aRoomSummary
import io.element.android.libraries.matrix.test.timeline.aMessageContent
import io.element.android.libraries.matrix.ui.messages.MediaSummaryType
import io.element.android.libraries.matrix.ui.model.avatarBadge
import org.junit.Test

class RoomListRoomSummaryFactoryTest {
    @Test
    fun `a room created by the Meta bridge shows a Messenger badge`() {
        val info = aRoomInfo(roomCreators = listOf(UserId("@metabot:example.org")))

        val room = aRoomListRoomSummaryFactory().create(aRoomSummary(info = info))

        assertThat(room.avatarData.badge).isEqualTo(BridgeNetwork.Messenger.avatarBadge)
    }

    @Test
    fun `a room with two members does not prefix its preview with the sender`() {
        val formatter = FakeRoomLatestEventFormatter()
        val factory = aRoomListRoomSummaryFactory(roomLatestEventFormatter = formatter)

        factory.create(aRoomSummary(info = aRoomInfo(isDm = false, activeMembersCount = 2)))

        assertThat(formatter.lastIsDmRoom).isTrue()
    }

    @Test
    fun `a room with more than two members prefixes its preview with the sender`() {
        val formatter = FakeRoomLatestEventFormatter()
        val factory = aRoomListRoomSummaryFactory(roomLatestEventFormatter = formatter)

        factory.create(aRoomSummary(info = aRoomInfo(isDm = false, activeMembersCount = 3)))

        assertThat(formatter.lastIsDmRoom).isFalse()
    }

    @Test
    fun `a bridged room with two participants omits the sender from its preview`() {
        val formatter = FakeRoomLatestEventFormatter()
        val factory = aRoomListRoomSummaryFactory(roomLatestEventFormatter = formatter)
        val summary = aRoomSummary(info = aRoomInfo(isDm = false, activeMembersCount = 3))

        factory.create(summary.copy(activeServiceMembersCount = 1))

        assertThat(formatter.lastIsDmRoom).isTrue()
    }

    @Test
    fun `a bridged group keeps the sender in its preview`() {
        val formatter = FakeRoomLatestEventFormatter()
        val factory = aRoomListRoomSummaryFactory(roomLatestEventFormatter = formatter)
        val summary = aRoomSummary(info = aRoomInfo(isDm = false, activeMembersCount = 4))

        factory.create(summary.copy(activeServiceMembersCount = 1))

        assertThat(formatter.lastIsDmRoom).isFalse()
    }

    @Test
    fun `a service member's message keeps its sender in the preview`() {
        val formatter = FakeRoomLatestEventFormatter()
        val factory = aRoomListRoomSummaryFactory(roomLatestEventFormatter = formatter)
        val summary = aRoomSummary(info = aRoomInfo(isDm = false, activeMembersCount = 3))

        factory.create(summary.copy(activeServiceMembersCount = 1, latestEventSenderIsServiceMember = true))

        assertThat(formatter.lastIsDmRoom).isFalse()
    }

    @Test
    fun `sent image and received video previews carry their media types and sender status`() {
        val factory = aRoomListRoomSummaryFactory()
        val source = MediaSource("mxc://example.com/media")
        val image = aMessageContent(messageType = ImageMessageType("image.jpg", null, null, source, null))
        val video = aMessageContent(messageType = VideoMessageType("video.mp4", null, null, source, null))

        val sent = factory.create(aRoomSummary(info = aRoomInfo(), latestEventValue = aRemoteLatestEvent(image, isOwn = true)))
        val received = factory.create(aRoomSummary(info = aRoomInfo(), latestEventValue = aRemoteLatestEvent(video, isOwn = false)))

        assertThat((sent.latestEvent as LatestEvent.Synced).isOwnMessage).isTrue()
        assertThat(sent.latestEvent.readReceiptEventTimestamp).isEqualTo(0L)
        assertThat(sent.latestEvent.mediaTypes).containsExactly(MediaSummaryType.IMAGE)
        assertThat((received.latestEvent as LatestEvent.Synced).isOwnMessage).isFalse()
        assertThat(received.latestEvent.readReceiptEventTimestamp).isNull()
        assertThat(received.latestEvent.mediaTypes).containsExactly(MediaSummaryType.VIDEO)
    }

    @Test
    fun `a sent local echo keeps its check without observing receipts`() {
        val latestEvent = aRemoteLatestEvent(isOwn = true).copy(isLocalEcho = true)
        val room = aRoomListRoomSummaryFactory().create(aRoomSummary(info = aRoomInfo(), latestEventValue = latestEvent))

        assertThat((room.latestEvent as LatestEvent.Synced).isOwnMessage).isTrue()
        assertThat(room.latestEvent.readReceiptEventTimestamp).isNull()
    }

    @Test
    fun `sending gallery previews carry one icon per visual media type`() {
        val factory = aRoomListRoomSummaryFactory()
        val source = MediaSource("mxc://example.com/media")
        val image = GalleryItemType.Image(ImageMessageType("image.jpg", null, null, source, null))
        val video = GalleryItemType.Video(VideoMessageType("video.mp4", null, null, source, null))
        val gif = GalleryItemType.Image(ImageMessageType("animation.GIF", null, null, source, null))
        val content = aMessageContent(messageType = GalleryMessageType("Weekend highlights", null, listOf(video, gif, image, gif)))

        val room = factory.create(aRoomSummary(info = aRoomInfo(), latestEventValue = aLocalLatestEvent(content, isSending = true)))

        assertThat(room.latestEvent).isInstanceOf(LatestEvent.Sending::class.java)
        assertThat(room.latestEvent.mediaTypes).containsExactly(MediaSummaryType.IMAGE, MediaSummaryType.VIDEO, MediaSummaryType.GIF).inOrder()
    }

    @Test
    fun `galleries containing only files show a file icon`() {
        val source = MediaSource("mxc://example.com/media")
        val file = GalleryItemType.File(FileMessageType("document.pdf", null, null, source, null))
        val content = aMessageContent(messageType = GalleryMessageType("Documents", null, listOf(file)))
        val room = aRoomListRoomSummaryFactory().create(aRoomSummary(info = aRoomInfo(), latestEventValue = aRemoteLatestEvent(content)))

        assertThat(room.latestEvent.mediaTypes).containsExactly(MediaSummaryType.FILE)
    }

    @Test
    fun `own events without message content have no send or media icons`() {
        val event = aRemoteLatestEvent(UnknownContent, isOwn = true)
        val room = aRoomListRoomSummaryFactory().create(aRoomSummary(info = aRoomInfo(), latestEventValue = event))

        assertThat((room.latestEvent as LatestEvent.Synced).isOwnMessage).isFalse()
        assertThat(room.latestEvent.mediaTypes).isEmpty()
    }
}

fun aRoomListRoomSummaryFactory(
    dateFormatter: DateFormatter = FakeDateFormatter { _, _, _ -> "Today" },
    roomLatestEventFormatter: RoomLatestEventFormatter = FakeRoomLatestEventFormatter(),
) = RoomListRoomSummaryFactory(
    dateFormatter = dateFormatter,
    roomLatestEventFormatter = roomLatestEventFormatter,
)
