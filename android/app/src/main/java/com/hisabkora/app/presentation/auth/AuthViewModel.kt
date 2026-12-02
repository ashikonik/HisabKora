package com.hisabkora.app.presentation.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisabkora.app.domain.repo.SyncError
import com.hisabkora.app.domain.repo.SyncRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Drives the sign-in / registration form.
 *
 * Pure UI state — no Compose types here, so this class is unit-testable
 * on the JVM without instrumentation.
 *
 * The ViewModel talks to the [SyncRepository] *interface*, not to the
 * Retrofit implementation. That is the same seam the rest of the app
 * programs against, and it is what lets the test supply a hand-written
 * fake instead of a MockWebServer.
 */
@HiltViewModel
class AuthViewModel @Inject constructor(
    private val repo: SyncRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(AuthUiState())
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    private val _events = MutableStateFlow<AuthEvent?>(null)
    val events: StateFlow<AuthEvent?> = _events.asStateFlow()

    fun onEmailChange(text: String) =
        _state.update { it.copy(email = text, errors = AuthUiState.Errors.none(), errorMessage = null) }

    fun onPasswordChange(text: String) =
        _state.update { it.copy(password = text, errors = AuthUiState.Errors.none(), errorMessage = null) }

    fun onDisplayNameChange(text: String) =
        _state.update { it.copy(displayName = text, errors = AuthUiState.Errors.none(), errorMessage = null) }

    /**
     * Switches between sign-in and registration, keeping what the user
     * has already typed. Switching to register and back should not cost
     * the user their email.
     */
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
            )
        }

    fun submit() {
        val s = _state.value
        if (s.isSubmitting) return

        // Normalise here as well as in the repository: the address the
        // user typed is the one the app believes it is talking to, and
        // the account lookup is case-insensitive.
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

        if (errs.isNotEmpty()) {
            _state.update {
                it.copy(errors = AuthUiState.Errors.of(*errs.toTypedArray()), errorMessage = null)
            }
            return
        }

        _state.update { it.copy(isSubmitting = true, errors = AuthUiState.Errors.none(), errorMessage = null) }

        viewModelScope.launch {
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
                            // The typed SyncError carries the server's own
                            // wording ("Wrong email or password"), which is
                            // more useful than a generic failure string.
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

    fun consumeEvent() { _events.value = null }

    /**
     * A deliberately loose check.
     *
     * The server is the authority on whether an address exists; this only
     * catches typos that would otherwise cost the user a round-trip and
     * a "Wrong email or password" message that is really about the
     * address. It rejects the shapes that cannot be addresses at all —
     * no `@`, no domain, no TLD — and accepts everything else.
     */
    private fun isPlausibleEmail(raw: String): Boolean {
        val at = raw.indexOf('@')
        if (at <= 0 || at == raw.length - 1) return false
        val domain = raw.substring(at + 1)
        if (!domain.contains('.')) return false
        if (domain.endsWith('.')) return false
        // A local part may not contain spaces, and neither may the domain.
        return !raw.contains(' ') && !domain.contains(' ')
    }

    private companion object {
        /** Matches the backend's password policy — see `auth_password_min`. */
        const val MIN_PASSWORD_LENGTH = 8
    }
}

/**
 * One-shot signals to the screen (vs. the form's persistent state).
 */
sealed interface AuthEvent {
    data object SignedIn : AuthEvent
}
