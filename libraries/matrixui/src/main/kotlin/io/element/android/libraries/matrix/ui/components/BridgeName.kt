/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.theme.components.Text
import kotlinx.collections.immutable.persistentMapOf

@Composable
fun BridgeName(
    text: String,
    badge: AvatarData.Badge?,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontStyle: FontStyle? = null,
    textAlign: TextAlign? = null,
    overflow: TextOverflow = TextOverflow.Clip,
    maxLines: Int = Int.MAX_VALUE,
    style: TextStyle = LocalTextStyle.current,
) {
    if (badge == null) {
        Text(
            text = text,
            modifier = modifier,
            color = color,
            fontStyle = fontStyle,
            textAlign = textAlign,
            overflow = overflow,
            maxLines = maxLines,
            style = style,
        )
        return
    }
    val (logo, label) = badge
    val name = remember(text, label) {
        buildAnnotatedString {
            appendInlineContent(BRIDGE_LOGO, "$label ")
            append(text)
        }
    }
    val inlineContent = remember(logo) {
        persistentMapOf(
            BRIDGE_LOGO to InlineTextContent(Placeholder(1.2.em, 0.95.em, PlaceholderVerticalAlign.TextCenter)) {
                Image(painterResource(logo), contentDescription = null, modifier = Modifier.fillMaxHeight().aspectRatio(1f))
            },
        )
    }
    Text(
        text = name,
        modifier = modifier,
        color = color,
        fontStyle = fontStyle,
        textAlign = textAlign,
        overflow = overflow,
        maxLines = maxLines,
        inlineContent = inlineContent,
        style = style,
    )
}

private const val BRIDGE_LOGO = "bridge-logo"
