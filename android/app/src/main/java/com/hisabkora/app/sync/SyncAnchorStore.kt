package com.hisabkora.app.sync

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The last server-acknowledged `(updatedAt, id)` cursor the SyncWorker
 * mirrors back as `since`/`sinceId` on the next pull. Backed by a plain
 * DataStore Preferences file — this is *not* a secret. A user clearing it
 * just forces a full re-pull next sync, which is also what happens after
 * a fresh install and is a sound default.
 */
@Singleton
class SyncAnchorStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : SyncAnchorRepository {
    private val Context.dataStore by preferencesDataStore(name = FILE_NAME)

    /** One-shot read for the worker. */
    override suspend fun read(): SyncCursor? = context.dataStore.data
        .map { prefs ->
            prefs[KEY]?.let { millis ->
                SyncCursor(
                    updatedAt = Instant.ofEpochMilli(millis),
                    id = prefs[KEY_ID],
                )
            }
        }
        .first()

    /** Hot stream used by the dashboard chip's [SyncState]. */
    override fun observeLastSyncedAt(): Flow<Instant?> = context.dataStore.data
        .map { prefs -> prefs[KEY]?.let(Instant::ofEpochMilli) }

    override suspend fun write(cursor: SyncCursor) {
        context.dataStore.edit { prefs ->
            prefs[KEY] = cursor.updatedAt.toEpochMilli()
            if (cursor.id == null) prefs.remove(KEY_ID) else prefs[KEY_ID] = cursor.id
        }
    }

    override suspend fun clear() {
        context.dataStore.edit { prefs ->
            prefs.remove(KEY)
            prefs.remove(KEY_ID)
        }
    }

    private companion object {
        const val FILE_NAME = "hisabkora.sync"
        val KEY: Preferences.Key<Long> = longPreferencesKey("last_synced_at_millis")
        val KEY_ID: Preferences.Key<String> = stringPreferencesKey("last_synced_id")
    }
}
