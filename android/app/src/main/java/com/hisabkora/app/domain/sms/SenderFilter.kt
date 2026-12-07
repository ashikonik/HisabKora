package com.hisabkora.app.domain.sms

import java.util.Locale

enum class SenderClassification {
    IGNORE_PERSONAL,
    IGNORE_OTP,
    IGNORE_PROMO,
    IGNORE_NON_FINANCIAL,
    ACCEPT_KNOWN_FINANCIAL,
    ACCEPT_FINANCIAL_CANDIDATE,
}

/**
 * Pre-filters incoming SMS messages before parser dispatch so OTPs,
 * personal texts, and marketing promos never enter the ledger or review queue.
 */
object SenderFilter {

    private val knownSenders = setOf(
        "BKASH", "NAGAD", "ROCKET", "UPAY", "TAP", "OKWALLET",
        "DBBL", "DUTCHBANGLA", "EBL", "CITYBANK", "THECITYBANK",
        "BRACBANK", "ISLAMIBANK", "IBBL", "PRIMEBANK", "MTBL",
        "SCB", "HSBC", "UCB", "PUBALIBANK", "BANKASIA", "ABBANK",
        "EXIMBANK", "ONEBANK", "SEBL", "NCCBANK", "MERCANTILE",
        "GRAMEENPHONE", "GP", "ROBI", "BANGLALINK", "AIRTEL", "TELETALK",
        "DESCO", "DPDC", "TITAS", "WASA", "NESCO", "NESKO", "BREB",
    )

    private val personalPhoneRegex = Regex("^(\\+?88)?01[3-9]\\d{8}$|^\\+[1-9][0-9]{9,14}$")

    private val otpKeywords = listOf(
        "otp", "one time password", "one-time password", "verification code",
        "verify code", "secret code", "pin is", "do not share", "never share",
        "passcode", "security code",
    )

    private val promoKeywords = listOf(
        "% off", "discount", "cashback offer", "offer", "campaign", "win ",
        "dial *", "unsubscribe", "up to tk", "flat tk", "valid till", "valid until",
        "hurry", "download app", "recharge pack", "internet pack",
    )

    private val nonSettledBankNotice = listOf(
        "declined", "unsuccessful", "failed", "insufficient fund",
        "insufficient balance", "minimum due", "statement generated",
        "statement ready", "pin change", "password changed",
    )

    private val strongTxnSignals = listOf(
        "trxid", "txnid", "txn id", "trxn", "debited", "credited",
        "cash in", "cash out", "send money", "payment of tk", "payment successful",
        "have received tk", "recharge successful", "bill paid", "spent on card",
        "available balance", "avl bal",
    )

    private val currencyAmountRegex = Regex(
        "(?:tk\\.?|bdt)\\s*[0-9,]+(?:\\.[0-9]{1,2})?",
        RegexOption.IGNORE_CASE,
    )

    fun normalizeSender(sender: String): String =
        sender.trim()
            .replace(" ", "")
            .replace("-", "")
            .uppercase(Locale.US)

    fun isKnownFinancialSender(sender: String): Boolean {
        val norm = normalizeSender(sender)
        return knownSenders.any { known ->
            if (known.length <= 3) norm == known else (norm == known || norm.contains(known))
        }
    }

    fun classify(sender: String, body: String): SenderClassification {
        val trimmedSender = sender.trim()
        val normalizedBody = body.lowercase(Locale.US)

        if (trimmedSender.isBlank() || normalizedBody.isBlank()) {
            return SenderClassification.IGNORE_NON_FINANCIAL
        }

        // Reject personal phone numbers (11-digit BD mobile numbers, international MSISDNs)
        val digitsOnly = trimmedSender.replace(" ", "").replace("-", "")
        if (personalPhoneRegex.matches(digitsOnly)) {
            return SenderClassification.IGNORE_PERSONAL
        }

        // Reject OTP & security PIN alerts even from known financial senders
        if (otpKeywords.any { normalizedBody.contains(it) }) {
            return SenderClassification.IGNORE_OTP
        }

        // Reject declined / failed / statement reminder notices
        if (nonSettledBankNotice.any { normalizedBody.contains(it) }) {
            return SenderClassification.IGNORE_NON_FINANCIAL
        }

        val hasAmount = currencyAmountRegex.containsMatchIn(body)
        val hasStrongTxnSignal = strongTxnSignals.any { normalizedBody.contains(it) }
        val knownSender = isKnownFinancialSender(trimmedSender)

        if (promoKeywords.any { normalizedBody.contains(it) } && !hasStrongTxnSignal) {
            return SenderClassification.IGNORE_PROMO
        }

        if (knownSender) {
            if (!hasAmount && !hasStrongTxnSignal) {
                return SenderClassification.IGNORE_NON_FINANCIAL
            }
            return SenderClassification.ACCEPT_KNOWN_FINANCIAL
        }

        if (hasAmount && hasStrongTxnSignal) {
            return SenderClassification.ACCEPT_FINANCIAL_CANDIDATE
        }

        return SenderClassification.IGNORE_NON_FINANCIAL
    }
}
