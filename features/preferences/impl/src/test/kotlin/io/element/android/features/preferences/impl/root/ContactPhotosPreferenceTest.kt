/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.preferences.impl.root

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.permissions.api.PermissionsEvent
import io.element.android.libraries.permissions.api.PermissionsState
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test
import org.robolectric.annotation.Config

class ContactPhotosPreferenceTest : RobolectricTest() {
    @Test
    @Config(qualifiers = "en")
    fun `contact photos request permission and open system settings after permanent denial`() = runAndroidComposeUiTest<ComponentActivity> {
        val events = mutableListOf<PermissionsEvent>()
        val permission = mutableStateOf(
            PermissionsState(
                permission = Manifest.permission.READ_CONTACTS,
                permissionGranted = false,
                shouldShowRationale = false,
                showDialog = false,
                permissionAlreadyAsked = false,
                permissionAlreadyDenied = false,
                eventSink = { events += it },
            ),
        )

        setContent { ContactPhotosPreference(permission.value) }

        onNodeWithText("Bridge contact photos").performClick()
        runOnIdle {
            assertThat(events).containsExactly(PermissionsEvent.ForceRequestPermissions)
            permission.value = permission.value.copy(permissionAlreadyAsked = true, permissionAlreadyDenied = true)
        }

        onNodeWithText("Bridge contact photos").performClick()
        runOnIdle {
            assertThat(events).containsExactly(
                PermissionsEvent.ForceRequestPermissions,
                PermissionsEvent.OpenSystemSettingAndCloseDialog,
            ).inOrder()
        }
    }
}
