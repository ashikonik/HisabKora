package com.hisabkora.app.data.db

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.util.UUID

/**
 * Proves the v1 → v2 upgrade preserves an existing ledger.
 *
 * This test deliberately builds a **real on-disk v1 database** using the old
 * schema, closes it, then reopens at v2 with the migration applied. An in-memory
 * database can't exercise this path — it always starts at the current version,
 * so a broken migration would go unnoticed until a real user upgraded and lost
 * their data.
 *
 * This is the test that makes the plan's "never enable destructive migration"
 * rule enforceable rather than aspirational.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class MigrationTest {

    private val dbName = "migration-test.db"
    private lateinit var dbFile: File
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        deleteDatabaseFiles()
    }

    @After
    fun tearDown() = deleteDatabaseFiles()

    private fun deleteDatabaseFiles() {
        val path = context.getDatabasePath(dbName).path
        listOf("", "-wal", "-shm", "-journal").forEach { suffix ->
            File(path + suffix).delete()
        }
    }

    /** Opens the db at v1 with the original schema (no `source` column) and seeds [rows]. */
    private fun seedV1Database(rows: List<V1Row>) {
        val callback = object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `transactions` (
                        `id` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `amount_minor` INTEGER NOT NULL,
                        `currency` TEXT NOT NULL,
                        `merchant` TEXT NOT NULL,
                        `note` TEXT,
                        `occurred_at_millis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(callback)
                .build(),
        )

        helper.writableDatabase.apply {
            rows.forEach { row ->
                execSQL(
                    """
                    INSERT INTO transactions
                        (id, kind, amount_minor, currency, merchant, note, occurred_at_millis)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                    arrayOf(
                        row.id,
                        "EXPENSE",
                        row.amountMinor,
                        "BDT",
                        row.merchant,
                        null,
                        row.occurredAtMillis,
                    ),
                )
            }
        }
        helper.close()
    }

    /** Opens at v2 exactly as a real upgrading install would. */
    private fun openAtV2(): HisabKoraDatabase =
        Room.databaseBuilder(context, HisabKoraDatabase::class.java, dbName)
            .addMigrations(*HisabKoraDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()

    private data class V1Row(
        val id: String = UUID.randomUUID().toString(),
        val merchant: String,
        val amountMinor: Long,
        val occurredAtMillis: Long = Instant.parse("2026-10-01T00:00:00Z").toEpochMilli(),
    )

    @Test
    fun `v1 row survives upgrade and reads back as MANUAL`() = runTest {
        val row = V1Row(merchant = "Pre-existing grocery", amountMinor = -12_345L)
        seedV1Database(listOf(row))

        val db = openAtV2()
        val migrated = db.transactionDao().getById(row.id)

        // The pre-upgrade row must still exist, with its money intact.
        assertEquals("Pre-existing grocery", migrated?.merchant)
        assertEquals(-12_345L, migrated?.amountMinor)

        // v1 had no source column; the migration backfills it as MANUAL, which is
        // accurate — a v1 row could only have come from manual entry.
        assertEquals("MANUAL", migrated?.source)

        db.close()
    }

    @Test
    fun `upgrade preserves every row not just the first`() = runTest {
        val rows = (1..5).map { V1Row(merchant = "Row $it", amountMinor = -100L * it) }
        seedV1Database(rows)

        val db = openAtV2()
        val all = db.transactionDao().getAll()

        assertEquals(5, all.size)
        assertTrue(all.all { it.source == "MANUAL" })

        db.close()
    }

    @Test
    fun `balance is unchanged across the upgrade`() = runTest {
        // -300 + 700 - 400 = 0 — a balance that must survive migration intact.
        val rows = listOf(
            V1Row(merchant = "Expense A", amountMinor = -300L),
            V1Row(merchant = "Income B", amountMinor = 700L),
            V1Row(merchant = "Expense C", amountMinor = -400L),
        )
        seedV1Database(rows)

        val db = openAtV2()
        val balance = db.transactionDao().observeBalanceMinor().first()

        assertEquals(0L, balance)
        db.close()
    }

    @Test
    fun `new rows written after upgrade default to MANUAL`() = runTest {
        seedV1Database(listOf(V1Row(merchant = "Existing", amountMinor = -50L)))

        val db = openAtV2()
        // Insert an entity without specifying source — the Kotlin default applies.
        db.transactionDao().upsert(
            TransactionEntity(
                id = UUID.randomUUID().toString(),
                kind = "EXPENSE",
                amountMinor = -25L,
                currency = "BDT",
                merchant = "Written post-upgrade",
                note = null,
                occurredAtMillis = Instant.parse("2026-10-02T00:00:00Z").toEpochMilli(),
            ),
        )

        val written = db.transactionDao().getAll()
            .single { it.merchant == "Written post-upgrade" }
        assertEquals("MANUAL", written.source)

        db.close()
    }

    // ─────────────────────────────────────────────────────────────────────────
    // v2 → v3 — add the per-row sync_state table, and backfill a PENDING
    // row for every transaction that already existed.
    //
    // The backfill is the load-bearing part. A user who upgrades with 40
    // transactions and no sync_state rows has a ledger that will never
    // sync, silently and forever: the worker only pushes rows that have
    // a sync marker, and nothing else would ever create one for those
    // rows. So the migration asserts:
    //   (a) the new table exists and is queryable,
    //   (b) every pre-existing transaction gets a PENDING marker,
    //   (c) the transactions table is untouched,
    //   (d) the SyncStateDao can insert and read from it.
    // ─────────────────────────────────────────────────────────────────────────

    /** Opens the db at v2 with the schema that was current at the end of
     *  Slice 2 — has `source` on transactions, has no `sync_state` table. */
    private fun seedV2Database(rows: List<V2Row>) {
        val callback = object : SupportSQLiteOpenHelper.Callback(2) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `transactions` (
                        `id` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `amount_minor` INTEGER NOT NULL,
                        `currency` TEXT NOT NULL,
                        `merchant` TEXT NOT NULL,
                        `note` TEXT,
                        `occurred_at_millis` INTEGER NOT NULL,
                        `source` TEXT NOT NULL DEFAULT 'MANUAL',
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(callback)
                .build(),
        )

        helper.writableDatabase.apply {
            rows.forEach { row ->
                execSQL(
                    """
                    INSERT INTO transactions
                        (id, kind, amount_minor, currency, merchant, note, occurred_at_millis, source)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                    arrayOf(
                        row.id,
                        row.kind,
                        row.amountMinor,
                        "BDT",
                        row.merchant,
                        row.note,
                        row.occurredAtMillis,
                        row.source,
                    ),
                )
            }
        }
        helper.close()
    }

    private data class V2Row(
        val amountMinor: Long,
        val merchant: String,
        val id: String = UUID.randomUUID().toString(),
        val kind: String = "EXPENSE",
        val note: String? = null,
        val source: String = "MANUAL",
        val occurredAtMillis: Long = Instant.parse("2026-10-01T00:00:00Z").toEpochMilli(),
    )

    @Test
    fun `v2 to v3 upgrade creates the sync_state table and backfills every row as PENDING`() = runTest {
        seedV2Database(listOf(V2Row(merchant = "Pre-existing", amountMinor = -100L)))

        val db = openAtV2()  // opens at v3 because the latest version is 3

        // Existing rows intact.
        val all = db.transactionDao().getAll()
        assertEquals(1, all.size)
        assertEquals("Pre-existing", all.single().merchant)

        // The pre-existing transaction must be queued for sync. Without this
        // marker it would sit in the ledger forever and never reach the
        // server, with nothing to say so.
        val targets = db.syncStateDao().pushTargets()
        assertEquals(1, targets.size)
        assertEquals(all.single().id, targets.single().transactionId)
        assertEquals("PENDING", targets.single().status)

        db.close()
    }

    @Test
    fun `v2 to v3 upgrade backfills one marker per row, not just the first`() = runTest {
        val rows = (1..3).map { V2Row(merchant = "Row $it", amountMinor = -100L * it) }
        seedV2Database(rows)

        val db = openAtV2()

        val targets = db.syncStateDao().pushTargets()
        assertEquals(3, targets.size)
        assertEquals(
            rows.map { it.id }.toSet(),
            targets.map { it.transactionId }.toSet(),
        )
        assertTrue(targets.all { it.status == "PENDING" })

        db.close()
    }

    @Test
    fun `v2 to v3 backfill leaves the transactions table untouched`() = runTest {
        seedV2Database(
            listOf(
                V2Row(merchant = "Salary", kind = "INCOME", amountMinor = 50_000L),
                V2Row(merchant = "Tea", kind = "EXPENSE", amountMinor = -250L),
            )
        )

        val db = openAtV2()

        // The backfill adds markers; it must not rewrite a single ledger row.
        val all = db.transactionDao().getAll().sortedBy { it.merchant }
        assertEquals(listOf("Salary", "Tea"), all.map { it.merchant })
        assertEquals(listOf(50_000L, -250L), all.map { it.amountMinor })
        assertEquals(2, db.syncStateDao().pushTargets().size)

        db.close()
    }

    @Test
    fun `v2 to v3 upgrade preserves balance and writes-and-reads back via SyncStateDao`() = runTest {
        seedV2Database(
            listOf(
                V2Row(merchant = "Salary", kind = "INCOME", amountMinor = 50_000L),
                V2Row(merchant = "Tea", kind = "EXPENSE", amountMinor = -250L),
            )
        )

        val db = openAtV2()
        // Balance: 50000 − 250 = 49750 — must survive the migration intact.
        assertEquals(49_750L, db.transactionDao().observeBalanceMinor().first())

        // The two pre-existing rows are backfilled as PENDING...
        assertEquals(2, db.syncStateDao().pushTargets().size)

        // ...and SyncStateDao must work against the migrated table.
        val id = UUID.randomUUID().toString()
        db.syncStateDao().upsert(
            SyncStateEntity(transactionId = id, status = "PENDING")
        )
        assertEquals(3, db.syncStateDao().pushTargets().size)
        assertTrue(db.syncStateDao().pushTargets().any { it.transactionId == id })

        db.close()
    }

    @Test
    fun `v2 to v3 upgrade preserves source column on every row`() = runTest {
        seedV2Database(
            listOf(
                V2Row(amountMinor = -10L, merchant = "From keyboard", source = "MANUAL"),
                V2Row(amountMinor = -20L, merchant = "From camera", source = "OCR"),
            )
        )

        val db = openAtV2()
        val rows = db.transactionDao().getAll()
            .sortedBy { it.merchant }
        assertEquals(listOf("OCR", "MANUAL"), rows.map { it.source })

        db.close()
    }

    // ─────────────────────────────────────────────────────────────────────────
    // v3 → v4 — add category, account_tag, txn_id (unique), fee_minor,
    // reported_balance_minor, needs_review, receipt_path, updated_at_millis,
    // plus merchant_category_rules and pending_sms_reviews tables.
    // ─────────────────────────────────────────────────────────────────────────

    private fun seedV3Database(rows: List<V2Row>) {
        val callback = object : SupportSQLiteOpenHelper.Callback(3) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `transactions` (
                        `id` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `amount_minor` INTEGER NOT NULL,
                        `currency` TEXT NOT NULL,
                        `merchant` TEXT NOT NULL,
                        `note` TEXT,
                        `occurred_at_millis` INTEGER NOT NULL,
                        `source` TEXT NOT NULL DEFAULT 'MANUAL',
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sync_state` (
                        `transaction_id` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `last_attempt_at_millis` INTEGER,
                        `last_error` TEXT,
                        PRIMARY KEY(`transaction_id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sync_state_status` ON `sync_state` (`status`)")
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(callback)
                .build(),
        )

        helper.writableDatabase.apply {
            rows.forEach { row ->
                execSQL(
                    """
                    INSERT INTO transactions
                        (id, kind, amount_minor, currency, merchant, note, occurred_at_millis, source)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                    arrayOf(
                        row.id,
                        row.kind,
                        row.amountMinor,
                        "BDT",
                        row.merchant,
                        row.note,
                        row.occurredAtMillis,
                        row.source,
                    ),
                )
                execSQL(
                    "INSERT INTO sync_state (transaction_id, status) VALUES (?, 'SYNCED')",
                    arrayOf(row.id),
                )
            }
        }
        helper.close()
    }

    @Test
    fun `v3 to v4 upgrade preserves rows and backfills defaults plus new tables`() = runTest {
        val row = V2Row(merchant = "Shwapno", amountMinor = -42_000L)
        seedV3Database(listOf(row))

        val db = openAtV2()
        val migrated = db.transactionDao().getById(row.id)

        assertEquals("Shwapno", migrated?.merchant)
        assertEquals("UNCATEGORISED", migrated?.category)
        assertEquals("CASH", migrated?.accountTag)
        assertEquals(row.occurredAtMillis, migrated?.updatedAtMillis)

        // Two manual rows with null txn_id both succeed despite unique index on txn_id.
        db.transactionDao().upsert(
            TransactionEntity(
                id = UUID.randomUUID().toString(),
                kind = "EXPENSE",
                amountMinor = -500L,
                currency = "BDT",
                merchant = "Tea",
                note = null,
                occurredAtMillis = row.occurredAtMillis,
                txnId = null,
            ),
        )
        assertEquals(2, db.transactionDao().getAll().size)

        db.merchantCategoryRuleDao().upsert(
            MerchantCategoryRuleEntity(
                merchantKey = "shwapno",
                displayMerchant = "Shwapno",
                category = "SHOPPING",
                updatedAtMillis = row.occurredAtMillis,
            ),
        )
        assertEquals("SHOPPING", db.merchantCategoryRuleDao().getByKey("shwapno")?.category)

        db.close()
    }
}