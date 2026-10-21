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
        val all = db.transactionDao().observeAll().first()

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

        val written = db.transactionDao().observeAll().first()
            .single { it.merchant == "Written post-upgrade" }
        assertEquals("MANUAL", written.source)

        db.close()
    }
}