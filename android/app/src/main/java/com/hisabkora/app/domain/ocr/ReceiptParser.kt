package com.hisabkora.app.domain.ocr

import com.hisabkora.app.domain.model.TransactionKind
import java.time.Instant

/**
 * The contract for the OCR-extraction pipeline.
 *
 * Implementations take whatever raw text ML Kit produced (Latin script only;
 * Bangla and handwritten are out of scope for Slice 2 per docs/PLAN.md) and
 * return a [ParsedReceipt]. The contract is *total* — every raw text is a
 * legal input, including empty strings. Implementations MUST NOT throw on
 * bad input; a malformed receipt returns a [ParsedReceipt] with the original
 * rawText and all-null fields plus low [FieldConfidence.overall], so the
 * Review screen always has something to render.
 */
fun interface ReceiptParser {
    fun parse(rawText: String, occurredAtHint: Instant): ParsedReceipt

    companion object {
        /**
         * Receipts are always outbound money movements until the user says otherwise.
         * Surfaced as a default here so test fixtures and the parser impl agree.
         */
        val DEFAULT_KIND: TransactionKind = TransactionKind.EXPENSE
    }
}