/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.media

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.media.MediaFile
import io.element.android.libraries.matrix.api.media.toFile
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.io.File

internal class AutomaticMediaStorage(private val context: Context) {
    private val publishMutex = Mutex()

    suspend fun save(media: IncomingMedia, roomName: String?, roomId: RoomId, download: suspend () -> MediaFile) {
        val relativeFile = media.relativeFile(roomName, roomId)
        if (media.isGalleryMedia && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            publishMedia(relativeFile, media.mimeType, download)
            return
        }

        val shared = media.isGalleryMedia && context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        @Suppress("DEPRECATION")
        val base = if (shared) Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM) else context.filesDir
        val destination = if (shared) {
            File(File(base, relativeFile.parent.orEmpty()), galleryFileName(relativeFile, media.mimeType))
        } else {
            File(base, relativeFile.path)
        }
        if (publishMutex.withLock { destination.isFile }) return

        download().use { file ->
            publishMutex.withLock {
                if (destination.isFile) return
                currentCoroutineContext().ensureActive()
                val directory = checkNotNull(destination.parentFile)
                check(directory.mkdirs() || directory.isDirectory)
                if (shared) {
                    // SDK temp files and shared storage can be on different volumes.
                    val temp = File.createTempFile(".element-", ".tmp", directory)
                    try {
                        file.toFile().copyTo(temp, overwrite = true)
                        currentCoroutineContext().ensureActive()
                        check(temp.renameTo(destination))
                    } finally {
                        temp.delete()
                    }
                    MediaScannerConnection.scanFile(context, arrayOf(destination.path), arrayOf(media.mimeType), null)
                } else {
                    check(file.persist(destination.path))
                }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun publishMedia(relativeFile: File, mimeType: String, download: suspend () -> MediaFile) {
        val resolver = context.contentResolver
        val collection = if (mimeType.startsWith("image/")) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        // Android 10 accepts both images and videos under DCIM.
        val relativePath = "${Environment.DIRECTORY_DCIM}/${relativeFile.parent}/"
        val fileName = galleryFileName(relativeFile, mimeType)

        // The name contains the room and event hash, so a room rename keeps the same download identity.
        fun alreadyPublished() = resolver.query(
            collection,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.IS_PENDING} = 0",
            arrayOf("${Environment.DIRECTORY_DCIM}/Element X/%", fileName),
            null,
        )?.use { it.moveToFirst() } == true

        if (alreadyPublished()) return

        download().use { file ->
            publishMutex.withLock {
                if (alreadyPublished()) return
                currentCoroutineContext().ensureActive()
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = checkNotNull(resolver.insert(collection, values))
                var published = false
                try {
                    file.toFile().inputStream().use { input ->
                        checkNotNull(resolver.openOutputStream(uri)).use { output -> input.copyTo(output) }
                    }
                    currentCoroutineContext().ensureActive()
                    val complete = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                    check(resolver.update(uri, complete, null, null) == 1)
                    published = true
                } finally {
                    if (!published) {
                        runCatchingExceptions { resolver.delete(uri, null, null) }
                            .onFailure { Timber.w("Could not remove incomplete automatic media download") }
                    }
                }
            }
        }
    }

    private fun galleryFileName(file: File, mimeType: String): String {
        val mimeTypes = MimeTypeMap.getSingleton()
        if (mimeTypes.getMimeTypeFromExtension(file.extension.lowercase()) == mimeType) return file.name
        val extension = mimeTypes.getExtensionFromMimeType(mimeType) ?: return file.name
        return "${file.nameWithoutExtension}.$extension"
    }
}
