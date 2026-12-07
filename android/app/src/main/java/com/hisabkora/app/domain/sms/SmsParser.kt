package com.hisabkora.app.domain.sms

import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import java.time.Instant

interface SmsParser {
    val name: String
    fun supports(sender: String, body: String): Boolean
    fun parse(sender: String, body: String, receivedAt: Instant): ParsedSmsTransaction?
}

object SmsParserRegistry {

    private val parsers: List<SmsParser> = listOf(
        BkashSmsParser,
        NagadSmsParser,
        RocketSmsParser,
        UpaySmsParser,
        UtilityTelcoSmsParser,
        BankCardSmsParser,
    )

    fun parse(sender: String, body: String, receivedAt: Instant): ParsedSmsTransaction? {
        for (parser in parsers) {
            if (parser.supports(sender, body)) {
                val parsed = parser.parse(sender, body, receivedAt)
                if (parsed != null && parsed.amountMinor > 0L) {
                    return parsed
                }
            }
        }
        return null
    }
}

private const val AMT = "(?:Tk\\.?|BDT)\\s*([0-9,]+(?:\\.[0-9]{1,2})?)"
private const val TAIL_STOP = "(?=\\s+(?:is\\s+successful|successful|Ref|Fee|Charge|TrxID|TxnID|Txn\\s*ID|Trxn|Balance|Avl|Bal|at\\b|on\\b|$)|\\.)"

internal object BkashSmsParser : SmsParser {
    override val name: String = "bkash"

    private val receivedRegex = Regex("received\\s+$AMT\\s+from\\s+([^.\\n]+?)$TAIL_STOP", RegexOption.IGNORE_CASE)
    private val cashInRegex = Regex("Cash\\s+In\\s+$AMT\\s+from\\s+([^.\\n]+?)$TAIL_STOP", RegexOption.IGNORE_CASE)
    private val paymentRegex = Regex("(?:Your\\s+)?Payment(?:\\s+of)?\\s+$AMT\\s+to\\s+([^.\\n]+?)$TAIL_STOP", RegexOption.IGNORE_CASE)
    private val sendMoneyRegex = Regex("Send\\s+Money\\s+$AMT\\s+to\\s+([^.\\n]+?)$TAIL_STOP", RegexOption.IGNORE_CASE)
    private val cashOutRegex = Regex("Cash\\s+Out\\s+$AMT\\s+(?:to|from)\\s+([^.\\n]+?)$TAIL_STOP", RegexOption.IGNORE_CASE)
    private val rechargeRegex = Regex("(?:Mobile\\s+Recharge|Recharge)\\s+(?:of\\s+)?$AMT\\s+(?:to|on)\\s+([^.\\n]+?)$TAIL_STOP", RegexOption.IGNORE_CASE)
    private val billPayRegex = Regex("(?:Bill\\s+Pay(?:ment)?)\\s+(?:of\\s+)?$AMT\\s+(?:to|for)\\s+([^.\\n]+?)$TAIL_STOP", RegexOption.IGNORE_CASE)

    override fun supports(sender: String, body: String): Boolean {
        val s = SenderFilter.normalizeSender(sender)
        if (s.contains("BKASH")) return true
        val lower = body.lowercase()
        val looksLikeBankAc = lower.contains("a/c") || lower.contains("account") || lower.contains("card")
        return !looksLikeBankAc && lower.contains("bkash")
    }

