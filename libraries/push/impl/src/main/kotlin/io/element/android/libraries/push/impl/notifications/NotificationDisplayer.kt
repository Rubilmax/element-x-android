/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2021-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.notifications

import android.Manifest
import android.app.Notification
import android.content.Context
import android.content.pm.PackageManager
import android.util.LruCache
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.annotations.ApplicationContext
import timber.log.Timber

interface NotificationDisplayer {
    fun showNotification(tag: String?, id: Int, notification: Notification): Boolean
    fun cancelNotification(tag: String?, id: Int)
    fun cancelReadNotification(tag: String, id: Int, notificationVersion: String?): Boolean
    fun displayDiagnosticNotification(notification: Notification): Boolean
    fun dismissDiagnosticNotification()
    fun displayUnregistrationNotification(notification: Notification): Boolean
}

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
class DefaultNotificationDisplayer(
    @ApplicationContext private val context: Context,
    private val notificationManager: NotificationManagerCompat
) : NotificationDisplayer {
    private val notificationLock = Any()

    // Android posts notifications asynchronously, so the active snapshot can lag behind a recent update.
    private val submittedVersions = LruCache<Pair<String?, Int>, String>(64)

    override fun showNotification(tag: String?, id: Int, notification: Notification): Boolean {
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            Timber.w("Not allowed to notify.")
            return false
        }
        synchronized(notificationLock) {
            notificationManager.notify(tag, id, notification)
            val version = notification.extras.getString(NotificationBroadcastReceiver.KEY_NOTIFICATION_VERSION)
            if (version != null) {
                submittedVersions.put(tag to id, version)
            } else {
                submittedVersions.remove(tag to id)
            }
        }
        Timber.d("Notifying with tag: $tag, id: $id")
        return true
    }

    override fun cancelNotification(tag: String?, id: Int) {
        synchronized(notificationLock) {
            notificationManager.cancel(tag, id)
            submittedVersions.remove(tag to id)
        }
    }

    override fun cancelReadNotification(tag: String, id: Int, notificationVersion: String?): Boolean = synchronized(notificationLock) {
        val submittedVersion = submittedVersions[tag to id]
        if (submittedVersion != null && submittedVersion != notificationVersion) return false
        val active = runCatchingExceptions { notificationManager.activeNotifications }
            .onFailure { Timber.e(it, "Failed to get active notifications") }
            .getOrNull()
            ?.firstOrNull { it.tag == tag && it.id == id }
            ?: return false
        if (active.notification.extras.getString(NotificationBroadcastReceiver.KEY_NOTIFICATION_VERSION) != notificationVersion) return false
        cancelNotification(tag, id)
        true
    }

    override fun displayDiagnosticNotification(notification: Notification): Boolean {
        return showNotification(
            tag = TAG_DIAGNOSTIC,
            id = NOTIFICATION_ID_DIAGNOSTIC,
            notification = notification
        )
    }

    override fun dismissDiagnosticNotification() {
        cancelNotification(
            tag = TAG_DIAGNOSTIC,
            id = NOTIFICATION_ID_DIAGNOSTIC
        )
    }

    override fun displayUnregistrationNotification(notification: Notification): Boolean {
        return showNotification(
            tag = TAG_DIAGNOSTIC,
            id = NOTIFICATION_ID_UNREGISTRATION,
            notification = notification,
        )
    }

    companion object {
        private const val TAG_DIAGNOSTIC = "DIAGNOSTIC"

        /* ==========================================================================================
         * IDs for notifications
         * ========================================================================================== */
        private const val NOTIFICATION_ID_DIAGNOSTIC = 888
        private const val NOTIFICATION_ID_UNREGISTRATION = 889
    }
}
