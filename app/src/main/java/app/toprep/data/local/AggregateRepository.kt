package app.toprep.data.local

import app.toprep.domain.sync.AggregateKind
import app.toprep.domain.sync.LocalSyncState
import kotlinx.coroutines.flow.Flow
import java.time.Instant

data class AggregateDocument(
    val kind: AggregateKind,
    val id: String,
    val userId: String,
    val data: String,
    val schemaVersion: Int,
    val updatedAt: Instant,
    val updatedBy: String,
    val deletedAt: Instant? = null,
    val syncState: LocalSyncState = LocalSyncState.PENDING,
) {
    val isTombstone: Boolean
        get() = deletedAt != null
}

sealed interface AggregateError {
    data class NotFound(
        val kind: AggregateKind,
        val id: String,
    ) : AggregateError

    data class Deleted(
        val kind: AggregateKind,
        val id: String,
    ) : AggregateError

    data class InvalidInput(
        val field: String,
    ) : AggregateError

    data class StorageFailure(
        val cause: Throwable,
    ) : AggregateError
}

sealed interface AggregateResult<out T> {
    data class Success<T>(
        val value: T,
    ) : AggregateResult<T>

    data class Failure(
        val error: AggregateError,
    ) : AggregateResult<Nothing>
}

/**
 * Local write path for synced aggregate documents.
 *
 * Every write stamps `updated_at`, `updated_by`, and `sync_state = PENDING` so the sync engine can
 * push it later. Writes to an existing document use a timestamp strictly greater than the stored
 * `updated_at` (by at least one millisecond when the wall clock has not advanced), so a device never
 * reuses a version for the same document. Deletes are tombstones and default reads hide them. No
 * remote calls are made here.
 * Deleting an already tombstoned document is idempotent: it returns the stored tombstone unchanged
 * without restamping its `updated_at`, `updated_by`, or tombstone version.
 */
interface AggregateRepository {
    fun observeActive(kind: AggregateKind): Flow<AggregateResult<List<AggregateDocument>>>

    suspend fun getActive(
        kind: AggregateKind,
        id: String,
    ): AggregateResult<AggregateDocument?>

    suspend fun create(
        kind: AggregateKind,
        userId: String,
        data: String,
        schemaVersion: Int = 1,
    ): AggregateResult<AggregateDocument>

    suspend fun update(
        kind: AggregateKind,
        id: String,
        data: String,
        schemaVersion: Int? = null,
    ): AggregateResult<AggregateDocument>

    suspend fun delete(
        kind: AggregateKind,
        id: String,
    ): AggregateResult<AggregateDocument>
}
