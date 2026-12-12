/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.components

import android.os.Parcelable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.blurhash.BlurHashAsyncImage
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.ui.messages.MediaSummaryType
import io.element.android.libraries.matrixmedia.api.MediaRequestData
import kotlinx.parcelize.Parcelize

@Composable
fun AttachmentThumbnail(
    info: AttachmentThumbnailInfo,
    modifier: Modifier = Modifier,
    thumbnailSize: Long = 32L,
    backgroundColor: Color = MaterialTheme.colorScheme.surface,
) {
    if (info.thumbnailSource != null || info.blurHash != null) {
        val mediaRequestData = info.thumbnailSource?.let { source ->
            MediaRequestData(source = source, kind = MediaRequestData.Kind.Thumbnail(thumbnailSize))
        }
        Box(modifier = modifier) {
            BlurHashAsyncImage(
                model = mediaRequestData,
                blurHash = info.blurHash,
                contentDescription = info.textContent,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            when (val mediaType = info.type.mediaSummaryType) {
                MediaSummaryType.GIF,
                MediaSummaryType.STICKER,
                MediaSummaryType.FILE,
                MediaSummaryType.CONTACT -> Icon(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .background(backgroundColor, RoundedCornerShape(topStart = 4.dp))
                        .padding(2.dp)
                        .size(14.dp),
                    imageVector = mediaType.icon(),
                    contentDescription = stringResource(mediaType.label),
                )
                MediaSummaryType.IMAGE, MediaSummaryType.VIDEO, null -> Unit
            }
        }
    } else {
        Box(
            modifier = modifier.background(backgroundColor),
            contentAlignment = Alignment.Center
        ) {
            when (info.type) {
                AttachmentThumbnailType.Image,
                AttachmentThumbnailType.Video,
                AttachmentThumbnailType.Gif,
                AttachmentThumbnailType.Sticker,
                AttachmentThumbnailType.File,
                AttachmentThumbnailType.Contact -> {
                    val mediaType = requireNotNull(info.type.mediaSummaryType)
                    Icon(
                        imageVector = mediaType.icon(),
                        contentDescription = stringResource(mediaType.label),
                    )
                }
                AttachmentThumbnailType.Audio -> {
                    Icon(
                        imageVector = CompoundIcons.Audio(),
                        contentDescription = info.textContent,
                    )
                }
                AttachmentThumbnailType.Voice -> {
                    Icon(
                        imageVector = CompoundIcons.MicOnSolid(),
                        contentDescription = info.textContent,
                    )
                }
                AttachmentThumbnailType.Location -> {
                    Icon(
                        imageVector = CompoundIcons.LocationPin(),
                        contentDescription = info.textContent,
                    )
                }
                AttachmentThumbnailType.Poll -> {
                    Icon(
                        imageVector = CompoundIcons.Polls(),
                        contentDescription = info.textContent,
                    )
                }
            }
        }
    }
}

@Parcelize
enum class AttachmentThumbnailType(val mediaSummaryType: MediaSummaryType? = null) : Parcelable {
    Image(MediaSummaryType.IMAGE),
    Video(MediaSummaryType.VIDEO),
    File(MediaSummaryType.FILE),
    Audio,
    Location,
    Voice,
    Poll,
    Gif(MediaSummaryType.GIF),
    Sticker(MediaSummaryType.STICKER),
    Contact(MediaSummaryType.CONTACT),
    ;

    companion object {
        fun forFile(mediaType: MediaSummaryType): AttachmentThumbnailType =
            if (mediaType == MediaSummaryType.CONTACT) Contact else File

        fun forImage(mimeType: String?, filename: String): AttachmentThumbnailType =
            if (MediaSummaryType.forImage(mimeType, filename) == MediaSummaryType.GIF) Gif else Image
    }
}

@Parcelize
data class AttachmentThumbnailInfo(
    val type: AttachmentThumbnailType,
    val thumbnailSource: MediaSource? = null,
    val textContent: String? = null,
    val blurHash: String? = null,
) : Parcelable

@PreviewsDayNight
@Composable
internal fun AttachmentThumbnailPreview(@PreviewParameter(AttachmentThumbnailInfoPreviewParam::class) data: AttachmentThumbnailInfo) = ElementPreview {
    AttachmentThumbnail(
        info = data,
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(4.dp))
    )
}
