/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.permalink

import io.element.android.libraries.matrix.api.core.UserId

/** Returns the name supplied by a user mention link when its label is more than an identifier or URL. */
fun UserId.mentionLinkLabel(text: String, url: String): String? {
    val unprefixedLabel = text.removePrefix("@")
    return text.takeUnless { unprefixedLabel.isBlank() || it == value || unprefixedLabel == url }
}
