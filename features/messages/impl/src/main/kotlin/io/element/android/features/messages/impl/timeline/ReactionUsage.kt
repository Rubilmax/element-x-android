/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline

import io.element.android.features.messages.impl.utils.containsOnlyEmojis
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.api.timeline.item.event.EventOrTransactionId
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import timber.log.Timber

internal const val DOUBLE_TAP_REACTION = "❤️"

internal suspend fun Timeline.toggleReactionAndRecordUsage(
    emoji: String,
    eventOrTransactionId: EventOrTransactionId,
    sessionPreferencesStore: SessionPreferencesStore,
    countTowardsRanking: Boolean,
): Result<Boolean> = toggleReaction(emoji, eventOrTransactionId).onSuccess { added ->
    if (added && emoji.containsOnlyEmojis()) {
        runCatchingExceptions { sessionPreferencesStore.recordReaction(emoji, countTowardsRanking) }
            .onFailure { Timber.e(it, "Failed to save reaction usage") }
    }
}
