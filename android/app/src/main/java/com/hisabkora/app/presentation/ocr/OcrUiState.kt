package com.hisabkora.app.presentation.ocr

import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.ocr.Confidence
import com.hisabkora.app.domain.ocr.FieldConfidence

/**
 * State for the OCR review screen.
 *
 * Mirrors [com.hisabkora.app.presentation.entry.EntryUiState] deliberately — the
 * review screen is a manual-entry form that happens to be pre-filled, so
 * reusing the shape keeps validation behaviour identical between the two paths.
 *
 * The [confidence] block is what makes this screen honest: the user is told
 * which fields the parser is unsure about instead of being handed a silently
 * wrong number.
 */
data class OcrUiState(
    val kind: Kind = Kind.EXPENSE,
    val amountText: String = "",
    val merchant: String = "",
    val note: String = "",
    val occurredAtMillis: Long? = null,
    val isSaving: Boolean = false,

    /** Bitmask of active [Errors]; use [Errors.of] and [Errors.isActive]. */
    val errors: Int = Errors.NONE.bit,

    /** Per-field confidence from the parser. */
    val confidence: FieldConfidence = FieldConfidence.NOTHING,

    /** Raw OCR text, kept for the "Show raw text" expander. */
    val rawText: String = "",

    val showRawText: Boolean = false,

    /** True once the user edits a field, so we stop nagging about that field. */
    val userEdited: Set<Field> = emptySet(),
) {
    enum class Kind { INCOME, EXPENSE }

    /** Fields the parser produces, so the UI can attach a badge to each one. */
    enum class Field { AMOUNT, MERCHANT, DATE }

    /**
     * The confidence to *display* for a field.
     *
     * Once the user has corrected a field, its badge goes away: they have
     * already looked at it and made the call, so continuing to warn would be
     * nagging about something already handled. Returns [Confidence.HIGH] for
     * edited fields purely to suppress the badge — it does not mean the parser
     * gained any confidence.
     */
    fun displayedConfidence(field: Field): Confidence = when {
        field in userEdited -> Confidence.HIGH
        else -> confidenceFor(field)
    }

    /** The parser's raw confidence for a field, ignoring user edits. */
    fun confidenceFor(field: Field): Confidence = when (field) {
        Field.AMOUNT -> confidence.amount
        Field.MERCHANT -> confidence.merchant
        Field.DATE -> confidence.date
    }

    /**
     * True when the parser found *nothing* usable — this is what drives the
     * "Retake / Enter manually" fallback.
     *
     * Deliberately based on [FieldConfidence.anyExtracted], not on `overall`.
     * `overall` is the weakest field, so a single missed field would make a
     * perfectly readable receipt look like a total failure and throw away two
     * good extractions. We only fall back when the scan yielded nothing.
     */
    val isUnreadable: Boolean get() = !confidence.anyExtracted

    /** 0..3 — how many fields the parser recognised, for the partial banner. */
    val recognisedCount: Int get() = confidence.recognisedCount

    fun toTransactionKind(): TransactionKind =
        if (kind == Kind.INCOME) TransactionKind.INCOME else TransactionKind.EXPENSE

    /**
     * Field-level validation, matching EntryUiState exactly.
     *
     * Note this does NOT loosen because OCR struggled: if the parser could not
     * read the amount, the user still has to supply a valid one.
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
            fun isActive(mask: Int, e: Errors): Boolean = (mask and e.bit) != 0
        }
    }
}