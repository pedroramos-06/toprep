package app.toprep.data.sync

import app.toprep.data.local.CustomExerciseEntity
import app.toprep.data.local.RoutineEntity
import app.toprep.data.local.SessionEntity
import app.toprep.data.local.SyncState
import app.toprep.data.local.TopRepDatabase
import app.toprep.domain.sync.AggregateKind
import app.toprep.domain.sync.LocalRecord
import app.toprep.domain.sync.LocalSyncState
import app.toprep.domain.sync.RecordVersion
import app.toprep.domain.sync.SyncRecord

/**
 * Local persistence boundary for the sync engine.
 *
 * Reads include tombstones and expose the pure [LocalRecord] view so push planning and pull merges
 * are decided by `:domain/sync`. Writes persist only the effects the state machine returned; remote
 * records keep their canonical version instead of restamping local time and device.
 */
interface SyncLocalStore {
    suspend fun allLocalRecords(): List<LocalRecord>

    suspend fun localRecord(
        kind: AggregateKind,
        id: String,
    ): LocalRecord?

    suspend fun save(
        record: SyncRecord,
        userId: String,
        state: LocalSyncState,
    )

    suspend fun markSynced(
        kind: AggregateKind,
        id: String,
    )
}

class RoomSyncLocalStore(
    private val database: TopRepDatabase,
) : SyncLocalStore {
    override suspend fun allLocalRecords(): List<LocalRecord> {
        val dao = database.syncStateDao()
        val records = mutableListOf<LocalRecord>()
        SyncState.entries.forEach { state ->
            records.addAll(dao.customExercisesInState(state).map { it.toLocalRecord() })
            records.addAll(dao.routinesInState(state).map { it.toLocalRecord() })
            records.addAll(dao.sessionsInState(state).map { it.toLocalRecord() })
        }
        return records.sortedWith(compareBy({ it.record.kind.ordinal }, { it.record.id }))
    }

    override suspend fun localRecord(
        kind: AggregateKind,
        id: String,
    ): LocalRecord? = when (kind) {
        AggregateKind.CUSTOM_EXERCISES -> database.customExerciseDao().byIdIncludingDeleted(id)?.toLocalRecord()
        AggregateKind.ROUTINES -> database.routineDao().byIdIncludingDeleted(id)?.toLocalRecord()
        AggregateKind.SESSIONS -> database.sessionDao().byIdIncludingDeleted(id)?.toLocalRecord()
    }

    override suspend fun save(
        record: SyncRecord,
        userId: String,
        state: LocalSyncState,
    ) {
        val syncState = state.toSyncState()
        when (record.kind) {
            AggregateKind.CUSTOM_EXERCISES -> {
                database.customExerciseDao().upsert(record.toCustomExerciseEntity(userId, syncState))
            }

            AggregateKind.ROUTINES -> {
                database.routineDao().upsert(record.toRoutineEntity(userId, syncState))
            }

            AggregateKind.SESSIONS -> {
                database.sessionDao().upsert(record.toSessionEntity(userId, syncState))
            }
        }
    }

    override suspend fun markSynced(
        kind: AggregateKind,
        id: String,
    ) {
        val dao = database.syncStateDao()
        when (kind) {
            AggregateKind.CUSTOM_EXERCISES -> dao.setCustomExerciseState(id, SyncState.SYNCED)
            AggregateKind.ROUTINES -> dao.setRoutineState(id, SyncState.SYNCED)
            AggregateKind.SESSIONS -> dao.setSessionState(id, SyncState.SYNCED)
        }
    }
}

private fun LocalSyncState.toSyncState(): SyncState = when (this) {
    LocalSyncState.PENDING -> SyncState.PENDING
    LocalSyncState.SYNCED -> SyncState.SYNCED
}

private fun SyncState.toLocalSyncState(): LocalSyncState = when (this) {
    SyncState.PENDING -> LocalSyncState.PENDING
    SyncState.SYNCED -> LocalSyncState.SYNCED
}

private fun CustomExerciseEntity.toLocalRecord(): LocalRecord = LocalRecord(
    record =
        SyncRecord(
            id = id,
            kind = AggregateKind.CUSTOM_EXERCISES,
            data = data,
            schemaVersion = schemaVersion,
            version = RecordVersion(updatedAt = updatedAt, deviceId = updatedBy),
            deletedAt = deletedAt,
        ),
    state = syncState.toLocalSyncState(),
)

private fun RoutineEntity.toLocalRecord(): LocalRecord = LocalRecord(
    record =
        SyncRecord(
            id = id,
            kind = AggregateKind.ROUTINES,
            data = data,
            schemaVersion = schemaVersion,
            version = RecordVersion(updatedAt = updatedAt, deviceId = updatedBy),
            deletedAt = deletedAt,
        ),
    state = syncState.toLocalSyncState(),
)

private fun SessionEntity.toLocalRecord(): LocalRecord = LocalRecord(
    record =
        SyncRecord(
            id = id,
            kind = AggregateKind.SESSIONS,
            data = data,
            schemaVersion = schemaVersion,
            version = RecordVersion(updatedAt = updatedAt, deviceId = updatedBy),
            deletedAt = deletedAt,
        ),
    state = syncState.toLocalSyncState(),
)

private fun SyncRecord.toCustomExerciseEntity(
    userId: String,
    syncState: SyncState,
): CustomExerciseEntity = CustomExerciseEntity(
    id = id,
    userId = userId,
    data = data,
    schemaVersion = schemaVersion,
    updatedAt = version.updatedAt,
    updatedBy = version.deviceId,
    deletedAt = deletedAt,
    syncState = syncState,
)

private fun SyncRecord.toRoutineEntity(
    userId: String,
    syncState: SyncState,
): RoutineEntity = RoutineEntity(
    id = id,
    userId = userId,
    data = data,
    schemaVersion = schemaVersion,
    updatedAt = version.updatedAt,
    updatedBy = version.deviceId,
    deletedAt = deletedAt,
    syncState = syncState,
)

private fun SyncRecord.toSessionEntity(
    userId: String,
    syncState: SyncState,
): SessionEntity = SessionEntity(
    id = id,
    userId = userId,
    data = data,
    schemaVersion = schemaVersion,
    updatedAt = version.updatedAt,
    updatedBy = version.deviceId,
    deletedAt = deletedAt,
    syncState = syncState,
)
