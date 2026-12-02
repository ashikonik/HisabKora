package com.hisabkora.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "merchant_category_rules")
data class MerchantCategoryRuleEntity(
    @PrimaryKey
    @ColumnInfo(name = "merchant_key")
    val merchantKey: String,

    @ColumnInfo(name = "display_merchant")
    val displayMerchant: String,

    @ColumnInfo(name = "category")
    val category: String,

    @ColumnInfo(name = "updated_at_millis")
    val updatedAtMillis: Long,
)
