package com.hisabkora.app.sync

import kotlinx.coroutines.flow.Flow
import java.time.Instant

/**
 * Composite pull cursor. `updatedAt` alone is not enough because a push
 * batch can stamp many rows with the same timestamp; `id` breaks the tie
 * at a page boundary.
 */
data class SyncCursor(
    val updatedAt: Instant,
    val id: String?,
)

/**
 * The "last server-acknowledged cursor" seam.
 *
 * An interface so [com.hisabkora.app.data.repo.RetrofitSyncRepository] can
 * be unit-tested without booting DataStore (which on the JVM wants a real
 * filesystem path). The DataStore-backed implementation lives in
 * [SyncAnchorStore].
 *
 * No authentication or crypto: clearing this store only forces a full
 * re-pull on the next sync, which is the same behaviour a fresh install
 * already has.
 */
interface SyncAnchorRepository {
    suspend fun read(): SyncCursor?
    fun observeLastSyncedAt(): Flow<Instant?>
    suspend fun write(cursor: SyncCursor)
    suspend fun clear()
}