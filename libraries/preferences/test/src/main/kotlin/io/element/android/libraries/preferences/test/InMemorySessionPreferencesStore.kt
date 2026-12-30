/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.preferences.test

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import io.element.android.libraries.preferences.api.store.VideoCompressionPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class InMemorySessionPreferencesStore(
    isSharePresenceEnabled: Boolean = true,
    isSendPublicReadReceiptsEnabled: Boolean = true,
    isRenderReadReceiptsEnabled: Boolean = true,
    isSendTypingNotificationsEnabled: Boolean = true,
    isRenderTypingNotificationsEnabled: Boolean = true,
    isSessionVerificationSkipped: Boolean = false,
    doesCompressMedia: Boolean = true,
    videoCompressionPreset: VideoCompressionPreset = VideoCompressionPreset.STANDARD,
) : SessionPreferencesStore {
    private val draftTimestamps = MutableStateFlow<Map<RoomId, Long>>(emptyMap())
    private val automaticMediaDownload = MutableStateFlow<Map<RoomId, Boolean>>(emptyMap())
    private val isSharePresenceEnabled = MutableStateFlow(isSharePresenceEnabled)
    private val isSendPublicReadReceiptsEnabled = MutableStateFlow(isSendPublicReadReceiptsEnabled)
    private val isRenderReadReceiptsEnabled = MutableStateFlow(isRenderReadReceiptsEnabled)
    private val isSendTypingNotificationsEnabled = MutableStateFlow(isSendTypingNotificationsEnabled)
    private val isRenderTypingNotificationsEnabled = MutableStateFlow(isRenderTypingNotificationsEnabled)
    private val isSessionVerificationSkipped = MutableStateFlow(isSessionVerificationSkipped)
    private val doesCompressMedia = MutableStateFlow(doesCompressMedia)
    private val videoCompressionPreset = MutableStateFlow(videoCompressionPreset)
    private val reactionCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    var clearCallCount = 0
        private set

    override fun roomDraftTimestamps(): Flow<Map<RoomId, Long>> = draftTimestamps

    override suspend fun setRoomDraftTimestamp(roomId: RoomId, timestamp: Long?) {
        draftTimestamps.update { if (timestamp == null) it - roomId else it + (roomId to timestamp) }
    }

    override suspend fun initializeAutomaticMediaDownload(roomIds: Set<RoomId>, defaultEnabled: Boolean) {
        automaticMediaDownload.update { settings -> roomIds.associateWith { defaultEnabled } + settings }
    }

    override fun isAutomaticMediaDownloadEnabled(roomId: RoomId): Flow<Boolean?> =
        automaticMediaDownload.map { it[roomId] }

    override suspend fun setAutomaticMediaDownloadEnabled(roomId: RoomId, enabled: Boolean) {
        automaticMediaDownload.update { it + (roomId to enabled) }
    }

    override suspend fun setSharePresence(enabled: Boolean) {
        isSharePresenceEnabled.tryEmit(enabled)
    }

    override fun isSharePresenceEnabled(): Flow<Boolean> = isSharePresenceEnabled

    override suspend fun setSendPublicReadReceipts(enabled: Boolean) {
        isSendPublicReadReceiptsEnabled.tryEmit(enabled)
    }

    override fun isSendPublicReadReceiptsEnabled(): Flow<Boolean> = isSendPublicReadReceiptsEnabled

    override suspend fun setRenderReadReceipts(enabled: Boolean) {
        isRenderReadReceiptsEnabled.tryEmit(enabled)
    }

    override fun isRenderReadReceiptsEnabled(): Flow<Boolean> = isRenderReadReceiptsEnabled

    override suspend fun setSendTypingNotifications(enabled: Boolean) {
        isSendTypingNotificationsEnabled.tryEmit(enabled)
    }

    override fun isSendTypingNotificationsEnabled(): Flow<Boolean> = isSendTypingNotificationsEnabled

    override suspend fun setRenderTypingNotifications(enabled: Boolean) {
        isRenderTypingNotificationsEnabled.tryEmit(enabled)
    }

    override fun isRenderTypingNotificationsEnabled(): Flow<Boolean> = isRenderTypingNotificationsEnabled

    override suspend fun setSkipSessionVerification(skip: Boolean) {
        isSessionVerificationSkipped.tryEmit(skip)
    }

    override fun isSessionVerificationSkipped(): Flow<Boolean> {
        return isSessionVerificationSkipped
    }

    override suspend fun setOptimizeImages(compress: Boolean) = doesCompressMedia.emit(compress)

    override fun doesOptimizeImages(): Flow<Boolean> = doesCompressMedia

    override suspend fun setVideoCompressionPreset(preset: VideoCompressionPreset) {
        videoCompressionPreset.value = preset
    }

    override fun getVideoCompressionPreset(): Flow<VideoCompressionPreset> {
        return videoCompressionPreset
    }

    override suspend fun recordReaction(emoji: String, countTowardsRanking: Boolean) {
        reactionCounts.update { counts ->
            if (countTowardsRanking) {
                val count = (counts[emoji] ?: 0) + 1
                mapOf(emoji to count) + (counts - emoji)
            } else if (emoji !in counts) {
                counts + (emoji to 0)
            } else {
                counts
            }
        }
    }

    override fun getFrequentReactions(): Flow<List<String>> = reactionCounts.map { counts ->
        counts.entries.filter { it.value > 0 }.sortedByDescending { it.value }.map { it.key }
    }

    override fun getReactionHistory(): Flow<List<String>> = reactionCounts.map { counts ->
        counts.entries.sortedByDescending { it.value }.map { it.key }
    }

    override suspend fun clear() {
        draftTimestamps.value = emptyMap()
        clearCallCount++
        automaticMediaDownload.value = emptyMap()
        isSendPublicReadReceiptsEnabled.tryEmit(true)
        reactionCounts.value = emptyMap()
    }
}