    override fun parse(sender: String, body: String, receivedAt: Instant): ParsedSmsTransaction? {
        val txnId = SmsAmountParser.extractTxnId(body)
        val fee = SmsAmountParser.extractFeeMinor(body)
        val bal = SmsAmountParser.extractBalanceMinor(body)
        val occurredAt = SmsAmountParser.extractOccurredAt(body, receivedAt)

        receivedRegex.find(body)?.let { m ->
            val amt = SmsAmountParser.parseMinorUnits(m.groupValues[1]) ?: return null
            val from = SmsAmountParser.cleanCounterparty(m.groupValues[2])
            return ParsedSmsTransaction(
                kind = TransactionKind.INCOME,
                amountMinor = amt,
                feeMinor = fee,
                merchant = from,
                accountTag = AccountTag.BKASH,
                txnId = txnId,
                reportedBalanceMinor = bal,
                note = "bKash Received Money",
                occurredAt = occurredAt,
                suggestedCategory = TransactionCategory.RECEIVED_MONEY,
                parserTag = name,
            )
        }

        cashInRegex.find(body)?.let { m ->
            val amt = SmsAmountParser.parseMinorUnits(m.groupValues[1]) ?: return null
            val agent = SmsAmountParser.cleanCounterparty(m.groupValues[2])
            return ParsedSmsTransaction(
                kind = TransactionKind.INCOME,
                amountMinor = amt,
                feeMinor = fee,
                merchant = "bKash Cash In ($agent)",
                accountTag = AccountTag.BKASH,
                txnId = txnId,
                reportedBalanceMinor = bal,
                note = "bKash Cash In",
                occurredAt = occurredAt,
                suggestedCategory = TransactionCategory.RECEIVED_MONEY,
                parserTag = name,
            )
        }

        paymentRegex.find(body)?.let { m ->
            val amt = SmsAmountParser.parseMinorUnits(m.groupValues[1]) ?: return null
            val merchant = SmsAmountParser.cleanCounterparty(m.groupValues[2])
            return ParsedSmsTransaction(
                kind = TransactionKind.EXPENSE,
                amountMinor = amt,
                feeMinor = fee,
                merchant = merchant,
                accountTag = AccountTag.BKASH,
                txnId = txnId,
                reportedBalanceMinor = bal,
                note = "bKash Payment",
                occurredAt = occurredAt,
                suggestedCategory = null,
                parserTag = name,
            )
        }

        sendMoneyRegex.find(body)?.let { m ->
            val amt = SmsAmountParser.parseMinorUnits(m.groupValues[1]) ?: return null
            val to = SmsAmountParser.cleanCounterparty(m.groupValues[2])
            return ParsedSmsTransaction(
                kind = TransactionKind.EXPENSE,
                amountMinor = amt,
                feeMinor = fee,
                merchant = to,
                accountTag = AccountTag.BKASH,
                txnId = txnId,
                reportedBalanceMinor = bal,
                note = "bKash Send Money",
                occurredAt = occurredAt,
                suggestedCategory = null,
                parserTag = name,
            )
        }

        cashOutRegex.find(body)?.let { m ->
            val amt = SmsAmountParser.parseMinorUnits(m.groupValues[1]) ?: return null
            val agent = SmsAmountParser.cleanCounterparty(m.groupValues[2])
            return ParsedSmsTransaction(
                kind = TransactionKind.EXPENSE,
                amountMinor = amt,
                feeMinor = fee,
                merchant = "bKash Cash Out ($agent)",
                accountTag = AccountTag.BKASH,
                txnId = txnId,
                reportedBalanceMinor = bal,
                note = "bKash Cash Out",
                occurredAt = occurredAt,
                suggestedCategory = TransactionCategory.OTHER,
                parserTag = name,
            )
        }

        rechargeRegex.find(body)?.let { m ->
            val amt = SmsAmountParser.parseMinorUnits(m.groupValues[1]) ?: return null
            val number = SmsAmountParser.cleanCounterparty(m.groupValues[2])
            return ParsedSmsTransaction(
                kind = TransactionKind.EXPENSE,
                amountMinor = amt,
                feeMinor = fee,
                merchant = "Mobile Recharge ($number)",
                accountTag = AccountTag.BKASH,
                txnId = txnId,
                reportedBalanceMinor = bal,
                note = "bKash Mobile Recharge",
                occurredAt = occurredAt,
                suggestedCategory = TransactionCategory.MOBILE_RECHARGE,
                parserTag = name,
            )
        }

        billPayRegex.find(body)?.let { m ->
            val amt = SmsAmountParser.parseMinorUnits(m.groupValues[1]) ?: return null
            val biller = SmsAmountParser.cleanCounterparty(m.groupValues[2])
            return ParsedSmsTransaction(
                kind = TransactionKind.EXPENSE,
                amountMinor = amt,
                feeMinor = fee,
                merchant = biller,
                accountTag = AccountTag.BKASH,
                txnId = txnId,
                reportedBalanceMinor = bal,
                note = "bKash Bill Pay",
                occurredAt = occurredAt,
                suggestedCategory = TransactionCategory.UTILITIES,
                parserTag = name,
            )
        }

        return null
    }
}

