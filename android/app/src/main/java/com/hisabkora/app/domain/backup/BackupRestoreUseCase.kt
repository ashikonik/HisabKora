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
import com.hisabkora.app.domain.sync.SyncStatus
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
    private val io: CoroutineDispatcher,
) {

    suspend fun exportEncryptedSnapshot(passphrase: String): Result<ByteArray> = withContext(io) {
        val txs = transactionDao.getAll().map { tx ->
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
        val rules = ruleDao.getAll().map { r ->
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

        val txEntities = payload.transactions.map { dto ->
            TransactionEntity(
                id = dto.id,
                kind = dto.kind,
                amountMinor = dto.amountMinor,
                currency = dto.currency,
                merchant = dto.merchant,
                note = dto.note,
                occurredAtMillis = dto.occurredAtMillis,
                source = dto.source,
                category = dto.category,
                accountTag = dto.accountTag,
                txnId = dto.txnId,
                feeMinor = dto.feeMinor,
                reportedBalanceMinor = dto.reportedBalanceMinor,
                needsReview = dto.needsReview,
                receiptPath = dto.receiptPath?.takeIf { path -> java.io.File(path).exists() },
                updatedAtMillis = dto.updatedAtMillis,
            )
        }
        val ruleEntities = payload.categoryRules.map { r ->
            MerchantCategoryRuleEntity(
                merchantKey = r.merchantKey,
                displayMerchant = r.displayMerchant,
                category = r.category,
                updatedAtMillis = r.updatedAtMillis,
            )
        }

        db.withTransaction {
            if (replaceExisting) {
                transactionDao.deleteAll()
                syncStateDao.deleteAll()
                ruleDao.deleteAll()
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
