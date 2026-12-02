package com.hisabkora.app.data.network

import com.hisabkora.app.data.auth.AuthTokenRepository
import com.hisabkora.app.data.auth.Credentials
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * The interceptor decides which requests carry a bearer token.
 *
 * The rule is narrow on purpose: only the transaction routes are protected.
 * The auth routes establish the token and the health probe has to answer
 * for a device that has not signed in yet — decorating either would either
 * leak a stale token or break the login flow.
 *
 * This test exists because the interceptor used to depend on the concrete
 * encrypted store rather than on the [AuthTokenRepository] seam, which
 * made it untestable here and forced a duplicate copy of it into another
 * test file. Depending on the interface is what lets this run without an
 * Android Keystore.
 */
class AuthInterceptorTest {

    private lateinit var server: MockWebServer
    private lateinit var tokens: FakeTokens
    private lateinit var client: OkHttpClient

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        tokens = FakeTokens(currentToken = "t-abc")
        client = OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor(tokens))
            .build()
    }

    @After
    fun tearDown() = server.shutdown()

    private fun get(path: String) {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        client.newCall(Request.Builder().url(server.url(path)).build()).execute().close()
    }

    @Test
    fun `the sync route carries the bearer token`() {
        get("/api/v1/transactions/sync")
        assertEquals("Bearer t-abc", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun `the transactions route carries the bearer token`() {
        get("/api/v1/transactions")
        assertEquals("Bearer t-abc", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun `the login route carries no token`() {
        get("/api/v1/auth/login")
        assertNull(server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun `the register route carries no token`() {
        get("/api/v1/auth/register")
        assertNull(server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun `the health route carries no token`() {
        get("/api/v1/health")
        assertNull(server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun `no token means no header at all`() {
        tokens.currentToken = null
        get("/api/v1/transactions/sync")
        assertNull(server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun `a token added after the client was built is picked up`() {
        // The interceptor reads the token per request, not once at
        // construction — signing in after the client exists must work.
        tokens.currentToken = null
        get("/api/v1/transactions/sync")
        assertNull(server.takeRequest().getHeader("Authorization"))

        tokens.currentToken = "t-later"
        get("/api/v1/transactions/sync")
        assertEquals("Bearer t-later", server.takeRequest().getHeader("Authorization"))
    }

    /** In-memory stand-in for the encrypted store. */
    private class FakeTokens(
        var currentToken: String? = null,
        private val userId: String? = "user-1",
        private val email: String? = "a@b.com",
    ) : AuthTokenRepository {
        override fun getToken(): String? = currentToken
        override fun getUserId(): String? = userId
        override fun getEmail(): String? = email
        override fun set(token: String, userId: String, email: String) {
            currentToken = token
        }

        override fun clear() {
            currentToken = null
        }

        override fun observeCredentials(): Flow<Credentials?> = flowOf(currentCredentials())

        private fun currentCredentials(): Credentials? {
            val t = currentToken ?: return null
            val u = userId ?: return null
            val e = email ?: return null
            return Credentials(token = t, userId = u, email = e)
        }
    }
}
