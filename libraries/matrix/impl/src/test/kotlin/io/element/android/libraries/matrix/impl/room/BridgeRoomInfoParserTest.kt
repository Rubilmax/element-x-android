/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.room

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.room.BridgeRoomInfo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class BridgeRoomInfoParserTest {
    @Test
    fun `prefers current bridge metadata over the legacy event with the same state key`() {
        val events = sequenceOf(bridgeEvent("m.bridge"), bridgeEvent("uk.half-shot.bridge", channelId = "999"))

        assertThat(parseRoomBridges(events, setOf("@discordbot:example.org"))).containsExactly(
            BridgeRoomInfo("discordgo", "123456", null, "https://discord.com/channels/@me/123456"),
        )
    }

    @Test
    fun `ignores a sender that only claims to be the bridge bot`() {
        val events = sequenceOf(bridgeEvent("m.bridge", sender = "@other:example.org"))

        assertThat(parseRoomBridges(events, setOf("@discordbot:example.org"))).isEmpty()
    }

    @Test
    fun `keeps separate remote conversations from different state keys`() {
        val events = sequenceOf(bridgeEvent("m.bridge"), bridgeEvent("m.bridge", stateKey = "another-bridge", channelId = "999"))

        assertThat(parseRoomBridges(events, setOf("@discordbot:example.org")).map { it.channelId }).containsExactly("123456", "999")
    }

    @Test
    fun `keeps separate conversations when different room creators use the same state key`() {
        val otherCreator = "@another-bridge:example.org"
        val events = sequenceOf(bridgeEvent("m.bridge"), bridgeEvent("uk.half-shot.bridge", sender = otherCreator, channelId = "999"))

        assertThat(parseRoomBridges(events, setOf("@discordbot:example.org", otherCreator)).map { it.channelId }).containsExactly("123456", "999")
    }

    @Test
    fun `ignores incomplete state and does not restore a legacy event after current metadata is cleared`() {
        val events = sequenceOf(
            bridgeEvent("uk.half-shot.bridge"),
            bridgeEvent("m.room.name", channelId = "999"),
            Json.parseToJsonElement("""{"type":"m.bridge","state_key":"missing-sender"}""").jsonObject,
            Json.parseToJsonElement("""{"type":"m.bridge","sender":"@discordbot:example.org"}""").jsonObject,
            Json.parseToJsonElement("""{"type":"m.bridge","sender":"@discordbot:example.org","state_key":"","content":{}}""").jsonObject,
            Json.parseToJsonElement(
                """{"type":"m.bridge","sender":"@discordbot:example.org","state_key":"wrong-type","content":{"protocol":{"id":1}}}""",
            ).jsonObject,
        )

        assertThat(parseRoomBridges(events, setOf("@discordbot:example.org"))).isEmpty()
    }

    @Test
    fun `reads optional network IDs and ignores non-object event content`() {
        val events = sequenceOf(
            Json.parseToJsonElement(
                """
                {"type":"m.bridge","sender":"@discordbot:example.org","state_key":"",
                 "content":{"protocol":{"id":"discord"},"network":{"id":"222222"},"channel":{"id":"123456"}}}
                """.trimIndent(),
            ).jsonObject,
            Json.parseToJsonElement(
                """{"type":"m.bridge","sender":"@discordbot:example.org","state_key":"invalid-content","content":[]}""",
            ).jsonObject,
        )

        assertThat(parseRoomBridges(events, setOf("@discordbot:example.org")))
            .containsExactly(BridgeRoomInfo("discord", "123456", "222222", null))
    }

    private fun bridgeEvent(
        type: String,
        sender: String = "@discordbot:example.org",
        stateKey: String = "",
        channelId: String = "123456",
    ) = Json.parseToJsonElement(
        """
        {
          "type": "$type",
          "sender": "$sender",
          "state_key": "$stateKey",
          "content": {
            "creator": "@discordbot:example.org",
            "bridgebot": "$sender",
            "protocol": {"id": "discordgo"},
            "channel": {"id": "$channelId", "external_url": "https://discord.com/channels/@me/$channelId"}
          }
        }
        """.trimIndent(),
    ).jsonObject
}
