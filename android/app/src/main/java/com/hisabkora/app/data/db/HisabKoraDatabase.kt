package com.hisabkora.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * The app's local database.
 *
 * Version history:
 *  - v1: single `transactions` table.
 *  - v2: adds `transactions.source` ("MANUAL" | "OCR").
 *  - v3: adds `sync_state` table with PENDING backfill.
 *  - v4: adds category, account_tag, txn_id (unique index), fee_minor,
 *        reported_balance_minor, needs_review, receipt_path, updated_at_millis
 *        plus `merchant_category_rules` and `pending_sms_reviews` tables.
 */
@Database(
    entities = [
        TransactionEntity::class,
        SyncStateEntity::class,
        MerchantCategoryRuleEntity::class,
        PendingSmsReviewEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class HisabKoraDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
    abstract fun syncStateDao(): SyncStateDao
    abstract fun merchantCategoryRuleDao(): MerchantCategoryRuleDao
    abstract fun pendingSmsReviewDao(): PendingSmsReviewDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE transactions ADD COLUMN source TEXT NOT NULL DEFAULT 'MANUAL'",
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS sync_state (
                        transaction_id TEXT NOT NULL PRIMARY KEY,
                        status TEXT NOT NULL,
                        last_attempt_at_millis INTEGER,
                        last_error TEXT
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_sync_state_status ON sync_state(status)",
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO sync_state (
                        transaction_id, status, last_attempt_at_millis, last_error
                    )
                    SELECT id, 'PENDING', NULL, NULL FROM transactions
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE transactions ADD COLUMN category TEXT NOT NULL DEFAULT 'UNCATEGORISED'",
                )
                db.execSQL(
                    "ALTER TABLE transactions ADD COLUMN account_tag TEXT NOT NULL DEFAULT 'CASH'",
                )
                db.execSQL(
                    "ALTER TABLE transactions ADD COLUMN txn_id TEXT",
                )
                db.execSQL(
                    "ALTER TABLE transactions ADD COLUMN fee_minor INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "ALTER TABLE transactions ADD COLUMN reported_balance_minor INTEGER",
                )
                db.execSQL(
                    "ALTER TABLE transactions ADD COLUMN needs_review INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "ALTER TABLE transactions ADD COLUMN receipt_path TEXT",
                )
                db.execSQL(
                    "ALTER TABLE transactions ADD COLUMN updated_at_millis INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "UPDATE transactions SET updated_at_millis = occurred_at_millis WHERE updated_at_millis = 0",
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_transactions_txn_id ON transactions(txn_id)",
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS merchant_category_rules (
                        merchant_key TEXT NOT NULL PRIMARY KEY,
                        display_merchant TEXT NOT NULL,
                        category TEXT NOT NULL,
                        updated_at_millis INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS pending_sms_reviews (
                        id TEXT NOT NULL PRIMARY KEY,
                        sender TEXT NOT NULL,
                        raw_body TEXT NOT NULL,
                        received_at_millis INTEGER NOT NULL,
                        status TEXT NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
    }
}
