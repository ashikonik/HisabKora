package com.hisabkora.app.domain.ocr

/**
 * How much we trust a value the parser extracted from a receipt image.
 *
 * OCR is a guess. Rather than silently writing a guess into the user's
 * ledger — where a wrong amount is real money lost — every parsed field
 * carries one of these, and the Review screen tells the user exactly which
 * fields need a second look before they save.
 *
 * Ordered from most to least trustworthy so `minOf` gives the weakest link.
 */
enum class Confidence {
    /** An unambiguous signal: an explicit "Total" keyword, or an ISO date. */
    HIGH,

    /** A plausible single reading that we had to infer from context. */
    MEDIUM,

    /** A best-effort value that is more likely wrong than right. Shown with a warning. */
    LOW,

    /** Nothing was found. The field stays empty and the user must fill it in. */
    NONE,
}

/**
 * Per-field confidence for a single parsed receipt.
 *
 * [overall] is deliberately the *minimum* across fields, not an average: one
 * bad field makes the whole receipt worth checking, and averaging would let
 * two confident fields paper over a wrong total.
 */
data class FieldConfidence(
    val amount: Confidence,
    val merchant: Confidence,
    val date: Confidence,
) {
    /**
     * The weakest of the three fields.
     *
     * Note: this is `maxOf`, not `minOf`. [Confidence] is declared most-
     * trustworthy-first (HIGH is ordinal 0), so the *largest* ordinal is the
     * worst field. Using `minOf` here would report the best field and hide
     * exactly the failures the Review screen exists to surface.
     *
     * NONE wins if any field is unreadable, because a receipt we could not
     * read is not partially trustworthy — it's a failed scan.
     */
    val overall: Confidence get() = maxOf(amount, merchant, date)

    /**
     * True when at least one field was recognised.
     *
     * Note this is NOT `overall != NONE`. `overall` is the *weakest* field, so
     * a receipt with a good amount and date but no merchant would report
     * overall = NONE and wrongly look like a total failure. "Did we read
     * anything at all" has to be asked of each field independently.
     *
     * The UI uses this to decide whether to offer Retake / Enter-manually.
     * [overall] decides how loudly to warn.
     */
    val anyExtracted: Boolean
        get() = amount != Confidence.NONE ||
            merchant != Confidence.NONE ||
            date != Confidence.NONE

    /** How many of the three fields the parser recognised. Drives the banner copy. */
    val recognisedCount: Int
        get() = listOf(amount, merchant, date).count { it != Confidence.NONE }

    companion object {
        /** Nothing was recognised — the Review screen offers Retake / Enter manually. */
        val NOTHING = FieldConfidence(Confidence.NONE, Confidence.NONE, Confidence.NONE)
    }
}