/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.room

import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.BridgeRoomInfo
import io.element.android.libraries.matrix.api.room.RoomInfo
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.decodeToSequence
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import org.matrix.rustcomponents.sdk.Client
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalSerializationApi::class)
internal class RustBridgeInfoFetcher(
    private val client: Client,
    private val dispatcher: CoroutineDispatcher,
) {
    suspend fun getRoomBridges(roomInfo: RoomInfo): List<BridgeRoomInfo>? {
        val creators = roomInfo.creators.mapTo(mutableSetOf()) { it.value }
        if (creators.isEmpty()) return null
        return get("rooms", roomInfo.id.value, "state") { body ->
            parseRoomBridges(Json.decodeToSequence<JsonObject>(body.byteStream()), creators)
        }
    }

    suspend fun getBridgeUserIdentifiers(userId: UserId): List<String> = get("profile", userId.value) { body ->
        val profile = Json.decodeFromStream<JsonObject>(body.byteStream())
        (profile["com.beeper.bridge.identifiers"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content }
    }.orEmpty()

    // The FFI exposes cached state and typed profiles. Bridge fields are outside both exports.
    private suspend fun <T> get(vararg path: String, read: (ResponseBody) -> T): T? = withContext(dispatcher) {
        runCatchingExceptions {
            val url = client.homeserver().toHttpUrl().newBuilder().addPathSegments("_matrix/client/v3")
            path.forEach { url.addPathSegment(it) }
            val request = Request.Builder()
                .url(url.build())
                .header("Authorization", "Bearer ${client.session().accessToken}")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) read(response.body) else null
            }
        }.getOrNull()
    }

    companion object {
        // The Matrix access token stays on its homeserver and this client has no logging interceptors.
        private val httpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .callTimeout(5, TimeUnit.SECONDS)
            .build()
    }
}

internal fun parseRoomBridges(events: Sequence<JsonObject>, roomCreators: Set<String>): List<BridgeRoomInfo> {
    val current = mutableMapOf<Pair<String, String>, BridgeRoomInfo?>()
    val legacy = mutableMapOf<Pair<String, String>, BridgeRoomInfo?>()
    events.forEach { event ->
        val bridges = when (event.string("type")) {
            "m.bridge" -> current
            "uk.half-shot.bridge" -> legacy
            else -> return@forEach
        }
        // The sender is authenticated by Matrix. The creator and bridge bot in the content are claims.
        val sender = event.string("sender")?.takeIf { it in roomCreators } ?: return@forEach
        val stateKey = event.string("state_key") ?: return@forEach
        bridges[sender to stateKey] = (event["content"] as? JsonObject)?.toBridgeRoomInfo()
    }
    return (legacy + current).values.filterNotNull().distinct()
}

private fun JsonObject.toBridgeRoomInfo(): BridgeRoomInfo? {
    val protocol = (get("protocol") as? JsonObject)?.string("id") ?: return null
    val channel = get("channel") as? JsonObject
    val network = get("network") as? JsonObject
    return BridgeRoomInfo(protocol, channel?.string("id"), network?.string("id"), channel?.string("external_url"))
}

private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
