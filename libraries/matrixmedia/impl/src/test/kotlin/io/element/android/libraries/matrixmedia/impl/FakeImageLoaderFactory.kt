/*
 * Copyright (c) 2025 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrixmedia.impl

import coil3.ImageLoader
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.tests.testutils.lambda.lambdaError

class FakeImageLoaderFactory(
    private val newImageLoaderLambda: () -> ImageLoader = { lambdaError() },
    private val newMatrixImageLoaderLambda: (MatrixClient) -> ImageLoader = { lambdaError() },
) : ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader {
        return newImageLoaderLambda()
    }

    override fun newImageLoader(client: MatrixClient): ImageLoader {
        return newMatrixImageLoaderLambda(client)
    }
}
