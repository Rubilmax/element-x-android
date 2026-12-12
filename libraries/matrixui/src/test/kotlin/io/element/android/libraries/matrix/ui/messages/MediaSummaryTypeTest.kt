/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.messages

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.matrix.api.media.ImageInfo
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.timeline.item.event.EventContent
import io.element.android.libraries.matrix.api.timeline.item.event.FileMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.GalleryItemType
import io.element.android.libraries.matrix.api.timeline.item.event.GalleryMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.ImageMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.StickerMessageType
import io.element.android.libraries.matrix.test.timeline.aMessageContent
import io.element.android.libraries.matrix.test.timeline.aStickerContent
import org.junit.Test

class MediaSummaryTypeTest {
    @Test
    fun `GIF classification uses MIME type and falls back to the filename for generic types`() {
        assertThat(MediaSummaryType.forImage(" IMAGE/GIF ; version=89a", "animation")).isEqualTo(MediaSummaryType.GIF)
        assertThat(MediaSummaryType.forImage(null, "animation.GIF")).isEqualTo(MediaSummaryType.GIF)
        assertThat(MediaSummaryType.forImage(MimeTypes.OctetStream, "animation.gif")).isEqualTo(MediaSummaryType.GIF)
        assertThat(MediaSummaryType.forImage(MimeTypes.Png, "animation.gif")).isEqualTo(MediaSummaryType.IMAGE)
        assertThat(MediaSummaryType.forImage(MimeTypes.WebP, "sticker.webp")).isEqualTo(MediaSummaryType.IMAGE)
    }

    @Test
    fun `sticker events and sticker attachments keep their sticker type even with GIF metadata`() {
        val source = MediaSource("mxc://example.com/media")
        val info = ImageInfo(null, null, MimeTypes.Gif, null, null, null, null)
        val sticker = aStickerContent(filename = "sticker.gif", info = info, mediaSource = source)
        val stickerMessage = aMessageContent(messageType = StickerMessageType("sticker.gif", null, null, source, info))
        val imageMessage = aMessageContent(messageType = ImageMessageType("animation", null, null, source, info))

        assertThat(sticker.mediaSummaryTypes()).containsExactly(MediaSummaryType.STICKER)
        assertThat(stickerMessage.mediaSummaryTypes()).containsExactly(MediaSummaryType.STICKER)
        assertThat(imageMessage.mediaSummaryTypes()).containsExactly(MediaSummaryType.GIF)
    }

    @Test
    fun `missing and text events have no media icon`() {
        val missing: EventContent? = null

        assertThat(missing.mediaSummaryTypes()).isEmpty()
        assertThat(aMessageContent().mediaSummaryTypes()).isEmpty()
    }

    @Test
    fun `vCard shares are recognized by mime type or filename`() {
        assertThat(MediaSummaryType.forFile("Text/X-VCard; charset=utf-8", "Contact")).isEqualTo(MediaSummaryType.CONTACT)
        assertThat(MediaSummaryType.forFile("application/octet-stream", "Alice.VCF")).isEqualTo(MediaSummaryType.CONTACT)
        assertThat(MediaSummaryType.forFile(null, "Report.pdf")).isEqualTo(MediaSummaryType.FILE)
        assertThat(MediaSummaryType.forFile("application/pdf", "Report.vcf")).isEqualTo(MediaSummaryType.FILE)
    }

    @Test
    fun `contact summaries strip the extension and preserve custom captions`() {
        val type = MediaSummaryType.CONTACT
        assertThat(type.fileSummaryText("Alice.VCF")).isEqualTo("Alice")
        assertThat(type.fileSummaryText("Alice.vcf", "Alice.vcf")).isEqualTo("Alice")
        assertThat(type.fileSummaryText("Alice.vcf", "My colleague")).isEqualTo("My colleague")
        assertThat(MediaSummaryType.FILE.fileSummaryText("Report.pdf")).isEqualTo("Report.pdf")
    }

    @Test
    fun `file and contact shares in a gallery have distinct icons`() {
        val source = MediaSource("mxc://example.com/media")
        val file = GalleryItemType.File(FileMessageType("Report.pdf", null, null, source, null))
        val contact = GalleryItemType.File(FileMessageType("Alice.vcf", null, null, source, null))
        val gallery = GalleryMessageType("Attachments", null, listOf(contact, file, file))

        assertThat(gallery.mediaSummaryTypes()).containsExactly(MediaSummaryType.FILE, MediaSummaryType.CONTACT).inOrder()
    }
}
