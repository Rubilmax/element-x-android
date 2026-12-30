/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.notifications

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.transformations
import coil3.toBitmap
import coil3.transform.CircleCropTransformation
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrixmedia.api.AVATAR_THUMBNAIL_SIZE_IN_PIXEL
import io.element.android.libraries.matrixmedia.api.InitialsAvatarBitmapGenerator
import io.element.android.libraries.matrixmedia.api.MediaRequestData
import io.element.android.libraries.push.api.notifications.NotificationBitmapLoader
import io.element.android.services.toolbox.api.sdk.BuildVersionSdkIntProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.time.Duration.Companion.milliseconds

@ContributesBinding(AppScope::class)
class DefaultNotificationBitmapLoader(
    @ApplicationContext private val context: Context,
    private val sdkIntProvider: BuildVersionSdkIntProvider,
    private val initialsAvatarBitmapGenerator: InitialsAvatarBitmapGenerator,
) : NotificationBitmapLoader {
    override suspend fun getRoomBitmap(
        avatarData: AvatarData,
        imageLoader: ImageLoader,
        targetSize: Long,
    ): Bitmap? {
        return try {
            loadBitmap(
                avatarData = avatarData,
                imageLoader = imageLoader,
                targetSize = targetSize,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Timber.e(e, "Unable to load room bitmap")
            null
        }
    }

    override suspend fun getUserIcon(
        avatarData: AvatarData,
        imageLoader: ImageLoader,
    ): IconCompat? {
        if (sdkIntProvider.get() < Build.VERSION_CODES.P) {
            return null
        }
        return try {
            loadBitmap(
                avatarData = avatarData,
                imageLoader = imageLoader,
                targetSize = AVATAR_THUMBNAIL_SIZE_IN_PIXEL,
            )
                ?.let { IconCompat.createWithBitmap(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Timber.e(e, "Unable to load user bitmap")
            null
        }
    }

    private fun isDarkTheme(): Boolean {
        return context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    }

    private suspend fun loadBitmap(
        avatarData: AvatarData,
        imageLoader: ImageLoader,
        targetSize: Long
    ): Bitmap? {
        val path = avatarData.url
        val data = if (!path.isNullOrBlank()) {
            MediaRequestData(
                source = MediaSource(path),
                kind = MediaRequestData.Kind.Thumbnail(targetSize),
            )
        } else {
            avatarData
        }
        val request = ImageRequest.Builder(context)
            .data(data)
            .size(targetSize.toInt())
            .transformations(CircleCropTransformation())
            .build()
        if (!path.isNullOrBlank()) return imageLoader.execute(request).image?.toBitmap()

        val canReadContacts = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        if (canReadContacts) {
            // Profile lookup is optional for notification delivery.
            withTimeoutOrNull(CONTACT_PHOTO_TIMEOUT) {
                imageLoader.execute(request).image?.toBitmap()
            }?.let { return it }
        }

        val initials = initialsAvatarBitmapGenerator.generateBitmap(
            size = targetSize.toInt(),
            avatarData = avatarData,
            useDarkTheme = isDarkTheme(),
        )
        return initials?.let { imageLoader.execute(request.newBuilder().data(it).build()).image?.toBitmap() }
    }

    private companion object {
        val CONTACT_PHOTO_TIMEOUT = 500.milliseconds
    }
}
