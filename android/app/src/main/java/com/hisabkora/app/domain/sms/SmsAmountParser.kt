package com.hisabkora.app.domain.sms

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale

internal object SmsAmountParser {

    val DHAKA_ZONE: ZoneId = ZoneId.of("Asia/Dhaka")

    private val txnIdRegex = Regex(
        "(?:TrxID|TxnID|Txn\\s*ID|Trx\\s*Id|Trxn\\s*ID|Trans\\.?\\s*ID)\\s*:?\\s*([A-Za-z0-9]{5,24})",
        RegexOption.IGNORE_CASE,
    )

    private val feeRegex = Regex(
        "(?:Fee|Charge)\\s*:?\\s*(?:Tk\\.?|BDT)?\\s*([0-9,]+(?:\\.[0-9]{1,2})?)",
        RegexOption.IGNORE_CASE,
    )

    private val balanceRegex = Regex(
        "(?:Avl\\.?\\s*Bal|Avail\\.?\\s*Bal|Available\\s+Balance|Current\\s+Balance|Balance|Bal)\\s*:?\\s*(?:Tk\\.?|BDT)?\\s*([0-9,]+(?:\\.[0-9]{1,2})?)",
        RegexOption.IGNORE_CASE,
    )

    private val dateTimePatterns = listOf(
        Regex("\\b(\\d{2}/\\d{2}/\\d{4}\\s+\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s*[AP]M)?)\\b", RegexOption.IGNORE_CASE) to listOf(
            "dd/MM/yyyy HH:mm:ss",
            "dd/MM/yyyy HH:mm",
            "dd/MM/yyyy hh:mm a",
            "dd/MM/yyyy h:mm a",
        ),
        Regex("\\b(\\d{2}/\\d{2}/\\d{2}\\s+\\d{1,2}:\\d{2}(?:\\s*[AP]M)?)\\b", RegexOption.IGNORE_CASE) to listOf(
            "dd/MM/yy HH:mm",
            "dd/MM/yy hh:mm a",
            "dd/MM/yy h:mm a",
        ),
        Regex("\\b(\\d{2}-\\d{2}-\\d{4}\\s+\\d{1,2}:\\d{2}(?::\\d{2})?)\\b") to listOf(
            "dd-MM-yyyy HH:mm:ss",
            "dd-MM-yyyy HH:mm",
        ),
        Regex("\\b(\\d{2}-[A-Za-z]{3}-\\d{4}\\s+\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s*[AP]M)?)\\b", RegexOption.IGNORE_CASE) to listOf(
            "dd-MMM-yyyy HH:mm:ss",
            "dd-MMM-yyyy HH:mm",
            "dd-MMM-yyyy hh:mm a",
        ),
    )

    private val dateOnlyPattern = Regex("\\b(\\d{2}[/-]\\d{2}[/-]\\d{4})\\b")

    fun parseMinorUnits(rawNumber: String): Long? {
        val cleaned = rawNumber.replace(",", "").trim()
        if (cleaned.isEmpty()) return null
        val decimal = runCatching { BigDecimal(cleaned) }.getOrNull() ?: return null
        if (decimal < BigDecimal.ZERO) return null
        return runCatching {
            decimal.multiply(BigDecimal(100))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
        }.getOrNull()
    }

    fun extractTxnId(body: String): String? =
        txnIdRegex.find(body)?.groupValues?.getOrNull(1)?.trim()

    fun extractFeeMinor(body: String): Long =
        feeRegex.find(body)?.groupValues?.getOrNull(1)?.let(::parseMinorUnits) ?: 0L

    fun extractBalanceMinor(body: String): Long? =
        balanceRegex.find(body)?.groupValues?.getOrNull(1)?.let(::parseMinorUnits)

    fun extractOccurredAt(body: String, fallback: Instant): Instant {
        for ((regex, formats) in dateTimePatterns) {
            val match = regex.find(body)?.groupValues?.getOrNull(1)?.trim() ?: continue
            val normalized = match.replace(Regex("\\s+"), " ")
            for (pattern in formats) {
                val parsed = runCatching {
                    val fmt = DateTimeFormatterBuilder()
                        .parseCaseInsensitive()
                        .appendPattern(pattern)
                        .toFormatter(Locale.US)
                    LocalDateTime.parse(normalized, fmt).atZone(DHAKA_ZONE).toInstant()
                }.getOrNull()
                if (parsed != null) return parsed
            }
        }
        val dateOnly = dateOnlyPattern.find(body)?.groupValues?.getOrNull(1)
        if (dateOnly != null) {
            for (pattern in listOf("dd/MM/yyyy", "dd-MM-yyyy")) {
                val parsed = runCatching {
                    LocalDate.parse(dateOnly, DateTimeFormatter.ofPattern(pattern, Locale.US))
                        .atStartOfDay(DHAKA_ZONE)
                        .toInstant()
                }.getOrNull()
                if (parsed != null) return parsed
            }
        }
        return fallback
    }

    fun cleanCounterparty(raw: String): String =
        raw.trim()
            .trimEnd('.', ',', ';', ':')
            .replace(Regex("\\s+"), " ")
}
