/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 */

package io.element.android.libraries.matrix.ui.media

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.ui.R

@Composable
fun AutomaticMediaDownloadPreference(
    enabled: Boolean,
    description: String,
    onEnabledChanged: (Boolean) -> Unit,
) {
    ListItem(
        content = { Text(stringResource(R.string.common_automatic_media_download)) },
        supportingContent = { Text(description) },
        trailingContent = ListItemContent.Switch(checked = enabled),
        onClick = { onEnabledChanged(!enabled) },
    )
    if (enabled && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
        LegacyMediaStoragePermission()
    }
}

@Composable
private fun LegacyMediaStoragePermission() {
    val context = LocalContext.current
    val permission = Manifest.permission.WRITE_EXTERNAL_STORAGE
    var granted by remember(context) { mutableStateOf(context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LifecycleResumeEffect(context) {
        granted = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        onPauseOrDispose {}
    }
    if (!granted) {
        ListItem(
            content = { Text(stringResource(R.string.action_allow_media_storage_access)) },
            supportingContent = { Text(stringResource(R.string.common_automatic_media_download_storage_permission_description)) },
            onClick = { launcher.launch(permission) },
        )
    }
}
