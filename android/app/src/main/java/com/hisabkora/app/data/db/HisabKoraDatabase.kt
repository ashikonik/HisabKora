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
 *  - v2: adds `transactions.source` ("MANUAL" | "OCR") so OCR-scanned
 *        receipts are distinguishable from hand-typed entries.
 *  - v3: adds `sync_state` table. One row per `transactions` row, keyed
 *        by the device UUID, recording the per-row sync status. Lives
 *        in its own table — never as columns on `transactions` — so a
 *        status transition doesn't have to rewrite the transaction
 *        body and trigger a Flow re-emission on the dashboard.
 *
 * Destructive migration is deliberately NOT enabled — losing a user's
 * ledger silently is far worse than shipping a migration. See
 * docs/PLAN.md risk table.
 */
@Database(
    entities = [TransactionEntity::class, SyncStateEntity::class],
    version = 3,
    exportSchema = false,
)
abstract class HisabKoraDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
    abstract fun syncStateDao(): SyncStateDao

    companion object {
        /**
         * v1 → v2: add the provenance column.
         *
         * ADD COLUMN with a DEFAULT backfills existing rows with that value,
         * so every row written by v1 reads back as MANUAL — which is
         * exactly right: a v1 row could only have come from manual entry.
         * No destructive migration, no data loss.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE transactions ADD COLUMN source TEXT NOT NULL DEFAULT 'MANUAL'",
                )
            }
        }

        /**
         * v2 → v3: add the per-row sync state table.
         *
         * Starts empty on upgrade. Every existing `transactions` row needs
         * a matching `sync_state` row at status PENDING the first time a
         * user signs in — that fill-in happens in `RoomTransactionRepository`
         * lazily, NOT in the migration. Doing it in the migration would
         * require reading the entire `transactions` table inside a
         * `SupportSQLiteDatabase` transaction and the resulting DAO
         * migration would be impossible to unit-test without booting
         * Room. Letting the repository do the fill-in keeps the migration
         * terse and the responsibility split clean.
         */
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
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_sync_state_status ON sync_state(status)"
                )
            }
        }

        /** Every migration, in order. Passed to Room's addMigrations(). */
        val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
    }
}
