/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.messages

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.matrix.api.timeline.item.event.EventContent
import io.element.android.libraries.matrix.api.timeline.item.event.FileMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.GalleryItemType
import io.element.android.libraries.matrix.api.timeline.item.event.GalleryMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.ImageMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.MessageType
import io.element.android.libraries.matrix.api.timeline.item.event.StickerContent
import io.element.android.libraries.matrix.api.timeline.item.event.StickerMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.VideoMessageType
import io.element.android.libraries.matrix.ui.R
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableSet

enum class MediaSummaryType(@StringRes val label: Int) {
    IMAGE(CommonStrings.common_image),
    VIDEO(CommonStrings.common_video),
    GIF(CommonStrings.common_gif),
    STICKER(CommonStrings.common_sticker),
    FILE(CommonStrings.common_file),
    CONTACT(R.string.common_shared_contact),
    ;

    @Composable
    internal fun icon(): ImageVector = when (this) {
        IMAGE -> CompoundIcons.Image()
        VIDEO -> CompoundIcons.VideoCall()
        GIF -> ImageVector.vectorResource(R.drawable.ic_gif)
        STICKER -> CompoundIcons.Sticker()
        FILE -> CompoundIcons.Attachment()
        CONTACT -> ImageVector.vectorResource(R.drawable.ic_contact_share)
    }

    fun fileSummaryText(filename: String, caption: String? = null): String {
        if (!caption.isNullOrBlank() && !caption.trim().equals(filename, ignoreCase = true)) return caption
        return if (this == CONTACT && filename.endsWith(".vcf", ignoreCase = true)) {
            filename.dropLast(4).takeIf { it.isNotBlank() } ?: filename
        } else {
            filename
        }
    }

    companion object {
        fun forFile(mimeType: String?, filename: String): MediaSummaryType {
            return when (mimeType?.substringBefore(';')?.trim()?.lowercase()) {
                "text/vcard", "text/x-vcard", "application/vcard", "application/x-vcard" -> CONTACT
                null, "", MimeTypes.Any, MimeTypes.OctetStream, MimeTypes.PlainText ->
                    if (filename.endsWith(".vcf", ignoreCase = true)) CONTACT else FILE
                else -> FILE
            }
        }

        fun forImage(mimeType: String?, filename: String): MediaSummaryType {
            return when (mimeType?.substringBefore(';')?.trim()?.lowercase()) {
                MimeTypes.Gif -> GIF
                null, "", MimeTypes.Images, MimeTypes.OctetStream -> if (filename.endsWith(".gif", ignoreCase = true)) GIF else IMAGE
                else -> IMAGE
            }
        }
    }
}

val FileMessageType.mediaSummaryType: MediaSummaryType
    get() = MediaSummaryType.forFile(info?.mimetype, filename)

@Suppress("ElseCaseInsteadOfExhaustiveWhen")
fun EventContent?.mediaSummaryTypes(): ImmutableSet<MediaSummaryType> = when (this) {
    is MessageContent -> type.mediaSummaryTypes()
    is StickerContent -> persistentSetOf(MediaSummaryType.STICKER)
    else -> persistentSetOf()
}

@Suppress("ElseCaseInsteadOfExhaustiveWhen")
fun MessageType.mediaSummaryTypes(): ImmutableSet<MediaSummaryType> = when (this) {
    is ImageMessageType -> persistentSetOf(MediaSummaryType.forImage(info?.mimetype, filename))
    is VideoMessageType -> persistentSetOf(MediaSummaryType.VIDEO)
    is StickerMessageType -> persistentSetOf(MediaSummaryType.STICKER)
    is FileMessageType -> persistentSetOf(mediaSummaryType)
    is GalleryMessageType -> {
        val types = items.mapNotNullTo(mutableSetOf()) { item ->
            when (item) {
                is GalleryItemType.Image -> MediaSummaryType.forImage(item.content.info?.mimetype, item.content.filename)
                is GalleryItemType.Video -> MediaSummaryType.VIDEO
                is GalleryItemType.File -> item.content.mediaSummaryType
                is GalleryItemType.Audio, is GalleryItemType.Other -> null
            }
        }
        MediaSummaryType.entries.filter { it in types }.toImmutableSet()
    }
    else -> persistentSetOf()
}
