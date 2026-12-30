/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrixmedia.impl

import coil3.ImageLoader
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.size.Scale
import coil3.toUri
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.matrix.api.media.MatrixMediaLoader
import io.element.android.libraries.matrixmedia.api.AVATAR_THUMBNAIL_SIZE_IN_PIXEL

internal class AvatarDataFetcherFactory(
    private val matrixMediaLoader: MatrixMediaLoader,
    private val bridgeContactAvatarResolver: BridgeContactAvatarResolver? = null,
) : Fetcher.Factory<AvatarData> {
    override fun create(
        data: AvatarData,
        options: Options,
        imageLoader: ImageLoader
    ): Fetcher? {
        return when {
            data.url.isNullOrBlank() -> bridgeContactAvatarResolver?.let { resolver ->
                Fetcher {
                    when (val avatar = resolver.resolve(data)) {
                        is BridgeContactAvatarResolver.Avatar.Remote -> create(data.copy(url = avatar.url), options, imageLoader)?.fetch()
                        is BridgeContactAvatarResolver.Avatar.Contact -> loadContactPhoto(avatar.photo, resolver.contactPhotos, options, imageLoader)
                        null -> null
                    }
                }
            }
            data.url?.startsWith("mxc") == true -> CoilMediaFetcher(
                mediaLoader = matrixMediaLoader,
                mediaData = data.toMediaRequestData(),
            )
            else -> {
                // If the URL does not use the mxc scheme, it might be a local one using `content://`, try using a fallback fetcher
                data.url?.toUri()?.let { uri ->
                    imageLoader.components.newFetcher(uri, options, imageLoader)
                }?.first
            }
        }
    }

    private suspend fun loadContactPhoto(
        photo: DeviceContactPhotos.Photo,
        contactPhotos: DeviceContactPhotos,
        options: Options,
        imageLoader: ImageLoader,
    ): ImageFetchResult? {
        if (!contactPhotos.isCurrent(photo)) return null
        // Share one decoded contact thumbnail between lists, profiles and notification crops.
        val request = ImageRequest.Builder(options.context)
            .data(photo.uri.toUri())
            .size(AVATAR_THUMBNAIL_SIZE_IN_PIXEL.toInt())
            .scale(Scale.FIT)
            .precision(Precision.INEXACT)
            .allowHardware(false)
            .diskCachePolicy(CachePolicy.DISABLED)
            .apply {
                if (photo.generation != null) {
                    memoryCachePolicy(options.memoryCachePolicy)
                    memoryCacheKey("contact-photo:${photo.generation}:${photo.uri}")
                } else {
                    memoryCachePolicy(CachePolicy.DISABLED)
                }
            }
            .build()
        val result = imageLoader.execute(request) as? SuccessResult ?: return null
        if (!contactPhotos.isCurrent(photo)) return null
        return ImageFetchResult(result.image, result.isSampled, result.dataSource)
    }
}
