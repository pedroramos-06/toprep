package app.toprep.data.local

import android.content.Context
import androidx.room.withTransaction
import app.toprep.data.settings.SettingsRepository
import app.toprep.data.sync.SyncTrigger
import coil3.ImageLoader
import coil3.SingletonImageLoader

/**
 * Clears one in-memory user-scoped cache when the signed-in user changes or signs out.
 */
fun interface InMemoryCacheCleaner {
    fun clear()
}

/**
 * Clears Coil's in-memory image cache. Coil's disk cache is intentionally left in place.
 */
class CoilMemoryCacheCleaner(
    private val imageLoaderProvider: () -> ImageLoader?,
) : InMemoryCacheCleaner {
    constructor(context: Context) : this({
        SingletonImageLoader.get(context.applicationContext)
    })

    override fun clear() {
        imageLoaderProvider()?.memoryCache?.clear()
    }
}

/**
 * Clears user-scoped local state when the signed-in user changes, signs out, or deletes the
 * account.
 */
interface UserDataCleaner {
    suspend fun clear()
}

/**
 * Clears all user-scoped local state on sign-out, account deletion, or user change.
 *
 * Order matters: pending sync work is cancelled and awaited first so no worker writes into Room
 * while it is being cleared. All aggregate rows (including tombstones and `PENDING` rows) are
 * deleted in one transaction, then the provider closes and reopens the connection so the next user
 * gets a fresh, usable database. Settings are reset to defaults while preserving the device id,
 * and in-memory caches are cleared.
 */
class LocalDataCleaner(
    private val databaseProvider: TopRepDatabaseProvider,
    private val settingsRepository: SettingsRepository,
    private val syncTriggers: SyncTrigger,
    private val cacheCleaners: List<InMemoryCacheCleaner>,
) : UserDataCleaner {
    override suspend fun clear() {
        syncTriggers.onSignedOut().await()
        databaseProvider.withDatabase { database ->
            database.withTransaction {
                database.customExerciseDao().deleteAll()
                database.routineDao().deleteAll()
                database.sessionDao().deleteAll()
            }
        }
        databaseProvider.reset()
        settingsRepository.resetUserSettings()
        cacheCleaners.forEach { cleaner -> cleaner.clear() }
    }
}
