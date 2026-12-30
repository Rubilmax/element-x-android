/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrixmedia.impl

import android.util.AtomicFile
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.user.BridgeUserProfile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

/**
 * Persists recent bridge profiles in the session cache so a cold start can find the photo locally.
 * Contact matches and photo bytes are kept out of this file.
 */
internal class BridgeAvatarProfileCache(
    directory: File,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    data class CachedProfile(val profile: BridgeUserProfile, val needsRefresh: Boolean)

    private val file = AtomicFile(directory.resolve("bridge-avatar-profiles.json"))
    private val entries by lazy {
        runCatchingExceptions { JSONObject(file.readFully().decodeToString()) }.getOrNull() ?: JSONObject()
    }

    @Synchronized
    fun get(userId: UserId): CachedProfile? {
        val entry = entries.optJSONObject(userId.value) ?: return null
        val now = nowMillis()
        if (!entry.isFresh(now)) return null
        val identifiers = entry.optJSONArray("identifiers")
        return CachedProfile(
            profile = BridgeUserProfile(
                avatarUrl = entry.optString("avatar").takeIf(String::isNotBlank),
                identifiers = (0 until (identifiers?.length() ?: 0)).mapNotNull { identifiers?.optString(it)?.takeIf(String::isNotBlank) },
            ),
            needsRefresh = now - entry.optLong("time") >= 5.minutes.inWholeMilliseconds,
        )
    }

    @Synchronized
    fun put(userId: UserId, profile: BridgeUserProfile) {
        val now = nowMillis()
        val entry = JSONObject()
            .put("time", now)
            .put("avatar", profile.avatarUrl)
            .put("identifiers", JSONArray(profile.identifiers))
        if (entry.toString().length > MAX_ENTRY_LENGTH) return

        entries.put(userId.value, entry)
        val currentKeys = entries.keys().asSequence().toList()
        val freshKeys = currentKeys.filter { entries.optJSONObject(it)?.isFresh(now) == true }
            .sortedByDescending { entries.getJSONObject(it).getLong("time") }
            .take(MAX_PROFILES)
            .toSet()
        currentKeys.filterNot { it in freshKeys }.forEach(entries::remove)
        runCatchingExceptions {
            val stream = file.startWrite()
            try {
                stream.write(entries.toString().encodeToByteArray())
                file.finishWrite(stream)
            } catch (e: Exception) {
                file.failWrite(stream)
                throw e
            }
        }
    }

    private fun JSONObject.isFresh(now: Long): Boolean {
        val age = now - optLong("time")
        return age in 0 until 1.days.inWholeMilliseconds
    }

    private companion object {
        const val MAX_ENTRY_LENGTH = 4_096
        const val MAX_PROFILES = 256
    }
}
