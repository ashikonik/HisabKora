package com.hisabkora.app.presentation.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisabkora.app.R
import com.hisabkora.app.domain.repo.AuthState
import com.hisabkora.app.domain.sync.SyncState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthScreen(
    onSignedIn: () -> Unit,
    onCancel: () -> Unit,
    onSyncNow: () -> Unit = {},
    onOpenCategoryRules: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: AuthViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val syncState by viewModel.syncState.collectAsStateWithLifecycle()
    val oneTimeRecoveryCode by viewModel.oneTimeRecoveryCode.collectAsStateWithLifecycle()
    val event by viewModel.events.collectAsStateWithLifecycle()

    var handled by remember { mutableStateOf(false) }
    LaunchedEffect(event) {
        if (event is AuthEvent.SignedIn && !handled) {
            handled = true
            viewModel.consumeEvent()
            onSignedIn()
        }
    }

    when (val currentAuth = authState) {
        is AuthState.SignedIn -> SignedInAccountScreen(
            email = currentAuth.email,
            syncState = syncState,
            oneTimeRecoveryCode = oneTimeRecoveryCode,
            statusMessage = state.statusMessage,
            errorMessage = state.errorMessage,
            onDismissRecoveryCode = viewModel::dismissOneTimeRecoveryCode,
            onRegenerateRecoveryCode = viewModel::regenerateRecoveryCode,
            onChangePassword = viewModel::changePassword,
            onSyncNow = onSyncNow,
            onOpenCategoryRules = onOpenCategoryRules,
            onOpenBackup = onOpenBackup,
            onSignOut = viewModel::signOut,
            onBack = onCancel,
            modifier = modifier,
        )

        AuthState.SignedOut -> AuthContent(
            state = state,
            onEmailChange = viewModel::onEmailChange,
            onPasswordChange = viewModel::onPasswordChange,
            onDisplayNameChange = viewModel::onDisplayNameChange,
            onRecoveryCodeChange = viewModel::onRecoveryCodeChange,
            onToggleMode = viewModel::toggleMode,
            onOpenResetMode = viewModel::openResetPasswordMode,
            onSubmit = viewModel::submit,
            onCancel = onCancel,
            onOpenCategoryRules = onOpenCategoryRules,
            onOpenBackup = onOpenBackup,
            modifier = modifier,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SignedInAccountScreen(
    email: String,
    syncState: SyncState,
    oneTimeRecoveryCode: String?,
    statusMessage: String?,
    errorMessage: String?,
    onDismissRecoveryCode: () -> Unit,
    onRegenerateRecoveryCode: () -> Unit,
    onChangePassword: (String, String) -> Unit,
    onSyncNow: () -> Unit,
    onOpenCategoryRules: () -> Unit,
    onOpenBackup: () -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showChangePassword by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.account_title)) },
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
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.account_signed_in_as),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = email,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = "Pending: ${syncState.pending} · Failed: ${syncState.failed}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            oneTimeRecoveryCode?.let { code ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Save your offline recovery code (shown once)",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = code,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        TextButton(onClick = onDismissRecoveryCode) {
                            Text("I saved it")
                        }
                    }
                }
            }

            statusMessage?.let { msg ->
                Text(
                    text = msg,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            errorMessage?.let { err ->
                Text(
                    text = err,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Button(
                onClick = onSyncNow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.account_sync_now))
            }

            OutlinedButton(
                onClick = onOpenBackup,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.backup_title))
            }

            OutlinedButton(
                onClick = onOpenCategoryRules,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.category_rules_title))
            }

            OutlinedButton(
                onClick = onRegenerateRecoveryCode,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.auth_regenerate_recovery))
            }

            OutlinedButton(
                onClick = { showChangePassword = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.auth_change_password))
            }

            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.auth_action_sign_out))
            }
        }
    }

    if (showChangePassword) {
        ChangePasswordDialog(
            onDismiss = { showChangePassword = false },
            onConfirm = { cur, next ->
                onChangePassword(cur, next)
                showChangePassword = false
            },
        )
    }
}

