package com.hisabkora.app.data.network

import com.hisabkora.app.data.auth.AuthTokenRepository
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject

/**
 * Adds `Authorization: Bearer <token>` to every request whose path falls
 * under `/api/v1/transactions…`. The `/api/v1/auth/` and `/api/v1/health`
 * paths are deliberately *not* decorated — the auth routes establish the
 * token, and the health probe must succeed for an unauthenticated device
 * to log in.
 *
 * If there is no token, the call is forwarded unchanged — the backend
 * will return 401 and the worker / VM will resolve it as `SignedOut`.
 *
 * The dependency is [AuthTokenRepository], the interface, rather than the
 * concrete [com.hisabkora.app.data.auth.AuthTokenStore]. The interface is
 * the seam the app programs against, and it is what makes this class
 * testable: Robolectric cannot reliably boot an Android Keystore, so a
 * test needs an in-memory stand-in rather than the real encrypted store.
 */
class AuthInterceptor @Inject constructor(
    private val tokens: AuthTokenRepository,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val path = original.url.encodedPath
        val needsAuth = path.startsWith(AUTH_PREFIX)
        if (!needsAuth) return chain.proceed(original)

        val token = tokens.getToken() ?: return chain.proceed(original)
        val authed = original.newBuilder()
            .header("Authorization", "Bearer $token")
            .build()
        return chain.proceed(authed)
    }

    private companion object {
        // Mirrors `backend/src/routes/transactions.ts`'s JWT-protected routes.
        const val AUTH_PREFIX = "/api/v1/transactions"
    }
}
