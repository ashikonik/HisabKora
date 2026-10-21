package com.hisabkora.app.domain.ocr

import com.hisabkora.app.domain.model.TransactionKind
import java.time.Instant

/**
 * The structured output of running a receipt image through OCR + parsing.
 *
 * Every field is nullable because OCR is uncertain. The companion
 * [confidence] object tells the UI which warnings to render — a HIGH
 * merchant field is the same `String?` as a NONE field at the type level,
 * but the user sees a very different message.
 *
 * The original raw text is kept verbatim so the Review screen can show it
 * for debugging, and so future slice features (e.g. "correct the OCR" loop)
 * have something to attach to.
 */
data class ParsedReceipt(
    val amountMinor: Long?,
    val currency: String,
    val merchant: String?,
    val occurredAt: Instant?,
    val rawText: String,
    val kind: TransactionKind,
    val confidence: FieldConfidence,
)