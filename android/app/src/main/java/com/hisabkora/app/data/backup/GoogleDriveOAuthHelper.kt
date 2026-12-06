package com.hisabkora.app.data.backup

import android.net.Uri
import com.hisabkora.app.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@Singleton
class OAuthPendingCodeStore @Inject constructor() {

    private val _pendingCode = MutableStateFlow<String?>(null)
    val pendingCode: StateFlow<String?> = _pendingCode.asStateFlow()

    private val _pendingPkce = MutableStateFlow<GoogleDriveOAuthHelper.PkceRequest?>(null)
    val pendingPkce: StateFlow<GoogleDriveOAuthHelper.PkceRequest?> = _pendingPkce.asStateFlow()

    fun setPendingPkce(request: GoogleDriveOAuthHelper.PkceRequest?) {
        _pendingPkce.value = request
    }

    fun getPendingPkce(): GoogleDriveOAuthHelper.PkceRequest? = _pendingPkce.value

    fun clearPendingPkce() {
        _pendingPkce.value = null
    }

    fun submitRedirectUri(uri: Uri?) {
        val code = uri?.getQueryParameter("code")?.takeIf { it.isNotBlank() } ?: return
        _pendingCode.value = code
    }

    fun consumeCode(): String? {
        val code = _pendingCode.value
        _pendingCode.value = null
        return code
    }
}

@OptIn(ExperimentalEncodingApi::class)
object GoogleDriveOAuthHelper {

    data class PkceRequest(
        val authUrl: String,
        val codeVerifier: String,
        val redirectUri: String,
    )

    fun defaultRedirectUri(packageName: String = BuildConfig.APPLICATION_ID): String =
        "$packageName:/oauth2redirect"

    fun buildAuthorizationRequest(
        clientId: String = BuildConfig.GOOGLE_DRIVE_CLIENT_ID,
        packageName: String = BuildConfig.APPLICATION_ID,
    ): PkceRequest {
        val verifierBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val verifier = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(verifierBytes)
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        val challenge = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(digest)
        val redirectUri = defaultRedirectUri(packageName)

        val authUrl = Uri.parse("https://accounts.google.com/o/oauth2/v2/auth").buildUpon()
            .appendQueryParameter("client_id", clientId.trim())
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", DriveAppDataClient.DRIVE_APPDATA_SCOPE)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("access_type", "offline")
            .appendQueryParameter("prompt", "consent")
            .build()
            .toString()

        return PkceRequest(
            authUrl = authUrl,
            codeVerifier = verifier,
            redirectUri = redirectUri,
        )
    }
}
