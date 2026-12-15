/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.media

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import org.junit.Test
import java.io.File

class IncomingMediaTest {
    @Test
    fun `encrypted media keeps its Matrix file descriptor and uses the filename over the caption`() {
        val media = checkNotNull(
            IncomingMedia.fromMessage(
                "\$video",
                """
                {
                  "msgtype": "m.video",
                  "body": "Caption",
                  "filename": "video.mp4",
                  "file": {"url":"mxc://example.org/ciphertext","v":"v2"},
                  "info": {"thumbnail_url":"mxc://example.org/thumbnail"}
                }
                """.trimIndent(),
            )
        )
        assertThat(media.source.safeUrl).isEqualTo("mxc://example.org/ciphertext")
        assertThat(media.source.json).isEqualTo("""{"file":{"url":"mxc://example.org/ciphertext","v":"v2"}}""")
        assertThat(media.mimeType).isEqualTo("video/mp4")
        assertThat(media.filename).isEqualTo("video.mp4")
    }

    @Test
    fun `room name and attachment name cannot create nested paths`() {
        val media = checkNotNull(
            IncomingMedia.fromMessage(
                "\$image",
                """{"msgtype":"m.image","body":"../image.jpg","url":"mxc://example.org/image"}""",
            )
        )
        val destination = media.relativeFile("../Room", RoomId("!room:example.org"))
        assertThat(destination.parentFile).isEqualTo(File("Element X/_Room"))
        assertThat(destination.name).startsWith("_image-")
        assertThat(destination.extension).isEqualTo("jpg")
    }
}
