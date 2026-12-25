package app.toprep.data.local

import app.toprep.domain.sync.LocalSyncState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Owns the app's Room database connection and serializes close/reopen resets.
 *
 * Consumers resolve [TopRepDatabase] for each unit of work through [withDatabase] (or observe it
 * through [observeDatabase]) instead of holding an instance, so [reset] can replace the connection
 * without leaving anyone on a closed instance. [withDatabase] holds the reset lock for the whole
 * unit of work, so a reset waits for in-flight writes/transactions instead of closing the database
 * underneath them. If opening fails during a reset, the provider clears the stale reference first
 * and the next use retries the open.
 */
class TopRepDatabaseProvider(
    private val openDatabase: () -> TopRepDatabase,
) {
    private val mutex = Mutex()
    private var current: TopRepDatabase? = null
    private val generation = MutableStateFlow(0L)

    /**
     * Runs [block] against the current usable database while holding the reset lock. Nested calls
     * are not allowed; pass the resolved database into helpers instead.
     */
    suspend fun <T> withDatabase(block: suspend (TopRepDatabase) -> T): T = mutex.withLock {
        val database = current ?: openDatabase().also { opened -> current = opened }
        block(database)
    }

    /** Returns the current usable database, opening it on first use or after a reset. */
    suspend fun database(): TopRepDatabase = withDatabase { database -> database }

    /**
     * Closes the current connection, if any, and opens a fresh database. Concurrent resets and
     * active [withDatabase] units of work serialize on the same lock, and a failed open leaves no
     * closed instance cached.
     */
    suspend fun reset(): TopRepDatabase = mutex.withLock {
        generation.value += 1
        val previous = current
        current = null
        if (previous != null && previous.isOpen) previous.close()
        openDatabase().also { opened -> current = opened }
    }

    /**
     * Collects [block]'s flow against the current database and switches to a fresh collection
     * whenever the provider is reset.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun <T> observeDatabase(block: suspend (TopRepDatabase) -> Flow<T>): Flow<T> = generation.flatMapLatest {
        flow {
            val database = database()
            emitAll(block(database))
        }
    }

    /**
     * Emits whether any aggregate row is in [state], switching to the fresh database whenever the
     * provider is reset.
     */
    fun observeHasPending(state: LocalSyncState): Flow<Boolean> = observeDatabase { database ->
        database.syncStateDao().observeHasPending(state)
    }
}
