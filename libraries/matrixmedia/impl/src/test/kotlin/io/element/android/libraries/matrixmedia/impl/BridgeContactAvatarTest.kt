/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrixmedia.impl

import android.Manifest
import android.content.ContentResolver
import android.content.ContextWrapper
import android.database.MatrixCursor
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.PhoneLookup
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.designsystem.components.avatar.anAvatarData
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.user.BridgeUserProfile
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

class BridgeContactAvatarTest : RobolectricTest() {
    private val application get() = RuntimeEnvironment.getApplication()
    private val contentResolver = mockk<ContentResolver>()
    private val contacts = DeviceContactPhotos(object : ContextWrapper(application) {
        override fun getContentResolver() = this@BridgeContactAvatarTest.contentResolver
    })

    private val matrixClient = mockk<MatrixClient> {
        every { sessionId } returns A_SESSION_ID
    }

    @Before
    fun grantPermission() {
        shadowOf(application).grantPermissions(Manifest.permission.READ_CONTACTS)
    }

    @Test
    fun `a WhatsApp legacy ghost resolves to the exact phone and rejects suffix matches`() = runTest {
        val user = UserId("@whatsapp_442079460001:example.org")
        coEvery { matrixClient.getBridgeUserProfile(user) } returns null
        phoneResults(
            arrayOf(1L, "content://wrong", "+1 207 946 0001", "+12079460001"),
            arrayOf(2L, "content://correct", "020 7946 0001", PHONE),
        )

        val avatar = anAvatarData(id = user.value)
        assertThat(BridgeContactAvatarResolver(matrixClient, contacts).resolve(avatar)).isEqualTo("content://correct")
    }

    @Test
    fun `room avatar uses its direct bridge contact and exact email`() = runTest {
        val room = RoomId("!portal:example.org")
        val user = UserId("@custombridge_t1-u2:example.org")
        val directInfo = aRoomInfo(id = room, isDm = true, avatarUrl = null, heroes = listOf(MatrixUser(userId = user)))
        coEvery { matrixClient.getRoomInfo(room) } returnsMany listOf(Result.success(directInfo), Result.success(directInfo.copy(isDm = false)))
        coEvery { matrixClient.getBridgeUserProfile(user) } returns BridgeUserProfile(null, listOf("mailto:$ADDRESS"))
        emailResults(arrayOf(1L, "content://correct", ADDRESS))
        val resolver = BridgeContactAvatarResolver(matrixClient, contacts)
        val data = anAvatarData(id = room.value)

        assertThat(resolver.resolve(data)).isEqualTo("content://correct")
        assertThat(resolver.resolve(data)).isNull()
    }

