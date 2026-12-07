package com.hisabkora.app.domain.ocr

import com.hisabkora.app.domain.model.TransactionKind
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Regex-based extraction of merchant, date and total from OCR text.
 *
 * Deliberately heuristic and total: every raw text is a legal input, and the
 * parser reports its own uncertainty through [FieldConfidence] rather than
 * throwing or silently guessing. The Review screen is where a human confirms
 * the result — see docs/PLAN.md Slice 2.
 *
 * Known limitations (documented, not bugs):
 *  - Latin script only. ML Kit's bundled recogniser does not read Bangla, so a
 *    Bangla receipt yields all-null fields and [Confidence.NONE] rather than
 *    garbage — the user is then offered Retake / Enter manually.
 *  - ML Kit does not expose font size, so merchant detection uses line length
 *    and vertical position as a proxy for "the big name at the top".
 *  - Handwriting is out of scope (docs/PLAN.md §Out of Scope).
 */
@Singleton
class DefaultReceiptParser @Inject constructor() : ReceiptParser {

    override fun parse(rawText: String, occurredAtHint: Instant): ParsedReceipt {
        val lines = rawText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()

        if (lines.isEmpty()) return nothingFound(rawText)

        val total = extractAmount(lines)
        val date = extractDate(lines)
        val merchant = extractMerchant(lines)

        return ParsedReceipt(
            amountMinor = total.value,
            currency = CURRENCY,
            merchant = merchant.value,
            occurredAt = date.value,
            rawText = rawText,
            kind = ReceiptParser.DEFAULT_KIND,
            confidence = FieldConfidence(
                amount = total.confidence,
                merchant = merchant.confidence,
                date = date.confidence,
            ),
        )
    }

    // ---------------------------------------------------------------- amount

    private data class Scored<T>(val value: T?, val confidence: Confidence)

    /**
     * Finds the amount to charge the user.
     *
     * Preference order:
     *  1. A line with an explicit total keyword ("Grand Total", "Amount Due"…).
     *     Weighted so that the *most specific* keyword wins — picking
     *     "Subtotal: 300" over "Grand Total: 450" is the classic OCR bug.
     *  2. Failing that, the largest plausible bare number on the page.
     *
     * Weights are deliberately explicit numbers rather than a learned model so
     * the behaviour is testable and explainable to the user.
     */
    private fun extractAmount(lines: List<String>): Scored<Long?> {
        var best: Scored<Long?>? = null
        var bestRank = Int.MIN_VALUE

        for (line in lines) {
            val lowered = line.lowercase(Locale.ROOT)
            val isSubtotalLine = SUBTOTAL_PATTERN.containsMatchIn(lowered)
            val keywordWeight = if (isSubtotalLine) {
                null
            } else {
                TOTAL_KEYWORDS
                    .filter { (pattern, _) -> pattern.containsMatchIn(lowered) }
                    .maxByOrNull { it.second }
            }

            val candidate = largestMoneyNumberIn(line, allowSmallInt = keywordWeight != null)
            if (candidate == null) continue

            val rank = when {
                isSubtotalLine -> -10
                keywordWeight != null -> keywordWeight.second
                else -> 0
            }
            // A bare number is a guess — could be a phone number, an ID, a
            // quantity, a date fragment. Only trust it as a last resort.
            val confidence = if (keywordWeight != null) Confidence.HIGH else Confidence.LOW

            // Replace on strictly better rank; on a tie keep the later line,
            // since totals conventionally sit at the bottom of a receipt, after
            // the item lines that also carry numbers.
            if (rank >= bestRank) {
                bestRank = rank
                best = Scored(candidate, confidence)
            }
        }

        return if (best?.value == null) Scored(null, Confidence.NONE) else best
    }

    /**
     * Finds the largest decimal number on [line] that plausibly represents money.
     *
     * On explicit total lines, decimal values ("450.00") outrank bare integers
     * ("Inv #123456"), while 1–2 digit bare totals ("Total: 85") remain valid
     * when no decimal is present.
     */
    private fun largestMoneyNumberIn(line: String, allowSmallInt: Boolean = false): Long? {
        val pattern = if (allowSmallInt) MONEY_NUMBER_EXPLICIT_LINE else MONEY_NUMBER
        val allMatches = pattern.findAll(line).mapNotNull { match ->
            val raw = match.value
            val text = raw.replace(",", "")
            val decimal = runCatching { BigDecimal(text) }.getOrNull() ?: return@mapNotNull null
            if (decimal <= BigDecimal.ZERO) return@mapNotNull null
            if (decimal > MAX_PLAUSIBLE_AMOUNT) return@mapNotNull null
            val minor = decimal.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
            Triple(raw.contains('.'), minor, text)
        }.toList()
        val decimals = allMatches.filter { it.first }
        val pool = if (decimals.isNotEmpty()) decimals else allMatches
        return pool.maxOfOrNull { it.second }
    }

