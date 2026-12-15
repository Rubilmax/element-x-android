/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.media

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.core.app.ActivityOptionsCompat
import com.google.common.truth.Truth.assertThat
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@Config(sdk = [28])
class AutomaticMediaDownloadPreferenceTest : RobolectricTest() {
    @Test
    fun `legacy permission action requests storage access and disappears after grant`() = runAndroidComposeUiTest<ComponentActivity> {
        val application = RuntimeEnvironment.getApplication()
        val permission = Manifest.permission.WRITE_EXTERNAL_STORAGE
        shadowOf(application).denyPermissions(permission)
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) {
                    assertThat(input).isEqualTo(permission)
                    shadowOf(application).grantPermissions(permission)
                    dispatchResult(requestCode, true)
                }
            }
        }

        setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                AutomaticMediaDownloadPreference(enabled = true, description = "Room media", onEnabledChange = {})
            }
        }

        onNodeWithText("Allow storage access").performClick()
        onNodeWithText("Allow storage access").assertDoesNotExist()
    }
}
