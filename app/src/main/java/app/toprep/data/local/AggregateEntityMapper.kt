package app.toprep.data.local

import app.toprep.domain.sync.AggregateKind
import app.toprep.domain.sync.LocalRecord
import app.toprep.domain.sync.LocalSyncState
import app.toprep.domain.sync.RecordVersion
import app.toprep.domain.sync.SyncRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.time.Instant

private const val LOCAL_RECORDS_BATCH_SIZE = 500

/**
 * The single place that maps between Room aggregate entities and domain/persistence models and
 * dispatches per-[AggregateKind] DAO calls. Repository and sync storage delegate here so entity
 * conversions and kind dispatch cannot drift between callers. Every operation resolves the current
 * database from [databaseProvider] so a reset never leaves it bound to a closed instance.
 */
internal class AggregateEntityMapper(
    private val databaseProvider: TopRepDatabaseProvider,
) {
    fun observeActive(kind: AggregateKind): Flow<List<AggregateDocument>> = flow {
        val database = databaseProvider.database()
        val documents: Flow<List<AggregateDocument>> =
            when (kind) {
                AggregateKind.CUSTOM_EXERCISES -> {
                    database.customExerciseDao().observeActive().map {
                        it.map { row ->
                            row.toDocument()
                        }
                    }
                }

                AggregateKind.ROUTINES -> {
                    database.routineDao().observeActive().map { it.map { row -> row.toDocument() } }
                }

                AggregateKind.SESSIONS -> {
                    database.sessionDao().observeActive().map { it.map { row -> row.toDocument() } }
                }
            }
        emitAll(documents)
    }

    suspend fun activeDocument(
        kind: AggregateKind,
        id: String,
    ): AggregateDocument? {
        val database = databaseProvider.database()
        return when (kind) {
            AggregateKind.CUSTOM_EXERCISES -> database.customExerciseDao().activeById(id)?.toDocument()
            AggregateKind.ROUTINES -> database.routineDao().activeById(id)?.toDocument()
            AggregateKind.SESSIONS -> database.sessionDao().activeById(id)?.toDocument()
        }
    }

    suspend fun documentIncludingDeleted(
        kind: AggregateKind,
        id: String,
    ): AggregateDocument? {
        val database = databaseProvider.database()
        return when (kind) {
            AggregateKind.CUSTOM_EXERCISES -> database.customExerciseDao().byIdIncludingDeleted(id)?.toDocument()
            AggregateKind.ROUTINES -> database.routineDao().byIdIncludingDeleted(id)?.toDocument()
            AggregateKind.SESSIONS -> database.sessionDao().byIdIncludingDeleted(id)?.toDocument()
        }
    }

    suspend fun upsertDocument(document: AggregateDocument) {
        val database = databaseProvider.database()
        when (val entity = document.toEntity()) {
            is CustomExerciseEntity -> {
                database.customExerciseDao().upsert(entity)
            }

            is RoutineEntity -> {
                database.routineDao().upsert(entity)
            }

            is SessionEntity -> {
                database.sessionDao().upsert(entity)
            }
        }
    }

    suspend fun markTombstone(
        kind: AggregateKind,
        id: String,
        deletedAt: Instant,
        updatedBy: String,
    ) {
        val database = databaseProvider.database()
        when (kind) {
            AggregateKind.CUSTOM_EXERCISES -> {
                database.customExerciseDao().markTombstone(id, deletedAt, updatedBy)
            }

            AggregateKind.ROUTINES -> {
                database.routineDao().markTombstone(id, deletedAt, updatedBy)
            }

            AggregateKind.SESSIONS -> {
                database.sessionDao().markTombstone(id, deletedAt, updatedBy)
            }
        }
    }

    suspend fun allLocalRecords(): List<LocalRecord> {
        val dao = databaseProvider.database().syncStateDao()
        return buildList {
            addAll(dao.allCustomExercises().map { it.toLocalRecord() })
            addAll(dao.allRoutines().map { it.toLocalRecord() })
            addAll(dao.allSessions().map { it.toLocalRecord() })
        }
    }

    suspend fun localRecord(
        kind: AggregateKind,
        id: String,
    ): LocalRecord? {
        val database = databaseProvider.database()
        return when (kind) {
            AggregateKind.CUSTOM_EXERCISES -> {
                database.customExerciseDao().byIdIncludingDeleted(id)?.toLocalRecord()
            }

            AggregateKind.ROUTINES -> {
                database.routineDao().byIdIncludingDeleted(id)?.toLocalRecord()
            }

            AggregateKind.SESSIONS -> {
                database.sessionDao().byIdIncludingDeleted(id)?.toLocalRecord()
            }
        }
    }

    suspend fun localRecords(
        kind: AggregateKind,
        ids: Set<String>,
    ): Map<String, LocalRecord> {
        if (ids.isEmpty()) return emptyMap()
        val dao = databaseProvider.database().syncStateDao()
        val queryBatch: suspend (List<String>) -> List<LocalRecord> =
            when (kind) {
                AggregateKind.CUSTOM_EXERCISES -> { batch ->
                    dao.customExercisesByIds(batch).map { it.toLocalRecord() }
                }

                AggregateKind.ROUTINES -> { batch ->
                    dao.routinesByIds(batch).map { it.toLocalRecord() }
                }

                AggregateKind.SESSIONS -> { batch ->
                    dao.sessionsByIds(batch).map { it.toLocalRecord() }
                }
            }
        return buildMap {
            ids.chunked(LOCAL_RECORDS_BATCH_SIZE).forEach { batch ->
                queryBatch(batch).forEach { record -> put(record.record.id, record) }
            }
        }
    }

    suspend fun saveRecord(
        record: SyncRecord,
        userId: String,
        state: LocalSyncState,
    ) {
        upsertDocument(
            record.toDocument(
                userId = userId,
                state = state,
            ),
        )
    }

    suspend fun setSyncState(
        kind: AggregateKind,
        id: String,
        state: LocalSyncState,
    ) {
        val dao = databaseProvider.database().syncStateDao()
        when (kind) {
            AggregateKind.CUSTOM_EXERCISES -> dao.setCustomExerciseState(id, state)
            AggregateKind.ROUTINES -> dao.setRoutineState(id, state)
            AggregateKind.SESSIONS -> dao.setSessionState(id, state)
        }
    }
}