    // ------------------------------------------------------------------ date

    private fun extractDate(lines: List<String>): Scored<Instant?> {
        // ISO first: it is the only format we can read without guessing, so an
        // ISO hit is HIGH confidence regardless of anything else on the page.
        for (line in lines) {
            ISO_DATE.find(line)?.let { match ->
                val instant = parseIsoDate(match.value)
                if (instant != null) return Scored(instant, Confidence.HIGH)
            }
        }

        // Otherwise look for a slash/dash/dotted day-month-year style date. We
        // cannot tell dd/MM from MM/dd without a locale signal, so anything we
        // find this way is at best MEDIUM, and LOW if both readings are valid
        // (e.g. "03/04/25" is a real date either way).
        var ambiguousHit = false
        for (line in lines) {
            for (match in DAY_FIRST_DATE.findAll(line)) {
                val text = match.value
                val dayFirst = parseDayFirst(text)
                val monthFirst = parseMonthFirst(text)
                if (dayFirst != null && monthFirst != null && dayFirst != monthFirst) {
                    ambiguousHit = true
                    // Prefer day-first: the app targets Bangladesh, where
                    // dd/MM/yyyy is the convention. Still flagged as LOW so the
                    // user confirms it rather than us asserting it silently.
                    return Scored(dayFirst, Confidence.LOW)
                }
                if (dayFirst != null) return Scored(dayFirst, Confidence.MEDIUM)
                if (monthFirst != null) return Scored(monthFirst, Confidence.LOW)
            }
        }
        if (ambiguousHit) return Scored(null, Confidence.LOW)

        return Scored(null, Confidence.NONE)
    }

    private fun parseIsoDate(text: String): Instant? = runCatching {
        LocalDate.parse(text, ISO_PARSER).atStartOfDay(ZoneOffset.UTC).toInstant()
    }.getOrNull()

    private fun parseDayFirst(text: String): Instant? =
        parseWithExpandedYear(text, DAY_FIRST_PARSER)

    private fun parseMonthFirst(text: String): Instant? =
        parseWithExpandedYear(text, MONTH_FIRST_PARSER)

    /**
     * Parses a slash/dash date, expanding a 2-digit year to 4 before parsing.
     *
     * We expand manually rather than using a "uu" pattern because the reduced
     * year rules are fiddly and vary with ResolverStyle — and receipts in the
     * wild use "26" far more often than a technically-correct year form. The
     * app targets Bangladesh, so 2-digit years are read as 20xx.
     */
    private fun parseWithExpandedYear(text: String, formatter: DateTimeFormatter): Instant? {
        val expanded = expandTwoDigitYear(text)
        if (expanded != null) {
            parseWith(expanded, formatter)?.let { return it }
        }
        return parseWith(text, formatter)
    }

    /** "25/12/26" → "25/12/2026". Returns null if the text isn't a slash/dash date. */
    private fun expandTwoDigitYear(text: String): String? {
        val parts = text.split('/', '-', '.')
        if (parts.size != 3) return null
        val year = parts[2]
        if (year.length == 2 && year.all { it.isDigit() }) {
            return "${parts[0]}/${parts[1]}/20$year"
        }
        return null
    }

    private fun parseWith(text: String, formatter: DateTimeFormatter): Instant? = runCatching {
        LocalDate.parse(text, formatter).atStartOfDay(ZoneOffset.UTC).toInstant()
    }.getOrNull()

    // -------------------------------------------------------------- merchant

    /**
     * Picks the merchant name — the shop that issued the receipt.
     *
     * Heuristic: the first line that isn't a date, isn't mostly digits, and
     * isn't a total line. Receipts conventionally print the trading name at
     * the top, and it is usually the longest non-numeric line there.
     *
     * We take the *first* plausible line rather than the longest overall,
     * because the longest line on a receipt is often the address or a
     * "Thank you for shopping" footer — both plausible-looking, both wrong.
     */
    private fun extractMerchant(lines: List<String>): Scored<String?> {
        val topThird = (lines.size / 3).coerceAtLeast(2)
        val header = lines.take(topThird)

        for ((position, line) in header.withIndex()) {
            if (looksLikeDate(line)) continue
            if (TOTAL_KEYWORDS.any { (pattern, _) -> pattern.containsMatchIn(line.lowercase(Locale.ROOT)) }) continue
            if (isMostlyDigits(line)) continue

            val cleaned = cleanMerchantLine(line)
            if (cleaned.length < MIN_MERCHANT_CHARS) continue

            // Top-of-receipt and multi-word lines are more trustworthy.
            val confidence = when {
                position == 0 && cleaned.split(' ').size >= 2 -> Confidence.HIGH
                position <= 1 -> Confidence.MEDIUM
                else -> Confidence.LOW
            }
            return Scored(cleaned, confidence)
        }

        // No clean header line. Fall back to the first non-numeric line
        // anywhere, which is a weaker but non-null guess.
        for (line in lines) {
            if (looksLikeDate(line)) continue
            if (isMostlyDigits(line)) continue
            val cleaned = cleanMerchantLine(line)
            if (cleaned.isEmpty()) continue
            return Scored(cleaned, Confidence.LOW)
        }

        return Scored(null, Confidence.NONE)
    }

