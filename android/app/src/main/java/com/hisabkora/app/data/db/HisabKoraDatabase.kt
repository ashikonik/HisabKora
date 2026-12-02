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
         * Every existing `transactions` row gets a matching `sync_state`
         * row at status PENDING, so a user who upgrades with an existing
         * ledger syncs it instead of silently keeping it local forever.
         *
         * The backfill has to happen here, in the migration, rather than
         * lazily in the repository. A repository-level fill-in only ever
         * sees rows it creates itself, so every transaction that existed
         * before the upgrade would sit in the ledger with no sync marker
         * and would never be pushed — with no error anywhere to say so.
         *
         * The migration runs inside Room's own transaction, and the
         * backfill is a single SQL statement, so it is atomic with the
         * table creation: either the whole v3 shape lands or none of it
         * does.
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
                // Every pre-existing transaction starts life PENDING. The
                // status is stored as the ordinal *name*, never the number.
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO sync_state (
                        transaction_id, status, last_attempt_at_millis, last_error
                    )
                    SELECT id, 'PENDING', NULL, NULL FROM transactions
                    """.trimIndent()
                )
            }
        }

        /** Every migration, in order. Passed to Room's addMigrations(). */
        val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
    }
}
