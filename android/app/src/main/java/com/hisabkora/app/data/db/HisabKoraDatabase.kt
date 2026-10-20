package com.hisabkora.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * The app's local database. Currently single-table (Slice 1).
 *
 * Slice 3 adds tables: accounts, groups, group_members, splits, sync_log.
 * Slice 4 adds: sms_inbox, parsed_sms_log.
 *
 * Version is bumped when the schema changes; destructive migration is
 * deliberately NOT enabled — losing a user's ledger silently is far worse
 * than shipping a migration. See docs/PLAN.md risk table.
 */
@Database(
    entities = [TransactionEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class HisabKoraDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
}