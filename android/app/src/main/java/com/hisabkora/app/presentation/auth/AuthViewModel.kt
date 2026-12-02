package com.hisabkora.app.presentation.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisabkora.app.domain.repo.AuthState
import com.hisabkora.app.domain.repo.SyncError
import com.hisabkora.app.domain.repo.SyncRepository
import com.hisabkora.app.domain.sync.SyncState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val repo: SyncRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(AuthUiState())
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    val authState: StateFlow<AuthState> = repo.observeAuthState()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = AuthState.SignedOut,
        )

    val syncState: StateFlow<SyncState> = repo.observeSyncState()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SyncState(),
        )

    val oneTimeRecoveryCode: StateFlow<String?> = repo.observeOneTimeRecoveryCode()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = null,
        )

    private val _events = MutableStateFlow<AuthEvent?>(null)
    val events: StateFlow<AuthEvent?> = _events.asStateFlow()

    fun onEmailChange(text: String) =
        _state.update { it.copy(email = text, errors = AuthUiState.Errors.none(), errorMessage = null, statusMessage = null) }

    fun onPasswordChange(text: String) =
        _state.update { it.copy(password = text, errors = AuthUiState.Errors.none(), errorMessage = null, statusMessage = null) }

    fun onDisplayNameChange(text: String) =
        _state.update { it.copy(displayName = text, errors = AuthUiState.Errors.none(), errorMessage = null, statusMessage = null) }

    fun onRecoveryCodeChange(text: String) =
        _state.update { it.copy(recoveryCode = text, errors = AuthUiState.Errors.none(), errorMessage = null, statusMessage = null) }

    fun toggleMode() =
        _state.update {
            it.copy(
                mode = if (it.mode == AuthUiState.Mode.SIGN_IN) {
                    AuthUiState.Mode.REGISTER
                } else {
                    AuthUiState.Mode.SIGN_IN
                },
                errors = AuthUiState.Errors.none(),
                errorMessage = null,
                statusMessage = null,
            )
        }

    fun openResetPasswordMode() =
        _state.update {
            it.copy(
                mode = AuthUiState.Mode.RESET_PASSWORD,
                errors = AuthUiState.Errors.none(),
                errorMessage = null,
                statusMessage = null,
            )
        }

    fun dismissOneTimeRecoveryCode() = repo.dismissOneTimeRecoveryCode()

    fun regenerateRecoveryCode() {
        viewModelScope.launch {
            repo.regenerateRecoveryCode().fold(
                onSuccess = { code ->
                    _state.update { it.copy(statusMessage = "New recovery code: $code", errorMessage = null) }
                },
                onFailure = { err ->
                    _state.update { it.copy(errorMessage = (err as? SyncError)?.userMessage ?: "Could not regenerate code") }
                },
            )
        }
    }

    fun changePassword(currentPassword: String, newPassword: String) {
        viewModelScope.launch {
            repo.changePassword(currentPassword, newPassword).fold(
                onSuccess = {
                    _state.update { it.copy(statusMessage = "Password changed successfully", errorMessage = null) }
                },
                onFailure = { err ->
                    _state.update { it.copy(errorMessage = (err as? SyncError)?.userMessage ?: "Password change failed") }
                },
            )
        }
    }

    fun submit() {
        val s = _state.value
        if (s.isSubmitting) return

        val email = s.email.trim().lowercase()
        val password = s.password

        val errs = mutableListOf<AuthUiState.Errors>()
        if (email.isEmpty()) {
            errs += AuthUiState.Errors.EMAIL_REQUIRED
        } else if (!isPlausibleEmail(email)) {
            errs += AuthUiState.Errors.EMAIL_INVALID
        }
        if (password.isEmpty()) {
            errs += AuthUiState.Errors.PASSWORD_REQUIRED
        } else if (password.length < MIN_PASSWORD_LENGTH) {
            errs += AuthUiState.Errors.PASSWORD_TOO_SHORT
        }
        if (s.mode == AuthUiState.Mode.RESET_PASSWORD && s.recoveryCode.isBlank()) {
            errs += AuthUiState.Errors.RECOVERY_REQUIRED
        }

        if (errs.isNotEmpty()) {
            _state.update {
                it.copy(errors = AuthUiState.Errors.of(*errs.toTypedArray()), errorMessage = null)
            }
            return
        }

        _state.update { it.copy(isSubmitting = true, errors = AuthUiState.Errors.none(), errorMessage = null) }

        viewModelScope.launch {
            if (s.mode == AuthUiState.Mode.RESET_PASSWORD) {
                val resetRes = repo.resetPasswordWithRecovery(email, s.recoveryCode, password)
                _state.update { current ->
                    resetRes.fold(
                        onSuccess = { nextCode ->
                            current.copy(
                                mode = AuthUiState.Mode.SIGN_IN,
                                password = "",
                                recoveryCode = "",
                                isSubmitting = false,
                                errors = AuthUiState.Errors.none(),
                                statusMessage = nextCode?.let { "Password updated. New recovery code: $it" }
                                    ?: "Password updated. Sign in now.",
                            )
                        },
                        onFailure = { err ->
                            current.copy(
                                isSubmitting = false,
                                errors = AuthUiState.Errors.of(AuthUiState.Errors.SUBMIT_FAILED),
                                errorMessage = (err as? SyncError)?.userMessage ?: "Invalid recovery code",
                            )
                        },
                    )
                }
                return@launch
            }

            val result = if (s.mode == AuthUiState.Mode.REGISTER) {
                repo.register(
                    email = email,
                    password = password,
                    displayName = s.displayName.trim().takeIf { it.isNotEmpty() },
                )
            } else {
                repo.login(email = email, password = password)
            }
            _state.update { current ->
                result.fold(
                    onSuccess = {
                        current.copy(isSubmitting = false, errors = AuthUiState.Errors.none())
                    },
                    onFailure = { error ->
                        current.copy(
                            isSubmitting = false,
                            errors = AuthUiState.Errors.of(AuthUiState.Errors.SUBMIT_FAILED),
                            errorMessage = (error as? SyncError)?.userMessage,
                        )
                    },
                )
            }
            if (result.isSuccess) {
                _events.value = AuthEvent.SignedIn
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            repo.signOut()
            _events.value = AuthEvent.SignedOut
        }
    }

    fun consumeEvent() { _events.value = null }

    private fun isPlausibleEmail(raw: String): Boolean {
        val at = raw.indexOf('@')
        if (at <= 0 || at == raw.length - 1) return false
        val domain = raw.substring(at + 1)
        if (!domain.contains('.')) return false
        if (domain.endsWith('.')) return false
        return !raw.contains(' ') && !domain.contains(' ')
    }

    private companion object {
        const val MIN_PASSWORD_LENGTH = 8
    }
}

sealed interface AuthEvent {
    data object SignedIn : AuthEvent
    data object SignedOut : AuthEvent
}
