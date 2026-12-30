/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.home.impl.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.text.font.FontStyle
import com.google.common.truth.Truth.assertThat
import io.element.android.features.home.impl.model.LatestEvent
import io.element.android.features.home.impl.model.aRoomListRoomSummary
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test
import org.robolectric.annotation.Config

class RoomSummaryRowDraftTest : RobolectricTest() {
    @Test
    @Config(qualifiers = "en")
    fun `only the draft prefix is italic`() = runAndroidComposeUiTest<ComponentActivity> {
        setContent {
            RoomSummaryRow(
                room = aRoomListRoomSummary(latestEvent = LatestEvent.Draft("See you tomorrow")),
                hideInviteAvatars = false,
                isInviteSeen = false,
                onClick = {},
                eventSink = {},
            )
        }

        val node = onNodeWithText("Draft: See you tomorrow", useUnmergedTree = true).assertIsDisplayed()
        val text = node.fetchSemanticsNode().config[SemanticsProperties.Text].single()
        val span = text.spanStyles.single()
        assertThat(span.item.fontStyle).isEqualTo(FontStyle.Italic)
        assertThat(text.text.substring(span.start, span.end)).isEqualTo("Draft:")
    }
}
