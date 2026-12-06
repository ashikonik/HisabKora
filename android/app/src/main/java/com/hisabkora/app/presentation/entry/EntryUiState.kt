package com.hisabkora.app.presentation.entry

import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind

data class EntryUiState(
    val editTransactionId: String? = null,
    val kind: Kind = Kind.EXPENSE,
    val amountText: String = "",
    val merchant: String = "",
    val note: String = "",
    val category: TransactionCategory = TransactionCategory.UNCATEGORISED,
    val categoryExplicitlyChosen: Boolean = false,
    val accountTag: AccountTag = AccountTag.CASH,
    val occurredAtMillis: Long? = null,
    val receiptPath: String? = null,
    val rememberCategory: Boolean = false,
    val isSaving: Boolean = false,
    val errors: Int = Errors.NONE.bit,
) {
    val isEditMode: Boolean get() = editTransactionId != null

    fun toTransactionKind(): TransactionKind =
        if (kind == Kind.INCOME) TransactionKind.INCOME else TransactionKind.EXPENSE

    enum class Kind { INCOME, EXPENSE }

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
