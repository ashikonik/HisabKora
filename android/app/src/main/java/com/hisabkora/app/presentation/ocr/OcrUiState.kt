package com.hisabkora.app.presentation.ocr

import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.ocr.Confidence
import com.hisabkora.app.domain.ocr.FieldConfidence

data class OcrUiState(
    val kind: Kind = Kind.EXPENSE,
    val amountText: String = "",
    val merchant: String = "",
    val note: String = "",
    val occurredAtMillis: Long? = null,
    val category: TransactionCategory = TransactionCategory.UNCATEGORISED,
    val categoryExplicitlyChosen: Boolean = false,
    val accountTag: AccountTag = AccountTag.CASH,
    val rememberCategory: Boolean = false,
    val stagedReceiptPath: String? = null,
    val candidateSmsMatch: Transaction? = null,
    val isSaving: Boolean = false,
    val errors: Int = Errors.NONE.bit,
    val confidence: FieldConfidence = FieldConfidence.NOTHING,
    val rawText: String = "",
    val showRawText: Boolean = false,
    val userEdited: Set<Field> = emptySet(),
) {
    enum class Kind { INCOME, EXPENSE }

    enum class Field { AMOUNT, MERCHANT, DATE }

    fun displayedConfidence(field: Field): Confidence = when {
        field in userEdited -> Confidence.HIGH
        else -> confidenceFor(field)
    }

    fun confidenceFor(field: Field): Confidence = when (field) {
        Field.AMOUNT -> confidence.amount
        Field.MERCHANT -> confidence.merchant
        Field.DATE -> confidence.date
    }

    val isUnreadable: Boolean get() = !confidence.anyExtracted

    val recognisedCount: Int get() = confidence.recognisedCount

    fun toTransactionKind(): TransactionKind =
        if (kind == Kind.INCOME) TransactionKind.INCOME else TransactionKind.EXPENSE

    enum class Errors(val bit: Int) {
        NONE(0),
        AMOUNT_REQUIRED(1 shl 0),
        AMOUNT_INVALID(1 shl 1),
        MERCHANT_REQUIRED(1 shl 2),
        SAVE_FAILED(1 shl 3);

        companion object {
            fun none(): Int = NONE.bit
            fun of(vararg active: Errors): Int = active.fold(0) { acc, e -> acc or e.bit }
            fun isActive(mask: Int, e: Errors): Boolean = (mask and e.bit) != 0
        }
    }
}
