package com.hisabkora.app.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import com.hisabkora.app.data.api.HisabKoraApi
import com.hisabkora.app.data.auth.AuthTokenRepository
import com.hisabkora.app.data.auth.Credentials
import com.hisabkora.app.data.db.HisabKoraDatabase
import com.hisabkora.app.data.network.AuthInterceptor
import com.hisabkora.app.data.repo.RetrofitSyncRepository
import com.hisabkora.app.sync.SyncCursor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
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
 * Drives a real [SyncWorker] against a MockWebServer. WorkManager's
 * `TestListenableWorkerBuilder` instantiates the worker in-process —
 * we never touch the real WorkManager scheduler.
 *
 * The cases the worker owns:
 *   - Empty backend push (nothing to send): 200, Result.success, no DB churn.
 *   - Push with pending row: 200 with applied id, Result.success, row marked SYNCED.
 *   - 500 from the server: Result.retry (transient failure is worth retrying).
 *   - 401 from the server: Result.success — terminal: the periodic worker handles backlog.
 *   - Connection drop: Result.retry.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class SyncWorkerTest {

    private lateinit var server: MockWebServer
    private lateinit var db: HisabKoraDatabase
    private lateinit var repo: RetrofitSyncRepository
    private lateinit var tokens: SeededTokenStore
    private val clock = Clock.fixed(Instant.parse("2026-10-21T12:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        tokens = SeededTokenStore("t-test", "user-1", "a@b.com")
        val client = OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor(tokens))
            .build()
        val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
            explicitNulls = false
        }
        val api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(HisabKoraApi::class.java)

        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, HisabKoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        repo = RetrofitSyncRepository(
            api = api,
            tokens = tokens,
            transactionDao = db.transactionDao(),
            syncStateDao = db.syncStateDao(),
            anchors = TestAnchor(),
            io = kotlinx.coroutines.Dispatchers.Unconfined,
            clock = clock,
            errorJson = json,
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
        db.close()
    }

    private fun buildWorker(): SyncWorker {
        // SyncWorker's @AssistedInject wants (Context, WorkerParameters, RetrofitSyncRepository).
        // In production Hilt builds these via the HiltWorkerFactory. In tests
        // we shortcut that by registering a tiny factory that returns the
        // exact instance we want.
        val workRequest = OneTimeWorkRequestBuilder<SyncWorker>().build()
        @Suppress("UNCHECKED_CAST")
        val builder = TestListenableWorkerBuilder.from(
            ApplicationProvider.getApplicationContext(),
            workRequest,
        )
        builder.setWorkerFactory(object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters,
            ): ListenableWorker = SyncWorker(appContext, workerParameters, repo)
        })
        return builder.build() as SyncWorker
    }

    @Test
    fun `empty pending list resolves to success without hitting the backend`() = runBlocking {
        // Not signed in → performSync short-circuits to success before any HTTP call.
        tokens.clear()
        val result = buildWorker().doWork()
        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `server 200 with applied id marks the row SYNCED and the worker returns success`() = runBlocking {
        // Seed a pending transaction + matching sync_state row.
        val id = "tx-001"
        db.transactionDao().upsert(sampleTransaction(id))
        db.syncStateDao().upsert(com.hisabkora.app.data.db.SyncStateEntity(
            transactionId = id,
            status = com.hisabkora.app.domain.sync.SyncStatus.PENDING.name,
        ))

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"applied":["$id"],"conflicts":[],"transactions":[],"serverTime":"2026-10-21T12:00:01Z"}"""
                )
        )

        val result = buildWorker().doWork()
        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(1, server.requestCount)

        // The row's sync_state should be cleared — the worker only keeps
        // rows around while they need pushing.
        assertEquals(null, db.syncStateDao().getById(id))
    }

    @Test
    fun `server 500 with retryable rows yields Result_retry`() = runBlocking {
        val id = "tx-002"
        db.transactionDao().upsert(sampleTransaction(id))
        db.syncStateDao().upsert(com.hisabkora.app.data.db.SyncStateEntity(
            transactionId = id,
            status = com.hisabkora.app.domain.sync.SyncStatus.PENDING.name,
        ))

        server.enqueue(MockResponse().setResponseCode(503).setBody("down"))

        val result = buildWorker().doWork()
        assertEquals(ListenableWorker.Result.retry(), result)
        assertEquals(
            "a retryable failure must leave an inspectable FAILED state",
            "FAILED",
            db.syncStateDao().getById(id)?.status,
        )
    }

    @Test
    fun `server 401 surfaces as Result_success — terminal, not retryable`() = runBlocking {
        val id = "tx-003"
        db.transactionDao().upsert(sampleTransaction(id))
        db.syncStateDao().upsert(com.hisabkora.app.data.db.SyncStateEntity(
            transactionId = id,
            status = com.hisabkora.app.domain.sync.SyncStatus.PENDING.name,
        ))

        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"error":"invalid_credentials"}""")
        )

        // 401 is not in the retryable set — the worker resolves as
        // success (see SyncWorker.isRetryable). The repo has already
        // recorded the failure on the row; the next worker tick
        // surfaces the new state.
        val result = buildWorker().doWork()
        assertEquals(ListenableWorker.Result.success(), result)
    }

    @Test
    fun `connection failure yields Result_retry`() = runBlocking {
        val id = "tx-004"
        db.transactionDao().upsert(sampleTransaction(id))
        db.syncStateDao().upsert(com.hisabkora.app.data.db.SyncStateEntity(
            transactionId = id,
            status = com.hisabkora.app.domain.sync.SyncStatus.PENDING.name,
        ))

        server.shutdown() // next call hits connect-refused

        val result = buildWorker().doWork()
        assertEquals(ListenableWorker.Result.retry(), result)
    }

    private fun sampleTransaction(id: String) =
        com.hisabkora.app.data.db.TransactionEntity(
            id = id,
            kind = "EXPENSE",
            amountMinor = -1234L,
            currency = "BDT",
            merchant = "Test Merchant",
            note = null,
            occurredAtMillis = Instant.parse("2026-10-21T11:00:00Z").toEpochMilli(),
            source = "MANUAL",
        )
}

/** Pre-seeded token store so the worker sees a signed-in state. */
private class SeededTokenStore(
    private var token: String?,
    private var userId: String?,
    private var email: String?,
) : AuthTokenRepository {
    override fun getToken(): String? = token
    override fun getUserId(): String? = userId
    override fun getEmail(): String? = email
    override fun set(token: String, userId: String, email: String) {
        this.token = token; this.userId = userId; this.email = email
    }
    override fun clear() {
        token = null; userId = null; email = null
    }
    override fun observeCredentials(): Flow<Credentials?> =
        MutableStateFlow(currentCredentials())

    private fun currentCredentials(): Credentials? {
        val t = token ?: return null
        val u = userId ?: return null
        val e = email ?: return null
        return Credentials(token = t, userId = u, email = e)
    }
}

private class TestAnchor : SyncAnchorRepository {
    private val state = MutableStateFlow<SyncCursor?>(null)
    override suspend fun read(): SyncCursor? = state.value
    override fun observeLastSyncedAt(): Flow<Instant?> = state.map { it?.updatedAt }
    override suspend fun write(cursor: SyncCursor) { state.value = cursor }
    override suspend fun clear() { state.value = null }
}
