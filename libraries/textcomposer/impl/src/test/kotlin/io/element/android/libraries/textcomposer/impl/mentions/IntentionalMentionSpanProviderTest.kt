/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.textcomposer.impl.mentions

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomAlias
import io.element.android.libraries.matrix.api.core.toRoomIdOrAlias
import io.element.android.libraries.matrix.api.permalink.PermalinkData
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.permalink.FakePermalinkParser
import io.element.android.libraries.matrix.test.room.aRoomMember
import io.element.android.libraries.matrix.ui.messages.RoomMemberProfilesCache
import io.element.android.libraries.matrix.ui.messages.RoomNamesCache
import io.element.android.libraries.textcomposer.mentions.DefaultMentionSpanFormatter
import io.element.android.libraries.textcomposer.mentions.MentionType
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Rule
import org.junit.Test

class IntentionalMentionSpanProviderTest : RobolectricTest() {
    @JvmField @Rule
    val warmUpRule = WarmUpRule()

    private val permalinkParser = FakePermalinkParser()
    private val roomMemberProfilesCache = RoomMemberProfilesCache()
    private val mentionSpanFormatter = DefaultMentionSpanFormatter(roomMemberProfilesCache, RoomNamesCache())
    private val mentionSpanProvider = aMentionSpanProvider(permalinkParser, mentionSpanFormatter)

    @Test
    fun `getting mention span for a user returns a MentionSpan of type USER`() {
        permalinkParser.givenResult(PermalinkData.UserLink(A_USER_ID))
        val mentionSpan = requireNotNull(mentionSpanProvider.getMentionSpanFor(A_USER_ID.value, "https://matrix.to/#/$A_USER_ID"))
        assertThat(mentionSpan.type).isEqualTo(MentionType.User(A_USER_ID))
        assertThat(mentionSpan.displayText).isEqualTo(A_USER_ID.value)
        roomMemberProfilesCache.replace(listOf(aRoomMember(A_USER_ID, displayName = "Alice")))
        mentionSpan.updateDisplayText(mentionSpanFormatter)
        assertThat(mentionSpan.displayText).isEqualTo("@Alice")
    }

    @Test
    fun `a user mention keeps the contact name supplied by the bridge when profiles update`() {
        permalinkParser.givenResult(PermalinkData.UserLink(A_USER_ID))
        val mentionSpan = requireNotNull(mentionSpanProvider.getMentionSpanFor("Alice Smith", "https://matrix.to/#/$A_USER_ID"))
        assertThat(mentionSpan.type).isEqualTo(MentionType.User(A_USER_ID))
        assertThat(mentionSpan.displayText).isEqualTo("Alice Smith")

        roomMemberProfilesCache.replace(listOf(aRoomMember(A_USER_ID, displayName = "Alice")))
        mentionSpan.updateDisplayText(mentionSpanFormatter)

        assertThat(mentionSpan.displayText).isEqualTo("Alice Smith")
    }

    @Test
    fun `getting mention span for everyone in the room returns a MentionSpan of type EVERYONE`() {
        permalinkParser.givenResult(PermalinkData.FallbackLink(uri = Uri.EMPTY))
        val mentionSpan = mentionSpanProvider.getMentionSpanFor("@room", "#")
        assertThat(mentionSpan?.type).isEqualTo(MentionType.Everyone)
    }

    @Test
    fun `getting mention span for a room returns a MentionSpan of type ROOM`() {
        permalinkParser.givenResult(
            PermalinkData.RoomLink(
                roomIdOrAlias = RoomAlias("#room:matrix.org").toRoomIdOrAlias(),
            )
        )
        val mentionSpan = mentionSpanProvider.getMentionSpanFor("#room:matrix.org", "https://matrix.to/#/#room:matrix.org")
        assertThat(mentionSpan?.type).isInstanceOf(MentionType.Room::class.java)
        val roomType = mentionSpan?.type as MentionType.Room
        assertThat(roomType.roomIdOrAlias).isEqualTo(RoomAlias("#room:matrix.org").toRoomIdOrAlias())
    }
}
