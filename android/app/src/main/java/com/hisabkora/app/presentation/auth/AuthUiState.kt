package com.hisabkora.app.presentation.auth

/**
 * State for the sign-in / registration screen.
 *
 * One form serves both modes: the register mode adds a display-name
 * field, and the submit action calls a different repository method. The
 * mode lives in the state so the screen can swap the button label and
 * the trailing "switch mode" link without a second screen.
 *
 * Mirrors the bitmask idiom used by `EntryUiState` — several field
 * errors can be active at once and the UI highlights each field
 * independently.
 */
data class AuthUiState(
    val mode: Mode = Mode.SIGN_IN,
    val email: String = "",
    val password: String = "",
    val displayName: String = "",
    val recoveryCode: String = "",
    val isSubmitting: Boolean = false,
    /** Bitmask of active [Errors]; use [Errors.of] and [Errors.isActive]. */
    val errors: Int = Errors.NONE.bit,
    /**
     * The server's message for the last failure, e.g. "Wrong email or
     * password". Null when there is nothing to report — the typed
     * `SyncError` carries it, and it is more useful than a generic
     * "something went wrong".
     */
    val errorMessage: String? = null,
    val statusMessage: String? = null,
) {
    enum class Mode { SIGN_IN, REGISTER, RESET_PASSWORD }

    /**
     * Field-level errors. Bit flags so multiple can be active at once
     * and the UI can highlight each field independently.
     */
    enum class Errors(val bit: Int) {
        NONE(0),
        EMAIL_REQUIRED(1 shl 0),
        EMAIL_INVALID(1 shl 1),
        PASSWORD_REQUIRED(1 shl 2),
        PASSWORD_TOO_SHORT(1 shl 3),
        SUBMIT_FAILED(1 shl 4),
        RECOVERY_REQUIRED(1 shl 5);

        companion object {
            fun none(): Int = NONE.bit
            fun of(vararg active: Errors): Int = active.fold(0) { acc, e -> acc or e.bit }
            fun clear(): Int = NONE.bit
            fun isActive(mask: Int, e: Errors): Boolean = (mask and e.bit) != 0
        }
    }
}