    @Test
    fun `bridge photo takes priority over local Contacts`() = runTest {
        val user = UserId("@whatsapp_lid-1234567:example.org")
        coEvery { matrixClient.getBridgeUserProfile(user) } returns BridgeUserProfile("mxc://example.org/profile", listOf("tel:$PHONE"))
        val resolver = BridgeContactAvatarResolver(matrixClient, contacts)

        assertThat(resolver.resolve(anAvatarData(id = user.value, url = "mxc://example.org/room"))).isNull()
        coVerify(exactly = 0) { matrixClient.getBridgeUserProfile(user) }
        assertThat(resolver.resolve(anAvatarData(id = user.value))).isEqualTo("mxc://example.org/profile")
        verify(exactly = 0) { contentResolver.query(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `opaque bridge ids and display names do not identify a contact`() = runTest {
        val users = listOf(UserId("@whatsapp_lid-442079460001:example.org"), UserId("@telegram_442079460001:example.org"))
        coEvery { matrixClient.getBridgeUserProfile(any()) } returns BridgeUserProfile(null, emptyList())
        val resolver = BridgeContactAvatarResolver(matrixClient, contacts)

        users.forEach { user ->
            assertThat(resolver.resolve(anAvatarData(id = user.value, name = PHONE))).isNull()
        }
        verify(exactly = 0) { contentResolver.query(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a WhatsApp LID uses its published phone and email when both match one contact`() = runTest {
        val user = UserId("@whatsapp_lid-1234567:example.org")
        coEvery { matrixClient.getBridgeUserProfile(user) } returns BridgeUserProfile(null, listOf("tel:$PHONE", "email:$ADDRESS"))
        phoneResults(arrayOf(1L, "content://correct", PHONE, PHONE))
        emailResults(arrayOf(1L, "content://correct", ADDRESS))

        assertThat(BridgeContactAvatarResolver(matrixClient, contacts).resolve(anAvatarData(id = user.value))).isEqualTo("content://correct")
    }

    @Test
    fun `conflicting exact identifiers and revoked permission keep initials`() = runTest {
        val user = UserId("@whatsapp_lid-1234567:example.org")
        coEvery { matrixClient.getBridgeUserProfile(user) } returns BridgeUserProfile(null, listOf("tel:$PHONE", "email:$ADDRESS"))
        phoneResults(arrayOf(1L, "content://first", PHONE, PHONE))
        emailResults(arrayOf(2L, "content://second", ADDRESS))
        val resolver = BridgeContactAvatarResolver(matrixClient, contacts)
        val avatar = anAvatarData(id = user.value)

        assertThat(resolver.resolve(avatar)).isNull()
        shadowOf(application).denyPermissions(Manifest.permission.READ_CONTACTS)
        assertThat(resolver.resolve(avatar)).isNull()
        verify(exactly = 2) { contentResolver.query(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a national normalized lookup value still matches a stored international number`() = runTest {
        val user = UserId("@whatsapp_442079460001:example.org")
        coEvery { matrixClient.getBridgeUserProfile(user) } returns null
        phoneResults(arrayOf(1L, "content://correct", "+44 20 7946 0001", "2079460001"))

        assertThat(BridgeContactAvatarResolver(matrixClient, contacts).resolve(anAvatarData(id = user.value))).isEqualTo("content://correct")
    }

    @Test
    fun `a provider failure on another identifier does not assume the first match is unique`() = runTest {
        val user = UserId("@whatsapp_lid-1234567:example.org")
        coEvery { matrixClient.getBridgeUserProfile(user) } returns BridgeUserProfile(null, listOf("tel:$PHONE", "email:$ADDRESS"))
        phoneResults(arrayOf(1L, "content://first", PHONE, PHONE))
        val emailUri = Email.CONTENT_LOOKUP_URI.buildUpon().appendPath(ADDRESS).build()
        every { contentResolver.query(emailUri, any(), null, null, null, any()) } returns null

        assertThat(BridgeContactAvatarResolver(matrixClient, contacts).resolve(anAvatarData(id = user.value))).isNull()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `cancelling the first profile lookup lets a waiting avatar retry`() = runTest {
        val user = UserId("@whatsapp_lid-1234567:example.org")
        val response = CompletableDeferred<BridgeUserProfile>()
        coEvery { matrixClient.getBridgeUserProfile(user) } coAnswers { response.await() }
        phoneResults(arrayOf(1L, "content://correct", PHONE, PHONE))
        val resolver = BridgeContactAvatarResolver(matrixClient, contacts)
        val avatar = anAvatarData(id = user.value)

        val first = async { resolver.resolve(avatar) }
        val waiting = async { resolver.resolve(avatar) }
        runCurrent()
        coVerify(exactly = 1) { matrixClient.getBridgeUserProfile(user) }

        first.cancelAndJoin()
        response.complete(BridgeUserProfile(null, listOf("tel:$PHONE")))
        assertThat(waiting.await()).isEqualTo("content://correct")
        coVerify(exactly = 2) { matrixClient.getBridgeUserProfile(user) }

        assertThat(resolver.resolve(avatar)).isEqualTo("content://correct")
        coVerify(exactly = 2) { matrixClient.getBridgeUserProfile(user) }
    }

    private fun phoneResults(vararg rows: Array<Any>) {
        val uri = PhoneLookup.CONTENT_FILTER_URI.buildUpon().appendPath(PHONE).build()
        every { contentResolver.query(uri, any(), null, null, null, any()) } answers {
            MatrixCursor(secondArg<Array<String>>()).apply { rows.forEach(::addRow) }
        }
    }

    private fun emailResults(vararg rows: Array<Any>) {
        val uri = Email.CONTENT_LOOKUP_URI.buildUpon().appendPath(ADDRESS).build()
        every { contentResolver.query(uri, any(), null, null, null, any()) } answers {
            MatrixCursor(secondArg<Array<String>>()).apply { rows.forEach(::addRow) }
        }
    }

    companion object {
        private const val PHONE = "+442079460001"
        private const val ADDRESS = "alice@example.org"
    }
}
