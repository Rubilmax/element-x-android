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
import android.database.ContentObserver
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.PhoneLookup
import coil3.ImageLoader
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.transformations
import coil3.transform.CircleCropTransformation
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.anAvatarData
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.user.BridgeUserProfile
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.media.FakeMatrixMediaLoader
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

class BridgeContactAvatarTest : RobolectricTest() {
    private val application get() = RuntimeEnvironment.getApplication()
    private val contentResolver = mockk<ContentResolver>()
    private val contentObserver = slot<ContentObserver>()
    private val contacts = DeviceContactPhotos(object : ContextWrapper(application) {
        override fun getContentResolver() = this@BridgeContactAvatarTest.contentResolver
    })

    private val matrixClient = mockk<MatrixClient> {
        every { sessionId } returns A_SESSION_ID
        every { isShuttingDown } returns false
    }

    @get:Rule val temporaryFolder = TemporaryFolder()

    @Before
    fun grantPermission() {
        shadowOf(application).grantPermissions(Manifest.permission.READ_CONTACTS)
        justRun { contentResolver.registerContentObserver(ContactsContract.AUTHORITY_URI, true, capture(contentObserver)) }
        justRun { contentResolver.unregisterContentObserver(any()) }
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
        assertThat(BridgeContactAvatarResolver(matrixClient, contacts).resolveUrl(avatar)).isEqualTo("content://correct")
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

        assertThat(resolver.resolveUrl(data)).isEqualTo("content://correct")
        assertThat(resolver.resolveUrl(data)).isNull()
    }

