package com.hisabkora.app.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.hisabkora.app.data.db.HisabKoraDatabase
import com.hisabkora.app.domain.model.TransactionCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class RoomCategoryRuleRepositoryTest {

    private lateinit var db: HisabKoraDatabase
    private lateinit var repo: RoomCategoryRuleRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, HisabKoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = RoomCategoryRuleRepository(
            dao = db.merchantCategoryRuleDao(),
            db = db,
            io = Dispatchers.Unconfined,
            clock = Clock.fixed(Instant.parse("2026-10-21T12:00:00Z"), ZoneOffset.UTC),
        )
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `saves, looks up normalized merchant rules, and deletes cleanly`() = runTest {
        repo.saveRule("  Unimart   Gulshan ", TransactionCategory.SHOPPING)

        assertEquals(TransactionCategory.SHOPPING, repo.findCategory("unimart gulshan"))
        val listed = repo.observeAll().first()
        assertEquals(1, listed.size)
        assertEquals("Unimart   Gulshan".trim(), listed.single().displayMerchant)

        repo.deleteRule(listed.single().merchantKey)
        assertNull(repo.findCategory("unimart gulshan"))
    }
}
