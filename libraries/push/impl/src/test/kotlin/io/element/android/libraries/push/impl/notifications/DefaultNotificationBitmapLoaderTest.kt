/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.notifications

import android.Manifest
import android.graphics.Bitmap
import coil3.ImageLoader
import coil3.asImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.designsystem.components.avatar.anAvatarData
import io.element.android.libraries.matrixmedia.test.FakeInitialsAvatarBitmapGenerator
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

class DefaultNotificationBitmapLoaderTest : RobolectricTest() {
    @Test
    fun `a slow contact photo is cancelled and the notification uses initials`() = runTest {
        val context = RuntimeEnvironment.getApplication()
        shadowOf(context).grantPermissions(Manifest.permission.READ_CONTACTS)
        val avatar = anAvatarData(id = "@whatsapp_lid-1234567:example.org")
        val initials = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        var cancelled = false
        val imageLoader = mockk<ImageLoader>()
        coEvery { imageLoader.execute(any()) } coAnswers {
            val request = firstArg<ImageRequest>()
            if (request.data == avatar) {
                try {
                    awaitCancellation()
                } finally {
                    cancelled = true
                }
            }
            assertThat(request.data).isSameInstanceAs(initials)
            SuccessResult(initials.asImage(), request)
        }
        val loader = DefaultNotificationBitmapLoader(
            context = context,
            initialsAvatarBitmapGenerator = FakeInitialsAvatarBitmapGenerator { _, _, _, _ -> initials },
            sdkIntProvider = mockk(),
        )

        assertThat(loader.getRoomBitmap(avatar, imageLoader, targetSize = 10)).isSameInstanceAs(initials)
        assertThat(cancelled).isTrue()
    }

    @Test
    fun `without Contacts permission the notification only requests the initials bitmap`() = runTest {
        val context = RuntimeEnvironment.getApplication()
        shadowOf(context).denyPermissions(Manifest.permission.READ_CONTACTS)
        val initials = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        val imageLoader = mockk<ImageLoader>()
        coEvery { imageLoader.execute(any()) } coAnswers {
            val request = firstArg<ImageRequest>()
            assertThat(request.data).isSameInstanceAs(initials)
            SuccessResult(initials.asImage(), request)
        }
        val loader = DefaultNotificationBitmapLoader(
            context = context,
            sdkIntProvider = mockk(),
            initialsAvatarBitmapGenerator = FakeInitialsAvatarBitmapGenerator { _, _, _, _ -> initials },
        )

        assertThat(loader.getRoomBitmap(anAvatarData(), imageLoader, targetSize = 10)).isSameInstanceAs(initials)
    }
}
