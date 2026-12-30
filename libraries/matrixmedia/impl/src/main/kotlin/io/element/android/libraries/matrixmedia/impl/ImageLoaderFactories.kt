/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrixmedia.impl

import android.content.Context
import android.os.Build
import coil3.ImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.svg.SvgDecoder
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.annotations.AppCoroutineScope
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.MatrixClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.plus
import okhttp3.OkHttpClient

interface ImageLoaderFactory {
    fun newImageLoader(): ImageLoader
    fun newImageLoader(client: MatrixClient): ImageLoader
}

@ContributesBinding(AppScope::class)
class DefaultImageLoaderFactory(
    @ApplicationContext private val context: Context,
    okHttpClient: () -> OkHttpClient,
    private val contactPhotos: DeviceContactPhotos,
    @AppCoroutineScope appCoroutineScope: CoroutineScope,
    dispatchers: CoroutineDispatchers,
) : ImageLoaderFactory {
    private val profileRefreshScope = appCoroutineScope + dispatchers.io
    private val okHttpNetworkFetcherFactory = OkHttpNetworkFetcherFactory(
        callFactory = {
            // Use newBuilder, see https://coil-kt.github.io/coil/network/#using-a-custom-okhttpclient
            okHttpClient().newBuilder().build()
        }
    )

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(okHttpNetworkFetcherFactory)
            }
            .build()
    }

    override fun newImageLoader(client: MatrixClient): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(okHttpNetworkFetcherFactory)
                // Add svg support
                add(SvgDecoder.Factory())
                // Add gif support
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(AnimatedImageDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
                add(AvatarDataKeyer())
                add(MediaRequestDataKeyer())
                val profileCache = BridgeAvatarProfileCache(client.sessionPaths.cacheDirectory)
                val contactAvatarResolver = BridgeContactAvatarResolver(client, contactPhotos, profileCache, profileRefreshScope)
                add(AvatarDataFetcherFactory(client.matrixMediaLoader, contactAvatarResolver))
                add(MediaRequestDataFetcherFactory(client.matrixMediaLoader))
            }
            .build()
    }
}
