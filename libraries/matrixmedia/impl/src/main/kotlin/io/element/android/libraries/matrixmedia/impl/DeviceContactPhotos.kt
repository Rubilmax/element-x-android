/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrixmedia.impl

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.PhoneLookup
import android.telephony.PhoneNumberUtils
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

internal class DeviceContactPhotos(private val context: Context) {
    fun canReadContacts(): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun find(identifiers: Set<BridgeContactIdentifier>): String? {
        if (identifiers.isEmpty() || !canReadContacts()) return null
        return suspendCancellableCoroutine { continuation ->
            val cancellationSignal = CancellationSignal()
            continuation.invokeOnCancellation { cancellationSignal.cancel() }
            continuation.resume(findPhoto(identifiers, cancellationSignal))
        }
    }

    private fun findPhoto(identifiers: Set<BridgeContactIdentifier>, cancellationSignal: CancellationSignal): String? {
        return try {
            val matches = mutableMapOf<Long, String?>()
            for (identifier in identifiers) {
                val querySucceeded = when (identifier) {
                    is BridgeContactIdentifier.Phone -> findPhone(identifier.number, matches, cancellationSignal)
                    is BridgeContactIdentifier.Email -> findEmail(identifier.address, matches, cancellationSignal)
                }
                if (!querySucceeded || matches.size > 1) return null
            }
            matches.values.singleOrNull()?.takeIf {
                canReadContacts() && Uri.parse(it).scheme == ContentResolver.SCHEME_CONTENT
            }
        } catch (_: SecurityException) {
            // Access can be revoked while the request is in flight.
            null
        } catch (_: OperationCanceledException) {
            null
        }
    }

    private fun findPhone(number: String, matches: MutableMap<Long, String?>, cancellationSignal: CancellationSignal): Boolean {
        val uri = PhoneLookup.CONTENT_FILTER_URI.buildUpon().appendPath(number).build()
        val projection = arrayOf(PhoneLookup.CONTACT_ID, PhoneLookup.PHOTO_URI, PhoneLookup.NUMBER, PhoneLookup.NORMALIZED_NUMBER)
        val country = context.resources.configuration.locales[0]?.country.orEmpty()
        return findMatches(uri, projection, matches, cancellationSignal) { cursor ->
            // Android phone lookup can return suffix matches. Verify the entire international number.
            val storedNumber = cursor.getString(2)
            val normalizedNumber = cursor.getString(3)?.takeIf { it.startsWith('+') }
            val exactNumber = normalizedNumber ?: storedNumber?.let {
                PhoneNumberUtils.formatNumberToE164(it, country) ?: it
            }
            number == exactNumber
        }
    }

    private fun findEmail(address: String, matches: MutableMap<Long, String?>, cancellationSignal: CancellationSignal): Boolean {
        val uri = Email.CONTENT_LOOKUP_URI.buildUpon().appendPath(address).build()
        val projection = arrayOf(Email.CONTACT_ID, Email.PHOTO_URI, Email.ADDRESS)
        return findMatches(uri, projection, matches, cancellationSignal) { cursor ->
            address.equals(cursor.getString(2), ignoreCase = true)
        }
    }

    @SuppressLint("MissingPermission")
    private fun findMatches(
        uri: Uri,
        projection: Array<String>,
        matches: MutableMap<Long, String?>,
        cancellationSignal: CancellationSignal,
        isExactMatch: (Cursor) -> Boolean,
    ): Boolean {
        val cursor = context.contentResolver.query(uri, projection, null, null, null, cancellationSignal) ?: return false
        cursor.use {
            while (it.moveToNext()) {
                if (isExactMatch(it)) {
                    matches.putIfAbsent(it.getLong(0), it.getString(1))
                }
            }
        }
        return true
    }
}