private fun CustomExerciseEntity.toDocument(): AggregateDocument = documentOf(
    kind = AggregateKind.CUSTOM_EXERCISES,
    id = id,
    userId = userId,
    data = data,
    schemaVersion = schemaVersion,
    updatedAt = updatedAt,
    updatedBy = updatedBy,
    deletedAt = deletedAt,
    syncState = syncState,
)

private fun RoutineEntity.toDocument(): AggregateDocument = documentOf(
    kind = AggregateKind.ROUTINES,
    id = id,
    userId = userId,
    data = data,
    schemaVersion = schemaVersion,
    updatedAt = updatedAt,
    updatedBy = updatedBy,
    deletedAt = deletedAt,
    syncState = syncState,
)

private fun SessionEntity.toDocument(): AggregateDocument = documentOf(
    kind = AggregateKind.SESSIONS,
    id = id,
    userId = userId,
    data = data,
    schemaVersion = schemaVersion,
    updatedAt = updatedAt,
    updatedBy = updatedBy,
    deletedAt = deletedAt,
    syncState = syncState,
)

private fun documentOf(
    kind: AggregateKind,
    id: String,
    userId: String,
    data: String,
    schemaVersion: Int,
    updatedAt: Instant,
    updatedBy: String,
    deletedAt: Instant?,
    syncState: LocalSyncState,
): AggregateDocument = AggregateDocument(
    kind = kind,
    id = id,
    userId = userId,
    data = data,
    schemaVersion = schemaVersion,
    updatedAt = updatedAt,
    updatedBy = updatedBy,
    deletedAt = deletedAt,
    syncState = syncState,
)

private fun CustomExerciseEntity.toLocalRecord(): LocalRecord = localRecordOf(
    kind = AggregateKind.CUSTOM_EXERCISES,
    id = id,
    data = data,
    schemaVersion = schemaVersion,
    updatedAt = updatedAt,
    updatedBy = updatedBy,
    deletedAt = deletedAt,
    state = syncState,
)

private fun RoutineEntity.toLocalRecord(): LocalRecord = localRecordOf(
    kind = AggregateKind.ROUTINES,
    id = id,
    data = data,
    schemaVersion = schemaVersion,
    updatedAt = updatedAt,
    updatedBy = updatedBy,
    deletedAt = deletedAt,
    state = syncState,
)

private fun SessionEntity.toLocalRecord(): LocalRecord = localRecordOf(
    kind = AggregateKind.SESSIONS,
    id = id,
    data = data,
    schemaVersion = schemaVersion,
    updatedAt = updatedAt,
    updatedBy = updatedBy,
    deletedAt = deletedAt,
    state = syncState,
)

private fun localRecordOf(
    kind: AggregateKind,
    id: String,
    data: String,
    schemaVersion: Int,
    updatedAt: Instant,
    updatedBy: String,
    deletedAt: Instant?,
    state: LocalSyncState,
): LocalRecord = LocalRecord(
    record =
        SyncRecord(
            id = id,
            kind = kind,
            data = data,
            schemaVersion = schemaVersion,
            version = RecordVersion(updatedAt = updatedAt, deviceId = updatedBy),
            deletedAt = deletedAt,
        ),
    state = state,
)

private fun AggregateDocument.toEntity(): Any = when (kind) {
    AggregateKind.CUSTOM_EXERCISES -> {
        CustomExerciseEntity(
            id = id,
            userId = userId,
            data = data,
            schemaVersion = schemaVersion,
            updatedAt = updatedAt,
            updatedBy = updatedBy,
            deletedAt = deletedAt,
            syncState = syncState,
        )
    }

    AggregateKind.ROUTINES -> {
        RoutineEntity(
            id = id,
            userId = userId,
            data = data,
            schemaVersion = schemaVersion,
            updatedAt = updatedAt,
            updatedBy = updatedBy,
            deletedAt = deletedAt,
            syncState = syncState,
        )
    }

    AggregateKind.SESSIONS -> {
        SessionEntity(
            id = id,
            userId = userId,
            data = data,
            schemaVersion = schemaVersion,
            updatedAt = updatedAt,
            updatedBy = updatedBy,
            deletedAt = deletedAt,
            syncState = syncState,
        )
    }
}

private fun SyncRecord.toDocument(
    userId: String,
    state: LocalSyncState,
): AggregateDocument = AggregateDocument(
    kind = kind,
    id = id,
    userId = userId,
    data = data,
    schemaVersion = schemaVersion,
    updatedAt = version.updatedAt,
    updatedBy = version.deviceId,
    deletedAt = deletedAt,
    syncState = state,
)
