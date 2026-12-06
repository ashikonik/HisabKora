package com.hisabkora.app.presentation.backup

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisabkora.app.BuildConfig
import com.hisabkora.app.data.backup.BackupPreferences
import com.hisabkora.app.data.backup.BackupSchedule
import com.hisabkora.app.data.backup.BackupScheduler
import com.hisabkora.app.data.backup.BackupSettingsSnapshot
import com.hisabkora.app.data.backup.GoogleDriveOAuthHelper
import com.hisabkora.app.data.backup.OAuthPendingCodeStore
import com.hisabkora.app.domain.backup.BackupRestoreUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class BackupUiState(
    val settings: BackupSettingsSnapshot = BackupSettingsSnapshot(),
    val effectiveDriveClientId: String = BuildConfig.GOOGLE_DRIVE_CLIENT_ID.trim(),
    val isDriveClientConfigured: Boolean = effectiveDriveClientId.isNotBlank(),
    val isBusy: Boolean = false,
    val awaitOAuthCode: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

private data class BackupLocalState(
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

@HiltViewModel
class BackupViewModel @Inject constructor(
    private val prefs: BackupPreferences,
    private val backupRestore: BackupRestoreUseCase,
    private val scheduler: BackupScheduler,
    private val oauthPendingCodeStore: OAuthPendingCodeStore,
) : ViewModel() {

    private val localState = MutableStateFlow(BackupLocalState())

    val state: StateFlow<BackupUiState> = combine(
        prefs.observeSettings(),
        localState,
        oauthPendingCodeStore.pendingPkce,
    ) { settings, local, pkce ->
        val clientId = resolveClientId(settings)
        BackupUiState(
            settings = settings,
            effectiveDriveClientId = clientId,
            isDriveClientConfigured = clientId.isNotBlank(),
            isBusy = local.isBusy,
            awaitOAuthCode = pkce != null,
            statusMessage = local.statusMessage,
            errorMessage = local.errorMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = BackupUiState(
            settings = prefs.currentSnapshot(),
            effectiveDriveClientId = resolveClientId(prefs.currentSnapshot()),
            isDriveClientConfigured = resolveClientId(prefs.currentSnapshot()).isNotBlank(),
        ),
    )

    private fun resolveClientId(settings: BackupSettingsSnapshot): String =
        settings.customDriveClientId.trim().ifEmpty { BuildConfig.GOOGLE_DRIVE_CLIENT_ID.trim() }

    fun saveDriveClientId(clientId: String) {
        val clean = clientId.trim()
        if (clean.isEmpty()) {
            prefs.setCustomDriveClientId(null)
            localState.update {
                it.copy(statusMessage = "Cleared custom Google Drive Client ID", errorMessage = null)
            }
            return
        }
        if (!clean.contains(".apps.googleusercontent.com")) {
            localState.update {
                it.copy(
                    errorMessage = "Client ID should end with .apps.googleusercontent.com",
                    statusMessage = null,
                )
            }
            return
        }
        prefs.setCustomDriveClientId(clean)
        localState.update {
            it.copy(statusMessage = "Google Drive Client ID saved on device", errorMessage = null)
        }
    }

    init {
        viewModelScope.launch {
            oauthPendingCodeStore.pendingCode.collect { incoming ->
                if (!incoming.isNullOrBlank() && oauthPendingCodeStore.getPendingPkce() != null) {
                    oauthPendingCodeStore.consumeCode()
                    completeOAuthCode(incoming)
                }
            }
        }
    }

    fun savePassphrase(passphrase: String) {
        val clean = passphrase.trim()
        if (clean.length < 6) {
            localState.update {
                it.copy(errorMessage = "Encryption passphrase must be at least 6 characters", statusMessage = null)
            }
            return
        }
        prefs.setPassphrase(clean)
        localState.update {
            it.copy(statusMessage = "Encryption passphrase saved on device", errorMessage = null)
        }
    }

    fun setSchedule(schedule: BackupSchedule) {
        prefs.setSchedule(schedule)
        scheduler.applySchedule(schedule, prefs.currentSnapshot().wifiOnly)
    }

    fun setWifiOnly(wifiOnly: Boolean) {
        prefs.setWifiOnly(wifiOnly)
        scheduler.applySchedule(prefs.currentSnapshot().schedule, wifiOnly)
    }

    fun startDriveConnect(): String? {
        val clientId = resolveClientId(prefs.currentSnapshot())
        if (clientId.isBlank()) {
            localState.update {
                it.copy(errorMessage = "Enter and save your Google Drive OAuth Client ID first")
            }
            return null
        }
        val pkce = GoogleDriveOAuthHelper.buildAuthorizationRequest(clientId = clientId)
        oauthPendingCodeStore.setPendingPkce(pkce)
        localState.update {
            it.copy(errorMessage = null, statusMessage = null)
        }
        return pkce.authUrl
    }

    fun completeOAuthCode(rawCode: String) {
        val pkce = oauthPendingCodeStore.getPendingPkce() ?: return
        val cleanCode = rawCode.trim()
        if (cleanCode.isEmpty()) return

        localState.update { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            val res = backupRestore.completeOAuthAuthorization(
                code = cleanCode,
                codeVerifier = pkce.codeVerifier,
                redirectUri = pkce.redirectUri,
            )
            res.fold(
                onSuccess = {
                    oauthPendingCodeStore.clearPendingPkce()
                    localState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = "Google Drive connected (appDataFolder)",
                            errorMessage = null,
                        )
                    }
                },
                onFailure = { err ->
                    localState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = err.message ?: "Google Drive authorization failed",
                        )
                    }
                },
            )
        }
    }

    fun disconnectDrive() {
        prefs.clearDriveTokens()
        prefs.setSchedule(BackupSchedule.OFF)
        scheduler.applySchedule(BackupSchedule.OFF, prefs.currentSnapshot().wifiOnly)
        oauthPendingCodeStore.clearPendingPkce()
        localState.update {
            it.copy(statusMessage = "Disconnected Google Drive", errorMessage = null)
        }
    }

    fun backupNowToDrive() {
        localState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
        viewModelScope.launch {
            backupRestore.backupNowToDrive().fold(
                onSuccess = { file ->
                    localState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = "Encrypted backup synced to Drive (${file.name})",
                            errorMessage = null,
                        )
                    }
                },
                onFailure = { err ->
                    localState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = err.message ?: "Drive backup failed",
                        )
                    }
                },
            )
        }
    }

    fun restoreFromDrive(passphrase: String, replaceExisting: Boolean) {
        if (passphrase.isBlank()) {
            localState.update { it.copy(errorMessage = "Enter backup passphrase to decrypt") }
            return
        }
        localState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
        viewModelScope.launch {
            backupRestore.restoreLatestFromDrive(passphrase.trim(), replaceExisting).fold(
                onSuccess = { summary ->
                    localState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = "Restored ${summary.transactionsRestored} transactions & ${summary.rulesRestored} rules",
                            errorMessage = null,
                        )
                    }
                },
                onFailure = { err ->
                    localState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = err.message ?: "Drive restore failed (check passphrase)",
                        )
                    }
                },
            )
        }
    }

    fun exportToUri(context: Context, uri: Uri, passphrase: String) {
        if (passphrase.trim().length < 6) {
            localState.update { it.copy(errorMessage = "Set at least a 6-char passphrase first") }
            return
        }
        localState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
        viewModelScope.launch {
            val res = backupRestore.exportEncryptedSnapshot(passphrase.trim())
            res.fold(
                onSuccess = { bytes ->
                    val writeRes = withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.openOutputStream(uri)?.use { out ->
                                out.write(bytes)
                            } ?: error("Could not open destination file")
                        }
                    }
                    writeRes.fold(
                        onSuccess = {
                            prefs.recordBackupResult(
                                timestampMillis = System.currentTimeMillis(),
                                itemCount = null,
                                remoteFileId = null,
                                status = "Saved encrypted .hkbak file",
                            )
                            localState.update {
                                it.copy(isBusy = false, statusMessage = "Saved encrypted .hkbak backup")
                            }
                        },
                        onFailure = { err ->
                            localState.update { it.copy(isBusy = false, errorMessage = err.message) }
                        },
                    )
                },
                onFailure = { err ->
                    localState.update { it.copy(isBusy = false, errorMessage = err.message) }
                },
            )
        }
    }

    fun restoreFromUri(
        context: Context,
        uri: Uri,
        passphrase: String,
        replaceExisting: Boolean,
    ) {
        if (passphrase.isBlank()) {
            localState.update { it.copy(errorMessage = "Enter backup passphrase to decrypt") }
            return
        }
        localState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
        viewModelScope.launch {
            val readRes = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Could not read selected .hkbak file")
                }
            }
            val bytes = readRes.getOrElse { err ->
                localState.update { it.copy(isBusy = false, errorMessage = err.message) }
                return@launch
            }
            backupRestore.restoreFromEncryptedBytes(bytes, passphrase.trim(), replaceExisting).fold(
                onSuccess = { summary ->
                    localState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = "Restored ${summary.transactionsRestored} transactions & ${summary.rulesRestored} rules",
                        )
                    }
                },
                onFailure = { err ->
                    localState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = err.message ?: "Decrypt failed — verify passphrase",
                        )
                    }
                },
            )
        }
    }
}
