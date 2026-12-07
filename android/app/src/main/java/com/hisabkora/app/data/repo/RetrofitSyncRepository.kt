package com.hisabkora.app.data.repo

import com.hisabkora.app.data.api.HisabKoraApi
import com.hisabkora.app.data.api.dto.ChangePasswordRequest
import com.hisabkora.app.data.api.dto.ErrorEnvelope
import com.hisabkora.app.data.api.dto.LoginRequest
import com.hisabkora.app.data.api.dto.RegisterRequest
import com.hisabkora.app.data.api.dto.ResetPasswordRequest
import com.hisabkora.app.data.api.dto.SyncChange
import com.hisabkora.app.data.api.dto.SyncRequest
import com.hisabkora.app.data.api.dto.SyncResponse
import com.hisabkora.app.data.api.dto.TransactionDto
import com.hisabkora.app.data.auth.AuthTokenRepository
import com.hisabkora.app.data.db.SyncStateDao
import com.hisabkora.app.data.db.SyncStateEntity
import com.hisabkora.app.data.db.TransactionDao
import com.hisabkora.app.data.mapper.TransactionDelta
import com.hisabkora.app.data.mapper.toEntityOrNull
import com.hisabkora.app.data.mapper.toWire
import com.hisabkora.app.domain.repo.AuthState
import com.hisabkora.app.domain.repo.SyncError
import com.hisabkora.app.domain.repo.SyncRepository
import com.hisabkora.app.domain.sync.Connectivity
import com.hisabkora.app.domain.sync.SyncState
import com.hisabkora.app.domain.sync.SyncStatus
import com.hisabkora.app.sync.SyncAnchorRepository
import com.hisabkora.app.sync.SyncCursor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import retrofit2.Response
import java.io.IOException
import java.util.concurrent.CancellationException
import java.time.Clock
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Network-backed implementation of [SyncRepository] plus the single
 * round-trip [performSync] used by `SyncWorker`.
 *
 * Sign-in is fully optional — an unsigned-in device never reaches the
 * network. [register] and [login] are the only two calls that establish
 * a token; everything else short-circuits when [AuthTokenStore] has none.
 *
 * Error mapping is deliberately total: every non-2xx response and
 * every IOException resolves to a typed [SyncError] rather than a
 * bare `Throwable`, so the auth screen can say "Wrong password" instead
 * of "Something went wrong" and the worker can distinguish a retryable
 * 5xx from a terminal 401.
 */
