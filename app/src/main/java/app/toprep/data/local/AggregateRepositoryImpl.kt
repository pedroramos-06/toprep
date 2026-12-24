package app.toprep.data.local

import androidx.room.withTransaction
import app.toprep.domain.sync.AggregateKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant
import java.util.UUID

class AggregateRepositoryImpl(
    private val database: TopRepDatabase,
    private val deviceIdProvider: suspend () -> String,
    private val clock: Clock = Clock.systemUTC(),
) : AggregateRepository {
    override fun observeActive(kind: AggregateKind): Flow<AggregateResult<List<AggregateDocument>>> = flow {
        val documents: Flow<List<AggregateDocument>> =
            when (kind) {
                AggregateKind.CUSTOM_EXERCISES -> {
                    database
                        .customExerciseDao()
                        .observeActive()
                        .documents(CustomExerciseEntity::toDocument)
                }

                AggregateKind.ROUTINES -> {
                    database
                        .routineDao()
                        .observeActive()
                        .documents(RoutineEntity::toDocument)
                }

                AggregateKind.SESSIONS -> {
                    database
                        .sessionDao()
                        .observeActive()
                        .documents(SessionEntity::toDocument)
                }
            }
        emitAll(
            documents.map<List<AggregateDocument>, AggregateResult<List<AggregateDocument>>> { active ->
                AggregateResult.Success(active)
            },
        )
    }.catch { failure ->
        currentCoroutineContext().ensureActive()
        emit(AggregateResult.Failure(AggregateError.StorageFailure(failure)))
    }

    override suspend fun getActive(
        kind: AggregateKind,
        id: String,
    ): AggregateResult<AggregateDocument?> {
        if (id.isBlank()) return invalid("id")
        return runStorage { AggregateResult.Success(activeDocument(kind, id)) }
    }

    override suspend fun create(
        kind: AggregateKind,
        userId: String,
        data: String,
        schemaVersion: Int,
    ): AggregateResult<AggregateDocument> {
        if (userId.isBlank()) return invalid("userId")
        if (data.isBlank()) return invalid("data")
        if (schemaVersion <= 0) return invalid("schemaVersion")
        return runStorage {
            val deviceId = resolvedDeviceId()
            if (deviceId.isBlank()) return@runStorage invalid("deviceId")
            val document =
                AggregateDocument(
                    kind = kind,
                    id = UUID.randomUUID().toString(),
                    userId = userId,
                    data = data,
                    schemaVersion = schemaVersion,
                    updatedAt = now(),
                    updatedBy = deviceId,
                    deletedAt = null,
                    syncState = SyncState.PENDING,
                )
            upsert(document)
            AggregateResult.Success(document)
        }
    }

    override suspend fun update(
        kind: AggregateKind,
        id: String,
        data: String,
        schemaVersion: Int?,
    ): AggregateResult<AggregateDocument> {
        if (id.isBlank()) return invalid("id")
        if (data.isBlank()) return invalid("data")
        if (schemaVersion != null && schemaVersion <= 0) return invalid("schemaVersion")
        return runStorage {
            val deviceId = resolvedDeviceId()
            if (deviceId.isBlank()) return@runStorage invalid("deviceId")
            database.withTransaction<AggregateResult<AggregateDocument>> {
                val existing = documentIncludingDeleted(kind, id)
                when {
                    existing == null -> {
                        AggregateResult.Failure(AggregateError.NotFound(kind, id))
                    }

                    existing.isTombstone -> {
                        AggregateResult.Failure(AggregateError.Deleted(kind, id))
                    }

                    else -> {
                        val updated =
                            existing.copy(
                                data = data,
                                schemaVersion = schemaVersion ?: existing.schemaVersion,
                                updatedAt = now(),
                                updatedBy = deviceId,
                                syncState = SyncState.PENDING,
                            )
                        upsert(updated)
                        AggregateResult.Success(updated)
                    }
                }
            }
        }
    }

    override suspend fun delete(
        kind: AggregateKind,
        id: String,
    ): AggregateResult<AggregateDocument> {
        if (id.isBlank()) return invalid("id")
        return runStorage {
            val deviceId = resolvedDeviceId()
            if (deviceId.isBlank()) return@runStorage invalid("deviceId")
            database.withTransaction<AggregateResult<AggregateDocument>> {
                val existing = documentIncludingDeleted(kind, id)
                when {
                    existing == null -> {
                        AggregateResult.Failure(AggregateError.NotFound(kind, id))
                    }

                    existing.isTombstone -> {
                        AggregateResult.Success(existing)
                    }

                    else -> {
                        val timestamp = now()
                        markTombstone(kind, id, timestamp, deviceId)
                        AggregateResult.Success(
                            existing.copy(
                                updatedAt = timestamp,
                                updatedBy = deviceId,
                                deletedAt = timestamp,
                                syncState = SyncState.PENDING,
                            ),
                        )
                    }
                }
            }
        }
    }

    private suspend fun resolvedDeviceId(): String = deviceIdProvider()

    private fun now(): Instant = Instant.ofEpochMilli(clock.instant().toEpochMilli())

    private suspend fun activeDocument(
        kind: AggregateKind,
        id: String,
    ): AggregateDocument? = when (kind) {
        AggregateKind.CUSTOM_EXERCISES -> database.customExerciseDao().activeById(id)?.toDocument()
        AggregateKind.ROUTINES -> database.routineDao().activeById(id)?.toDocument()
        AggregateKind.SESSIONS -> database.sessionDao().activeById(id)?.toDocument()
    }

    private suspend fun documentIncludingDeleted(
        kind: AggregateKind,
        id: String,
    ): AggregateDocument? = when (kind) {
        AggregateKind.CUSTOM_EXERCISES -> database.customExerciseDao().byIdIncludingDeleted(id)?.toDocument()
        AggregateKind.ROUTINES -> database.routineDao().byIdIncludingDeleted(id)?.toDocument()
        AggregateKind.SESSIONS -> database.sessionDao().byIdIncludingDeleted(id)?.toDocument()
    }

    private suspend fun upsert(document: AggregateDocument) {
        when (document.kind) {
            AggregateKind.CUSTOM_EXERCISES -> {
                database.customExerciseDao().upsert(document.toCustomExerciseEntity())
            }

            AggregateKind.ROUTINES -> {
                database.routineDao().upsert(document.toRoutineEntity())
            }

            AggregateKind.SESSIONS -> {
                database.sessionDao().upsert(document.toSessionEntity())
            }
        }
    }

    private suspend fun markTombstone(
        kind: AggregateKind,
        id: String,
        deletedAt: Instant,
        updatedBy: String,
    ) {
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

    private suspend fun <T> runStorage(block: suspend () -> AggregateResult<T>): AggregateResult<T> = try {
        block()
    } catch (cancellation: CancellationException) {
        currentCoroutineContext().ensureActive()
        AggregateResult.Failure(AggregateError.StorageFailure(cancellation))
    } catch (failure: Exception) {
        AggregateResult.Failure(AggregateError.StorageFailure(failure))
    }

    private fun <T> invalid(field: String): AggregateResult<T> =
        AggregateResult.Failure(AggregateError.InvalidInput(field))
}

private fun <T> Flow<List<T>>.documents(transform: (T) -> AggregateDocument): Flow<List<AggregateDocument>> =
    map { entities -> entities.map(transform) }

private fun CustomExerciseEntity.toDocument(): AggregateDocument = AggregateDocument(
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

private fun RoutineEntity.toDocument(): AggregateDocument = AggregateDocument(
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

private fun SessionEntity.toDocument(): AggregateDocument = AggregateDocument(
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

private fun AggregateDocument.toCustomExerciseEntity(): CustomExerciseEntity = CustomExerciseEntity(
    id = id,
    userId = userId,
    data = data,
    schemaVersion = schemaVersion,
    updatedAt = updatedAt,
    updatedBy = updatedBy,
    deletedAt = deletedAt,
    syncState = syncState,
)

private fun AggregateDocument.toRoutineEntity(): RoutineEntity = RoutineEntity(
    id = id,
    userId = userId,
    data = data,
    schemaVersion = schemaVersion,
    updatedAt = updatedAt,
    updatedBy = updatedBy,
    deletedAt = deletedAt,
    syncState = syncState,
)

private fun AggregateDocument.toSessionEntity(): SessionEntity = SessionEntity(
    id = id,
    userId = userId,
    data = data,
    schemaVersion = schemaVersion,
    updatedAt = updatedAt,
    updatedBy = updatedBy,
    deletedAt = deletedAt,
    syncState = syncState,
)
