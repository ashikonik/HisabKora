package com.hisabkora.app.domain.category

import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind

/**
 * Deterministic category matcher aligned with the backend `inferCategory`.
 * Precedence in repositories: saved user merchant rule > explicit category > keyword inference.
 */
object CategoryResolver {

    private val whitespace = Regex("\\s+")

    private val keywordRules: List<Pair<TransactionCategory, Regex>> = listOf(
        TransactionCategory.MOBILE_RECHARGE to Regex(
            "\\b(recharge|top[\\s-]?up|flexiload|grameenphone|gp|robi|banglalink|airtel|teletalk|skitto)\\b",
            RegexOption.IGNORE_CASE,
        ),
        TransactionCategory.UTILITIES to Regex(
            "\\b(desco|dpdc|nesco|wzpdcl|pdb|reb|titas|bakhrabad|karnaphuli|wasa|btcl|gas|electricity|water|broadband|wifi|internet|isp|link3|amber\\s*it|carnival)\\b",
            RegexOption.IGNORE_CASE,
        ),
        TransactionCategory.TRANSPORT to Regex(
            "\\b(pathao|uber|obhai|shohoz|rickshaw|cng|bus|metro|mrt|train|railway|ticket|biman|us-bangla|novoair|fuel|petrol|octane|diesel|toll)\\b",
            RegexOption.IGNORE_CASE,
        ),
        TransactionCategory.HEALTH to Regex(
            "\\b(pharmacy|pharma|lazz|hospital|clinic|doctor|diagnostic|popular|square\\s*hospital|evercare|labaid|medicine|dental|health)\\b",
            RegexOption.IGNORE_CASE,
        ),
        TransactionCategory.EDUCATION to Regex(
            "\\b(university|ewu|nsu|brac|du|buet|school|college|tuition|semester|book|rokomari|stationery|course|exam)\\b",
            RegexOption.IGNORE_CASE,
        ),
        TransactionCategory.FOOD to Regex(
            "\\b(foodpanda|foodi|hungrynaki|shawarma|kacchi|biryani|burger|pizza|cafe|coffee|restaurant|hotel|bakery|sweet|tea|cha|lunch|dinner|breakfast|dine)\\b",
            RegexOption.IGNORE_CASE,
        ),
        TransactionCategory.SHOPPING to Regex(
            "\\b(shwapno|agora|unimart|meena\\s*bazar|prince\\s*bazar|chaldal|daraz|pickaboo|aarong|yellow|ecstasy|mall|mart|super\\s*shop|grocery|store|bazar)\\b",
            RegexOption.IGNORE_CASE,
        ),
    )

    private val salaryPattern = Regex("\\b(salary|payroll|wage|stipend)\\b", RegexOption.IGNORE_CASE)
    private val receivedPattern = Regex(
        "\\b(received|cash\\s*in|freelance|remittance|bonus|refund)\\b",
        RegexOption.IGNORE_CASE,
    )

    fun normalizeMerchantKey(merchant: String): String =
        merchant.trim().lowercase().replace(whitespace, " ")

    fun infer(
        merchant: String,
        kind: TransactionKind,
        note: String? = null,
    ): TransactionCategory {
        val haystack = "$merchant ${note.orEmpty()}".trim()

        if (kind == TransactionKind.INCOME) {
            if (salaryPattern.containsMatchIn(haystack)) return TransactionCategory.SALARY
            if (receivedPattern.containsMatchIn(haystack)) return TransactionCategory.RECEIVED_MONEY
        }

        for ((category, pattern) in keywordRules) {
            if (pattern.containsMatchIn(haystack)) return category
        }

        return TransactionCategory.UNCATEGORISED
    }
}
