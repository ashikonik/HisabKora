package com.hisabkora.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MerchantCategoryRuleDao {

    @Query("SELECT * FROM merchant_category_rules ORDER BY display_merchant ASC")
    fun observeAll(): Flow<List<MerchantCategoryRuleEntity>>

    @Query("SELECT * FROM merchant_category_rules ORDER BY display_merchant ASC")
    suspend fun getAll(): List<MerchantCategoryRuleEntity>

    @Query("SELECT * FROM merchant_category_rules WHERE merchant_key = :merchantKey LIMIT 1")
    suspend fun getByKey(merchantKey: String): MerchantCategoryRuleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MerchantCategoryRuleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<MerchantCategoryRuleEntity>)

    @Query("DELETE FROM merchant_category_rules WHERE merchant_key = :merchantKey")
    suspend fun deleteByKey(merchantKey: String)

    @Query("DELETE FROM merchant_category_rules")
    suspend fun deleteAll()
}
