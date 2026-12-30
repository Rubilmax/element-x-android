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
import coil3.request.Options
import coil3.toUri
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.matrix.api.media.MatrixMediaLoader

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
                    val url = resolver.resolve(data) ?: return@Fetcher null
                    create(data.copy(url = url), options, imageLoader)?.fetch()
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
}
