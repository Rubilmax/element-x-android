/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.preferences.impl.store

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import io.element.android.libraries.androidutils.file.safeDelete
import io.element.android.libraries.androidutils.hash.hash
import io.element.android.libraries.core.data.tryOrNull
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import io.element.android.libraries.preferences.api.store.VideoCompressionPreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.File
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

class DefaultSessionPreferencesStore(
    context: Context,
    sessionId: SessionId,
    @SessionCoroutineScope sessionCoroutineScope: CoroutineScope,
    private val clock: Clock = Clock.System,
) : SessionPreferencesStore {
    companion object {
        private const val REACTION_ORDER_PREFIX = "reactionOrder:"
        private const val ROOM_DRAFT_PREFIX = "roomDraft:"

        fun storeFile(context: Context, sessionId: SessionId): File {
            val hashedUserId = sessionId.value.hash().take(16)
            return context.preferencesDataStoreFile("session_${hashedUserId}_preferences")
        }
    }

    private val sharePresenceKey = booleanPreferencesKey("sharePresence")
    private val sendPublicReadReceiptsKey = booleanPreferencesKey("sendPublicReadReceipts")
    private val renderReadReceiptsKey = booleanPreferencesKey("renderReadReceipts")
    private val sendTypingNotificationsKey = booleanPreferencesKey("sendTypingNotifications")
    private val renderTypingNotificationsKey = booleanPreferencesKey("renderTypingNotifications")
    private val skipSessionVerification = booleanPreferencesKey("skipSessionVerification")
    private val compressImages = booleanPreferencesKey("compressMedia")
    private val compressMediaPreset = stringPreferencesKey("compressMediaPreset")
    private val lastReactionUseKey = longPreferencesKey("lastReactionUse")

    private val dataStoreFile = storeFile(context, sessionId)
    private val store = PreferenceDataStoreFactory.create(
        scope = sessionCoroutineScope,
        migrations = listOf(
            SessionPreferencesStoreMigration(
                sharePresenceKey,
                sendPublicReadReceiptsKey,
            )
        ),
    ) { dataStoreFile }

    override fun roomDraftTimestamps(): Flow<Map<RoomId, Long>> = store.data.map { preferences ->
        buildMap {
            preferences.asMap().forEach { (key, value) ->
                if (key.name.startsWith(ROOM_DRAFT_PREFIX) && value is Long) {
                    put(RoomId(key.name.removePrefix(ROOM_DRAFT_PREFIX)), value)
                }
            }
        }
    }.distinctUntilChanged()

    override suspend fun setRoomDraftTimestamp(roomId: RoomId, timestamp: Long?) {
        val key = longPreferencesKey("$ROOM_DRAFT_PREFIX${roomId.value}")
        store.edit { preferences ->
            if (timestamp == null) {
                preferences.remove(key)
            } else {
                preferences[key] = timestamp
            }
        }
    }

    override suspend fun initializeAutomaticMediaDownload(roomIds: Set<RoomId>, defaultEnabled: Boolean) {
        store.edit { preferences ->
            roomIds.forEach { roomId ->
                val key = automaticMediaDownloadKey(roomId)
                if (preferences[key] == null) preferences[key] = defaultEnabled
            }
        }
    }

    override fun isAutomaticMediaDownloadEnabled(roomId: RoomId): Flow<Boolean?> =
        store.data.map { it[automaticMediaDownloadKey(roomId)] }

    override suspend fun setAutomaticMediaDownloadEnabled(roomId: RoomId, enabled: Boolean) =
        update(automaticMediaDownloadKey(roomId), enabled)

    private fun automaticMediaDownloadKey(roomId: RoomId) = booleanPreferencesKey("automaticMediaDownload:${roomId.value}")

    override suspend fun setSharePresence(enabled: Boolean) {
        update(sharePresenceKey, enabled)
        // Also update all the other settings
        setSendPublicReadReceipts(enabled)
        setRenderReadReceipts(enabled)
        setSendTypingNotifications(enabled)
        setRenderTypingNotifications(enabled)
    }

    override fun isSharePresenceEnabled(): Flow<Boolean> {
        return get(sharePresenceKey) { true }
    }

    override suspend fun setSendPublicReadReceipts(enabled: Boolean) = update(sendPublicReadReceiptsKey, enabled)
    override fun isSendPublicReadReceiptsEnabled(): Flow<Boolean> = get(sendPublicReadReceiptsKey) { true }

    override suspend fun setRenderReadReceipts(enabled: Boolean) = update(renderReadReceiptsKey, enabled)
    override fun isRenderReadReceiptsEnabled(): Flow<Boolean> = get(renderReadReceiptsKey) { true }

    override suspend fun setSendTypingNotifications(enabled: Boolean) = update(sendTypingNotificationsKey, enabled)
    override fun isSendTypingNotificationsEnabled(): Flow<Boolean> = get(sendTypingNotificationsKey) { true }

    override suspend fun setRenderTypingNotifications(enabled: Boolean) = update(renderTypingNotificationsKey, enabled)
    override fun isRenderTypingNotificationsEnabled(): Flow<Boolean> = get(renderTypingNotificationsKey) { true }

    override suspend fun setSkipSessionVerification(skip: Boolean) = update(skipSessionVerification, skip)
    override fun isSessionVerificationSkipped(): Flow<Boolean> = get(skipSessionVerification) { false }

    override suspend fun setOptimizeImages(compress: Boolean) = update(compressImages, compress)
    override fun doesOptimizeImages(): Flow<Boolean> = get(compressImages) { true }

    override suspend fun setVideoCompressionPreset(preset: VideoCompressionPreset) = update(compressMediaPreset, preset.name)
    override fun getVideoCompressionPreset(): Flow<VideoCompressionPreset> = get(compressMediaPreset) { VideoCompressionPreset.STANDARD.name }
        .map { tryOrNull { VideoCompressionPreset.valueOf(it) } ?: VideoCompressionPreset.STANDARD }

    override suspend fun recordReaction(emoji: String, countTowardsRanking: Boolean) {
        val orderKey = reactionOrderKey(emoji)
        val now = clock.now().toEpochMilliseconds()
        store.edit { prefs ->
            if (!countTowardsRanking) {
                if (prefs[orderKey] == null) prefs[orderKey] = 0L
                return@edit
            }
            val historyKey = reactionHistoryKey(emoji)
            val cutoff = now - 30.days.inWholeMilliseconds
            val recent = prefs[historyKey].reactionTimestamps().filter { it > cutoff }
            prefs[historyKey] = (recent + now).joinToString(",")

            val order = (prefs[lastReactionUseKey] ?: 0L) + 1
            prefs[orderKey] = order
            prefs[lastReactionUseKey] = order
        }
    }

    override fun getFrequentReactions(): Flow<List<String>> = rankedReactions(3.days, includeOlderReactions = false)

    override fun getReactionHistory(): Flow<List<String>> = rankedReactions(30.days, includeOlderReactions = true)

    private fun rankedReactions(window: Duration, includeOlderReactions: Boolean): Flow<List<String>> = store.data.map { prefs ->
        val now = clock.now().toEpochMilliseconds()
        val cutoff = now - window.inWholeMilliseconds
        prefs.asMap().keys.asSequence()
            .filter { it.name.startsWith(REACTION_ORDER_PREFIX) }
            .map { it.name.removePrefix(REACTION_ORDER_PREFIX) }
            .map { emoji ->
                val count = prefs[reactionHistoryKey(emoji)].reactionTimestamps().count { it > cutoff && it <= now }
                RankedReaction(emoji, count, prefs[reactionOrderKey(emoji)] ?: 0L)
            }
            .filter { includeOlderReactions || it.count > 0 }
            .sortedWith(
                compareByDescending<RankedReaction> { it.count }
                    .thenByDescending { it.order }
                    .thenBy { it.emoji }
            )
            .map { it.emoji }
            .toList()
    }

    private fun reactionHistoryKey(emoji: String) = stringPreferencesKey("reactionHistory:$emoji")

    private fun reactionOrderKey(emoji: String) = longPreferencesKey("$REACTION_ORDER_PREFIX$emoji")

    private fun String?.reactionTimestamps(): List<Long> = this?.split(',')?.mapNotNull { it.toLongOrNull() }.orEmpty()

    private data class RankedReaction(val emoji: String, val count: Int, val order: Long)

    override suspend fun clear() {
        dataStoreFile.safeDelete()
    }

    private suspend fun <T> update(key: Preferences.Key<T>, value: T) {
        store.edit { prefs -> prefs[key] = value }
    }

    private fun <T> get(key: Preferences.Key<T>, default: () -> T): Flow<T> {
        return store.data.map { prefs -> prefs[key] ?: default() }
    }
}
