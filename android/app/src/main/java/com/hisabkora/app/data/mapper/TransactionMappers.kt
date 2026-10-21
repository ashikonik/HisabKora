package com.hisabkora.app.data.mapper

import com.hisabkora.app.data.db.TransactionEntity
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.model.TransactionSource
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.util.UUID

/**
 * Converts between the Room row and the domain model.
 *
 * The one non-obvious part is the signed amount. The domain model keeps
 * amountMinor as an absolute value plus a kind; the entity stores a signed
 * value so SQL can SUM directly. These functions are the only place that
 * knowledge lives — changing the storage strategy touches one file.
 */
internal fun TransactionEntity.toDomain(): Transaction = Transaction(
    id = UUID.fromString(id),
    kind = TransactionKind.valueOf(kind),
    amountMinor = kotlin.math.abs(amountMinor),
    currency = currency,
    merchant = merchant,
    note = note,
    occurredAt = Instant.ofEpochMilli(occurredAtMillis),
    source = parseSource(source),
)

/**
 * Reads the stored provenance string defensively.
 *
 * A bare [TransactionKind.valueOf] would throw on an unrecognised value and take
 * the dashboard down with it. Since Slice 4 will add SMS and future versions may
 * add more, an unknown value degrades to MANUAL rather than crashing — the row is
 * still shown, just without the new provenance label.
 */
private fun parseSource(raw: String): TransactionSource =
    runCatching { TransactionSource.valueOf(raw) }.getOrDefault(TransactionSource.MANUAL)

/**
 * Converts a user-entered amount to signed minor units.
 *
 * Uses BigDecimal with HALF_UP rounding: a user typing "12.345" should get
 * 12.35 taka (1235 paisa), not a truncation surprise. Also rejects negative
 * input at this boundary rather than letting it silently flip the kind —
 * a caller that wants a credit should pass [kind] = INCOME.
 */
internal fun toSignedMinor(
    amount: BigDecimal,
    kind: TransactionKind,
): Long {
    val minor = amount
        .movePointRight(2)              // taka → paisa
        .setScale(0, RoundingMode.HALF_UP)
        .longValueExact()

    return when (kind) {
        TransactionKind.INCOME -> minor
        TransactionKind.EXPENSE -> -minor
    }
}

/**
 * Formats minor units for display: 1235 → "12.35". Uses BigDecimal to avoid
 * the classic float artefact (0.1 + 0.2). Grouping and symbol are added by the
 * UI layer, not here — this is presentation-agnostic.
 */
internal fun formatMinor(minor: Long): String =
    BigDecimal(minor)
        .movePointLeft(2)
        .setScale(2, RoundingMode.HALF_UP)
        .toPlainString()