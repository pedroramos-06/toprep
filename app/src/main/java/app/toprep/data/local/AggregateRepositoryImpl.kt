package app.toprep.data.local

import androidx.room.withTransaction
import app.toprep.domain.sync.AggregateKind
import app.toprep.domain.sync.LocalSyncState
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
    private val databaseProvider: TopRepDatabaseProvider,
    private val deviceIdProvider: suspend () -> String,
    private val clock: Clock = Clock.systemUTC(),
) : AggregateRepository {
    private val aggregates = AggregateEntityMapper()

    override fun observeActive(kind: AggregateKind): Flow<AggregateResult<List<AggregateDocument>>> = flow {
        val documents: Flow<List<AggregateDocument>> =
            databaseProvider.observeDatabase { database -> aggregates.observeActive(database, kind) }
        emitAll(
            documents.map { active ->
                val result: AggregateResult<List<AggregateDocument>> = AggregateResult.Success(active)
                result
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
        return runStorage {
            databaseProvider.withDatabase { database ->
                AggregateResult.Success(aggregates.activeDocument(database, kind, id))
            }
        }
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
            databaseProvider.withDatabase { database ->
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
                        syncState = LocalSyncState.PENDING,
                    )
                aggregates.upsertDocument(database, document)
                AggregateResult.Success(document)
            }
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
            databaseProvider.withDatabase { database ->
                database.withTransaction<AggregateResult<AggregateDocument>> {
                    val existing = aggregates.documentIncludingDeleted(database, kind, id)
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
                                    updatedAt = nextTimestamp(existing.updatedAt),
                                    updatedBy = deviceId,
                                    syncState = LocalSyncState.PENDING,
                                )
                            aggregates.upsertDocument(database, updated)
                            AggregateResult.Success(updated)
                        }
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
            databaseProvider.withDatabase { database ->
                database.withTransaction<AggregateResult<AggregateDocument>> {
                    val existing = aggregates.documentIncludingDeleted(database, kind, id)
                    when {
                        existing == null -> {
                            AggregateResult.Failure(AggregateError.NotFound(kind, id))
                        }

                        existing.isTombstone -> {
                            AggregateResult.Success(existing)
                        }

                        else -> {
                            val timestamp = nextTimestamp(existing.updatedAt)
                            aggregates.markTombstone(database, kind, id, timestamp, deviceId)
                            AggregateResult.Success(
                                existing.copy(
                                    updatedAt = timestamp,
                                    updatedBy = deviceId,
                                    deletedAt = timestamp,
                                    syncState = LocalSyncState.PENDING,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun resolvedDeviceId(): String = deviceIdProvider()

    private fun now(): Instant = Instant.ofEpochMilli(clock.instant().toEpochMilli())

    private fun nextTimestamp(previous: Instant): Instant {
        val wallMillis = now().toEpochMilli()
        val previousMillis = previous.toEpochMilli()
        return Instant.ofEpochMilli(if (wallMillis > previousMillis) wallMillis else previousMillis + 1)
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
