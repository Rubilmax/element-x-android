/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.ui.strings.CommonPlurals
import java.text.NumberFormat

@Composable
internal fun RoomCountBadge(
    count: Int,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    val locale = LocalConfiguration.current.locales[0]
    val countText = remember(count, locale) { NumberFormat.getIntegerInstance(locale).format(count) }
    val description = pluralStringResource(CommonPlurals.common_rooms, count, count)
    Box(
        modifier = modifier
            .background(
                color = if (selected) ElementTheme.colors.bgBadgeDefault else ElementTheme.colors.bgBadgeSecondary,
                shape = CircleShape,
            )
            .defaultMinSize(minWidth = 18.dp)
            .padding(horizontal = 4.dp)
            .clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = countText,
            style = ElementTheme.typography.fontBodyXsMedium,
            color = ElementTheme.colors.textPrimary,
            maxLines = 1,
        )
    }
}
