package com.hisabkora.app.presentation.backup

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisabkora.app.R
import com.hisabkora.app.data.backup.BackupSchedule
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BackupViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()

    var passphraseInput by remember { mutableStateOf("") }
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
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.backup_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Status summary
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.backup_e2e_heading),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    val lastTime = state.settings.lastBackupAtMillis?.let { millis ->
                        DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.US)
                            .withZone(ZoneId.systemDefault())
                            .format(Instant.ofEpochMilli(millis))
                    } ?: stringResource(R.string.backup_never)
                    Text(
                        text = "Last backup: $lastTime",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = "Encrypted with AES-256-GCM + PBKDF2 before leaving this device.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    state.settings.lastBackupStatus?.let { last ->
                        Text(text = last, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            state.statusMessage?.let { msg ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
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
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.backup_passphrase_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = if (state.settings.hasPassphrase) {
                            "A backup passphrase is saved. Keep a copy offline — without it, encrypted backups cannot be unlocked."
                        } else {
                            "Choose a passphrase (min 6 chars) used to encrypt Google Drive and local .hkbak backups."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = passphraseInput,
                        onValueChange = { passphraseInput = it },
                        label = { Text(stringResource(R.string.backup_passphrase_label)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { viewModel.savePassphrase(passphraseInput) },
                        enabled = !state.isBusy,
                    ) {
                        Text(stringResource(R.string.backup_passphrase_save))
                    }
                }
            }

            // Google Drive appDataFolder section
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.backup_drive_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (!state.isDriveClientConfigured) {
                        Text(
                            text = stringResource(R.string.backup_drive_not_configured),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (!state.settings.isDriveConnected) {
                        Text(
                            text = "Back up silently into Google Drive's hidden appDataFolder — identical to WhatsApp backup isolation.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = {
                                val url = viewModel.startDriveConnect() ?: return@Button
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            },
                            enabled = !state.isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.backup_drive_connect))
                        }
                        if (state.awaitOAuthCode) {
                            OutlinedTextField(
                                value = manualOAuthCode,
                                onValueChange = { manualOAuthCode = it },
                                label = { Text("Authorization code (if not auto-returned)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedButton(
                                onClick = { viewModel.completeOAuthCode(manualOAuthCode) },
                                enabled = !state.isBusy && manualOAuthCode.isNotBlank(),
                            ) {
                                Text("Complete Drive connection")
                            }
                        }
                    } else {
                        Text(
                            text = "Connected to Google Drive (appDataFolder)",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = viewModel::backupNowToDrive,
                                enabled = !state.isBusy,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(R.string.backup_now))
                            }
                            OutlinedButton(
                                onClick = { showDriveRestoreDialog = true },
                                enabled = !state.isBusy,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(R.string.backup_restore))
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BackupSchedule.entries.forEach { sched ->
                                FilterChip(
                                    selected = state.settings.schedule == sched,
                                    onClick = { viewModel.setSchedule(sched) },
                                    label = { Text(sched.label) },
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

            // Local encrypted .hkbak export / import (zero cloud setup needed)
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.backup_local_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = "Export or restore a single encrypted .hkbak snapshot file directly on device storage.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { exportFileLauncher.launch("hisabkora-backup.hkbak") },
                            enabled = !state.isBusy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.backup_local_export))
                        }
                        OutlinedButton(
                            onClick = { importFileLauncher.launch(arrayOf("*/*")) },
                            enabled = !state.isBusy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.backup_local_import))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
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
