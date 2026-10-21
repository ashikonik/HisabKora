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
 *  - v2: adds `transactions.source` ("MANUAL" | "OCR") so OCR-scanned receipts
 *       are distinguishable from hand-typed entries.
 *
 * Destructive migration is deliberately NOT enabled — losing a user's ledger
 * silently is far worse than shipping a migration. See docs/PLAN.md risk table.
 *
 * Slice 3 adds tables: accounts, groups, group_members, splits, sync_log.
 * Slice 4 adds: sms_inbox, parsed_sms_log.
 */
@Database(
    entities = [TransactionEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class HisabKoraDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao

    companion object {
        /**
         * v1 → v2: add the provenance column.
         *
         * ADD COLUMN with a DEFAULT backfills existing rows with that value, so
         * every row written by v1 reads back as MANUAL — which is exactly right:
         * a v1 row could only have come from manual entry. No destructive
         * migration, no data loss.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE transactions ADD COLUMN source TEXT NOT NULL DEFAULT 'MANUAL'",
                )
            }
        }

        /** Every migration, in order. Passed to Room's addMigrations(). */
        val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2)
    }
}