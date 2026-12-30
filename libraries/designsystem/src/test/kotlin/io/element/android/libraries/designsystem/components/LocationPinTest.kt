/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.libraries.designsystem.components

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.core.graphics.createBitmap
import coil3.ImageLoader
import coil3.asImage
import coil3.memory.MemoryCache
import coil3.request.SuccessResult
import com.google.common.truth.Truth.assertThat
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.components.avatar.LocalAvatarImageLoader
import io.element.android.libraries.designsystem.components.avatar.LocalContactPhotosEnabled
import io.element.android.libraries.designsystem.components.avatar.anAvatarData
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import org.junit.Test

class LocationPinTest : RobolectricTest() {
    @Test
    fun `contact pin photos are removed when permission changes while remote pins can reuse their render`() = runAndroidComposeUiTest<ComponentActivity> {
        val cache = MemoryCache.Builder().maxSizeBytes(1_000_000).build()
        val photo = createBitmap(16, 16).asImage()
        val imageLoader = mockk<ImageLoader> {
            every { memoryCache } returns cache
            coEvery { execute(any()) } coAnswers { SuccessResult(image = photo, request = firstArg()) }
        }
        val contactAvatar = anAvatarData(id = "@whatsapp_442079460001:example.org", url = null)
        val remoteAvatar = contactAvatar.copy(url = "mxc://example.org/avatar")
        val contactPhotosEnabled = mutableStateOf(true)
        val variant = mutableStateOf<PinVariant>(PinVariant.UserLocation(contactAvatar, isLive = true))
        var image: ImageBitmap? = null
        setContent {
            CompositionLocalProvider(
                LocalAvatarImageLoader provides imageLoader,
                LocalContactPhotosEnabled provides contactPhotosEnabled.value,
            ) {
                ElementTheme {
                    val pin = rememberLocationPinBitmap(variant.value)
                    SideEffect { image = pin }
                }
            }
        }

        val contactPin = runOnIdle { checkNotNull(image).asAndroidBitmap() }
        coVerify(exactly = 1) { imageLoader.execute(match { it.data == contactAvatar }) }
        assertThat(cache.keys).isEmpty()

        runOnIdle { contactPhotosEnabled.value = false }
        val initialsPin = runOnIdle { checkNotNull(image).asAndroidBitmap() }
        assertThat(initialsPin).isNotSameInstanceAs(contactPin)
        coVerify(exactly = 1) { imageLoader.execute(any()) }

        runOnIdle { variant.value = PinVariant.UserLocation(remoteAvatar, isLive = true) }
        val remotePin = runOnIdle { checkNotNull(image).asAndroidBitmap() }
        runOnIdle { variant.value = PinVariant.PinnedLocation }
        runOnIdle { variant.value = PinVariant.UserLocation(remoteAvatar, isLive = true) }
        assertThat(runOnIdle { checkNotNull(image).asAndroidBitmap() }).isSameInstanceAs(remotePin)
        coVerify(exactly = 1) { imageLoader.execute(match { it.data == remoteAvatar }) }
    }
}
