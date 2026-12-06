package com.hisabkora.app.presentation.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisabkora.app.R
import com.hisabkora.app.domain.repo.AuthState
import com.hisabkora.app.domain.sync.SyncState
import com.hisabkora.app.presentation.components.PrototypeBackHeader
import com.hisabkora.app.presentation.components.PrototypeCard
import com.hisabkora.app.presentation.components.PrototypeFieldCard
import com.hisabkora.app.presentation.components.PrototypePillChip
import com.hisabkora.app.presentation.components.PrototypePrimaryButton
import com.hisabkora.app.presentation.components.PrototypeSecondaryButton
import com.hisabkora.app.presentation.theme.cardSurfaceColor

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
        contentWindowInsets = WindowInsets(0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            PrototypeBackHeader(
                title = stringResource(R.string.account_title),
                onBack = onBack,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Mint Hero Card matching M9
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Your accounts, connected.",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = email,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = cardSurfaceColor(),
                    ) {
                        Text(
                            text = "Pending: ${syncState.pending} · Failed: ${syncState.failed}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PrototypePrimaryButton(
                            text = stringResource(R.string.account_sync_now),
                            onClick = onSyncNow,
                            modifier = Modifier.weight(1f),
                        )
                        PrototypeSecondaryButton(
                            text = stringResource(R.string.auth_action_sign_out),
                            onClick = onSignOut,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            oneTimeRecoveryCode?.let { code ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Save your offline recovery code (shown once)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = code,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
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

            // Security & recovery card
            PrototypeCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Security & recovery",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    PrototypeSecondaryButton(
                        text = stringResource(R.string.auth_regenerate_recovery),
                        onClick = onRegenerateRecoveryCode,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    PrototypeSecondaryButton(
                        text = stringResource(R.string.auth_change_password),
                        onClick = { showChangePassword = true },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "Keep your recovery code somewhere safe. No email or OTP needed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Category rules card
            PrototypeCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Less sorting, more clarity.",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Your saved category rules apply automatically to future entries.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PrototypeSecondaryButton(
                        text = stringResource(R.string.category_rules_title),
                        onClick = onOpenCategoryRules,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Encrypted backup card
            PrototypeCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Encrypted Backup",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Google Drive App Data · AES-256-GCM",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PrototypeSecondaryButton(
                        text = "Manage backup →",
                        onClick = onOpenBackup,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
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
        contentWindowInsets = WindowInsets(0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            PrototypeBackHeader(
                title = "Your account",
                onBack = onCancel,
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
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "HisabKora",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "হিসাবকরা · Keep the accounts",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "All core features work without an account",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = "Sign in only when you want to sync across devices.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrototypePillChip(
                    text = stringResource(R.string.auth_action_sign_in),
                    selected = !isRegister && !isReset,
                    onClick = { if (isRegister || isReset) onToggleMode() },
                )
                PrototypePillChip(
                    text = if (isRegister || isReset) {
                        stringResource(R.string.auth_toggle_to_login)
                    } else {
                        stringResource(R.string.auth_toggle_to_register)
                    },
                    selected = isRegister,
                    onClick = onToggleMode,
                )
            }

            if (isRegister) {
                PrototypeFieldCard(
                    label = stringResource(R.string.auth_label_display_name),
                    value = state.displayName,
                    onValueChange = onDisplayNameChange,
                    placeholder = "Your name",
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
            }

            val emailSupport = when {
                AuthUiState.Errors.isActive(errorMask, AuthUiState.Errors.EMAIL_REQUIRED) ->
                    stringResource(R.string.auth_error_email_required)
                AuthUiState.Errors.isActive(errorMask, AuthUiState.Errors.EMAIL_INVALID) ->
                    stringResource(R.string.auth_error_email_invalid)
                else -> null
            }

            PrototypeFieldCard(
                label = stringResource(R.string.auth_label_email),
                value = state.email,
                onValueChange = onEmailChange,
                placeholder = "you@example.com",
                isError = emailSupport != null,
                supportingText = emailSupport,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next,
                ),
            )

            if (isReset) {
                PrototypeFieldCard(
                    label = stringResource(R.string.auth_label_recovery_code),
                    value = state.recoveryCode,
                    onValueChange = onRecoveryCodeChange,
                    placeholder = "HKRC-XXXX-XXXX-XXXX-XXXX",
                    isError = AuthUiState.Errors.isActive(errorMask, AuthUiState.Errors.RECOVERY_REQUIRED),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
            }

            val passwordSupport = when {
                AuthUiState.Errors.isActive(errorMask, AuthUiState.Errors.PASSWORD_REQUIRED) ->
                    stringResource(R.string.auth_error_password_required)
                AuthUiState.Errors.isActive(errorMask, AuthUiState.Errors.PASSWORD_TOO_SHORT) ->
                    stringResource(R.string.auth_password_min)
                else -> null
            }

            PrototypeFieldCard(
                label = if (isReset) "New password" else stringResource(R.string.auth_label_password),
                value = state.password,
                onValueChange = onPasswordChange,
                placeholder = "••••••••",
                isError = passwordSupport != null,
                supportingText = passwordSupport,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                ),
            )

            Button(
                onClick = onSubmit,
                enabled = !state.isSubmitting,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(vertical = 14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.isSubmitting) {
                    CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp), strokeWidth = 2.dp)
                }
                Text(
                    stringResource(
                        when {
                            isRegister -> R.string.auth_action_register
                            isReset -> R.string.auth_action_reset_password
                            else -> R.string.auth_action_sign_in
                        },
                    ),
                    fontWeight = FontWeight.SemiBold,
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

            if (!isReset) {
                TextButton(onClick = onOpenResetMode) {
                    Text(
                        text = stringResource(R.string.auth_forgot_password),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            PrototypeSecondaryButton(
                text = "Continue offline",
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth(),
            )

            PrototypeSecondaryButton(
                text = stringResource(R.string.backup_title),
                onClick = onOpenBackup,
                modifier = Modifier.fillMaxWidth(),
            )

            PrototypeSecondaryButton(
                text = stringResource(R.string.category_rules_title),
                onClick = onOpenCategoryRules,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