@Singleton
class RetrofitSyncRepository @Inject constructor(
    private val api: HisabKoraApi,
    private val tokens: AuthTokenRepository,
    private val transactionDao: TransactionDao,
    private val syncStateDao: SyncStateDao,
    private val anchors: SyncAnchorRepository,
    private val io: CoroutineDispatcher,
    private val clock: Clock,
    private val errorJson: Json,
) : SyncRepository {

    /**
     * Whether a round-trip is running right now. The dashboard's chip
     * shows "Syncing…" from this — it is the repository's own knowledge
     * that the mutex is held, not a per-row status.
     */
    private val inFlight = MutableStateFlow(false)
    private val oneTimeRecoveryCode = MutableStateFlow<String?>(null)

    // ── auth ──────────────────────────────────────────────────────────────────

    override suspend fun register(
        email: String,
        password: String,
        displayName: String?,
    ): Result<Unit> = callResponse {
        api.register(
            RegisterRequest(
                email = email.trim().lowercase(),
                password = password,
                displayName = displayName?.trim()?.takeIf { it.isNotEmpty() },
            )
        )
    }.map { auth ->
        oneTimeRecoveryCode.value = auth.recoveryCode
        tokens.set(auth.token, auth.user.id, auth.user.email)
    }

    override suspend fun login(email: String, password: String): Result<Unit> = callResponse {
        api.login(LoginRequest(email = email.trim().lowercase(), password = password))
    }.map { auth ->
        oneTimeRecoveryCode.value = null
        tokens.set(auth.token, auth.user.id, auth.user.email)
    }

    override suspend fun signOut(): Result<Unit> = withContext(io) {
        tokens.clear()
        anchors.clear()
        oneTimeRecoveryCode.value = null
        // The backlog belongs to the account that created it. Leaving
        // the markers in place would push one user's transactions
        // under the next user's token — a data leak across accounts.
        // The transactions themselves stay in the local ledger; only
        // the "this needs pushing" markers go away.
        syncStateDao.deleteAll()
        Result.success(Unit)
    }

    override fun observeOneTimeRecoveryCode(): Flow<String?> = oneTimeRecoveryCode

    override fun dismissOneTimeRecoveryCode() {
        oneTimeRecoveryCode.value = null
    }

    override suspend fun resetPasswordWithRecovery(
        email: String,
        recoveryCode: String,
        newPassword: String,
    ): Result<String?> = callResponse {
        api.resetPassword(
            ResetPasswordRequest(
                email = email.trim().lowercase(),
                recoveryCode = recoveryCode.trim(),
                newPassword = newPassword,
            ),
        )
    }.map { it.nextRecoveryCode }

    override suspend fun regenerateRecoveryCode(): Result<String> {
        val token = tokens.getToken() ?: return Result.failure(SyncError.InvalidCredentials())
        return callResponse {
            api.regenerateRecovery("Bearer $token")
        }.map { res ->
            oneTimeRecoveryCode.value = res.recoveryCode
            res.recoveryCode
        }
    }

    override suspend fun changePassword(
        currentPassword: String,
        newPassword: String,
    ): Result<Unit> {
        val token = tokens.getToken() ?: return Result.failure(SyncError.InvalidCredentials())
        return callResponse {
            api.changePassword(
                authorization = "Bearer $token",
                body = ChangePasswordRequest(currentPassword = currentPassword, newPassword = newPassword),
            )
        }.map { }
    }

    /**
     * A live signal, not a one-shot.
     *
     * The sync coordinator has to know when the user signs in so it can
     * start a sync, and when the session ends so it can stop; a flow
     * that emitted once and completed would answer neither.
     */
    override fun observeAuthState(): Flow<AuthState> =
        tokens.observeCredentials().map { credentials ->
            if (credentials == null) {
                AuthState.SignedOut
            } else {
                AuthState.SignedIn(credentials.userId, credentials.email)
            }
        }.distinctUntilChanged()

    override fun observeSyncState(): Flow<SyncState> =
        combine(
            syncStateDao.observeStatusCounts(),
            anchors.observeLastSyncedAt(),
            inFlight,
        ) { counts, lastAnchor, running ->
            val byStatus = counts.associate { it.status to it.n }
            SyncState(
                pending = byStatus[SyncStatus.PENDING.name] ?: 0,
                failed = byStatus[SyncStatus.FAILED.name] ?: 0,
                inFlight = running,
                // Connectivity is optimistic: until the worker's first
                // tick records a success we report OFFLINE. The chip
                // goes green on the first anchor write, not before.
                connectivity = if (lastAnchor != null) Connectivity.ONLINE else Connectivity.OFFLINE,
                lastSyncedAtMillis = lastAnchor?.toEpochMilli(),
            )
        }

    // ── the round-trip the worker drives ──────────────────────────────────────

    /**
     * Serializes one-shot and periodic workers; WorkManager uses separate
     * unique work names, so without this two runs can push and apply the
     * same rows concurrently.
     */
    private val syncMutex = Mutex()

    /**
     * One push-and-pull in a single `POST /sync`. Returns `success` even
     * when the device is unsigned-in (the periodic worker fires for every
     * device; signed-in is what makes it do useful work).
     */
    suspend fun performSync(): Result<Unit> = syncMutex.withLock {
        withContext(io) {
            val token = tokens.getToken()
            if (token == null) {
                return@withContext Result.success(Unit)
            }
            // Only now is a round-trip actually happening. The chip
            // shows "Syncing…" from here until the response lands.
            inFlight.value = true
            try {
                performRoundTrip(token)
            } finally {
                inFlight.value = false
            }
        }
    }

    /**
     * The body of a round-trip, with the token already established.
     *
     * Split out of [performSync] so the in-flight flag has exactly one
     * place to be set and cleared — the `finally` in the caller.
     */
    private suspend fun performRoundTrip(token: String): Result<Unit> {
        var cursor = try {
            anchors.read()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }

        // Push pending/failed backlog in chunks of 500 matching the backend Zod
        // limit so >500 offline changes drain reliably instead of pinning the
        // sync cursor before earlier mutations are uploaded.
        repeat(MAX_SYNC_BATCHES) {
            val now = clock.instant()
            val targets = syncStateDao.pushTargets()
            val changes = pushTargetsAsChanges(targets, now)

            val response = try {
                api.sync(
                    SyncRequest(
                        since = cursor?.updatedAt?.toString(),
                        sinceId = cursor?.id,
                        changes = changes,
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val error = e.toSyncError()
                failTargets(targets, error)
                return Result.failure(error)
            }

            if (!response.isSuccessful) {
                val error = response.toSyncError()
                failTargets(targets, error)
                if (error is SyncError.InvalidCredentials) {
                    tokens.clear()
                }
                return Result.failure(error)
            }
            val body = response.body()
                ?: run {
                    val error = SyncError.ServerError(
                        response.code(),
                        IllegalStateException("empty sync body"),
                    )
                    failTargets(targets, error)
                    return Result.failure(error)
                }

            try {
                applyResponse(body)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val error = e.toSyncError()
                failTargets(targets, error)
                return Result.failure(error)
            }

            val nextCursor = SyncCursor(
                updatedAt = Instant.parse(body.serverTime),
                id = body.serverId,
            )
            cursor = nextCursor
            try {
                anchors.write(nextCursor)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // A cursor write failure only causes a re-pull next time.
            }

            if (targets.size < SYNC_BATCH_LIMIT) {
                return Result.success(Unit)
            }
        }

        return Result.success(Unit)
    }

    private companion object {
        const val SYNC_BATCH_LIMIT = 500
        const val MAX_SYNC_BATCHES = 20
    }

    private suspend fun pushTargetsAsChanges(
        targets: List<SyncStateEntity>,
        now: Instant,
    ): List<SyncChange> = targets.mapNotNull { state ->
        val entity = transactionDao.getById(state.transactionId)
        if (entity != null) {
            TransactionDelta(entity, TransactionDelta.DeltaKind.Push).toWire(now)
        } else {
            // The local row is already gone. The backend soft-deletes by
            // id, so a tombstone needs no fabricated transaction body.
            SyncChange.Tombstone(
                id = state.transactionId,
                updatedAt = now.toString(),
            )
        }
    }

    /**
     * A failed round-trip must leave an inspectable state. Otherwise the
     * dashboard chip counts the row as merely pending forever and the user
     * has no signal that the server rejected or never received it.
     */
    private suspend fun failTargets(
        targets: List<SyncStateEntity>,
        error: SyncError,
    ) {
        if (targets.isEmpty()) return
        val attemptedAt = clock.instant().toEpochMilli()
        syncStateDao.upsertAll(
            targets.map {
                SyncStateEntity(
                    transactionId = it.transactionId,
                    status = SyncStatus.FAILED.name,
                    lastAttemptAtMillis = attemptedAt,
                    lastError = error.userMessage,
                )
            }
        )
    }

    private suspend fun applyResponse(body: SyncResponse) {
        val authoritative = (body.applied + body.conflicts.map { it.id }).toSet()
        body.transactions.forEach { dto ->
            applyDtosSingle(dto, authoritative = dto.id in authoritative)
        }
        // Applied = the server confirmed it has our change. A row in
        // sync_state with status SYNCED is functionally the same as no
        // row at all (pushTargets() filters SYNCED out), so we delete
        // the row instead of upserting it. Keeping it would mean the
        // dashboard chip reports "1 to sync" forever after a successful
        // round-trip.
        if (body.applied.isNotEmpty()) {
            syncStateDao.deleteByIds(body.applied)
        }
        // A conflict is resolved by the server copy in `body.transactions`.
        // Keep the reason for observability, but mark it SYNCED so the next
        // tick does not push the same stale local edit forever.
        val conflictUpdates = body.conflicts.map {
            SyncStateEntity(
                transactionId = it.id,
                status = SyncStatus.SYNCED.name,
                lastAttemptAtMillis = clock.instant().toEpochMilli(),
                lastError = it.reason,
            )
        }
        if (conflictUpdates.isNotEmpty()) syncStateDao.upsertAll(conflictUpdates)
    }

    private suspend fun applyDtosSingle(
        dto: TransactionDto,
        authoritative: Boolean,
    ) {
        // A merely pulled row must not clobber a local PENDING/FAILED edit
        // that has not been acknowledged yet. Applied and conflict rows are
        // authoritative because the server has already decided the winner.
        if (!authoritative) {
            val local = syncStateDao.getById(dto.id)
            if (local?.status == SyncStatus.PENDING.name ||
                local?.status == SyncStatus.FAILED.name
            ) {
                return
            }
        }

        // A null result is a tombstone; apply as a local delete and
        // drop the sync_state row so it doesn't loop forever.
        val existing = transactionDao.getById(dto.id)
        val entity = dto.toEntityOrNull(existingReceiptPath = existing?.receiptPath)
        if (entity == null) {
            transactionDao.deleteById(dto.id)
            syncStateDao.deleteById(dto.id)
        } else {
            val cleanTxnId = entity.txnId?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanTxnId != null) {
                val collision = transactionDao.getByTxnId(cleanTxnId)
                if (collision != null && collision.id != entity.id) {
                    // Clean up the duplicate row & its sync_state so Room's
                    // UNIQUE(txn_id) REPLACE cannot orphan a phantom tombstone.
                    transactionDao.deleteById(collision.id)
                    syncStateDao.deleteById(collision.id)
                }
            }
            transactionDao.upsert(entity)
            syncStateDao.deleteById(entity.id)
        }
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    /** Runs a typed API call, folding every failure mode into [SyncError]. */
    private suspend fun <T> callResponse(
        apiCall: suspend () -> Response<T>,
    ): Result<T> = try {
        val response = apiCall()
        if (response.isSuccessful) {
            val body = response.body()
            if (body == null) {
                Result.failure(SyncError.Unknown(IllegalStateException("empty response body")))
            } else {
                Result.success(body)
            }
        } else {
            Result.failure(response.toSyncError())
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        Result.failure(SyncError.NetworkUnreachable(e))
    } catch (e: Exception) {
        Result.failure(SyncError.Unknown(e))
    }

    /**
     * Maps a non-2xx response onto the typed error. The backend's codes
     * come from the routes under `backend/src/routes/`; anything
     * unrecognised falls back to `Unknown` so a future server code
     * doesn't crash an older client.
     */
    private fun Response<*>.toSyncError(): SyncError {
        val envelope = runCatching {
            errorBody()?.string()?.let { body ->
                errorJson.decodeFromString(ErrorEnvelope.serializer(), body)
            }
        }.getOrNull()
        return when (code()) {
            401 -> SyncError.InvalidCredentials()
            409 -> SyncError.EmailTaken()
            400 -> SyncError.InvalidRequest(envelope?.formattedIssues() ?: emptyList())
            in 500..599 -> SyncError.ServerError(code())
            else -> SyncError.Unknown()
        }
    }

    private fun Throwable.toSyncError(): SyncError = when (this) {
        is IOException -> SyncError.NetworkUnreachable(this)
        is SyncError -> this
        else -> SyncError.Unknown(this)
    }
}
