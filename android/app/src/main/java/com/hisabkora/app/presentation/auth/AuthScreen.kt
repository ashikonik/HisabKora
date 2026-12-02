package com.hisabkora.app.presentation.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisabkora.app.R
import com.hisabkora.app.presentation.theme.HisabKoraTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthScreen(
    onSignedIn: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AuthViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val event by viewModel.events.collectAsStateWithLifecycle()

    // One-shot: navigate back exactly once per SignedIn event. Guarded so a
    // recomposition triggered by the navigation itself doesn't re-fire.
    var handled by remember { mutableStateOf(false) }
    LaunchedEffect(event) {
        if (event is AuthEvent.SignedIn && !handled) {
            handled = true
            viewModel.consumeEvent()
            onSignedIn()
        }
    }

    AuthContent(
        state = state,
        onEmailChange = viewModel::onEmailChange,
        onPasswordChange = viewModel::onPasswordChange,
        onDisplayNameChange = viewModel::onDisplayNameChange,
        onToggleMode = viewModel::toggleMode,
        onSubmit = viewModel::submit,
        onCancel = onCancel,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthContent(
    state: AuthUiState,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onDisplayNameChange: (String) -> Unit,
    onToggleMode: () -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val errorMask = state.errors
    val isRegister = state.mode == AuthUiState.Mode.REGISTER

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (isRegister) R.string.auth_action_register
                            else R.string.auth_action_sign_in,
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
                    val m = errorMask
                    when {
                        AuthUiState.Errors.isActive(m, AuthUiState.Errors.EMAIL_REQUIRED) ->
                            Text(stringResource(R.string.auth_error_email_required))
                        AuthUiState.Errors.isActive(m, AuthUiState.Errors.EMAIL_INVALID) ->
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

            OutlinedTextField(
                value = state.password,
                onValueChange = onPasswordChange,
                label = { Text(stringResource(R.string.auth_label_password)) },
                isError = AuthUiState.Errors.isActive(errorMask, AuthUiState.Errors.PASSWORD_REQUIRED) ||
                    AuthUiState.Errors.isActive(errorMask, AuthUiState.Errors.PASSWORD_TOO_SHORT),
                supportingText = {
                    val m = errorMask
                    when {
                        AuthUiState.Errors.isActive(m, AuthUiState.Errors.PASSWORD_REQUIRED) ->
                            Text(stringResource(R.string.auth_error_password_required))
                        AuthUiState.Errors.isActive(m, AuthUiState.Errors.PASSWORD_TOO_SHORT) ->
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
                        if (isRegister) R.string.auth_action_register
                        else R.string.auth_action_sign_in,
                    ),
                )
            }

            // The server's own wording for the failure — "Wrong email or
            // password" says far more than "Something went wrong".
            val message = state.errorMessage
            if (message != null) {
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
                            if (isRegister) R.string.auth_toggle_to_login
                            else R.string.auth_toggle_to_register,
                        ),
                    )
                }
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.entry_action_cancel))
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AuthSignInPreview() {
    HisabKoraTheme {
        AuthContent(
            state = AuthUiState(),
            onEmailChange = {},
            onPasswordChange = {},
            onDisplayNameChange = {},
            onToggleMode = {},
            onSubmit = {},
            onCancel = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun AuthRegisterErrorPreview() {
    HisabKoraTheme {
        AuthContent(
            state = AuthUiState(
                mode = AuthUiState.Mode.REGISTER,
                email = "not-an-email",
                password = "short",
                errors = AuthUiState.Errors.of(
                    AuthUiState.Errors.EMAIL_INVALID,
                    AuthUiState.Errors.PASSWORD_TOO_SHORT,
                ),
            ),
            onEmailChange = {},
            onPasswordChange = {},
            onDisplayNameChange = {},
            onToggleMode = {},
            onSubmit = {},
            onCancel = {},
        )
    }
}