    /** Strips receipt boilerplate and collapses whitespace. */
    private fun cleanMerchantLine(line: String): String =
        line.replace(MULTI_SPACE, " ")
            .replace(CURRENCY_SYMBOLS, "")
            .trim()
            .trim('-', '*', '=', '#', '|')

    private fun looksLikeDate(line: String): Boolean =
        ISO_DATE.containsMatchIn(line) || DAY_FIRST_DATE.containsMatchIn(line)

    /** True when a line is mostly digits/punctuation — an ID, a phone, a date. */
    private fun isMostlyDigits(line: String): Boolean {
        val meaningful = line.filter { !it.isWhitespace() }
        if (meaningful.isEmpty()) return true
        val digits = meaningful.count { it.isDigit() }
        return digits.toDouble() / meaningful.length >= 0.5
    }

    private fun nothingFound(rawText: String) = ParsedReceipt(
        amountMinor = null,
        currency = CURRENCY,
        merchant = null,
        occurredAt = null,
        rawText = rawText,
        kind = ReceiptParser.DEFAULT_KIND,
        confidence = FieldConfidence.NOTHING,
    )

    private companion object {
        const val CURRENCY = "BDT"
        const val MIN_MERCHANT_CHARS = 4

        /** ~10 million taka. Beyond this we assume a mis-read ID, not a total. */
        val MAX_PLAUSIBLE_AMOUNT: BigDecimal = BigDecimal("10000000")

        /**
         * Total keywords with explicit weights — higher wins. Ordering matters:
         * "grand total" and "amount due" are far more specific than a bare
         * "total", and a bare "subtotal" is a *lower* priority than no keyword
         * at all because picking it is the classic OCR total-line bug.
         */
        val TOTAL_KEYWORDS: List<Pair<Regex, Int>> = listOf(
            Regex("grand\\s*total") to 100,
            Regex("amount\\s*due") to 95,
            Regex("total\\s*due") to 95,
            Regex("balance\\s*due") to 90,
            Regex("total\\s*amount") to 90,
            Regex("invoice\\s*(amount|total)") to 88,
            Regex("\\btotal\\b") to 80,
            Regex("net\\s*(amount|payable)") to 75,
            Regex("amount\\s*payable") to 75,
            Regex("payable") to 60,
            Regex("\\bamt\\b") to 55,
        )

        /**
         * A money-looking number.
         *
         * Two patterns:
         *  1. Decimal numbers ("12.50", "1,234.56") — most money on receipts.
         *  2. Long integer runs (3+ digits) — bare totals printed without a
         *     decimal point on older thermal receipts, e.g. "450" or "1500".
         *     We deliberately exclude 1- and 2-digit integers to avoid picking
         *     "Table 12" or quantities like "qty 3".
         */
        val SUBTOTAL_PATTERN = Regex("\\bsub[\\s-]?total\\b", RegexOption.IGNORE_CASE)
        val MONEY_NUMBER = Regex("\\d{1,3}(?:,\\d{3})+(?:\\.\\d{1,2})?|\\d+\\.\\d{1,2}|\\d{3,}")
        val MONEY_NUMBER_EXPLICIT_LINE = Regex("\\d{1,3}(?:,\\d{3})+(?:\\.\\d{1,2})?|\\d+\\.\\d{1,2}|\\d+")

        val ISO_DATE = Regex("\\b(\\d{4})-(\\d{2})-(\\d{2})\\b")
        val DAY_FIRST_DATE = Regex("\\b(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2,4})\\b")

        val ISO_PARSER = DateTimeFormatter.ISO_LOCAL_DATE
        val DAY_FIRST_PARSER = DateTimeFormatter.ofPattern("d/M/yyyy", Locale.ROOT)
        val MONTH_FIRST_PARSER = DateTimeFormatter.ofPattern("M/d/yyyy", Locale.ROOT)

        val MULTI_SPACE = Regex("\\s+")
        val CURRENCY_SYMBOLS = Regex("[৳$€£¥]|BDT|Tk\\.?|taka", RegexOption.IGNORE_CASE)
    }
}