internal object NagadSmsParser : SmsParser {
    override val name: String = "nagad"

    private val amountFieldRegex = Regex("Amount\\s*:?\\s*$AMT", RegexOption.IGNORE_CASE)
    private val senderFieldRegex = Regex("(?:Sender|From)\\s*:?\\s*([^\\n]+?)(?=\\s+(?:Fee|Charge|TrxID|TxnID|Balance|Ref|$)|$)", RegexOption.IGNORE_CASE)
    private val toFieldRegex = Regex("(?:To|Biller)\\s*:?\\s*([^\\n]+?)(?=\\s+(?:Fee|Charge|TrxID|TxnID|Balance|Ref|$)|$)", RegexOption.IGNORE_CASE)

    override fun supports(sender: String, body: String): Boolean {
        val s = SenderFilter.normalizeSender(sender)
        if (s.contains("NAGAD")) return true
        val lower = body.lowercase()
        val looksLikeBankAc = lower.contains("a/c") || lower.contains("account") || lower.contains("card")
        return !looksLikeBankAc && lower.contains("nagad")
    }

    override fun parse(sender: String, body: String, receivedAt: Instant): ParsedSmsTransaction? {
        val amtMatch = amountFieldRegex.find(body)
            ?: Regex("$AMT").find(body)
            ?: return null
        val amt = SmsAmountParser.parseMinorUnits(amtMatch.groupValues[1]) ?: return null

        val lower = body.lowercase()
        val txnId = SmsAmountParser.extractTxnId(body)
        val fee = SmsAmountParser.extractFeeMinor(body)
        val bal = SmsAmountParser.extractBalanceMinor(body)
        val occurredAt = SmsAmountParser.extractOccurredAt(body, receivedAt)

        return when {
            lower.contains("cash in") -> {
                val from = senderFieldRegex.find(body)?.groupValues?.get(1)
                    ?.let(SmsAmountParser::cleanCounterparty) ?: "Agent"
                ParsedSmsTransaction(
                    kind = TransactionKind.INCOME,
                    amountMinor = amt,
                    feeMinor = fee,
                    merchant = "Nagad Cash In ($from)",
                    accountTag = AccountTag.NAGAD,
                    txnId = txnId,
                    reportedBalanceMinor = bal,
                    note = "Nagad Cash In",
                    occurredAt = occurredAt,
                    suggestedCategory = TransactionCategory.RECEIVED_MONEY,
                    parserTag = name,
                )
            }
            lower.contains("money received") || lower.contains("have received") -> {
                val from = senderFieldRegex.find(body)?.groupValues?.get(1)
                    ?.let(SmsAmountParser::cleanCounterparty) ?: "Nagad Sender"
                ParsedSmsTransaction(
                    kind = TransactionKind.INCOME,
                    amountMinor = amt,
                    feeMinor = fee,
                    merchant = from,
                    accountTag = AccountTag.NAGAD,
                    txnId = txnId,
                    reportedBalanceMinor = bal,
                    note = "Nagad Received Money",
                    occurredAt = occurredAt,
                    suggestedCategory = TransactionCategory.RECEIVED_MONEY,
                    parserTag = name,
                )
            }
            lower.contains("cash out") -> {
                val to = toFieldRegex.find(body)?.groupValues?.get(1)
                    ?.let(SmsAmountParser::cleanCounterparty) ?: "Agent"
                ParsedSmsTransaction(
                    kind = TransactionKind.EXPENSE,
                    amountMinor = amt,
                    feeMinor = fee,
                    merchant = "Nagad Cash Out ($to)",
                    accountTag = AccountTag.NAGAD,
                    txnId = txnId,
                    reportedBalanceMinor = bal,
                    note = "Nagad Cash Out",
                    occurredAt = occurredAt,
                    suggestedCategory = TransactionCategory.OTHER,
                    parserTag = name,
                )
            }
            lower.contains("bill pay") -> {
                val biller = toFieldRegex.find(body)?.groupValues?.get(1)
                    ?.let(SmsAmountParser::cleanCounterparty) ?: "Utility Bill"
                ParsedSmsTransaction(
                    kind = TransactionKind.EXPENSE,
                    amountMinor = amt,
                    feeMinor = fee,
                    merchant = biller,
                    accountTag = AccountTag.NAGAD,
                    txnId = txnId,
                    reportedBalanceMinor = bal,
                    note = "Nagad Bill Pay",
                    occurredAt = occurredAt,
                    suggestedCategory = TransactionCategory.UTILITIES,
                    parserTag = name,
                )
            }
            lower.contains("recharge") -> {
                val to = toFieldRegex.find(body)?.groupValues?.get(1)
                    ?.let(SmsAmountParser::cleanCounterparty) ?: "Mobile"
                ParsedSmsTransaction(
                    kind = TransactionKind.EXPENSE,
                    amountMinor = amt,
                    feeMinor = fee,
                    merchant = "Mobile Recharge ($to)",
                    accountTag = AccountTag.NAGAD,
                    txnId = txnId,
                    reportedBalanceMinor = bal,
                    note = "Nagad Mobile Recharge",
                    occurredAt = occurredAt,
                    suggestedCategory = TransactionCategory.MOBILE_RECHARGE,
                    parserTag = name,
                )
            }
            lower.contains("payment") -> {
                val to = toFieldRegex.find(body)?.groupValues?.get(1)
                    ?.let(SmsAmountParser::cleanCounterparty) ?: "Nagad Merchant"
                ParsedSmsTransaction(
                    kind = TransactionKind.EXPENSE,
                    amountMinor = amt,
                    feeMinor = fee,
                    merchant = to,
                    accountTag = AccountTag.NAGAD,
                    txnId = txnId,
                    reportedBalanceMinor = bal,
                    note = "Nagad Payment",
                    occurredAt = occurredAt,
                    suggestedCategory = null,
                    parserTag = name,
                )
            }
            lower.contains("send money") -> {
                val to = toFieldRegex.find(body)?.groupValues?.get(1)
                    ?.let(SmsAmountParser::cleanCounterparty) ?: "Recipient"
                ParsedSmsTransaction(
                    kind = TransactionKind.EXPENSE,
                    amountMinor = amt,
                    feeMinor = fee,
                    merchant = to,
                    accountTag = AccountTag.NAGAD,
                    txnId = txnId,
                    reportedBalanceMinor = bal,
                    note = "Nagad Send Money",
                    occurredAt = occurredAt,
                    suggestedCategory = null,
                    parserTag = name,
                )
            }
            lower.contains("received") -> {
                val from = senderFieldRegex.find(body)?.groupValues?.get(1)
                    ?.let(SmsAmountParser::cleanCounterparty) ?: "Nagad Sender"
                ParsedSmsTransaction(
                    kind = TransactionKind.INCOME,
                    amountMinor = amt,
                    feeMinor = fee,
                    merchant = from,
                    accountTag = AccountTag.NAGAD,
                    txnId = txnId,
                    reportedBalanceMinor = bal,
                    note = "Nagad Received Money",
                    occurredAt = occurredAt,
                    suggestedCategory = TransactionCategory.RECEIVED_MONEY,
                    parserTag = name,
                )
            }
            else -> null
        }
    }
}

