/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.components.customreaction

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Inject
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.emoji.api.picker.EmojiPickerPresenter
import io.element.android.libraries.emoji.api.recentemojis.GetRecentEmojis
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.flow.first

@Inject
class CustomReactionPresenter(
    emojiPickerPresenterFactory: EmojiPickerPresenter.Factory,
    sessionPreferencesStore: SessionPreferencesStore,
) : Presenter<CustomReactionState> {
    private val emojiPickerPresenter = emojiPickerPresenterFactory.create(
        getRecentEmojis = GetRecentEmojis {
            runCatchingExceptions { sessionPreferencesStore.getReactionHistory().first().toImmutableList() }
        },
        historyTitleId = CommonStrings.common_frequently_used,
    )

    @Composable
    override fun present(): CustomReactionState {
        var internalTarget by remember { mutableStateOf<InternalTarget>(InternalTarget.None) }

        fun handleEvent(event: CustomReactionEvent) {
            when (event) {
                is CustomReactionEvent.ShowCustomReactionSheet -> {
                    internalTarget = InternalTarget.Showing(event.event)
                }
                is CustomReactionEvent.DismissCustomReactionSheet -> {
                    internalTarget = InternalTarget.None
                }
            }
        }

        val computedTarget = when (val target = internalTarget) {
            InternalTarget.None -> CustomReactionState.Target.None
            is InternalTarget.Showing -> {
                val emojiPickerState = emojiPickerPresenter.present()
                if (emojiPickerState.isReady) {
                    CustomReactionState.Target.Success(
                        event = target.event,
                        emojiPickerState = emojiPickerState,
                    )
                } else {
                    CustomReactionState.Target.Loading(target.event)
                }
            }
        }

        val eventForSelection = (computedTarget as? CustomReactionState.Target.Success)?.event
        val selectedEmoji = eventForSelection
            ?.reactionsState
            ?.reactions
            ?.mapNotNull { if (it.isHighlighted) it.key else null }
            .orEmpty()
            .toImmutableSet()

        return CustomReactionState(
            target = computedTarget,
            selectedEmoji = selectedEmoji,
            eventSink = ::handleEvent,
        )
    }
}

private sealed interface InternalTarget {
    data object None : InternalTarget
    data class Showing(val event: TimelineItem.Event) : InternalTarget
}
