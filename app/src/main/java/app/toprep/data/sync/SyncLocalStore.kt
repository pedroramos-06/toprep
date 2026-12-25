package app.toprep.data.sync

import androidx.room.withTransaction
import app.toprep.data.local.AggregateEntityMapper
import app.toprep.data.local.TopRepDatabaseProvider
import app.toprep.domain.sync.AggregateKind
import app.toprep.domain.sync.LocalRecord
import app.toprep.domain.sync.LocalSyncState
import app.toprep.domain.sync.SyncRecord

/**
 * A persistence decision produced by the sync adapter for a single local row.
 *
 * [Save] and [MarkSynced] are applied atomically with the read that produced them inside
 * [SyncLocalStore.mutate]; [None] and [PushAgain] leave local rows untouched.
 */
sealed interface LocalMutation {
    data object None : LocalMutation

    data object MarkSynced : LocalMutation

    data class Save(
        val record: SyncRecord,
        val userId: String,
        val state: LocalSyncState,
    ) : LocalMutation

    data class PushAgain(
        val record: SyncRecord,
    ) : LocalMutation
}

/**
 * Local persistence boundary for the sync engine.
 *
 * Reads include tombstones and expose the pure [LocalRecord] view so push planning and pull merges
 * are decided by `:domain/sync`. Remote records keep their canonical version instead of restamping
 * local time and device.
 */
interface SyncLocalStore {
    suspend fun allLocalRecords(): List<LocalRecord>

    suspend fun localRecord(
        kind: AggregateKind,
        id: String,
    ): LocalRecord?

    suspend fun localRecords(
        kind: AggregateKind,
        ids: Set<String>,
    ): Map<String, LocalRecord>

    /**
     * Reads the current row, lets [decide] re-run the state machine against it, and persists the
     * returned decision in one transaction. This serializes with local aggregate writes so an
     * in-flight sync cannot mark or overwrite a newer local edit from a stale snapshot.
     */
    suspend fun mutate(
        kind: AggregateKind,
        id: String,
        decide: suspend (LocalRecord?) -> LocalMutation,
    ): LocalMutation
}

class RoomSyncLocalStore(
    private val databaseProvider: TopRepDatabaseProvider,
) : SyncLocalStore {
    private val aggregates = AggregateEntityMapper()

    override suspend fun allLocalRecords(): List<LocalRecord> = databaseProvider.withDatabase { database ->
        aggregates.allLocalRecords(database)
    }

    override suspend fun localRecord(
        kind: AggregateKind,
        id: String,
    ): LocalRecord? = databaseProvider.withDatabase { database ->
        aggregates.localRecord(database, kind, id)
    }

    override suspend fun localRecords(
        kind: AggregateKind,
        ids: Set<String>,
    ): Map<String, LocalRecord> = databaseProvider.withDatabase { database ->
        aggregates.localRecords(database, kind, ids)
    }

    override suspend fun mutate(
        kind: AggregateKind,
        id: String,
        decide: suspend (LocalRecord?) -> LocalMutation,
    ): LocalMutation = databaseProvider.withDatabase { database ->
        database.withTransaction<LocalMutation> {
            val current = aggregates.localRecord(database, kind, id)
            when (val mutation = decide(current)) {
                LocalMutation.None, is LocalMutation.PushAgain -> {
                    mutation
                }

                LocalMutation.MarkSynced -> {
                    if (current != null) aggregates.setSyncState(database, kind, id, LocalSyncState.SYNCED)
                    mutation
                }

                is LocalMutation.Save -> {
                    aggregates.saveRecord(database, mutation.record, mutation.userId, mutation.state)
                    mutation
                }
            }
        }
    }
}