internal object RocketSmsParser : SmsParser {
    override val name: String = "rocket"

    private val amtRegex = Regex(AMT, RegexOption.IGNORE_CASE)
    private val toMerchantRegex = Regex("(?:Payment\\s+to|to)\\s+([^.\\n]+?)$TAIL_STOP", RegexOption.IGNORE_CASE)
    private val fromRegex = Regex("from\\s+([^.\\n]+?)$TAIL_STOP", RegexOption.IGNORE_CASE)

    override fun supports(sender: String, body: String): Boolean {
        val s = SenderFilter.normalizeSender(sender)
        return s.contains("ROCKET") || body.contains("Rocket", ignoreCase = true)
    }

    override fun parse(sender: String, body: String, receivedAt: Instant): ParsedSmsTransaction? {
        val amt = amtRegex.find(body)?.groupValues?.get(1)?.let(SmsAmountParser::parseMinorUnits)
            ?: return null
        val lower = body.lowercase()
        val txnId = SmsAmountParser.extractTxnId(body)
        val fee = SmsAmountParser.extractFeeMinor(body)
        val bal = SmsAmountParser.extractBalanceMinor(body)
        val occurredAt = SmsAmountParser.extractOccurredAt(body, receivedAt)

        return when {
            lower.contains("cash in") || lower.contains("credited") || lower.contains("received") -> {
                val from = fromRegex.find(body)?.groupValues?.get(1)
                    ?.let(SmsAmountParser::cleanCounterparty) ?: "Rocket Credit"
                ParsedSmsTransaction(
                    kind = TransactionKind.INCOME,
                    amountMinor = amt,
                    feeMinor = fee,
                    merchant = if (lower.contains("cash in")) "Rocket Cash In ($from)" else from,
                    accountTag = AccountTag.ROCKET,
                    txnId = txnId,
                    reportedBalanceMinor = bal,
                    note = "Rocket Credit",
                    occurredAt = occurredAt,
                    suggestedCategory = TransactionCategory.RECEIVED_MONEY,
                    parserTag = name,
                )
            }
            lower.contains("debited") || lower.contains("payment") || lower.contains("send money") || lower.contains("cash out") || lower.contains("recharge") -> {
                val to = toMerchantRegex.find(body)?.groupValues?.get(1)
                    ?.let(SmsAmountParser::cleanCounterparty)
                    ?: if (lower.contains("cash out")) "Rocket Cash Out" else "Rocket Payment"
                val suggested = if (lower.contains("recharge")) TransactionCategory.MOBILE_RECHARGE else null
                ParsedSmsTransaction(
                    kind = TransactionKind.EXPENSE,
                    amountMinor = amt,
                    feeMinor = fee,
                    merchant = to,
                    accountTag = AccountTag.ROCKET,
                    txnId = txnId,
                    reportedBalanceMinor = bal,
                    note = "Rocket Debit",
                    occurredAt = occurredAt,
                    suggestedCategory = suggested,
                    parserTag = name,
                )
            }
            else -> null
        }
    }
}

