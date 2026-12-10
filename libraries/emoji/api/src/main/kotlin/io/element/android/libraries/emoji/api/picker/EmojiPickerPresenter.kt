/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.emoji.api.picker

import androidx.annotation.StringRes
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.emoji.api.recentemojis.GetRecentEmojis

fun interface EmojiPickerPresenter : Presenter<EmojiPickerState> {
    /**
     * Creates a presenter for one picker instance.
     */
    fun interface Factory {
        fun create(getRecentEmojis: GetRecentEmojis): EmojiPickerPresenter = create(getRecentEmojis, null)

        /**
         * @param getRecentEmojis supplies the ordered emojis for the first tab. An empty list skips this tab.
         * @param historyTitleId optional title for the first tab.
         */
        fun create(getRecentEmojis: GetRecentEmojis, @StringRes historyTitleId: Int?): EmojiPickerPresenter
    }
}
