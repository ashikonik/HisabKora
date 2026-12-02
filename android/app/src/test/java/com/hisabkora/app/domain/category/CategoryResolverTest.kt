package com.hisabkora.app.domain.category

import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryResolverTest {

    @Test
    fun `maps Bangladeshi utilities, telco, shopping, food, transport, health, and education`() {
        assertEquals(TransactionCategory.UTILITIES, CategoryResolver.infer("DESCO Prepaid", TransactionKind.EXPENSE))
        assertEquals(TransactionCategory.UTILITIES, CategoryResolver.infer("Titas Gas", TransactionKind.EXPENSE))
        assertEquals(TransactionCategory.MOBILE_RECHARGE, CategoryResolver.infer("Grameenphone Flexiload", TransactionKind.EXPENSE))
        assertEquals(TransactionCategory.SHOPPING, CategoryResolver.infer("Shwapno Super Shop", TransactionKind.EXPENSE))
        assertEquals(TransactionCategory.SHOPPING, CategoryResolver.infer("Daraz Order", TransactionKind.EXPENSE))
        assertEquals(TransactionCategory.FOOD, CategoryResolver.infer("Foodpanda", TransactionKind.EXPENSE))
        assertEquals(TransactionCategory.TRANSPORT, CategoryResolver.infer("Pathao Ride", TransactionKind.EXPENSE))
        assertEquals(TransactionCategory.HEALTH, CategoryResolver.infer("Lazz Pharma", TransactionKind.EXPENSE))
        assertEquals(TransactionCategory.EDUCATION, CategoryResolver.infer("East West University", TransactionKind.EXPENSE))
    }

    @Test
    fun `maps salary and received money for income while leaving unknown merchants uncategorised`() {
        assertEquals(TransactionCategory.SALARY, CategoryResolver.infer("October Salary", TransactionKind.INCOME))
        assertEquals(TransactionCategory.RECEIVED_MONEY, CategoryResolver.infer("Cash In from Agent", TransactionKind.INCOME))
        assertEquals(TransactionCategory.UNCATEGORISED, CategoryResolver.infer("Unknown Vendor 42", TransactionKind.EXPENSE))
    }

    @Test
    fun `normalizes whitespace and casing for merchant rule keys`() {
        assertEquals("unimart gulshan", CategoryResolver.normalizeMerchantKey("  Unimart   Gulshan  "))
    }
}