internal object UpaySmsParser : SmsParser {
    override val name: String = "upay"

    private val amtRegex = Regex(AMT, RegexOption.IGNORE_CASE)
    private val fromRegex = Regex("from\\s+([^.\\n]+?)$TAIL_STOP", RegexOption.IGNORE_CASE)
    private val toRegex = Regex("to\\s+([^.\\n]+?)$TAIL_STOP", RegexOption.IGNORE_CASE)

    override fun supports(sender: String, body: String): Boolean {
        val s = SenderFilter.normalizeSender(sender)
        return s.contains("UPAY") || body.contains("upay", ignoreCase = true)
    }

    override fun parse(sender: String, body: String, receivedAt: Instant): ParsedSmsTransaction? {
        val amt = amtRegex.find(body)?.groupValues?.get(1)?.let(SmsAmountParser::parseMinorUnits)
            ?: return null
        val lower = body.lowercase()
        val txnId = SmsAmountParser.extractTxnId(body)
        val fee = SmsAmountParser.extractFeeMinor(body)
        val bal = SmsAmountParser.extractBalanceMinor(body)
        val occurredAt = SmsAmountParser.extractOccurredAt(body, receivedAt)

        return when {
            lower.contains("received") || lower.contains("cash in") -> {
                val from = fromRegex.find(body)?.groupValues?.get(1)
                    ?.let(SmsAmountParser::cleanCounterparty) ?: "Upay Sender"
                ParsedSmsTransaction(
                    kind = TransactionKind.INCOME,
                    amountMinor = amt,
                    feeMinor = fee,
                    merchant = from,
                    accountTag = AccountTag.UPAY,
                    txnId = txnId,
                    reportedBalanceMinor = bal,
                    note = "Upay Received",
                    occurredAt = occurredAt,
                    suggestedCategory = TransactionCategory.RECEIVED_MONEY,
                    parserTag = name,
                )
            }
            lower.contains("payment") || lower.contains("send money") || lower.contains("cash out") || lower.contains("recharge") -> {
                val to = toRegex.find(body)?.groupValues?.get(1)
                    ?.let(SmsAmountParser::cleanCounterparty) ?: "Upay Payment"
                val suggested = if (lower.contains("recharge")) TransactionCategory.MOBILE_RECHARGE else null
                ParsedSmsTransaction(
                    kind = TransactionKind.EXPENSE,
                    amountMinor = amt,
                    feeMinor = fee,
                    merchant = to,
                    accountTag = AccountTag.UPAY,
                    txnId = txnId,
                    reportedBalanceMinor = bal,
                    note = "Upay Debit",
                    occurredAt = occurredAt,
                    suggestedCategory = suggested,
                    parserTag = name,
                )
            }
            else -> null
        }
    }
}

