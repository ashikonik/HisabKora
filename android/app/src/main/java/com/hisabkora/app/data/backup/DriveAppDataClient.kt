package com.hisabkora.app.data.backup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.util.UUID

@Serializable
data class DriveBackupFile(
    val id: String,
    val name: String,
    val modifiedTime: String? = null,
    val size: String? = null,
)

@Serializable
private data class DriveFileListResponse(
    val files: List<DriveBackupFile> = emptyList(),
)

@Serializable
data class GoogleOAuthTokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("expires_in") val expiresInSeconds: Long = 3600L,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("token_type") val tokenType: String = "Bearer",
)

/**
 * Pure OkHttp client for Google Drive REST v3 (`appDataFolder`) and OAuth 2.0
 * PKCE token exchange — avoids pulling Google Play Services / Drive SDKs.
 */
class DriveAppDataClient(
    private val httpClient: OkHttpClient = OkHttpClient(),
    private val apiBaseUrl: String = DEFAULT_DRIVE_API_BASE,
    private val tokenUrl: String = DEFAULT_TOKEN_ENDPOINT,
) {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun exchangeAuthorizationCode(
        clientId: String,
        code: String,
        codeVerifier: String,
        redirectUri: String,
    ): Result<GoogleOAuthTokenResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val form = FormBody.Builder()
                .add("client_id", clientId)
                .add("code", code)
                .add("code_verifier", codeVerifier)
                .add("redirect_uri", redirectUri)
                .add("grant_type", "authorization_code")
                .build()

            val req = Request.Builder().url(tokenUrl).post(form).build()
            httpClient.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                check(res.isSuccessful) { "OAuth token exchange failed (${res.code}): $body" }
                json.decodeFromString(GoogleOAuthTokenResponse.serializer(), body)
            }
        }
    }

    suspend fun refreshAccessToken(
        clientId: String,
        refreshToken: String,
    ): Result<GoogleOAuthTokenResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val form = FormBody.Builder()
                .add("client_id", clientId)
                .add("refresh_token", refreshToken)
                .add("grant_type", "refresh_token")
                .build()

            val req = Request.Builder().url(tokenUrl).post(form).build()
            httpClient.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                check(res.isSuccessful) { "OAuth token refresh failed (${res.code}): $body" }
                json.decodeFromString(GoogleOAuthTokenResponse.serializer(), body)
            }
        }
    }

    suspend fun listLatestBackup(accessToken: String): Result<DriveBackupFile?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "${apiBaseUrl.trimEnd('/')}/drive/v3/files" +
                    "?spaces=appDataFolder" +
                    "&q=name%3D%27${BACKUP_FILENAME}%27+and+trashed%3Dfalse" +
                    "&fields=files(id,name,modifiedTime,size)" +
                    "&orderBy=modifiedTime+desc"
                val req = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()

                httpClient.newCall(req).execute().use { res ->
                    val body = res.body?.string().orEmpty()
                    check(res.isSuccessful) { "Drive list failed (${res.code}): $body" }
                    val parsed = json.decodeFromString(DriveFileListResponse.serializer(), body)
                    parsed.files.firstOrNull()
                }
            }
        }

    suspend fun uploadOrUpdateBackup(
        accessToken: String,
        archiveBytes: ByteArray,
        existingFileId: String? = null,
    ): Result<DriveBackupFile> = withContext(Dispatchers.IO) {
        runCatching {
            val boundary = "hisabkora_${UUID.randomUUID()}"
            val metadataJson = if (existingFileId == null) {
                """{"name":"$BACKUP_FILENAME","parents":["appDataFolder"],"mimeType":"application/octet-stream"}"""
            } else {
                """{"name":"$BACKUP_FILENAME","mimeType":"application/octet-stream"}"""
            }

            val payload = ByteArrayOutputStream().apply {
                write("--$boundary\r\n".toByteArray())
                write("Content-Type: application/json; charset=UTF-8\r\n\r\n".toByteArray())
                write(metadataJson.toByteArray(Charsets.UTF_8))
                write("\r\n--$boundary\r\n".toByteArray())
                write("Content-Type: application/octet-stream\r\n\r\n".toByteArray())
                write(archiveBytes)
                write("\r\n--$boundary--\r\n".toByteArray())
            }.toByteArray()

            val body = payload.toRequestBody("multipart/related; boundary=$boundary".toMediaType())
            val base = apiBaseUrl.trimEnd('/')
            val builder = Request.Builder().header("Authorization", "Bearer $accessToken")
            val req = if (existingFileId == null) {
                builder.url("$base/upload/drive/v3/files?uploadType=multipart").post(body).build()
            } else {
                builder.url("$base/upload/drive/v3/files/$existingFileId?uploadType=multipart").patch(body).build()
            }

            httpClient.newCall(req).execute().use { res ->
                val resBody = res.body?.string().orEmpty()
                check(res.isSuccessful) { "Drive upload failed (${res.code}): $resBody" }
                json.decodeFromString(DriveBackupFile.serializer(), resBody)
            }
        }
    }

    suspend fun downloadBackup(
        accessToken: String,
        fileId: String,
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val base = apiBaseUrl.trimEnd('/')
            val req = Request.Builder()
                .url("$base/drive/v3/files/$fileId?alt=media")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            httpClient.newCall(req).execute().use { res ->
                check(res.isSuccessful) { "Drive download failed (${res.code})" }
                res.body?.bytes() ?: ByteArray(0)
            }
        }
    }

    companion object {
        const val BACKUP_FILENAME = "hisabkora-backup.hkbak"
        const val DRIVE_APPDATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
        private const val DEFAULT_DRIVE_API_BASE = "https://www.googleapis.com"
        private const val DEFAULT_TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
    }
}
