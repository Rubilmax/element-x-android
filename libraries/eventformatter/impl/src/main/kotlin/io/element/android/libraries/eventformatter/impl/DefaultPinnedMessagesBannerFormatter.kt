/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.eventformatter.impl

import androidx.annotation.StringRes
import androidx.compose.ui.text.AnnotatedString
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.eventformatter.api.PinnedMessagesBannerFormatter
import io.element.android.libraries.matrix.api.permalink.PermalinkParser
import io.element.android.libraries.matrix.api.timeline.item.event.AudioMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.EmoteMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.EventTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.FileMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.GalleryMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.ImageMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.LocationMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.MessageType
import io.element.android.libraries.matrix.api.timeline.item.event.MessageTypeWithAttachment
import io.element.android.libraries.matrix.api.timeline.item.event.NoticeMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.OtherMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.PollContent
import io.element.android.libraries.matrix.api.timeline.item.event.RedactedContent
import io.element.android.libraries.matrix.api.timeline.item.event.StickerContent
import io.element.android.libraries.matrix.api.timeline.item.event.StickerMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.TextMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.UnableToDecryptContent
import io.element.android.libraries.matrix.api.timeline.item.event.VideoMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.VoiceMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.getDisambiguatedDisplayName
import io.element.android.libraries.matrix.ui.messages.MediaSummaryType
import io.element.android.libraries.matrix.ui.messages.fileSummaryText
import io.element.android.libraries.matrix.ui.messages.mediaSummaryText
import io.element.android.libraries.matrix.ui.messages.mediaSummaryType
import io.element.android.libraries.matrix.ui.messages.mediaSummaryTypes
import io.element.android.libraries.matrix.ui.messages.toPlainText
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.services.toolbox.api.strings.StringProvider

@ContributesBinding(SessionScope::class)
class DefaultPinnedMessagesBannerFormatter(
    private val sp: StringProvider,
    private val permalinkParser: PermalinkParser,
) : PinnedMessagesBannerFormatter {
    // EventContent has many subtypes, all the other ones are rendered as unsupported events
    @Suppress("ElseCaseInsteadOfExhaustiveWhen")
    override fun format(event: EventTimelineItem, showMediaIcons: Boolean): CharSequence {
        return when (val content = event.content) {
            is MessageContent -> processMessageContents(event, content, showMediaIcons)
            is StickerContent -> {
                val text = content.body ?: content.filename
                if (showMediaIcons) {
                    content.bestDescription.mediaSummaryText(sp.getString(CommonStrings.common_sticker))
                } else {
                    text.prefixWith(CommonStrings.common_sticker)
                }
            }
            is UnableToDecryptContent -> {
                sp.getString(CommonStrings.common_waiting_for_decryption_key)
            }
            is PollContent -> {
                content.question.prefixWith(CommonStrings.a11y_poll)
            }
            is RedactedContent -> {
                sp.getString(CommonStrings.common_message_removed)
            }
            else -> {
                sp.getString(CommonStrings.common_unsupported_event)
            }
        }
    }

    private fun processMessageContents(
        event: EventTimelineItem,
        messageContent: MessageContent,
        showMediaIcons: Boolean,
    ): CharSequence {
        return when (val messageType: MessageType = messageContent.type) {
            is EmoteMessageType -> {
                val senderDisambiguatedDisplayName = event.senderProfile.getDisambiguatedDisplayName(event.sender)
                "* $senderDisambiguatedDisplayName ${messageType.toPlainText(permalinkParser)}"
            }
            is TextMessageType -> {
                messageType.toPlainText(permalinkParser)
            }
            is VideoMessageType -> {
                messageType.formatMedia(CommonStrings.common_video, showMediaIcons)
            }
            is ImageMessageType -> {
                val mediaType = MediaSummaryType.forImage(messageType.info?.mimetype, messageType.filename)
                messageType.formatMedia(mediaType.label, showMediaIcons)
            }
            is StickerMessageType -> {
                messageType.formatMedia(CommonStrings.common_sticker, showMediaIcons)
            }
            is LocationMessageType -> {
                messageType.body.prefixWith(CommonStrings.common_shared_location)
            }
            is FileMessageType -> {
                val text = messageType.fileSummaryText(permalinkParser)
                if (showMediaIcons) text else text.prefixWith(messageType.mediaSummaryType.label)
            }
            is AudioMessageType -> {
                messageType.toPlainText(permalinkParser).prefixWith(CommonStrings.common_audio)
            }
            is VoiceMessageType -> {
                messageType
                    .toPlainText(permalinkParser, "")
                    .takeIf { it.isNotEmpty() }
                    ?.prefixWith(sp.getString(CommonStrings.common_voice_message))
                    ?: sp.getString(CommonStrings.common_voice_message)
            }
            is OtherMessageType -> {
                messageType.body
            }
            is GalleryMessageType -> {
                val text = messageType.toPlainText(permalinkParser)
                if (showMediaIcons && messageType.mediaSummaryTypes().isNotEmpty()) {
                    text.mediaSummaryText(sp.getString(CommonStrings.common_gallery))
                } else {
                    text.prefixWith(CommonStrings.common_gallery)
                }
            }
            is NoticeMessageType -> {
                messageType.toPlainText(permalinkParser)
            }
        }
    }

    private fun MessageTypeWithAttachment.formatMedia(@StringRes label: Int, showMediaIcons: Boolean): CharSequence {
        return if (showMediaIcons) {
            toPlainText(permalinkParser, default = "").mediaSummaryText(sp.getString(label))
        } else {
            toPlainText(permalinkParser).prefixWith(label)
        }
    }

    private fun CharSequence.prefixWith(@StringRes res: Int): AnnotatedString {
        val prefix = sp.getString(res)
        return prefixWith(prefix)
    }
}
