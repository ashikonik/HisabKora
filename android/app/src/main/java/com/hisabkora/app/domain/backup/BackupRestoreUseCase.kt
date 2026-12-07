package com.hisabkora.app.domain.backup

import androidx.room.withTransaction
import com.hisabkora.app.BuildConfig
import com.hisabkora.app.data.backup.BackupPreferences
import com.hisabkora.app.data.backup.DriveAppDataClient
import com.hisabkora.app.data.backup.DriveBackupFile
import com.hisabkora.app.data.db.HisabKoraDatabase
import com.hisabkora.app.data.db.MerchantCategoryRuleDao
import com.hisabkora.app.data.db.MerchantCategoryRuleEntity
import com.hisabkora.app.data.db.SyncStateDao
import com.hisabkora.app.data.db.SyncStateEntity
import com.hisabkora.app.data.db.TransactionDao
import com.hisabkora.app.data.db.TransactionEntity
import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.model.TransactionSource
import com.hisabkora.app.domain.sync.SyncStatus
import com.hisabkora.app.sync.SyncAnchorRepository
import com.hisabkora.app.sync.SyncScheduler
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class RestoreSummary(
    val transactionsRestored: Int,
    val rulesRestored: Int,
)

@Singleton
class BackupRestoreUseCase @Inject constructor(
    private val db: HisabKoraDatabase,
    private val transactionDao: TransactionDao,
    private val ruleDao: MerchantCategoryRuleDao,
    private val syncStateDao: SyncStateDao,
    private val prefs: BackupPreferences,
    private val driveClient: DriveAppDataClient,
    private val syncScheduler: SyncScheduler,
    private val syncAnchors: SyncAnchorRepository,
    private val io: CoroutineDispatcher,
) {

    suspend fun exportEncryptedSnapshot(passphrase: String): Result<ByteArray> = withContext(io) {
        val (rawTxs, rawRules) = db.withTransaction {
            transactionDao.getAll() to ruleDao.getAll()
        }
        val txs = rawTxs.map { tx ->
            BackupTransactionDto(
                id = tx.id,
                kind = tx.kind,
                amountMinor = tx.amountMinor,
                currency = tx.currency,
                merchant = tx.merchant,
                note = tx.note,
                occurredAtMillis = tx.occurredAtMillis,
                source = tx.source,
                category = tx.category,
                accountTag = tx.accountTag,
                txnId = tx.txnId,
                feeMinor = tx.feeMinor,
                reportedBalanceMinor = tx.reportedBalanceMinor,
                needsReview = tx.needsReview,
                receiptPath = tx.receiptPath,
                updatedAtMillis = tx.updatedAtMillis,
            )
        }
        val rules = rawRules.map { r ->
            BackupRuleDto(
                merchantKey = r.merchantKey,
                displayMerchant = r.displayMerchant,
                category = r.category,
                updatedAtMillis = r.updatedAtMillis,
            )
        }
        val payload = BackupPayload(
            exportedAtMillis = System.currentTimeMillis(),
            transactions = txs,
            categoryRules = rules,
        )
        BackupArchiveCodec.seal(payload, passphrase)
    }

    suspend fun restoreFromEncryptedBytes(
        archiveBytes: ByteArray,
        passphrase: String,
        replaceExisting: Boolean,
    ): Result<RestoreSummary> = withContext(io) {
        val payload = BackupArchiveCodec.open(archiveBytes, passphrase).getOrElse { err ->
            return@withContext Result.failure(err)
        }

        val txEntities = payload.transactions.mapNotNull { dto ->
            val kind = runCatching { TransactionKind.valueOf(dto.kind) }.getOrNull() ?: return@mapNotNull null
            val mag = if (dto.amountMinor == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(dto.amountMinor)
            if (mag == 0L || dto.merchant.isBlank()) return@mapNotNull null
            val signedMinor = if (kind == TransactionKind.INCOME) mag else -mag
            val category = runCatching { TransactionCategory.valueOf(dto.category) }
                .getOrDefault(TransactionCategory.UNCATEGORISED)
            val accountTag = runCatching { AccountTag.valueOf(dto.accountTag) }
                .getOrDefault(AccountTag.CASH)
            val source = runCatching { TransactionSource.valueOf(dto.source) }
                .getOrDefault(TransactionSource.MANUAL)

            TransactionEntity(
                id = dto.id,
                kind = kind.name,
                amountMinor = signedMinor,
                currency = dto.currency.takeIf { it.length == 3 } ?: "BDT",
                merchant = dto.merchant.trim(),
                note = dto.note?.trim()?.takeIf { it.isNotEmpty() },
                occurredAtMillis = dto.occurredAtMillis,
                source = source.name,
                category = category.name,
                accountTag = accountTag.name,
                txnId = dto.txnId?.trim()?.takeIf { it.isNotEmpty() },
                feeMinor = dto.feeMinor.coerceAtLeast(0L),
                reportedBalanceMinor = dto.reportedBalanceMinor,
                needsReview = dto.needsReview,
                receiptPath = dto.receiptPath?.takeIf { path -> java.io.File(path).exists() },
                updatedAtMillis = dto.updatedAtMillis,
            )
        }
        val ruleEntities = payload.categoryRules.mapNotNull { r ->
            if (r.merchantKey.isBlank()) return@mapNotNull null
            val category = runCatching { TransactionCategory.valueOf(r.category) }
                .getOrDefault(TransactionCategory.UNCATEGORISED)
            MerchantCategoryRuleEntity(
                merchantKey = r.merchantKey,
                displayMerchant = r.displayMerchant.ifBlank { r.merchantKey },
                category = category.name,
                updatedAtMillis = r.updatedAtMillis,
            )
        }

        db.withTransaction {
            if (replaceExisting) {
                transactionDao.deleteAll()
                syncStateDao.deleteAll()
                ruleDao.deleteAll()
            } else {
                // Prevent UNIQUE(txn_id) REPLACE from dropping an unrelated UUID
                // row silently and leaving its old sync_state row as a tombstone.
                for (entity in txEntities) {
                    val key = entity.txnId ?: continue
                    val collision = transactionDao.getByTxnId(key)
                    if (collision != null && collision.id != entity.id) {
                        transactionDao.deleteById(collision.id)
                        syncStateDao.deleteById(collision.id)
                    }
                }
            }
            if (txEntities.isNotEmpty()) {
                transactionDao.upsertAll(txEntities)
                syncStateDao.upsertAll(
                    txEntities.map {
                        SyncStateEntity(
                            transactionId = it.id,
                            status = SyncStatus.PENDING.name,
                            lastAttemptAtMillis = null,
                            lastError = null,
                        )
                    },
                )
            }
            for (rule in ruleEntities) {
                ruleDao.upsert(rule)
            }
        }
        if (replaceExisting) {
            syncAnchors.clear()
        }
        syncScheduler.enqueueNow()
        Result.success(
            RestoreSummary(
                transactionsRestored = txEntities.size,
                rulesRestored = ruleEntities.size,
            ),
        )
    }

    private fun effectiveDriveClientId(): String =
        prefs.getCustomDriveClientId()?.trim()?.takeIf { it.isNotEmpty() }
            ?: BuildConfig.GOOGLE_DRIVE_CLIENT_ID.trim()

    suspend fun completeOAuthAuthorization(
        code: String,
        codeVerifier: String,
        redirectUri: String,
    ): Result<Unit> {
        val clientId = effectiveDriveClientId()
        if (clientId.isEmpty()) {
            return Result.failure(IllegalStateException("Enter your Google Drive OAuth Client ID first"))
        }
        val tokenRes = driveClient.exchangeAuthorizationCode(
            clientId = clientId,
            code = code,
            codeVerifier = codeVerifier,
            redirectUri = redirectUri,
        )
        return tokenRes.map { tok ->
            val expiresAt = System.currentTimeMillis() + (tok.expiresInSeconds * 1000L)
            prefs.saveDriveTokens(tok.accessToken, tok.refreshToken, expiresAt)
        }
    }

    suspend fun backupNowToDrive(): Result<DriveBackupFile> {
        val passphrase = prefs.getPassphrase()
        if (passphrase.isNullOrBlank()) {
            return Result.failure(IllegalStateException("Set an encryption passphrase before backing up"))
        }
        val accessToken = resolveValidAccessToken().getOrElse { return Result.failure(it) }
        val bytes = exportEncryptedSnapshot(passphrase).getOrElse { return Result.failure(it) }
        val meta = BackupArchiveCodec.peekMetadata(bytes)

        val existingFileId = prefs.currentSnapshot().lastRemoteFileId
            ?: driveClient.listLatestBackup(accessToken).getOrNull()?.id

        val uploaded = driveClient.uploadOrUpdateBackup(accessToken, bytes, existingFileId)
        uploaded.fold(
            onSuccess = { file ->
                prefs.recordBackupResult(
                    timestampMillis = System.currentTimeMillis(),
                    itemCount = meta?.itemCount ?: 0,
                    remoteFileId = file.id,
                    status = "Backed up (${meta?.itemCount ?: 0} transactions)",
                )
            },
            onFailure = { err ->
                prefs.recordBackupResult(
                    timestampMillis = null,
                    itemCount = null,
                    remoteFileId = null,
                    status = "Backup failed: ${err.message}",
                )
            },
        )
        return uploaded
    }

    suspend fun restoreLatestFromDrive(
        passphrase: String,
        replaceExisting: Boolean,
    ): Result<RestoreSummary> {
        val accessToken = resolveValidAccessToken().getOrElse { return Result.failure(it) }
        val latest = driveClient.listLatestBackup(accessToken).getOrElse { return Result.failure(it) }
            ?: return Result.failure(IllegalStateException("No HisabKora backup found in Google Drive appDataFolder"))
        val bytes = driveClient.downloadBackup(accessToken, latest.id).getOrElse { return Result.failure(it) }
        return restoreFromEncryptedBytes(bytes, passphrase, replaceExisting)
    }

    private suspend fun resolveValidAccessToken(): Result<String> {
        val token = prefs.getDriveAccessToken()
        val refresh = prefs.getDriveRefreshToken()
        val expiresAt = prefs.getDriveTokenExpiresAtMillis()
        val now = System.currentTimeMillis()

        if (!token.isNullOrBlank() && expiresAt - 60_000L > now) {
            return Result.success(token)
        }
        val clientId = effectiveDriveClientId()
        if (!refresh.isNullOrBlank() && clientId.isNotEmpty()) {
            val refreshed = driveClient.refreshAccessToken(clientId, refresh)
            if (refreshed.isSuccess) {
                val tok = refreshed.getOrThrow()
                prefs.saveDriveTokens(
                    tok.accessToken,
                    tok.refreshToken ?: refresh,
                    now + tok.expiresInSeconds * 1000L,
                )
                return Result.success(tok.accessToken)
            }
        }
        return if (!token.isNullOrBlank()) {
            Result.success(token)
        } else {
            Result.failure(IllegalStateException("Google Drive is not connected"))
        }
    }
}