internal object UtilityTelcoSmsParser : SmsParser {
    override val name: String = "utility_telco"

    private val utilitySenders = setOf("DESCO", "DPDC", "TITAS", "WASA", "NESCO", "NESKO", "BREB")
    private val telcoSenders = setOf("GRAMEENPHONE", "GP", "ROBI", "BANGLALINK", "AIRTEL", "TELETALK")
    private val amtRegex = Regex(AMT, RegexOption.IGNORE_CASE)
    private val msisdnRegex = Regex("\\b(01[3-9]\\d{8})\\b")

    override fun supports(sender: String, body: String): Boolean {
        val norm = SenderFilter.normalizeSender(sender)
        return utilitySenders.any { norm.contains(it) } || telcoSenders.any { norm.contains(it) }
    }

    override fun parse(sender: String, body: String, receivedAt: Instant): ParsedSmsTransaction? {
        val norm = SenderFilter.normalizeSender(sender)
        val lower = body.lowercase()
        val amt = amtRegex.find(body)?.groupValues?.get(1)?.let(SmsAmountParser::parseMinorUnits)
            ?: return null
        val txnId = SmsAmountParser.extractTxnId(body)
        val bal = SmsAmountParser.extractBalanceMinor(body)
        val occurredAt = SmsAmountParser.extractOccurredAt(body, receivedAt)

        if (utilitySenders.any { norm.contains(it) }) {
            val isPaid = lower.contains("paid") || lower.contains("payment") || lower.contains("successful") || lower.contains("received")
            if (!isPaid || lower.contains("due date") || lower.contains("unpaid")) return null
            val utilityName = utilitySenders.first { norm.contains(it) }
            return ParsedSmsTransaction(
                kind = TransactionKind.EXPENSE,
                amountMinor = amt,
                merchant = "$utilityName Bill",
                accountTag = AccountTag.BANK,
                txnId = txnId,
                reportedBalanceMinor = bal,
                note = "Utility bill payment",
                occurredAt = occurredAt,
                suggestedCategory = TransactionCategory.UTILITIES,
                parserTag = name,
            )
        }

        if (telcoSenders.any { norm.contains(it) }) {
            val isRecharge = (lower.contains("recharge") || lower.contains("top-up") || lower.contains("topup")) &&
                (lower.contains("successful") || lower.contains("credited") || lower.contains("received"))
            if (!isRecharge) return null
            val telco = telcoSenders.first { norm.contains(it) }
            val number = msisdnRegex.find(body)?.groupValues?.get(1)
            val label = if (number != null) "$telco Recharge ($number)" else "$telco Recharge"
            return ParsedSmsTransaction(
                kind = TransactionKind.EXPENSE,
                amountMinor = amt,
                merchant = label,
                accountTag = AccountTag.OTHER,
                txnId = txnId,
                reportedBalanceMinor = bal,
                note = "Telco recharge",
                occurredAt = occurredAt,
                suggestedCategory = TransactionCategory.MOBILE_RECHARGE,
                parserTag = name,
            )
        }

        return null
    }
}

internal object BankCardSmsParser : SmsParser {
    override val name: String = "bank_card"

