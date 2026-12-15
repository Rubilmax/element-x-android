/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.media

import android.Manifest
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.database.MatrixCursor
import android.os.Environment
import android.provider.MediaStore
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.test.media.FakeMediaFile
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

class AutomaticMediaStorageTest : RobolectricTest() {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Config(sdk = [28])
    @Test
    fun `legacy storage exports photos once permission is granted`() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val permission = Manifest.permission.WRITE_EXTERNAL_STORAGE
        val storage = AutomaticMediaStorage(context)
        val roomId = RoomId("!legacy:example.org")
        val media = IncomingMedia("\$legacy", MediaSource("mxc://example.org/photo"), "image/jpeg", "photo")
        val relativeFile = media.relativeFile("Legacy", roomId)

        shadowOf(context).denyPermissions(permission)
        storage.save(media, "Legacy", roomId) {
            FakeMediaFile(temporaryFolder.newFile().apply { writeText("private photo") }.path)
        }
        assertThat(File(context.filesDir, relativeFile.path).readText()).isEqualTo("private photo")

        shadowOf(context).grantPermissions(permission)
        storage.save(media, "Legacy", roomId) {
            FakeMediaFile(temporaryFolder.newFile().apply { writeText("shared photo") }.path)
        }
        @Suppress("DEPRECATION")
        val dcim = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM)
        val sharedDirectory = File(dcim, checkNotNull(relativeFile.parent))
        val saved = sharedDirectory.listFiles().orEmpty().single()
        assertThat(saved.extension).isAnyOf("jpg", "jpeg")
        assertThat(saved.readText()).isEqualTo("shared photo")
        storage.save(media, "Legacy", roomId) { error("Already saved") }
    }

    @Test
    fun `publishes decrypted bytes once in the room gallery folder`() = runTest {
        val resolver = mockk<ContentResolver>()
        val context = mockk<Context> { every { contentResolver } returns resolver }
        val storage = AutomaticMediaStorage(context)
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = collection.buildUpon().appendPath("1").build()
        val initialValues = slot<ContentValues>()
        val output = ByteArrayOutputStream()
        val downloadedFile = temporaryFolder.newFile().apply { writeText("decrypted media") }
        var published = false
        val queryArgs = slot<Array<String>>()
        every { resolver.query(collection, any(), any(), capture(queryArgs), null) } answers {
            MatrixCursor(arrayOf(MediaStore.MediaColumns._ID)).apply {
                if (published) newRow().add(1)
            }
        }
        every { resolver.insert(collection, capture(initialValues)) } returns uri
        every { resolver.openOutputStream(uri) } returns output
        every { resolver.update(uri, any(), null, null) } answers {
            published = secondArg<ContentValues>().getAsInteger(MediaStore.MediaColumns.IS_PENDING) == 0
            1
        }
        val media = IncomingMedia("\$image", MediaSource("mxc://example.org/image"), "image/jpeg", "image.jpg")
        val roomId = RoomId("!room:example.org")
        storage.save(media, "Room", roomId) { FakeMediaFile(downloadedFile.path) }
        storage.save(media, "Renamed room", roomId) { error("Already saved") }

        assertThat(published).isTrue()
        assertThat(initialValues.captured.getAsInteger(MediaStore.MediaColumns.IS_PENDING)).isEqualTo(1)
        assertThat(initialValues.captured.getAsString(MediaStore.MediaColumns.RELATIVE_PATH)).isEqualTo("DCIM/Element X/Room/")
        assertThat(queryArgs.captured.first()).isEqualTo("DCIM/Element X/%")
        assertThat(output.toString(Charsets.UTF_8.name())).isEqualTo("decrypted media")
        verify(exactly = 1) { resolver.insert(collection, any()) }
    }

    @Test
    fun `failed video write removes the pending gallery record`() = runTest {
        val resolver = mockk<ContentResolver>()
        val context = mockk<Context> { every { contentResolver } returns resolver }
        val storage = AutomaticMediaStorage(context)
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = collection.buildUpon().appendPath("1").build()
        val downloadedFile = temporaryFolder.newFile()
        every { resolver.query(collection, any(), any(), any(), null) } returns null
        every { resolver.insert(collection, any()) } returns uri
        every { resolver.openOutputStream(uri) } throws IOException("Write failed")
        every { resolver.delete(uri, null, null) } returns 1

        val media = IncomingMedia("\$video", MediaSource("mxc://example.org/video"), "video/mp4", "video.mp4")
        val result = runCatchingExceptions {
            storage.save(media, "Room", RoomId("!room:example.org")) { FakeMediaFile(downloadedFile.path) }
        }

        assertThat(result.exceptionOrNull()).isInstanceOf(IOException::class.java)
        verify(exactly = 1) { resolver.delete(uri, null, null) }
        verify(exactly = 0) { resolver.update(any(), any(), any(), any()) }
    }
}
