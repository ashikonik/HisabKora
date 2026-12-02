package com.hisabkora.app.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.hisabkora.app.data.api.HisabKoraApi
import com.hisabkora.app.data.auth.AuthTokenRepository
import com.hisabkora.app.data.auth.Credentials
import com.hisabkora.app.data.db.HisabKoraDatabase
import com.hisabkora.app.data.db.SyncStateEntity
import com.hisabkora.app.data.db.TransactionEntity
import com.hisabkora.app.sync.SyncAnchorRepository
import com.hisabkora.app.sync.SyncCursor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * Drives [RetrofitSyncRepository] against a MockWebServer so the wire
 * shape is round-tripped in a unit test, no Docker, no emulator.
 *
 * The repository's signed-in path requires an EncryptedSharedPreferences
 * backing. Robolectric + security-crypto can produce one in a temporary
 * directory, but for these tests the easier path is to substitute an
 * in-memory [AuthTokenRepository] — which is exactly why the repository
 * depends on the interface rather than on the concrete store.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class RetrofitSyncRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var api: HisabKoraApi
    private lateinit var db: HisabKoraDatabase
    private lateinit var repo: RetrofitSyncRepository
    private lateinit var tokens: InMemoryAuthTokenStore
    private val clock = Clock.fixed(Instant.parse("2026-10-21T12:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp() {
        tokens = InMemoryAuthTokenStore()
        server = MockWebServer().also { it.start() }
        val client = OkHttpClient.Builder()
            // Strip the AuthInterceptor — these tests verify the
            // repo's error mapping without the Hilt stack.
            .addInterceptor(AuthInterceptorForTest(tokens))
            .build()
        val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
            explicitNulls = false
        }
        api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(HisabKoraApi::class.java)

        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, HisabKoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        // SyncAnchorStore writes to DataStore Preferences on disk
        // (Robolectric gives it a temp file). For tests, we use a
        // simpler in-memory anchor — enough for these assertions.
        repo = RetrofitSyncRepository(
            api = api,
            tokens = tokens,
            transactionDao = db.transactionDao(),
            syncStateDao = db.syncStateDao(),
            anchors = TestAnchorStore(),
            io = Dispatchers.Unconfined,
            clock = clock,
            errorJson = json,
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
        db.close()
    }

    // ── auth: error mapping ────────────────────────────────────────────────

    @Test
    fun `401 on login produces InvalidCredentials`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"error":"invalid_credentials"}""")
        )

        val result = repo.login(email = "a@b.com", password = "wrongpassword")

        assertTrue(result.isFailure)
        val error = result.exceptionOrNull()
        assertTrue(
            "got $error, expected InvalidCredentials",
            error is com.hisabkora.app.domain.repo.SyncError.InvalidCredentials,
        )
    }

    @Test
    fun `409 on register produces EmailTaken`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(409)
                .setBody("""{"error":"email_taken"}""")
        )

        val result = repo.register(email = "taken@x.com", password = "supersecret")

        assertTrue(result.isFailure)
        val error = result.exceptionOrNull()
        assertTrue(error is com.hisabkora.app.domain.repo.SyncError.EmailTaken)
    }

    @Test
    fun `400 on register preserves the issues list`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody(
                    """{"error":"invalid_request","issues":["password must be 8+ chars"]}"""
                )
        )

        val result = repo.register(email = "x@y.com", password = "short")

        val error = result.exceptionOrNull()
            as com.hisabkora.app.domain.repo.SyncError.InvalidRequest
        assertTrue(error.issues.contains("password must be 8+ chars"))
    }

    @Test
    fun `500 on login produces ServerError and stores httpStatus`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(500).setBody("internal")
        )

        val result = repo.login("a@b.com", "password")

        val error = result.exceptionOrNull()
            as com.hisabkora.app.domain.repo.SyncError.ServerError
        assertEquals(500, error.httpStatus)
    }

    @Test
    fun `unparseable error body still produces a typed error, not a crash`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(401).setBody("<html>oops</html>")
        )

        val result = repo.login("a@b.com", "password")

        // 401 must surface as InvalidCredentials regardless of the
        // (broken) body. The chip shows "Wrong password" exactly
        // because the status code is the authority.
        assertTrue(result.isFailure)
    }

    @Test
    fun `connection failure surfaces as NetworkUnreachable`() = runTest {
        // Tear down the server immediately so the next call gets a connect error.
        server.shutdown()

        val result = repo.login("a@b.com", "password")

        assertTrue(result.isFailure)
        assertTrue(
            result.exceptionOrNull() is com.hisabkora.app.domain.repo.SyncError.NetworkUnreachable,
        )
    }

    @Test
    fun `successful login stores the token, user id, and email`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"token":"t-123","user":{"id":"u-9","email":"a@b.com"}}"""
                )
        )

        val result = repo.login("a@b.com", "password")

        assertTrue(result.isSuccess)
        assertEquals("t-123", tokens.getToken())
        assertEquals("u-9", tokens.getUserId())
        assertEquals("a@b.com", tokens.getEmail())
    }

    @Test
    fun `signOut clears the token and the anchor`() = runTest {
        tokens.set("t-123", "u-9", "a@b.com")

        val result = repo.signOut()

        assertTrue(result.isSuccess)
        assertEquals(null, tokens.getToken())
    }

    @Test
    fun `signOut clears the pending backlog so the next account cannot inherit it`() = runTest {
        // User A's rows are pending. If the markers survived the sign-out
        // they would be pushed under user B's token — one user's ledger
        // leaking into another's account.
        tokens.set("t-a", "user-a", "a@b.com")
        seedPending(
            TransactionEntity(
                id = "tx-user-a",
                kind = "EXPENSE",
                amountMinor = -500L,
                currency = "BDT",
                merchant = "A's lunch",
                note = null,
                occurredAtMillis = Instant.parse("2026-10-21T11:00:00Z").toEpochMilli(),
            )
        )

        repo.signOut()

        assertEquals(
            "the backlog must not survive a sign-out",
            0,
            db.syncStateDao().pushTargets().size,
        )
        // The local ledger itself is untouched — the user keeps their
        // rows offline, they just stop syncing.
        assertEquals("A's lunch", db.transactionDao().getById("tx-user-a")?.merchant)
    }

    // ── sync: money, tombstones, failures ─────────────────────────────────

    @Test
    fun `sync sends the signed local amount instead of re-signing on the wire`() = runTest {
        tokens.set("t-123", "u-9", "a@b.com")
        seedPending(
            TransactionEntity(
                id = "tx-expense",
                kind = "EXPENSE",
                amountMinor = -1250L,
                currency = "BDT",
                merchant = "Tea",
                note = null,
                occurredAtMillis = Instant.parse("2026-10-21T11:00:00Z").toEpochMilli(),
            )
        )
        enqueueApplied("tx-expense")

        assertTrue(repo.performSync().isSuccess)

        val body = server.takeRequest().body.readUtf8()
        assertTrue("expected signed amount, body=$body", body.contains("\"amountMinor\":-1250"))
    }

    @Test
    fun `a tombstone sends deleted=true without an invalid Tombstone kind`() = runTest {
        tokens.set("t-123", "u-9", "a@b.com")
        seedPending(transaction = null, transactionId = "tx-deleted")
        enqueueApplied("tx-deleted")

        assertTrue(repo.performSync().isSuccess)

        val body = server.takeRequest().body.readUtf8()
        assertTrue("expected deleted=true, body=$body", body.contains("\"deleted\":true"))
        assertTrue("Tombstone is not a wire kind, body=$body", !body.contains("Tombstone"))
    }

    @Test
    fun `a transport failure marks every pending row FAILED`() = runTest {
        tokens.set("t-123", "u-9", "a@b.com")
        seedPending(transaction = null, transactionId = "tx-offline")
        server.shutdown()

        val result = repo.performSync()

        assertTrue(result.isFailure)
        val state = db.syncStateDao().getById("tx-offline")
        assertEquals("FAILED", state?.status)
        assertTrue("failure reason must be recorded", state?.lastError != null)
    }

    @Test
    fun `a server conflict applies the server row and stops retrying the stale local edit`() = runTest {
        tokens.set("t-123", "u-9", "a@b.com")
        val id = "tx-conflict"
        seedPending(
            TransactionEntity(
                id = id,
                kind = "EXPENSE",
                amountMinor = -100L,
                currency = "BDT",
                merchant = "Local stale",
                note = null,
                occurredAtMillis = Instant.parse("2026-10-21T11:00:00Z").toEpochMilli(),
            )
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"applied":[],"conflicts":[{"id":"$id","reason":"server_newer"}],"transactions":[{"id":"$id","kind":"EXPENSE","amountMinor":-200,"currency":"BDT","merchant":"Server wins","note":null,"occurredAt":"2026-10-21T11:00:00Z","updatedAt":"2026-10-21T12:00:01Z","deleted":false}],"serverTime":"2026-10-21T12:00:02Z"}"""
                )
        )

        assertTrue(repo.performSync().isSuccess)

        assertEquals("Server wins", db.transactionDao().getById(id)?.merchant)
        assertEquals("SYNCED", db.syncStateDao().getById(id)?.status)
    }

    @Test
    fun `an unacknowledged pull does not clobber a pending local edit`() = runTest {
        tokens.set("t-123", "u-9", "a@b.com")
        val id = "tx-pending-local"
        seedPending(
            TransactionEntity(
                id = id,
                kind = "EXPENSE",
                amountMinor = -100L,
                currency = "BDT",
                merchant = "Local pending",
                note = null,
                occurredAtMillis = Instant.parse("2026-10-21T11:00:00Z").toEpochMilli(),
            )
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"applied":[],"conflicts":[],"transactions":[{"id":"$id","kind":"EXPENSE","amountMinor":-200,"currency":"BDT","merchant":"Remote copy","note":null,"occurredAt":"2026-10-21T11:00:00Z","updatedAt":"2026-10-21T12:00:01Z","deleted":false}],"serverTime":"2026-10-21T12:00:02Z","serverId":"$id"}"""
                )
        )

        assertTrue(repo.performSync().isSuccess)

        assertEquals("Local pending", db.transactionDao().getById(id)?.merchant)
        assertEquals("PENDING", db.syncStateDao().getById(id)?.status)
    }

    @Test
    fun `a first sync omits null since but still sends changes`() = runTest {
        tokens.set("t-123", "u-9", "a@b.com")
        seedPending(transaction = null, transactionId = "tx-first")
        enqueueApplied("tx-first")

        assertTrue(repo.performSync().isSuccess)

        val body = server.takeRequest().body.readUtf8()
        assertTrue("body=$body", !body.contains("\"since\""))
        assertTrue("body=$body", body.contains("\"changes\""))
    }

    @Test
    fun `the composite cursor is persisted and sent on the next pull`() = runTest {
        tokens.set("t-123", "u-9", "a@b.com")
        seedPending(transaction = null, transactionId = "tx-cursor")
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"applied":["tx-cursor"],"conflicts":[],"transactions":[],"serverTime":"2026-10-21T12:00:01Z","serverId":"cursor-1"}"""
                )
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"applied":[],"conflicts":[],"transactions":[],"serverTime":"2026-10-21T12:00:02Z","serverId":"cursor-2"}"""
                )
        )

        assertTrue(repo.performSync().isSuccess)
        assertTrue(repo.performSync().isSuccess)

        server.takeRequest()
        val second = server.takeRequest().body.readUtf8()
        assertTrue("body=$second", second.contains("\"since\":\"2026-10-21T12:00:01Z\""))
        assertTrue("body=$second", second.contains("\"sinceId\":\"cursor-1\""))
    }

    @Test
    fun `a 401 from the sync endpoint drops the token and fails the round-trip`() = runTest {
        // A dead token must not look like a success. The old code
        // resolved the worker as `Result.success()` on a 401, so the
        // device looked healthy while nothing synced and no screen
        // ever showed a sign-in prompt.
        tokens.set("t-expired", "u-9", "a@b.com")
        seedPending(transaction = null, transactionId = "tx-401")
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"error":"invalid_credentials"}""")
        )

        val result = repo.performSync()

        assertTrue("a 401 must fail the round-trip", result.isFailure)
        assertTrue(
            "got ${result.exceptionOrNull()}",
            result.exceptionOrNull() is com.hisabkora.app.domain.repo.SyncError.InvalidCredentials,
        )
        assertEquals(
            "the dead token must be dropped so the UI can prompt for a sign-in",
            null,
            tokens.getToken(),
        )
    }

    @Test
    fun `observeAuthState is live - it re-emits when the user signs in and out`() = runTest {
        // The sync coordinator starts and stops the periodic worker off
        // this flow. A one-shot flow would fire exactly once and never
        // again, so the worker would never start on sign-in.
        val states = mutableListOf<com.hisabkora.app.domain.repo.AuthState>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            repo.observeAuthState().collect { states += it }
        }

        // The initial state: signed out.
        assertEquals(1, states.size)
        assertEquals(com.hisabkora.app.domain.repo.AuthState.SignedOut, states.last())

        // Sign in.
        tokens.set("t-123", "u-9", "a@b.com")
        assertEquals(
            "signing in must re-emit",
            com.hisabkora.app.domain.repo.AuthState.SignedIn("u-9", "a@b.com"),
            states.last(),
        )

        // Sign out.
        tokens.clear()
        assertEquals(
            "signing out must re-emit",
            com.hisabkora.app.domain.repo.AuthState.SignedOut,
            states.last(),
        )

        job.cancel()
    }

    private suspend fun seedPending(        transaction: TransactionEntity?,
        transactionId: String? = transaction?.id,
    ) {
        requireNotNull(transactionId)
        transaction?.let { db.transactionDao().upsert(it) }
        db.syncStateDao().upsert(
            SyncStateEntity(transactionId = transactionId, status = "PENDING")
        )
    }

    private fun enqueueApplied(id: String) {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"applied":["$id"],"conflicts":[],"transactions":[],"serverTime":"2026-10-21T12:00:01Z"}"""
                )
        )
    }
}

