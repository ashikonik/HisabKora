package com.hisabkora.app.domain.model

/**
 * Direction of money flow. Kept as an enum, not a Boolean, so future Kinds
 * (TRANSFER, REFUND, ADJUSTMENT — see Slice 5 groups) can be added without a
 * refactor of every consumer.
 */
enum class TransactionKind {
    INCOME,
    EXPENSE,
}