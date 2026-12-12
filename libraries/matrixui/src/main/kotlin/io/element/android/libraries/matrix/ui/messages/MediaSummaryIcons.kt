/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.messages

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.theme.components.Icon
import kotlinx.collections.immutable.ImmutableSet

@Composable
fun MediaSummaryIcons(types: ImmutableSet<MediaSummaryType>, modifier: Modifier = Modifier) {
    if (types.isNotEmpty()) {
        Row(modifier = modifier) {
            for (type in types) {
                Icon(
                    modifier = Modifier.padding(end = 6.dp).size(16.dp),
                    imageVector = type.icon(),
                    contentDescription = stringResource(type.label),
                    tint = ElementTheme.colors.iconTertiary,
                )
            }
        }
    }
}
