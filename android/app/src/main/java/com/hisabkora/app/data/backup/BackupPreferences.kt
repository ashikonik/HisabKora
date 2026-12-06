package com.hisabkora.app.data.backup

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject
import javax.inject.Singleton

enum class BackupSchedule(val label: String) {
    OFF("Off"),
    DAILY("Daily"),
    WEEKLY("Weekly"),
}

data class BackupSettingsSnapshot(
    val schedule: BackupSchedule = BackupSchedule.OFF,
    val wifiOnly: Boolean = true,
    val hasPassphrase: Boolean = false,
    val customDriveClientId: String = "",
    val isDriveConnected: Boolean = false,
    val lastBackupAtMillis: Long? = null,
    val lastBackupItemCount: Int = 0,
    val lastRemoteFileId: String? = null,
    val lastBackupStatus: String? = null,
)

interface BackupPreferences {
    fun observeSettings(): Flow<BackupSettingsSnapshot>
    fun currentSnapshot(): BackupSettingsSnapshot
    fun setSchedule(schedule: BackupSchedule)
    fun setWifiOnly(wifiOnly: Boolean)
    fun getPassphrase(): String?
    fun setPassphrase(passphrase: String?)
    fun getCustomDriveClientId(): String?
    fun setCustomDriveClientId(clientId: String?)
    fun getDriveAccessToken(): String?
    fun getDriveRefreshToken(): String?
    fun getDriveTokenExpiresAtMillis(): Long
    fun saveDriveTokens(accessToken: String, refreshToken: String?, expiresAtMillis: Long)
    fun clearDriveTokens()
    fun recordBackupResult(timestampMillis: Long?, itemCount: Int?, remoteFileId: String?, status: String?)
}

