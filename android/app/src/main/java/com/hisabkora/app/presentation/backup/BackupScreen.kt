package com.hisabkora.app.presentation.backup

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisabkora.app.BuildConfig
import com.hisabkora.app.R
import com.hisabkora.app.data.backup.BackupSchedule
import com.hisabkora.app.presentation.components.PrototypeBackHeader
import com.hisabkora.app.presentation.components.PrototypeCard
import com.hisabkora.app.presentation.components.PrototypeFieldCard
import com.hisabkora.app.presentation.components.PrototypePillChip
import com.hisabkora.app.presentation.components.PrototypePrimaryButton
import com.hisabkora.app.presentation.components.PrototypeSecondaryButton
import com.hisabkora.app.presentation.theme.cardSurfaceColor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun BackupScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BackupViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()

    var passphraseInput by remember { mutableStateOf("") }
    var driveClientIdInput by remember(state.settings.customDriveClientId) {
        mutableStateOf(state.effectiveDriveClientId)
    }
    var manualOAuthCode by remember { mutableStateOf("") }
    var restoreSourceUri by remember { mutableStateOf<Uri?>(null) }
    var showDriveRestoreDialog by remember { mutableStateOf(false) }

    val exportFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri != null) {
            viewModel.exportToUri(context, uri, passphraseInput)
        }
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            restoreSourceUri = uri
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            PrototypeBackHeader(
                title = "Encrypted backup",
                onBack = onBack,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val lastTime = state.settings.lastBackupAtMillis?.let { millis ->
                DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.US)
                    .withZone(ZoneId.systemDefault())
                    .format(Instant.ofEpochMilli(millis))
            } ?: stringResource(R.string.backup_never)

            // Mint Hero Card matching M9b
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Your backup.\nOnly your key.",
                        fontSize = 24.sp,
                        lineHeight = 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = "Encrypted Backup · Google Drive App Data",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = cardSurfaceColor(),
                    ) {
                        Text(
                            text = "End-to-end encrypted · Last: $lastTime",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                    state.settings.lastBackupStatus?.let { last ->
                        Text(
                            text = last,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                        )
                    }
                }
            }

            state.statusMessage?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }

            state.errorMessage?.let { err ->
                Text(
                    text = err,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            // Passphrase setup
            PrototypeCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.backup_passphrase_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (state.settings.hasPassphrase) {
                            "End-to-end encryption passphrase is set. Keep a copy offline — required when restoring."
                        } else {
                            "Choose a passphrase (min 6 chars) used to encrypt Google Drive and local .hkbak backups."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PrototypeFieldCard(
                        label = stringResource(R.string.backup_passphrase_label),
                        value = passphraseInput,
                        onValueChange = { passphraseInput = it },
                        placeholder = "Minimum 6 characters",
                        visualTransformation = PasswordVisualTransformation(),
                    )
                    PrototypePrimaryButton(
                        text = stringResource(R.string.backup_passphrase_save),
                        onClick = { viewModel.savePassphrase(passphraseInput) },
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Google Drive appDataFolder section
            PrototypeCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.backup_drive_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    if (!state.settings.isDriveConnected) {
                        Text(
                            text = "App Data Folder · Private to HisabKora — identical to WhatsApp backup isolation.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (BuildConfig.GOOGLE_DRIVE_CLIENT_ID.isBlank()) {
                            Text(
                                text = "Package: ${BuildConfig.APPLICATION_ID}\nRedirect URI: ${BuildConfig.APPLICATION_ID}:/oauth2redirect\nSee docs/google-drive-setup.md for setup steps.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            PrototypeFieldCard(
                                label = "Google Drive OAuth Client ID",
                                value = driveClientIdInput,
                                onValueChange = { driveClientIdInput = it },
                                placeholder = "1234567890-abcdefg.apps.googleusercontent.com",
                            )
                            PrototypeSecondaryButton(
                                text = "Save Client ID",
                                onClick = { viewModel.saveDriveClientId(driveClientIdInput) },
                                enabled = !state.isBusy,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (state.isDriveClientConfigured) {
                            PrototypePrimaryButton(
                                text = stringResource(R.string.backup_drive_connect),
                                onClick = {
                                    val url = viewModel.startDriveConnect() ?: return@PrototypePrimaryButton
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                },
                                enabled = !state.isBusy,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (state.awaitOAuthCode) {
                            PrototypeFieldCard(
                                label = "Authorization code (if not auto-returned)",
                                value = manualOAuthCode,
                                onValueChange = { manualOAuthCode = it },
                                placeholder = "Paste OAuth code",
                            )
                            PrototypeSecondaryButton(
                                text = "Complete Drive connection",
                                onClick = { viewModel.completeOAuthCode(manualOAuthCode) },
                                enabled = !state.isBusy && manualOAuthCode.isNotBlank(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    } else {
                        Text(
                            text = "App Data Folder · Connected",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        PrototypePrimaryButton(
                            text = stringResource(R.string.backup_now),
                            onClick = viewModel::backupNowToDrive,
                            enabled = !state.isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        PrototypeSecondaryButton(
                            text = stringResource(R.string.backup_restore),
                            onClick = { showDriveRestoreDialog = true },
                            enabled = !state.isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = "Auto-backup frequency",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BackupSchedule.entries.forEach { sched ->
                                PrototypePillChip(
                                    text = sched.label,
                                    selected = state.settings.schedule == sched,
                                    onClick = { viewModel.setSchedule(sched) },
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.backup_wifi_only),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Switch(
                                checked = state.settings.wifiOnly,
                                onCheckedChange = viewModel::setWifiOnly,
                            )
                        }
                        TextButton(onClick = viewModel::disconnectDrive) {
                            Text(stringResource(R.string.backup_drive_disconnect))
                        }
                    }
                }
            }

            // Local encrypted .hkbak export / import
            PrototypeCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.backup_local_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Export or restore a single encrypted .hkbak snapshot file directly on device storage.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrototypePrimaryButton(
                            text = stringResource(R.string.backup_local_export),
                            onClick = { exportFileLauncher.launch("hisabkora-backup.hkbak") },
                            enabled = !state.isBusy,
                            modifier = Modifier.weight(1f),
                        )
                        PrototypeSecondaryButton(
                            text = stringResource(R.string.backup_local_import),
                            onClick = { importFileLauncher.launch(arrayOf("*/*")) },
                            enabled = !state.isBusy,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    restoreSourceUri?.let { uri ->
        RestorePassphraseDialog(
            title = "Restore from .hkbak file",
            initialPassphrase = passphraseInput,
            onDismiss = { restoreSourceUri = null },
            onConfirm = { pw, replaceExisting ->
                viewModel.restoreFromUri(context, uri, pw, replaceExisting)
                restoreSourceUri = null
            },
        )
    }

    if (showDriveRestoreDialog) {
        RestorePassphraseDialog(
            title = "Restore from Google Drive",
            initialPassphrase = passphraseInput,
            onDismiss = { showDriveRestoreDialog = false },
            onConfirm = { pw, replaceExisting ->
                viewModel.restoreFromDrive(pw, replaceExisting)
                showDriveRestoreDialog = false
            },
        )
    }
}

@Composable
private fun RestorePassphraseDialog(
    title: String,
    initialPassphrase: String,
    onDismiss: () -> Unit,
    onConfirm: (passphrase: String, replaceExisting: Boolean) -> Unit,
) {
    var pw by remember { mutableStateOf(initialPassphrase) }
    var replaceExisting by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = pw,
                    onValueChange = { pw = it },
                    label = { Text(stringResource(R.string.backup_passphrase_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = replaceExisting, onCheckedChange = { replaceExisting = it })
                    Text(
                        text = "Replace all existing local transactions (unchecked = merge)",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(pw, replaceExisting) }) {
                Text(stringResource(R.string.backup_restore))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.entry_action_cancel))
            }
        },
    )
}