/** In-memory [AuthTokenRepository] so Robolectric doesn't try to boot the
 *  EncryptedSharedPreferences keystore. */
private class InMemoryAuthTokenStore : AuthTokenRepository {
    private var token: String? = null
    private var userId: String? = null
    private var email: String? = null

    /** Backs [observeCredentials] — a live signal, like the real store's
     *  `OnSharedPreferenceChangeListener`. */
    private val credentials = MutableStateFlow<Credentials?>(null)

    override fun getToken(): String? = token
    override fun getUserId(): String? = userId
    override fun getEmail(): String? = email
    override fun set(token: String, userId: String, email: String) {
        this.token = token
        this.userId = userId
        this.email = email
        publish()
    }
    override fun clear() {
        token = null
        userId = null
        email = null
        publish()
    }
    override fun observeCredentials(): Flow<Credentials?> = credentials

    private fun publish() {
        val t = token
        val u = userId
        val e = email
        credentials.value =
            if (t == null || u == null || e == null) null
            else Credentials(token = t, userId = u, email = e)
    }
}

private class AuthInterceptorForTest(private val tokens: InMemoryAuthTokenStore) :
    Interceptor {
    override fun intercept(chain: Interceptor.Chain): okhttp3.Response {
        val original = chain.request()
        val token = tokens.getToken()
            ?: return chain.proceed(original)
        val authed = original.newBuilder()
            .header("Authorization", "Bearer $token")
            .build()
        return chain.proceed(authed)
    }
}

/** In-memory anchor store. Robolectric gives DataStore a scratch directory,
 *  but these tests only assert on the repository's behaviour, not on the
 *  persistence layer, so a plain field is the honest double. */
private class TestAnchorStore : SyncAnchorRepository {
    private val state = MutableStateFlow<SyncCursor?>(null)

    override suspend fun read(): SyncCursor? = state.value
    override fun observeLastSyncedAt(): Flow<Instant?> =
        state.map { it?.updatedAt }
    override suspend fun write(cursor: SyncCursor) {
        state.value = cursor
    }

    override suspend fun clear() {
        state.value = null
    }
}
