/*
 * Copyright (c) 2025 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.model

import androidx.compose.runtime.Immutable
import io.element.android.libraries.matrix.ui.messages.MediaSummaryType
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentSetOf

@Immutable
sealed interface LatestEvent {
    val mediaTypes: ImmutableSet<MediaSummaryType> get() = persistentSetOf()

    data object None : LatestEvent

    data class Draft(val content: String) : LatestEvent

    data class Synced(
        val content: CharSequence?,
        val isOwnMessage: Boolean = false,
        override val mediaTypes: ImmutableSet<MediaSummaryType> = persistentSetOf(),
        val readReceiptEventTimestamp: Long? = null,
    ) : LatestEvent

    data class Sending(
        val content: CharSequence?,
        override val mediaTypes: ImmutableSet<MediaSummaryType> = persistentSetOf(),
    ) : LatestEvent

    data object Error : LatestEvent

    fun content(): CharSequence? {
        return when (this) {
            is None -> null
            is Draft -> content
            is Synced -> content
            is Sending -> content
            is Error -> null
        }
    }
}
