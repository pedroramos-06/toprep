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
 * Consumers resolve [database] for each unit of work instead of holding a [TopRepDatabase]
 * reference, so [reset] can replace the connection without leaving anyone on a closed instance.
 * If opening fails during a reset, the provider clears the stale reference first and the next
 * [database] call retries the open.
 */
class TopRepDatabaseProvider(
    private val openDatabase: () -> TopRepDatabase,
) {
    private val mutex = Mutex()
    private var current: TopRepDatabase? = null
    private val generation = MutableStateFlow(0L)

    /** Returns the current usable database, opening it on first use or after a reset. */
    suspend fun database(): TopRepDatabase = mutex.withLock {
        current ?: openDatabase().also { opened -> current = opened }
    }

    /**
     * Closes the current connection, if any, and opens a fresh database. Concurrent resets and
     * lazy opens serialize on the same lock, and a failed open leaves no closed instance cached.
     */
    suspend fun reset(): TopRepDatabase = mutex.withLock {
        generation.value += 1
        val previous = current
        current = null
        if (previous != null && previous.isOpen) previous.close()
        openDatabase().also { opened -> current = opened }
    }

    /**
     * Emits whether any aggregate row is in [state], switching to the fresh database whenever the
     * provider is reset.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeHasPending(state: LocalSyncState): Flow<Boolean> = generation.flatMapLatest {
        flow { emitAll(database().syncStateDao().observeHasPending(state)) }
    }
}
