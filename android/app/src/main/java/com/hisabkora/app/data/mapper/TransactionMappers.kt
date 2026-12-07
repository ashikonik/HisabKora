package com.hisabkora.app.data.mapper

import com.hisabkora.app.data.api.dto.SyncChange
import com.hisabkora.app.data.api.dto.TransactionDto
import com.hisabkora.app.data.db.TransactionEntity
import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.model.TransactionSource
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.util.UUID

internal fun TransactionEntity.toDomain(): Transaction = Transaction(
    id = UUID.fromString(id),
    kind = parseEnumOrDefault(kind, TransactionKind.EXPENSE),
    amountMinor = if (amountMinor == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(amountMinor),
    currency = currency,
    merchant = merchant,
    note = note,
    occurredAt = Instant.ofEpochMilli(occurredAtMillis),
    source = parseEnumOrDefault(source, TransactionSource.MANUAL),
    category = parseEnumOrDefault(category, TransactionCategory.UNCATEGORISED),
    accountTag = parseEnumOrDefault(accountTag, AccountTag.CASH),
    txnId = txnId,
    feeMinor = feeMinor,
    reportedBalanceMinor = reportedBalanceMinor,
    needsReview = needsReview,
    receiptPath = receiptPath,
    updatedAt = Instant.ofEpochMilli(
        if (updatedAtMillis > 0L) updatedAtMillis else occurredAtMillis,
    ),
)

internal fun Transaction.toEntity(): TransactionEntity = TransactionEntity(
    id = id.toString(),
    kind = kind.name,
    amountMinor = signedAmount(amountMinor, kind.name),
    currency = currency,
    merchant = merchant,
    note = note,
    occurredAtMillis = occurredAt.toEpochMilli(),
    source = source.name,
    category = category.name,
    accountTag = accountTag.name,
    txnId = txnId,
    feeMinor = feeMinor,
    reportedBalanceMinor = reportedBalanceMinor,
    needsReview = needsReview,
    receiptPath = receiptPath,
    updatedAtMillis = updatedAt.toEpochMilli(),
)

private inline fun <reified E : Enum<E>> parseEnumOrDefault(raw: String, fallback: E): E =
    runCatching { enumValueOf<E>(raw) }.getOrDefault(fallback)

data class TransactionDelta(
    val entity: TransactionEntity,
    val kind: DeltaKind,
) {
    enum class DeltaKind { Push, Tombstone }
}

internal fun TransactionDelta.toWire(
    now: Instant,
): SyncChange = SyncChange.Upsert(
    id = entity.id,
    kind = entity.kind,
    amountMinor = entity.amountMinor,
    currency = entity.currency,
    merchant = entity.merchant,
    category = entity.category,
    accountTag = entity.accountTag,
    note = entity.note,
    occurredAt = Instant.ofEpochMilli(entity.occurredAtMillis).toString(),
    source = entity.source,
    txnId = entity.txnId,
    feeMinor = entity.feeMinor,
    reportedBalanceMinor = entity.reportedBalanceMinor,
    needsReview = entity.needsReview,
    updatedAt = Instant.ofEpochMilli(
        if (entity.updatedAtMillis > 0L) entity.updatedAtMillis else now.toEpochMilli(),
    ).toString(),
)

internal fun TransactionDto.toEntityOrNull(existingReceiptPath: String? = null): TransactionEntity? =
    when (deleted) {
        true -> null
        else -> {
            val occurredMillis = Instant.parse(occurredAt).toEpochMilli()
            val updatedMillis = Instant.parse(updatedAt).toEpochMilli()
            TransactionEntity(
                id = id,
                kind = parseEnumOrDefault(kind, TransactionKind.EXPENSE).name,
                amountMinor = signedAmount(amountMinor, kind),
                currency = currency,
                merchant = merchant,
                note = note,
                occurredAtMillis = occurredMillis,
                source = parseEnumOrDefault(source, TransactionSource.MANUAL).name,
                category = parseEnumOrDefault(category, TransactionCategory.UNCATEGORISED).name,
                accountTag = parseEnumOrDefault(accountTag, AccountTag.CASH).name,
                txnId = txnId,
                feeMinor = feeMinor,
                reportedBalanceMinor = reportedBalanceMinor,
                needsReview = needsReview,
                receiptPath = existingReceiptPath,
                updatedAtMillis = updatedMillis,
            )
        }
    }

private fun signedAmount(wireMinor: Long, rawKind: String): Long {
    val kind = parseEnumOrDefault(rawKind, TransactionKind.EXPENSE)
    val mag = if (wireMinor == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(wireMinor)
    return if (kind == TransactionKind.INCOME) mag else -mag
}

internal const val MAX_SAFE_MINOR_UNITS: Long = 9_007_199_254_740_991L

internal fun toPositiveMinorOrNull(amount: BigDecimal): Long? =
    runCatching {
        amount.movePointRight(2)
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
    }.getOrNull()?.takeIf { it in 1L..MAX_SAFE_MINOR_UNITS }

internal fun toSignedMinor(
    amount: BigDecimal,
    kind: TransactionKind,
): Long {
    val minor = amount
        .movePointRight(2)
        .setScale(0, RoundingMode.HALF_UP)
        .longValueExact()

    return when (kind) {
        TransactionKind.INCOME -> minor
        TransactionKind.EXPENSE -> -minor
    }
}

internal fun formatMinor(minor: Long): String =
    BigDecimal(minor)
        .movePointLeft(2)
        .setScale(2, RoundingMode.HALF_UP)
        .toPlainString()