    private val bankSenders = setOf(
        "DBBL", "DUTCHBANGLA", "EBL", "CITYBANK", "THECITYBANK",
        "BRACBANK", "ISLAMIBANK", "IBBL", "PRIMEBANK", "MTBL",
        "SCB", "HSBC", "UCB", "PUBALIBANK", "BANKASIA", "ABBANK",
        "EXIMBANK", "ONEBANK", "SEBL", "NCCBANK", "MERCANTILE",
    )

    private val amtRegex = Regex(AMT, RegexOption.IGNORE_CASE)
    private val atMerchantRegex = Regex("(?:\\bat\\b|\\bto\\b)\\s+([A-Za-z0-9 &\\-'./*]{2,48}?)(?=\\s*(?:,|\\bon\\b|\\bfor\\b|Avl|Avail|Balance|Bal|Trx|Txn|Ref|$)|\\.\\s|$)", RegexOption.IGNORE_CASE)

    override fun supports(sender: String, body: String): Boolean {
        val norm = SenderFilter.normalizeSender(sender)
        val lower = body.lowercase()
        if (bankSenders.any { norm.contains(it) }) return true
        return (lower.contains("a/c") || lower.contains("account") || lower.contains("card")) &&
            amtRegex.containsMatchIn(body)
    }

    override fun parse(sender: String, body: String, receivedAt: Instant): ParsedSmsTransaction? {
        val lower = body.lowercase()
        val amt = amtRegex.find(body)?.groupValues?.get(1)?.let(SmsAmountParser::parseMinorUnits)
            ?: return null
        val txnId = SmsAmountParser.extractTxnId(body)
        val fee = SmsAmountParser.extractFeeMinor(body)
        val bal = SmsAmountParser.extractBalanceMinor(body)
        val occurredAt = SmsAmountParser.extractOccurredAt(body, receivedAt)

        val isIncome = lower.contains("credited") || lower.contains("deposited") || lower.contains("salary")
        val isExpense = lower.contains("debited") || lower.contains("spent") ||
            lower.contains("purchase") || lower.contains("withdrawn") ||
            lower.contains("atm") || lower.contains("charged") || lower.contains("pos ")

        if (!isIncome && !isExpense) return null

        val extractedMerchant = atMerchantRegex.find(body)?.groupValues?.get(1)
            ?.let(SmsAmountParser::cleanCounterparty)
            ?.takeIf { !it.startsWith("A/C", ignoreCase = true) && !it.startsWith("Card", ignoreCase = true) }

        val isReversalCredit = lower.contains("reversal") && lower.contains("credited")
        val isAtmDeposit = lower.contains("deposited") && lower.contains("atm")
        return if (isIncome && (!isExpense || isReversalCredit || isAtmDeposit)) {
            val isSalary = lower.contains("salary") || lower.contains("payroll")
            val merchant = when {
                isSalary -> "Salary"
                extractedMerchant != null -> extractedMerchant
                else -> "${sender.trim().ifBlank { "Bank" }} Credit"
            }
            ParsedSmsTransaction(
                kind = TransactionKind.INCOME,
                amountMinor = amt,
                feeMinor = fee,
                merchant = merchant,
                accountTag = AccountTag.BANK,
                txnId = txnId,
                reportedBalanceMinor = bal,
                note = "Bank credit (${sender.trim()})",
                occurredAt = occurredAt,
                suggestedCategory = if (isSalary) TransactionCategory.SALARY else TransactionCategory.RECEIVED_MONEY,
                parserTag = name,
            )
        } else {
            val merchant = when {
                extractedMerchant != null -> extractedMerchant
                lower.contains("atm") || lower.contains("withdrawn") -> "ATM Withdrawal"
                else -> "${sender.trim().ifBlank { "Bank Card" }} Purchase"
            }
            val suggested = if (merchant == "ATM Withdrawal") TransactionCategory.OTHER else null
            ParsedSmsTransaction(
                kind = TransactionKind.EXPENSE,
                amountMinor = amt,
                feeMinor = fee,
                merchant = merchant,
                accountTag = AccountTag.BANK,
                txnId = txnId,
                reportedBalanceMinor = bal,
                note = "Bank/card debit (${sender.trim()})",
                occurredAt = occurredAt,
                suggestedCategory = suggested,
                parserTag = name,
            )
        }
    }
}
