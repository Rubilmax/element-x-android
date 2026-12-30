/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.root

import android.Manifest
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.preferences.impl.R
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.permissions.api.PermissionsEvent
import io.element.android.libraries.permissions.api.PermissionsState
import io.element.android.libraries.ui.strings.CommonStrings

@Composable
internal fun ContactPhotosPreference(state: PermissionsState) {
    val opensSettings = state.permissionGranted || state.permissionAlreadyAsked && !state.shouldShowRationale
    ListItem(
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.UserProfile())),
        supportingContent = { Text(stringResource(R.string.screen_settings_bridge_contact_photos_description)) },
        trailingContent = ListItemContent.Text(
            stringResource(if (opensSettings) CommonStrings.action_open_settings else CommonStrings.action_enable),
        ),
        onClick = {
            state.eventSink(
                if (opensSettings) PermissionsEvent.OpenSystemSettingAndCloseDialog else PermissionsEvent.ForceRequestPermissions
            )
        },
    ) {
        Text(stringResource(R.string.screen_settings_bridge_contact_photos_title))
    }
}

internal class ContactPhotosPermissionsStatePreviewParam : PreviewParameterProvider<PermissionsState> {
    override val values = sequenceOf(false, true).map { granted ->
        PermissionsState(
            permission = Manifest.permission.READ_CONTACTS,
            permissionGranted = granted,
            shouldShowRationale = false,
            showDialog = false,
            permissionAlreadyAsked = granted,
            permissionAlreadyDenied = false,
            eventSink = {},
        )
    }
}

@PreviewsDayNight
@Composable
internal fun ContactPhotosPreferencePreview(@PreviewParameter(ContactPhotosPermissionsStatePreviewParam::class) state: PermissionsState) = ElementPreview {
    ContactPhotosPreference(state)
}
