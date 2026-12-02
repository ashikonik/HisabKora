package com.hisabkora.app.domain.category

import com.hisabkora.app.domain.model.TransactionCategory
import kotlinx.coroutines.flow.Flow
import java.time.Instant

data class MerchantCategoryRule(
    val merchantKey: String,
    val displayMerchant: String,
    val category: TransactionCategory,
    val updatedAt: Instant,
)

interface CategoryRuleRepository {
    fun observeAll(): Flow<List<MerchantCategoryRule>>
    suspend fun findCategory(merchant: String): TransactionCategory?
    suspend fun saveRule(merchant: String, category: TransactionCategory)
    suspend fun deleteRule(merchantKey: String)
    suspend fun replaceAll(rules: List<MerchantCategoryRule>)
}