    @Test
    fun `bridge photo takes priority over local Contacts`() = runTest {
        val user = UserId("@whatsapp_lid-1234567:example.org")
        coEvery { matrixClient.getBridgeUserProfile(user) } returns BridgeUserProfile("mxc://example.org/profile", listOf("tel:$PHONE"))
        val resolver = BridgeContactAvatarResolver(matrixClient, contacts)

        assertThat(resolver.resolveUrl(anAvatarData(id = user.value, url = "mxc://example.org/room"))).isNull()
        coVerify(exactly = 0) { matrixClient.getBridgeUserProfile(user) }
        assertThat(resolver.resolveUrl(anAvatarData(id = user.value))).isEqualTo("mxc://example.org/profile")
        verify(exactly = 0) { contentResolver.query(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `opaque bridge ids and display names do not identify a contact`() = runTest {
        val users = listOf(UserId("@whatsapp_lid-442079460001:example.org"), UserId("@telegram_442079460001:example.org"))
        coEvery { matrixClient.getBridgeUserProfile(any()) } returns BridgeUserProfile(null, emptyList())
        val resolver = BridgeContactAvatarResolver(matrixClient, contacts)

        users.forEach { user ->
            assertThat(resolver.resolveUrl(anAvatarData(id = user.value, name = PHONE))).isNull()
        }
        verify(exactly = 0) { contentResolver.query(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a WhatsApp LID uses its published phone and email when both match one contact`() = runTest {
        val user = UserId("@whatsapp_lid-1234567:example.org")
        coEvery { matrixClient.getBridgeUserProfile(user) } returns BridgeUserProfile(null, listOf("tel:$PHONE", "email:$ADDRESS"))
        phoneResults(arrayOf(1L, "content://correct", PHONE, PHONE))
        emailResults(arrayOf(1L, "content://correct", ADDRESS))

        assertThat(BridgeContactAvatarResolver(matrixClient, contacts).resolveUrl(anAvatarData(id = user.value))).isEqualTo("content://correct")
    }

    @Test
    fun `conflicting exact identifiers and revoked permission keep initials`() = runTest {
        val user = UserId("@whatsapp_lid-1234567:example.org")
        coEvery { matrixClient.getBridgeUserProfile(user) } returns BridgeUserProfile(null, listOf("tel:$PHONE", "email:$ADDRESS"))
        phoneResults(arrayOf(1L, "content://first", PHONE, PHONE))
        emailResults(arrayOf(2L, "content://second", ADDRESS))
        val resolver = BridgeContactAvatarResolver(matrixClient, contacts)
        val avatar = anAvatarData(id = user.value)

        assertThat(resolver.resolveUrl(avatar)).isNull()
        shadowOf(application).denyPermissions(Manifest.permission.READ_CONTACTS)
        assertThat(resolver.resolveUrl(avatar)).isNull()
        verify(exactly = 2) { contentResolver.query(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a national normalized lookup value still matches a stored international number`() = runTest {
        val user = UserId("@whatsapp_442079460001:example.org")
        coEvery { matrixClient.getBridgeUserProfile(user) } returns null
        phoneResults(arrayOf(1L, "content://correct", "+44 20 7946 0001", "2079460001"))

        assertThat(BridgeContactAvatarResolver(matrixClient, contacts).resolveUrl(anAvatarData(id = user.value))).isEqualTo("content://correct")
    }

    @Test
    fun `a provider failure on another identifier does not assume the first match is unique`() = runTest {
        val user = UserId("@whatsapp_lid-1234567:example.org")
        coEvery { matrixClient.getBridgeUserProfile(user) } returns BridgeUserProfile(null, listOf("tel:$PHONE", "email:$ADDRESS"))
        phoneResults(arrayOf(1L, "content://first", PHONE, PHONE))
        val emailUri = Email.CONTENT_LOOKUP_URI.buildUpon().appendPath(ADDRESS).build()
        every { contentResolver.query(emailUri, any(), null, null, null, any()) } returns null

        assertThat(BridgeContactAvatarResolver(matrixClient, contacts).resolveUrl(anAvatarData(id = user.value))).isNull()
    }

    @Test
    fun `room rows read receipts and notifications share the cached picture until the contact changes`() = runTest {
        val user = UserId("@whatsapp_442079460001:example.org")
        coEvery { matrixClient.getBridgeUserProfile(user) } returns null
        phoneResults(arrayOf(1L, "content://contacts/photo", PHONE, PHONE))
        val photo = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888).asImage()
        var photoLoads = 0
        val resolver = BridgeContactAvatarResolver(matrixClient, contacts)
        val loader = ImageLoader.Builder(application)
            .components {
                add(AvatarDataKeyer())
                add(AvatarDataFetcherFactory(FakeMatrixMediaLoader(), resolver))
                add(Fetcher.Factory<Uri> { uri, _, _ ->
                    if (uri.toString() == "content://contacts/photo") {
                        Fetcher {
                            photoLoads++
                            ImageFetchResult(photo, false, DataSource.DISK)
                        }
                    } else {
                        null
                    }
                })
            }
            .build()
        try {
            val request = ImageRequest.Builder(application).data(anAvatarData(id = user.value, url = " ")).build()
            val photoResult = loader.execute(request) as SuccessResult
            assertThat(photoResult.image).isSameInstanceAs(photo)
            assertThat(photoResult.memoryCacheKey).isNull()
            val readReceipt = request.newBuilder()
                .data(anAvatarData(id = user.value, size = AvatarSize.TimelineReadReceipt))
                .size(32)
                .build()
            assertThat(loader.execute(readReceipt).image).isSameInstanceAs(photo)

            val notification = request.newBuilder()
                .data(anAvatarData(id = user.value, size = AvatarSize.UserHeader))
                .size(240)
                .transformations(CircleCropTransformation())
                .build()
            assertThat(loader.execute(notification)).isInstanceOf(SuccessResult::class.java)
            assertThat(photoLoads).isEqualTo(1)
            verify(exactly = 1) { contentResolver.query(any(), any(), any(), any(), any(), any()) }

            // Editing a Contacts photo can keep the same URI.
            contentObserver.captured.onChange(false)
            assertThat(loader.execute(request)).isInstanceOf(SuccessResult::class.java)
            assertThat(photoLoads).isEqualTo(2)
            verify(exactly = 2) { contentResolver.query(any(), any(), any(), any(), any(), any()) }

            shadowOf(application).denyPermissions(Manifest.permission.READ_CONTACTS)
            assertThat(loader.execute(request)).isInstanceOf(ErrorResult::class.java)
        } finally {
            loader.shutdown()
        }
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

        val first = async { resolver.resolveUrl(avatar) }
        val waiting = async { resolver.resolveUrl(avatar) }
        runCurrent()
        coVerify(exactly = 1) { matrixClient.getBridgeUserProfile(user) }

        first.cancelAndJoin()
        response.complete(BridgeUserProfile(null, listOf("tel:$PHONE")))
        assertThat(waiting.await()).isEqualTo("content://correct")
        coVerify(exactly = 2) { matrixClient.getBridgeUserProfile(user) }

        assertThat(resolver.resolveUrl(avatar)).isEqualTo("content://correct")
        coVerify(exactly = 2) { matrixClient.getBridgeUserProfile(user) }
    }

    @Test
    fun `a cold loader reuses saved bridge identifiers and verifies the current contact photo`() = runTest {
        val user = UserId("@whatsapp_lid-1234567:example.org")
        val cacheDirectory = temporaryFolder.newFolder()
        val avatar = anAvatarData(id = user.value)
        coEvery { matrixClient.getBridgeUserProfile(user) } returns BridgeUserProfile(null, listOf("tel:$PHONE"))
        phoneResults(arrayOf(1L, "content://old", PHONE, PHONE))

        val firstCache = BridgeAvatarProfileCache(cacheDirectory)
        assertThat(BridgeContactAvatarResolver(matrixClient, contacts, firstCache).resolveUrl(avatar)).isEqualTo("content://old")

        val coldContacts = DeviceContactPhotos(object : ContextWrapper(application) {
            override fun getContentResolver() = this@BridgeContactAvatarTest.contentResolver
        })
        val coldCache = BridgeAvatarProfileCache(cacheDirectory)
        phoneResults(arrayOf(1L, "content://new", PHONE, PHONE))
        assertThat(BridgeContactAvatarResolver(matrixClient, coldContacts, coldCache).resolveUrl(avatar)).isEqualTo("content://new")
        coVerify(exactly = 1) { matrixClient.getBridgeUserProfile(user) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a stale saved profile serves its photo while the bridge refresh runs`() = runTest {
        val user = UserId("@whatsapp_lid-1234567:example.org")
        var now = 1_000L
        val cache = BridgeAvatarProfileCache(temporaryFolder.newFolder()) { now }
        cache.put(user, BridgeUserProfile(null, listOf("tel:$PHONE")))
        now += 360_000
        val refreshedProfile = CompletableDeferred<BridgeUserProfile>()
        coEvery { matrixClient.getBridgeUserProfile(user) } coAnswers { refreshedProfile.await() }
        phoneResults(arrayOf(1L, "content://cached", PHONE, PHONE))
        val resolver = BridgeContactAvatarResolver(matrixClient, contacts, cache, backgroundScope)
        val avatar = anAvatarData(id = user.value)

        assertThat(resolver.resolveUrl(avatar)).isEqualTo("content://cached")
        runCurrent()
        coVerify(exactly = 1) { matrixClient.getBridgeUserProfile(user) }
        assertThat(resolver.resolveUrl(avatar)).isEqualTo("content://cached")

        refreshedProfile.complete(BridgeUserProfile("mxc://example.org/refreshed", emptyList()))
        runCurrent()
        assertThat(resolver.resolveUrl(avatar)).isEqualTo("mxc://example.org/refreshed")
        assertThat(cache.get(user)?.needsRefresh).isFalse()
    }

    @Test
    fun `bridge identifiers expire from the disk cache after a day`() {
        val user = UserId("@telegram_123:example.org")
        val cacheDirectory = temporaryFolder.newFolder()
        val storedAt = 1_000L
        BridgeAvatarProfileCache(cacheDirectory) { storedAt }.put(user, BridgeUserProfile(null, listOf("tel:$PHONE")))

        val cache = BridgeAvatarProfileCache(cacheDirectory) { storedAt + 86_400_000 }
        assertThat(cache.get(user)).isNull()
    }

    private suspend fun BridgeContactAvatarResolver.resolveUrl(data: AvatarData): String? {
        return when (val result = resolve(data)) {
            is BridgeContactAvatarResolver.Avatar.Contact -> result.photo.uri
            is BridgeContactAvatarResolver.Avatar.Remote -> result.url
            null -> null
        }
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
