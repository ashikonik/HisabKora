package com.hisabkora.app.data.backup

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DriveAppDataClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: DriveAppDataClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val baseUrl = server.url("/").toString().trimEnd('/')
        client = DriveAppDataClient(
            httpClient = OkHttpClient.Builder().build(),
            apiBaseUrl = baseUrl,
            tokenUrl = "$baseUrl/oauth/token",
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `lists, creates, updates, and downloads encrypted backup in appDataFolder`() = runTest {
        val bearerFixture = "drive-bearer-sample-xyz"

        // 1. List latest backup
        server.enqueue(
            MockResponse().setBody(
                """{"files":[{"id":"file-1","name":"hisabkora-backup.hkbak","modifiedTime":"2026-02-15T10:00:00Z","size":"412"}]}""",
            ),
        )
        val listed = client.listLatestBackup(bearerFixture).getOrThrow()
        assertNotNull(listed)
        assertEquals("file-1", listed!!.id)
        val listReq = server.takeRequest()
        assertTrue(listReq.path!!.contains("spaces=appDataFolder"))
        assertEquals("Bearer $bearerFixture", listReq.getHeader("Authorization"))

        // 2. Upload new multipart backup
        val sampleArchive = "encrypted-archive-bytes".toByteArray()
        server.enqueue(
            MockResponse().setBody("""{"id":"file-2","name":"hisabkora-backup.hkbak"}"""),
        )
        val created = client.uploadOrUpdateBackup(bearerFixture, sampleArchive, existingFileId = null).getOrThrow()
        assertEquals("file-2", created.id)
        val uploadReq = server.takeRequest()
        assertEquals("POST", uploadReq.method)
        assertTrue(uploadReq.path!!.startsWith("/upload/drive/v3/files?uploadType=multipart"))
        val uploadBody = uploadReq.body.readUtf8()
        assertTrue(uploadBody.contains("appDataFolder"))
        assertTrue(uploadBody.contains("encrypted-archive-bytes"))

        // 3. Patch existing backup (in-place WhatsApp style)
        server.enqueue(
            MockResponse().setBody("""{"id":"file-2","name":"hisabkora-backup.hkbak"}"""),
        )
        client.uploadOrUpdateBackup(bearerFixture, sampleArchive, existingFileId = "file-2").getOrThrow()
        val patchReq = server.takeRequest()
        assertEquals("PATCH", patchReq.method)
        assertTrue(patchReq.path!!.startsWith("/upload/drive/v3/files/file-2?uploadType=multipart"))

        // 4. Download raw bytes
        server.enqueue(MockResponse().setBody("encrypted-archive-bytes"))
        val downloaded = client.downloadBackup(bearerFixture, "file-2").getOrThrow()
        assertArrayEquals(sampleArchive, downloaded)
        val dlReq = server.takeRequest()
        assertEquals("/drive/v3/files/file-2?alt=media", dlReq.path)
    }

    @Test
    fun `exchanges PKCE authorization code and refreshes OAuth tokens`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"access_token":"acc-111","expires_in":3600,"refresh_token":"ref-222","token_type":"Bearer"}""",
            ),
        )
        val authRes = client.exchangeAuthorizationCode(
            clientId = "client-123.apps.googleusercontent.com",
            code = "auth-code-99",
            codeVerifier = "verifier-88",
            redirectUri = "com.hisabkora.app:/oauth2redirect",
        ).getOrThrow()
        assertEquals("acc-111", authRes.accessToken)
        assertEquals("ref-222", authRes.refreshToken)

        server.enqueue(
            MockResponse().setBody(
                """{"access_token":"acc-333","expires_in":3600,"token_type":"Bearer"}""",
            ),
        )
        val refRes = client.refreshAccessToken(
            clientId = "client-123.apps.googleusercontent.com",
            refreshToken = "ref-222",
        ).getOrThrow()
        assertEquals("acc-333", refRes.accessToken)
    }
}
