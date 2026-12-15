/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.media

import io.element.android.libraries.androidutils.hash.hash
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.media.MediaSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.File

internal data class IncomingMedia(val eventId: String, val source: MediaSource, val mimeType: String, val filename: String) {
    val isGalleryMedia: Boolean
        get() = mimeType.startsWith("image/") || mimeType.startsWith("video/")

    fun relativeFile(roomName: String?, roomId: RoomId): File {
        val directory = roomName?.safePathComponent()?.ifEmpty { null } ?: roomId.value.safePathComponent()
        val name = filename.safePathComponent().ifEmpty { "attachment" }
        val extension = name.substringAfterLast('.', "")
        val stem = name.substringBeforeLast('.', name)
        val suffix = "${roomId.value}/$eventId".hash().take(16)
        val uniqueName = "$stem-$suffix"
        val destinationName = if (extension.isEmpty()) uniqueName else "$uniqueName.$extension"
        return File("Element X/$directory/$destinationName")
    }

    companion object {
        fun fromMessage(eventId: String, contentJson: String): IncomingMedia? {
            val content = Json.parseToJsonElement(contentJson) as? JsonObject ?: return null
            val defaultMimeType = when (content.string("msgtype")) {
                "m.image" -> MimeTypes.Jpeg
                "m.video" -> MimeTypes.Mp4
                "m.audio" -> MimeTypes.Mp3
                "m.file" -> MimeTypes.OctetStream
                else -> return null
            }
            if ((content["m.relates_to"] as? JsonObject)?.string("rel_type") == "m.replace") return null

            val encryptedFile = content["file"] as? JsonObject
            val url = (encryptedFile ?: content).string("url")?.takeIf { it.startsWith("mxc://") } ?: return null
            val source = MediaSource(url, encryptedFile?.let { JsonObject(mapOf("file" to it)).toString() })
            val filename = content.string("filename") ?: content.string("body") ?: "attachment"
            val mimeType = (content["info"] as? JsonObject)?.string("mimetype")
                ?.substringBefore(';')
                ?.trim()
                ?.lowercase()
                ?.takeUnless { it.isEmpty() || it == MimeTypes.OctetStream }
                ?: defaultMimeType
            return IncomingMedia(eventId, source, mimeType, filename)
        }
    }
}

private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

private val invalidPathCharacters = Regex("""[\p{Cntrl}/\\:*?"<>|]""")

private fun String.safePathComponent() = replace(invalidPathCharacters, "_")
    .take(70)
    .trim { it == '.' || it.isWhitespace() }
