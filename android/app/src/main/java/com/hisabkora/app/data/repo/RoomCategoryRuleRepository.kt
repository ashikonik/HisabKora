package com.hisabkora.app.data.repo

import androidx.room.withTransaction
import com.hisabkora.app.data.db.HisabKoraDatabase
import com.hisabkora.app.data.db.MerchantCategoryRuleDao
import com.hisabkora.app.data.db.MerchantCategoryRuleEntity
import com.hisabkora.app.domain.category.CategoryResolver
import com.hisabkora.app.domain.category.CategoryRuleRepository
import com.hisabkora.app.domain.category.MerchantCategoryRule
import com.hisabkora.app.domain.model.TransactionCategory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomCategoryRuleRepository @Inject constructor(
    private val dao: MerchantCategoryRuleDao,
    private val db: HisabKoraDatabase,
    private val io: CoroutineDispatcher,
    private val clock: Clock,
) : CategoryRuleRepository {

    override fun observeAll(): Flow<List<MerchantCategoryRule>> =
        dao.observeAll().map { rows ->
            rows.map { row ->
                MerchantCategoryRule(
                    merchantKey = row.merchantKey,
                    displayMerchant = row.displayMerchant,
                    category = runCatching { TransactionCategory.valueOf(row.category) }
                        .getOrDefault(TransactionCategory.UNCATEGORISED),
                    updatedAt = Instant.ofEpochMilli(row.updatedAtMillis),
                )
            }
        }

    override suspend fun findCategory(merchant: String): TransactionCategory? = withContext(io) {
        val key = CategoryResolver.normalizeMerchantKey(merchant)
        if (key.isEmpty()) return@withContext null
        val row = dao.getByKey(key) ?: return@withContext null
        runCatching { TransactionCategory.valueOf(row.category) }.getOrNull()
    }

    override suspend fun saveRule(merchant: String, category: TransactionCategory) = withContext(io) {
        val key = CategoryResolver.normalizeMerchantKey(merchant)
        if (key.isEmpty()) return@withContext
        dao.upsert(
            MerchantCategoryRuleEntity(
                merchantKey = key,
                displayMerchant = merchant.trim(),
                category = category.name,
                updatedAtMillis = clock.instant().toEpochMilli(),
            ),
        )
    }

    override suspend fun deleteRule(merchantKey: String) = withContext(io) {
        dao.deleteByKey(CategoryResolver.normalizeMerchantKey(merchantKey))
    }

    override suspend fun replaceAll(rules: List<MerchantCategoryRule>) = withContext(io) {
        db.withTransaction {
            dao.deleteAll()
            dao.upsertAll(
                rules.map { rule ->
                    MerchantCategoryRuleEntity(
                        merchantKey = CategoryResolver.normalizeMerchantKey(rule.merchantKey),
                        displayMerchant = rule.displayMerchant,
                        category = rule.category.name,
                        updatedAtMillis = rule.updatedAt.toEpochMilli(),
                    )
                },
            )
        }
    }
}
