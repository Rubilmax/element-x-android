/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.roomlist

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustEventTimelineItem
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustRoomInfo
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustRoomMember
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiTimeline
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiTimelineItem
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.test.A_USER_ID_3
import io.element.android.libraries.matrix.test.A_USER_ID_4
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.matrix.rustcomponents.sdk.NoHandle
import org.matrix.rustcomponents.sdk.Receipt
import org.matrix.rustcomponents.sdk.Room
import org.matrix.rustcomponents.sdk.TimelineDiff

class RoomListReadReceiptsTest {
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `observe receipts for the preview and later events excluding self and service members`() = runTest {
        val timeline = FakeFfiTimeline()
        val requestedProfiles = mutableListOf<String>()
        val room = object : Room(NoHandle) {
            override suspend fun roomInfo() = aRustRoomInfo(serviceMembers = listOf(A_USER_ID_4.value))
            override suspend fun timeline() = timeline
            override suspend fun member(userId: String) = aRustRoomMember(
                userId = UserId(userId),
                displayName = "Reader",
                avatarUrl = "mxc://example.org/reader",
            ).also { requestedProfiles.add(userId) }
        }

        room.observeReadReceipts(eventTimestamp = 20L, maxProfiles = 1).test {
            runCurrent()
            timeline.emitDiff(
                listOf(
                    TimelineDiff.Reset(
                        listOf(
                            event(10uL, A_USER_ID_3 to 11uL),
                            event(20uL, A_USER_ID to 20uL),
                        )
                    )
                )
            )
            assertThat(awaitItem().totalCount).isEqualTo(0)

            timeline.emitDiff(listOf(TimelineDiff.Set(1u, event(20uL, A_USER_ID_2 to 21uL))))
            assertThat(awaitItem().readers).containsExactly(MatrixUser(A_USER_ID_2, "Reader", "mxc://example.org/reader"))

            timeline.emitDiff(
                listOf(
                    TimelineDiff.PushBack(event(30uL, A_USER_ID_2 to 31uL, A_USER_ID_3 to 30uL, A_USER_ID_4 to 32uL))
                )
            )
            val receipts = awaitItem()
            assertThat(receipts.totalCount).isEqualTo(2)
            assertThat(receipts.readers.map { it.userId }).containsExactly(A_USER_ID_2)
            assertThat(requestedProfiles).containsExactly(A_USER_ID_2.value)

            timeline.emitDiff(listOf(TimelineDiff.PushBack(event(20uL))))
            assertThat(awaitItem().totalCount).isEqualTo(0)
        }
    }

    private fun event(timestamp: ULong, vararg receipts: Pair<UserId, ULong>) = FakeFfiTimelineItem(
        aRustEventTimelineItem(timestamp = timestamp, readReceipts = receipts.associate { (userId, ts) -> userId.value to Receipt(ts) })
    )
}
