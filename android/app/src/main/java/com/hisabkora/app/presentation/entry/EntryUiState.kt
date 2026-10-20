package com.hisabkora.app.presentation.entry

/**
 * State for the manual-entry screen. The screen is a single form, so
 * there is no separate "result" type — the entry result is delivered
 * back to the dashboard as a [com.hisabkora.app.domain.model.Transaction]
 * that the ViewModel for the list observes via Room's invalidation tracker.
 */
data class EntryUiState(
    val kind: Kind = Kind.EXPENSE,
    val amountText: String = "",
    val merchant: String = "",
    val note: String = "",
    val isSaving: Boolean = false,
    /** Bitmask of active [Errors]; use [Errors.of] and [Errors.isActive]. */
    val errors: Int = Errors.NONE.bit,
) {
    enum class Kind { INCOME, EXPENSE }

    /**
     * Field-level errors. Bit flags so multiple can be active at once
     * and the UI can highlight each field independently.
     */
    enum class Errors(val bit: Int) {
        NONE(0),
        AMOUNT_REQUIRED(1 shl 0),
        AMOUNT_INVALID(1 shl 1),
        MERCHANT_REQUIRED(1 shl 2),
        SAVE_FAILED(1 shl 3);

        companion object {
            fun none(): Int = NONE.bit
            fun of(vararg active: Errors): Int = active.fold(0) { acc, e -> acc or e.bit }
            fun clear(): Int = NONE.bit
            fun isActive(mask: Int, e: Errors): Boolean = (mask and e.bit) != 0
        }
    }
}