/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.call.impl

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import io.element.android.features.call.api.CallData
import io.element.android.features.call.impl.notifications.CallNotificationData
import io.element.android.features.call.impl.ui.ElementCallActivity
import io.element.android.features.call.impl.utils.FakeActiveCallManager
import io.element.android.features.call.impl.utils.FakeNativeCallEntryPoint
import io.element.android.features.call.test.FakeCurrentCallService
import io.element.android.features.callnative.api.NativeCallEntryPoint
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.featureflag.test.FakeFeatureFlagService
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.BridgeRoomInfo
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.FakeMatrixClientProvider
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast
import kotlin.time.Duration.Companion.seconds

class DefaultElementCallEntryPointTest : RobolectricTest() {
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `startCall - starts ElementCallActivity setup with the needed extras`() = runTest {
        val entryPoint = createEntryPoint()
        entryPoint.startCall(CallData(A_SESSION_ID, A_ROOM_ID, isAudioCall = false))
        // The flag is read asynchronously before routing.
        advanceUntilIdle()

        val expectedIntent = Intent(InstrumentationRegistry.getInstrumentation().targetContext, ElementCallActivity::class.java)
        val intent = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertThat(intent.component).isEqualTo(expectedIntent.component)
        assertThat(intent.extras?.containsKey("EXTRA_CALL_TYPE")).isTrue()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `startCall - routes to the native call stack when the feature flag is on`() = runTest {
        val startNativeCallLambda = lambdaRecorder<CallData, Unit> {}
        val entryPoint = createEntryPoint(
            nativeCallEntryPoint = FakeNativeCallEntryPoint(startNativeCallLambda),
            isNativeCallEnabled = true,
        )
        val callData = CallData(A_SESSION_ID, A_ROOM_ID, isAudioCall = true)

        entryPoint.startCall(callData)
        advanceUntilIdle()

        startNativeCallLambda.assertions().isCalledOnce().with(value(callData))
        // The WebView Activity must not also be launched.
        assertThat(shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity).isNull()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `room buttons pass voice and video modes to Telegram`() = runTest {
        val client = FakeMatrixClient().apply {
            givenGetRoomResult(
                A_ROOM_ID,
                FakeBaseRoom(initialRoomInfo = aRoomInfo(
                    isDm = true,
                    roomCreators = listOf(UserId("@telegrambot:example.org")),
                    heroes = listOf(MatrixUser(UserId("@telegram_123:example.org"))),
                )),
            )
            bridgeUserIdentifiers = listOf("tel:+12025550123")
        }
        val entryPoint = createEntryPoint(client = client)
        val application = shadowOf(RuntimeEnvironment.getApplication())
        for ((isAudioCall, format) in listOf(true to "audio", false to "video")) {
            entryPoint.startCallFromRoom(CallData(A_SESSION_ID, A_ROOM_ID, isAudioCall))
            advanceUntilIdle()

            val intent = application.nextStartedActivity
            assertThat(intent.`package`).isEqualTo("org.telegram.messenger")
            assertThat(intent.dataString).isEqualTo("tg://call?phone=12025550123&format=$format")
            assertThat(application.nextStartedActivity).isNull()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `room button opens the Telegram chat if the call link cannot be launched`() = runTest {
        val client = FakeMatrixClient().apply {
            givenGetRoomResult(
                A_ROOM_ID,
                FakeBaseRoom(initialRoomInfo = aRoomInfo(
                    isDm = true,
                    roomCreators = listOf(UserId("@telegrambot:example.org")),
                    heroes = listOf(MatrixUser(UserId("@telegram_123:example.org"))),
                )),
            )
            bridgeUserIdentifiers = listOf("tel:+12025550123", "telegram:elementx")
        }
        val context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
            override fun startActivity(intent: Intent) {
                if (intent.data?.host == "call") throw ActivityNotFoundException()
                super.startActivity(intent)
            }
        }
        val entryPoint = createEntryPoint(client = client, bridgeContext = context)
        entryPoint.startCallFromRoom(CallData(A_SESSION_ID, A_ROOM_ID, isAudioCall = false))
        advanceUntilIdle()

        val application = shadowOf(RuntimeEnvironment.getApplication())
        assertThat(application.nextStartedActivity.dataString).isEqualTo("https://t.me/elementx")
        assertThat(application.nextStartedActivity).isNull()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `Open in app launches WhatsApp with the group JID and no message`() = runTest {
        val room = FakeBaseRoom(initialRoomInfo = aRoomInfo(roomCreators = listOf(UserId("@whatsappbot:example.org"))))
        val client = FakeMatrixClient().apply {
            roomBridgesResult = { listOf(BridgeRoomInfo("whatsapp", "120363012345678901@g.us", null, null)) }
        }
        val entryPoint = createEntryPoint(client = client)

        entryPoint.openBridgedConversation(A_SESSION_ID, A_ROOM_ID, room)
        advanceUntilIdle()

        val application = shadowOf(RuntimeEnvironment.getApplication())
        val intent = application.nextStartedActivity
        assertThat(intent.action).isEqualTo("com.whatsapp.Conversation")
        assertThat(intent.`package`).isEqualTo("com.whatsapp")
        assertThat(intent.getStringExtra("jid")).isEqualTo("120363012345678901@g.us")
        assertThat(intent.hasExtra(Intent.EXTRA_TEXT)).isFalse()
        assertThat(application.nextStartedActivity).isNull()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `Open in app prefers the Instagram handle before a numeric thread link`() = runTest {
        val room = FakeBaseRoom(initialRoomInfo = aRoomInfo(
            isDm = true,
            heroes = listOf(MatrixUser(UserId("@instagram_123:example.org"))),
            roomCreators = listOf(UserId("@instagrambot:example.org")),
        ))
        val client = FakeMatrixClient().apply {
            givenGetRoomResult(A_ROOM_ID, room)
            roomBridgesResult = { listOf(BridgeRoomInfo("instagram", "456", null, null)) }
            bridgeUserIdentifiers = listOf("instagram:element.x")
        }

        createEntryPoint(client = client).openBridgedConversation(A_SESSION_ID, A_ROOM_ID)
        advanceUntilIdle()

        val intent = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertThat(intent.`package`).isEqualTo("com.instagram.android")
        assertThat(intent.dataString).isEqualTo("https://ig.me/m/element.x")
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `Open in app uses the WhatsApp contact phone when the portal uses a LID`() = runTest {
        val contact = UserId("@whatsapp_lid-123:example.org")
        val room = FakeBaseRoom(initialRoomInfo = aRoomInfo(
            isDm = true,
            heroes = listOf(MatrixUser(contact)),
            roomCreators = listOf(UserId("@whatsappbot:example.org")),
        ))
        val client = FakeMatrixClient().apply {
            roomBridgesResult = { listOf(BridgeRoomInfo("whatsapp", "123@lid", null, null)) }
            bridgeUserIdentifiers = listOf("tel:+12025550123")
        }
        val context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
            override fun startActivity(intent: Intent) {
                if (intent.`package` != null) throw ActivityNotFoundException()
                super.startActivity(intent)
            }
        }
        val entryPoint = createEntryPoint(client = client, bridgeContext = context)

        entryPoint.openBridgedConversation(A_SESSION_ID, A_ROOM_ID, room)
        advanceUntilIdle()

        val intent = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertThat(intent.dataString).isEqualTo("https://wa.me/12025550123")
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `Open in app still opens a legacy WhatsApp LID without portal metadata`() = runTest {
        val room = FakeBaseRoom(initialRoomInfo = aRoomInfo(
            isDm = true,
            heroes = listOf(MatrixUser(UserId("@whatsapp_lid-123:example.org"))),
            roomCreators = listOf(UserId("@whatsappbot:example.org")),
        ))

        createEntryPoint().openBridgedConversation(A_SESSION_ID, A_ROOM_ID, room)
        advanceUntilIdle()

        val intent = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertThat(intent.action).isEqualTo("com.whatsapp.Conversation")
        assertThat(intent.getStringExtra("jid")).isEqualTo("123@lid")
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `Open in app uses the same Messenger group in the web fallback`() = runTest {
        val room = FakeBaseRoom(initialRoomInfo = aRoomInfo(roomCreators = listOf(UserId("@facebookbot:example.org"))))
        val client = FakeMatrixClient().apply {
            roomBridgesResult = { listOf(BridgeRoomInfo("facebook", "123456", null, null)) }
        }
        val context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
            override fun startActivity(intent: Intent) {
                if (intent.`package` == "com.facebook.orca") {
                    assertThat(intent.dataString).isEqualTo("fb-messenger://groupthreadfbid/123456")
                    throw ActivityNotFoundException()
                }
                super.startActivity(intent)
            }
        }
        val entryPoint = createEntryPoint(client = client, bridgeContext = context)

        entryPoint.openBridgedConversation(A_SESSION_ID, A_ROOM_ID, room)
        advanceUntilIdle()

        val intent = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertThat(intent.`package`).isNull()
        assertThat(intent.selector?.hasCategory(Intent.CATEGORY_APP_BROWSER)).isTrue()
        assertThat(intent.dataString).isEqualTo("https://www.facebook.com/messages/t/123456/")
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `Open in app never starts a Matrix call when there is no bridge`() = runTest {
        val room = FakeBaseRoom(initialRoomInfo = aRoomInfo())
        val startNativeCall = lambdaRecorder<CallData, Unit> {}
        val entryPoint = createEntryPoint(
            nativeCallEntryPoint = FakeNativeCallEntryPoint(startNativeCall),
            isNativeCallEnabled = true,
        )

        entryPoint.openBridgedConversation(A_SESSION_ID, A_ROOM_ID, room)
        advanceUntilIdle()

        assertThat(shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity).isNull()
        startNativeCall.assertions().isNeverCalled()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `room button opens the bridged Discord DM when it has no calling link`() = runTest {
        val client = FakeMatrixClient().apply {
            givenGetRoomResult(A_ROOM_ID, FakeBaseRoom(initialRoomInfo = aRoomInfo(
                isDm = true,
                roomCreators = listOf(UserId("@discordbot:example.org")),
            )))
            roomBridgesResult = { listOf(discordBridge()) }
        }
        val entryPoint = createEntryPoint(client = client)
        entryPoint.startCallFromRoom(CallData(A_SESSION_ID, A_ROOM_ID, isAudioCall = false))
        advanceUntilIdle()

        val intent = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertThat(intent.`package`).isEqualTo("com.discord")
        assertThat(intent.dataString).isEqualTo("https://discord.com/channels/@me/123456")
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `Google Messages opens the phone number from the bridged contact profile`() = runTest {
        val client = FakeMatrixClient().apply { bridgeUserIdentifiers = listOf("tel:+12025550123") }
        val entryPoint = createEntryPoint(client = client)

        entryPoint.startCallFromRoom(CallData(A_SESSION_ID, A_ROOM_ID, isAudioCall = false), bridgedMessagesRoom())
        advanceUntilIdle()

        val application = shadowOf(RuntimeEnvironment.getApplication())
        val intent = application.nextStartedActivity
        assertThat(intent.action).isEqualTo(Intent.ACTION_SENDTO)
        assertThat(intent.`package`).isEqualTo("com.google.android.apps.messaging")
        assertThat(intent.dataString).isEqualTo("smsto:+12025550123")
        assertThat(application.nextStartedActivity).isNull()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `unavailable Discord app displays an error without querying the contact profile`() = runTest {
        val room = FakeBaseRoom(initialRoomInfo = aRoomInfo(
            isDm = true,
            heroes = listOf(MatrixUser(UserId("@_discord_123:example.org"))),
        ))
        val bridgeClient = FakeMatrixClient().apply { roomBridgesResult = { listOf(discordBridge()) } }
        val client = object : MatrixClient by bridgeClient {
            override suspend fun getBridgeUserIdentifiers(userId: UserId): List<String> = error("Discord handoff does not need a profile lookup")
        }
        val context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
            override fun startActivity(intent: Intent) = throw SecurityException()
        }
        val entryPoint = createEntryPoint(client = client, bridgeContext = context)

        entryPoint.startCallFromRoom(CallData(A_SESSION_ID, A_ROOM_ID, isAudioCall = false), room)
        advanceUntilIdle()

        val application = RuntimeEnvironment.getApplication()
        assertThat(shadowOf(application).nextStartedActivity).isNull()
        assertThat(ShadowToast.getTextOfLatestToast()).isEqualTo(application.getString(R.string.error_open_bridged_conversation))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a Matrix call that starts during a fallback profile lookup takes precedence`() = runTest {
        val identifiers = CompletableDeferred<List<String>>()
        val bridgeClient = FakeMatrixClient()
        val client = object : MatrixClient by bridgeClient {
            override suspend fun getBridgeUserIdentifiers(userId: UserId) = identifiers.await()
        }
        val room = bridgedMessagesRoom()
        val startNativeCall = lambdaRecorder<CallData, Unit> {}
        val entryPoint = createEntryPoint(
            nativeCallEntryPoint = FakeNativeCallEntryPoint(startNativeCall),
            isNativeCallEnabled = true,
            client = client,
        )
        val callData = CallData(A_SESSION_ID, A_ROOM_ID, isAudioCall = true)
        entryPoint.startCallFromRoom(callData, room)
        runCurrent()
        room.givenRoomInfo(room.info().copy(hasRoomCall = true))
        identifiers.complete(listOf("tel:+12025550123"))
        advanceUntilIdle()

        startNativeCall.assertions().isCalledOnce().with(value(callData))
        assertThat(shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity).isNull()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a call for an unavailable room still reaches Element`() = runTest {
        val client = FakeMatrixClient().apply { givenGetRoomResult(A_ROOM_ID, null) }
        val startNativeCall = lambdaRecorder<CallData, Unit> {}
        val entryPoint = createEntryPoint(
            nativeCallEntryPoint = FakeNativeCallEntryPoint(startNativeCall),
            isNativeCallEnabled = true,
            client = client,
        )
        val callData = CallData(A_SESSION_ID, A_ROOM_ID, isAudioCall = true)
        entryPoint.startCallFromRoom(callData)
        advanceUntilIdle()

        startNativeCall.assertions().isCalledOnce().with(value(callData))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `room button preserves an active Element call in a bridged room`() = runTest {
        val client = FakeMatrixClient().apply {
            givenGetRoomResult(A_ROOM_ID, FakeBaseRoom(initialRoomInfo = aRoomInfo(
                hasRoomCall = true,
                roomCreators = listOf(UserId("@telegrambot:example.org")),
            )))
        }
        val startNativeCall = lambdaRecorder<CallData, Unit> {}
        val entryPoint = createEntryPoint(
            nativeCallEntryPoint = FakeNativeCallEntryPoint(startNativeCall),
            isNativeCallEnabled = true,
            client = client,
        )
        val callData = CallData(A_SESSION_ID, A_ROOM_ID, isAudioCall = true)
        entryPoint.startCallFromRoom(callData)
        advanceUntilIdle()

        startNativeCall.assertions().isCalledOnce().with(value(callData))
        assertThat(shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity).isNull()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `rapid taps while loading the bridge open one external activity`() = runTest {
        val metadata = CompletableDeferred<List<BridgeRoomInfo>>()
        val client = FakeMatrixClient().apply { roomBridgesResult = { metadata.await() } }
        val room = bridgedDiscordRoom()
        val entryPoint = createEntryPoint(client = client)

        entryPoint.startCallFromRoom(CallData(A_SESSION_ID, A_ROOM_ID, isAudioCall = true), room)
        runCurrent()
        entryPoint.startCallFromRoom(CallData(A_SESSION_ID, A_ROOM_ID, isAudioCall = false), room)
        runCurrent()
        metadata.complete(listOf(discordBridge()))
        advanceUntilIdle()

        val application = shadowOf(RuntimeEnvironment.getApplication())
        assertThat(application.nextStartedActivity.dataString).isEqualTo("https://discord.com/channels/@me/123456")
        assertThat(application.nextStartedActivity).isNull()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `room button stays in Element if a Matrix call starts during bridge lookup`() = runTest {
        val metadata = CompletableDeferred<List<BridgeRoomInfo>>()
        val client = FakeMatrixClient().apply { roomBridgesResult = { metadata.await() } }
        val room = bridgedDiscordRoom()
        val startNativeCall = lambdaRecorder<CallData, Unit> {}
        val entryPoint = createEntryPoint(
            nativeCallEntryPoint = FakeNativeCallEntryPoint(startNativeCall),
            isNativeCallEnabled = true,
            client = client,
        )
        val callData = CallData(A_SESSION_ID, A_ROOM_ID, isAudioCall = false)
        entryPoint.startCallFromRoom(callData, room)
        runCurrent()
        room.givenRoomInfo(room.info().copy(hasRoomCall = true))
        metadata.complete(listOf(discordBridge()))
        advanceUntilIdle()

        startNativeCall.assertions().isCalledOnce().with(value(callData))
        assertThat(shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity).isNull()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `leaving the room during lookup stops the pending handoff`() = runTest {
        val metadata = CompletableDeferred<List<BridgeRoomInfo>>()
        val client = FakeMatrixClient().apply { roomBridgesResult = { metadata.await() } }
        val room = bridgedDiscordRoom()
        val entryPoint = createEntryPoint(client = client)

        entryPoint.startCallFromRoom(CallData(A_SESSION_ID, A_ROOM_ID, isAudioCall = false), room)
        runCurrent()
        room.givenRoomInfo(room.info().copy(currentUserMembership = CurrentUserMembership.LEFT))
        metadata.complete(listOf(discordBridge()))
        advanceUntilIdle()

        assertThat(shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity).isNull()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `room button skips ambiguous bridge conversations`() = runTest {
        val client = FakeMatrixClient().apply {
            roomBridgesResult = {
                listOf(discordBridge(), BridgeRoomInfo("instagram", "456789", null, null))
            }
        }
        val entryPoint = createEntryPoint(client = client)
        entryPoint.startCallFromRoom(CallData(A_SESSION_ID, A_ROOM_ID, isAudioCall = false), bridgedDiscordRoom())
        advanceUntilIdle()

        assertThat(shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity).isNull()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `failed bridge metadata lookup shows an error without starting a Matrix call`() = runTest {
        val client = FakeMatrixClient().apply { roomBridgesResult = { null } }
        val room = FakeBaseRoom(initialRoomInfo = aRoomInfo(isDm = true, roomCreators = listOf(UserId("@_discord_123:example.org"))))
        val entryPoint = createEntryPoint(client = client)

        entryPoint.startCallFromRoom(CallData(A_SESSION_ID, A_ROOM_ID, isAudioCall = false), room)
        advanceUntilIdle()

        val application = RuntimeEnvironment.getApplication()
        assertThat(shadowOf(application).nextStartedActivity).isNull()
        assertThat(ShadowToast.getTextOfLatestToast()).isEqualTo(application.getString(R.string.error_open_bridged_conversation))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `room button keeps Matrix calling for creator IDs that only resemble bridged contacts`() = runTest {
        val room = FakeBaseRoom(initialRoomInfo = aRoomInfo(roomCreators = listOf(UserId("@signal_alice:example.org"))))
        val startNativeCall = lambdaRecorder<CallData, Unit> {}
        val entryPoint = createEntryPoint(nativeCallEntryPoint = FakeNativeCallEntryPoint(startNativeCall), isNativeCallEnabled = true)
        val callData = CallData(A_SESSION_ID, A_ROOM_ID, isAudioCall = false)

        entryPoint.startCallFromRoom(callData, room)
        advanceUntilIdle()

        startNativeCall.assertions().isCalledOnce().with(value(callData))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `handleIncomingCall - registers the incoming call using ActiveCallManager`() = runTest {
        val registerIncomingCallLambda = lambdaRecorder<CallNotificationData, Unit> {}
        val activeCallManager = FakeActiveCallManager(registerIncomingCallResult = registerIncomingCallLambda)
        val entryPoint = createEntryPoint(activeCallManager = activeCallManager)

        entryPoint.handleIncomingCall(
            callData = CallData(A_SESSION_ID, A_ROOM_ID, isAudioCall = false),
            eventId = AN_EVENT_ID,
            senderId = A_USER_ID_2,
            roomName = "roomName",
            senderName = "senderName",
            avatarUrl = "avatarUrl",
            timestamp = 0,
            expirationTimestamp = 0,
            notificationChannelId = "notificationChannelId",
            textContent = "textContent",
        )

        advanceTimeBy(1.seconds)

        registerIncomingCallLambda.assertions().isCalledOnce()
    }

    private fun TestScope.createEntryPoint(
        activeCallManager: FakeActiveCallManager = FakeActiveCallManager(),
        nativeCallEntryPoint: NativeCallEntryPoint = FakeNativeCallEntryPoint(),
        isNativeCallEnabled: Boolean = false,
        client: MatrixClient = FakeMatrixClient(),
        bridgeContext: Context = InstrumentationRegistry.getInstrumentation().targetContext,
    ) = DefaultElementCallEntryPoint(
        context = InstrumentationRegistry.getInstrumentation().targetContext,
        activeCallManager = activeCallManager,
        nativeCallEntryPoint = nativeCallEntryPoint,
        bridgeCallHandoff = BridgeCallHandoff(
            context = bridgeContext,
            matrixClientProvider = FakeMatrixClientProvider { Result.success(client) },
            currentCallService = FakeCurrentCallService(),
        ),
        featureFlagService = FakeFeatureFlagService(
            initialState = mapOf(FeatureFlags.NativeCall.key to isNativeCallEnabled),
        ),
        appCoroutineScope = this,
    )

    private fun discordBridge() = BridgeRoomInfo("discordgo", "123456", null, "https://discord.com/channels/@me/123456")

    private fun bridgedDiscordRoom() = FakeBaseRoom(
        initialRoomInfo = aRoomInfo(isDm = true, roomCreators = listOf(UserId("@discordbot:example.org"))),
    )

    private fun bridgedMessagesRoom() = FakeBaseRoom(initialRoomInfo = aRoomInfo(
        isDm = true,
        roomCreators = listOf(UserId("@gmessagesbot:example.org")),
        heroes = listOf(MatrixUser(UserId("@_gmessages_contact:example.org"))),
    ))
}