@Composable
private fun ChangePasswordDialog(
    onDismiss: () -> Unit,
    onConfirm: (currentPassword: String, newPassword: String) -> Unit,
) {
    var cur by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.auth_change_password)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = cur,
                    onValueChange = { cur = it },
                    label = { Text("Current password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = next,
                    onValueChange = { next = it },
                    label = { Text("New password (min 8 chars)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(cur, next) },
                enabled = cur.isNotEmpty() && next.length >= 8,
            ) {
                Text(stringResource(R.string.entry_action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.entry_action_cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthContent(
    state: AuthUiState,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onDisplayNameChange: (String) -> Unit,
    onRecoveryCodeChange: (String) -> Unit = {},
    onToggleMode: () -> Unit,
    onOpenResetMode: () -> Unit = {},
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
    onOpenCategoryRules: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val errorMask = state.errors
    val isRegister = state.mode == AuthUiState.Mode.REGISTER
    val isReset = state.mode == AuthUiState.Mode.RESET_PASSWORD

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            when {
                                isRegister -> R.string.auth_action_register
                                isReset -> R.string.auth_action_reset_password
                                else -> R.string.auth_action_sign_in
                            },
                        ),
                    )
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
            if (isRegister) {
                OutlinedTextField(
                    value = state.displayName,
                    onValueChange = onDisplayNameChange,
                    label = { Text(stringResource(R.string.auth_label_display_name)) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            OutlinedTextField(
                value = state.email,
                onValueChange = onEmailChange,
                label = { Text(stringResource(R.string.auth_label_email)) },
                isError = AuthUiState.Errors.isActive(errorMask, AuthUiState.Errors.EMAIL_REQUIRED) ||
                    AuthUiState.Errors.isActive(errorMask, AuthUiState.Errors.EMAIL_INVALID),
                supportingText = {
                    when {
                        AuthUiState.Errors.isActive(errorMask, AuthUiState.Errors.EMAIL_REQUIRED) ->
                            Text(stringResource(R.string.auth_error_email_required))
                        AuthUiState.Errors.isActive(errorMask, AuthUiState.Errors.EMAIL_INVALID) ->
                            Text(stringResource(R.string.auth_error_email_invalid))
                        else -> {}
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next,
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            if (isReset) {
                OutlinedTextField(
                    value = state.recoveryCode,
                    onValueChange = onRecoveryCodeChange,
                    label = { Text(stringResource(R.string.auth_label_recovery_code)) },
                    placeholder = { Text("HKRC-XXXX-XXXX-XXXX-XXXX") },
                    isError = AuthUiState.Errors.isActive(errorMask, AuthUiState.Errors.RECOVERY_REQUIRED),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            OutlinedTextField(
                value = state.password,
                onValueChange = onPasswordChange,
                label = {
                    Text(
                        if (isReset) "New password" else stringResource(R.string.auth_label_password),
                    )
                },
                isError = AuthUiState.Errors.isActive(errorMask, AuthUiState.Errors.PASSWORD_REQUIRED) ||
                    AuthUiState.Errors.isActive(errorMask, AuthUiState.Errors.PASSWORD_TOO_SHORT),
                supportingText = {
                    when {
                        AuthUiState.Errors.isActive(errorMask, AuthUiState.Errors.PASSWORD_REQUIRED) ->
                            Text(stringResource(R.string.auth_error_password_required))
                        AuthUiState.Errors.isActive(errorMask, AuthUiState.Errors.PASSWORD_TOO_SHORT) ->
                            Text(stringResource(R.string.auth_password_min))
                        else -> {}
                    }
                },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Button(
                onClick = onSubmit,
                enabled = !state.isSubmitting,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(end = 8.dp),
                        strokeWidth = 2.dp,
                    )
                }
                Text(
                    stringResource(
                        when {
                            isRegister -> R.string.auth_action_register
                            isReset -> R.string.auth_action_reset_password
                            else -> R.string.auth_action_sign_in
                        },
                    ),
                )
            }

            state.statusMessage?.let { msg ->
                Text(
                    text = msg,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            state.errorMessage?.let { message ->
                Text(
                    text = message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                TextButton(onClick = onToggleMode) {
                    Text(
                        stringResource(
                            if (isRegister || isReset) R.string.auth_toggle_to_login
                            else R.string.auth_toggle_to_register,
                        ),
                    )
                }
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.entry_action_cancel))
                }
            }

            if (!isReset) {
                TextButton(onClick = onOpenResetMode) {
                    Text(stringResource(R.string.auth_forgot_password))
                }
            }

            OutlinedButton(
                onClick = onOpenBackup,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.backup_title))
            }

            OutlinedButton(
                onClick = onOpenCategoryRules,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.category_rules_title))
            }
        }
    }
}
