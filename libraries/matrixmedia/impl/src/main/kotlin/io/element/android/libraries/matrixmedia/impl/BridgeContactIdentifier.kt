/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrixmedia.impl

import android.util.Patterns
import io.element.android.libraries.matrix.api.core.BridgeNetwork
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.core.bridgeNetwork

internal sealed interface BridgeContactIdentifier {
    data class Phone(val number: String) : BridgeContactIdentifier
    data class Email(val address: String) : BridgeContactIdentifier
}

internal fun UserId.isBridgeContact(): Boolean {
    val localpart = extractedDisplayName.removePrefix("_")
    val remoteId = localpart.substringAfter('_', missingDelimiterValue = "")
    val isSelfHostedBridge = domainName == "beeper.local" && localpart.startsWith("sh-")
    return remoteId.isNotEmpty() && remoteId != "bot" && (bridgeNetwork != null || isSelfHostedBridge)
}

internal fun UserId.contactIdentifiers(identifiers: List<String>): Set<BridgeContactIdentifier> {
    val explicit = identifiers.mapNotNullTo(mutableSetOf(), ::parseContactIdentifier)
    if (explicit.isNotEmpty()) return explicit
    // Older WhatsApp ghosts use the international number without the leading +.
    // Modern lid-* IDs and other bridges' numeric IDs are opaque.
    if (bridgeNetwork != BridgeNetwork.WhatsApp) return emptySet()
    val remoteId = extractedDisplayName.removePrefix("_").substringAfter('_', missingDelimiterValue = "")
    return setOfNotNull(internationalPhone("+$remoteId"))
}

private fun parseContactIdentifier(identifier: String): BridgeContactIdentifier? {
    return when (identifier.substringBefore(':', missingDelimiterValue = "")) {
        "tel", "sms" -> internationalPhone(identifier.substringAfter(':'))
        "mailto", "email" -> email(identifier.substringAfter(':'))
        "whatsapp" -> whatsAppIdentifier(identifier.substringAfter(':'))
        "" -> internationalPhone(identifier) ?: whatsAppIdentifier(identifier) ?: email(identifier)
        else -> null
    }
}

private fun whatsAppIdentifier(jid: String): BridgeContactIdentifier.Phone? {
    if (!jid.endsWith("@s.whatsapp.net")) return null
    return internationalPhone("+" + jid.removeSuffix("@s.whatsapp.net"))
}

private fun internationalPhone(value: String): BridgeContactIdentifier.Phone? {
    val number = value.filterNot { it == ' ' || it == '-' || it == '(' || it == ')' }
    return number.takeIf(INTERNATIONAL_PHONE::matches)?.let(BridgeContactIdentifier::Phone)
}

private fun email(value: String): BridgeContactIdentifier.Email? {
    val domain = value.substringAfter('@')
    // WhatsApp JIDs are not email addresses.
    if (domain == "s.whatsapp.net" || domain == "lid" || domain == "g.us") return null
    return value.takeIf { Patterns.EMAIL_ADDRESS.matcher(it).matches() }?.let(BridgeContactIdentifier::Email)
}

private val INTERNATIONAL_PHONE = Regex("""\+[1-9][0-9]{6,14}""")