@Singleton
class BackupSettingsStore @Inject constructor(
    @ApplicationContext context: Context,
) : BackupPreferences {

    private val prefs: SharedPreferences = createEncryptedOrFallbackPrefs(context)
    private val snapshotFlow = MutableStateFlow(readSnapshot())

    override fun observeSettings(): Flow<BackupSettingsSnapshot> = snapshotFlow

    override fun currentSnapshot(): BackupSettingsSnapshot = snapshotFlow.value

    override fun setSchedule(schedule: BackupSchedule) {
        prefs.edit().putString(KEY_SCHEDULE, schedule.name).apply()
        snapshotFlow.value = readSnapshot()
    }

    override fun setWifiOnly(wifiOnly: Boolean) {
        prefs.edit().putBoolean(KEY_WIFI_ONLY, wifiOnly).apply()
        snapshotFlow.value = readSnapshot()
    }

    override fun getPassphrase(): String? = prefs.getString(KEY_PASSPHRASE, null)

    override fun setPassphrase(passphrase: String?) {
        prefs.edit().apply {
            if (passphrase.isNullOrEmpty()) remove(KEY_PASSPHRASE) else putString(KEY_PASSPHRASE, passphrase)
        }.apply()
        snapshotFlow.value = readSnapshot()
    }

    override fun getCustomDriveClientId(): String? = prefs.getString(KEY_CUSTOM_DRIVE_CLIENT_ID, null)

    override fun setCustomDriveClientId(clientId: String?) {
        prefs.edit().apply {
            if (clientId.isNullOrBlank()) {
                remove(KEY_CUSTOM_DRIVE_CLIENT_ID)
            } else {
                putString(KEY_CUSTOM_DRIVE_CLIENT_ID, clientId.trim())
            }
        }.apply()
        snapshotFlow.value = readSnapshot()
    }

    override fun getDriveAccessToken(): String? = prefs.getString(KEY_ACCESS_TOKEN, null)

    override fun getDriveRefreshToken(): String? = prefs.getString(KEY_REFRESH_TOKEN, null)

    override fun getDriveTokenExpiresAtMillis(): Long = prefs.getLong(KEY_EXPIRES_AT, 0L)

    override fun saveDriveTokens(
        accessToken: String,
        refreshToken: String?,
        expiresAtMillis: Long,
    ) {
        prefs.edit().apply {
            putString(KEY_ACCESS_TOKEN, accessToken)
            if (!refreshToken.isNullOrBlank()) {
                putString(KEY_REFRESH_TOKEN, refreshToken)
            }
            putLong(KEY_EXPIRES_AT, expiresAtMillis)
        }.apply()
        snapshotFlow.value = readSnapshot()
    }

    override fun clearDriveTokens() {
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_EXPIRES_AT)
            .remove(KEY_REMOTE_FILE_ID)
            .apply()
        snapshotFlow.value = readSnapshot()
    }

    override fun recordBackupResult(
        timestampMillis: Long?,
        itemCount: Int?,
        remoteFileId: String?,
        status: String?,
    ) {
        prefs.edit().apply {
            if (timestampMillis != null) putLong(KEY_LAST_BACKUP_AT, timestampMillis)
            if (itemCount != null) putInt(KEY_LAST_BACKUP_COUNT, itemCount)
            if (remoteFileId != null) putString(KEY_REMOTE_FILE_ID, remoteFileId)
            if (status != null) putString(KEY_LAST_STATUS, status) else remove(KEY_LAST_STATUS)
        }.apply()
        snapshotFlow.value = readSnapshot()
    }

    private fun readSnapshot(): BackupSettingsSnapshot {
        val scheduleName = prefs.getString(KEY_SCHEDULE, BackupSchedule.OFF.name)
        val schedule = BackupSchedule.entries.firstOrNull { it.name == scheduleName } ?: BackupSchedule.OFF
        val hasToken = !prefs.getString(KEY_ACCESS_TOKEN, null).isNullOrBlank() ||
            !prefs.getString(KEY_REFRESH_TOKEN, null).isNullOrBlank()
        val lastAt = prefs.getLong(KEY_LAST_BACKUP_AT, -1L).takeIf { it > 0L }
        return BackupSettingsSnapshot(
            schedule = schedule,
            wifiOnly = prefs.getBoolean(KEY_WIFI_ONLY, true),
            hasPassphrase = !prefs.getString(KEY_PASSPHRASE, null).isNullOrBlank(),
            customDriveClientId = prefs.getString(KEY_CUSTOM_DRIVE_CLIENT_ID, null)?.trim().orEmpty(),
            isDriveConnected = hasToken,
            lastBackupAtMillis = lastAt,
            lastBackupItemCount = prefs.getInt(KEY_LAST_BACKUP_COUNT, 0),
            lastRemoteFileId = prefs.getString(KEY_REMOTE_FILE_ID, null),
            lastBackupStatus = prefs.getString(KEY_LAST_STATUS, null),
        )
    }

    private companion object {
        const val PREFS_NAME = "hisabkora_backup_prefs"
        const val KEY_SCHEDULE = "schedule"
        const val KEY_WIFI_ONLY = "wifi_only"
        const val KEY_PASSPHRASE = "e2e_passphrase"
        const val KEY_CUSTOM_DRIVE_CLIENT_ID = "custom_drive_client_id"
        const val KEY_ACCESS_TOKEN = "drive_access_token"
        const val KEY_REFRESH_TOKEN = "drive_refresh_token"
        const val KEY_EXPIRES_AT = "drive_token_expires_at"
        const val KEY_LAST_BACKUP_AT = "last_backup_at"
        const val KEY_LAST_BACKUP_COUNT = "last_backup_count"
        const val KEY_REMOTE_FILE_ID = "remote_file_id"
        const val KEY_LAST_STATUS = "last_backup_status"

        fun createEncryptedOrFallbackPrefs(context: Context): SharedPreferences =
            runCatching {
                val masterKey = MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    context,
                    "${PREFS_NAME}_enc",
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                )
            }.getOrElse {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            }
    }
}
