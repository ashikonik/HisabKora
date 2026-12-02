package com.hisabkora.app.domain.sms

import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import java.time.Instant

data class ParsedSmsTransaction(
    val kind: TransactionKind,
    val amountMinor: Long,
    val feeMinor: Long = 0L,
    val merchant: String,
    val accountTag: AccountTag,
    val txnId: String?,
    val reportedBalanceMinor: Long? = null,
    val note: String? = null,
    val occurredAt: Instant,
    val suggestedCategory: TransactionCategory? = null,
    val parserTag: String,
)
