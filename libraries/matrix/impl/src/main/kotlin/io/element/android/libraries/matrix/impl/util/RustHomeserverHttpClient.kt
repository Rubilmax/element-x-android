/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.util

import io.element.android.libraries.core.extensions.runCatchingExceptions
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import org.matrix.rustcomponents.sdk.Client
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/** Reads endpoints without a typed SDK binding, using the current session on its own homeserver. */
internal class RustHomeserverHttpClient(
    private val client: Client,
    private val dispatcher: CoroutineDispatcher,
) {
    suspend fun <T> get(vararg path: String, read: (ResponseBody) -> T): T? = withContext(dispatcher) {
        runCatchingExceptions {
            val url = client.homeserver().toHttpUrl().newBuilder().addPathSegments("_matrix/client/v3")
            path.forEach { url.addPathSegment(it) }
            val request = Request.Builder()
                .url(url.build())
                .header("Authorization", "Bearer ${client.session().accessToken}")
                .build()
            httpClient.newCall(request).readResponse(read)
        }.getOrNull()
    }

    private suspend fun <T> Call.readResponse(read: (ResponseBody) -> T): T? = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resume(null)
            }

            override fun onResponse(call: Call, response: Response) {
                val result = runCatchingExceptions {
                    response.use { if (it.isSuccessful) read(it.body) else null }
                }
                continuation.resume(result.getOrNull())
            }
        })
    }

    companion object {
        // The Matrix access token stays on its homeserver and this client has no logging interceptors.
        private val httpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .callTimeout(5, TimeUnit.SECONDS)
            .build()
    }
}
