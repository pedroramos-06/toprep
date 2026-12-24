package app.toprep.data.remote

import app.toprep.domain.sync.AggregateKind
import app.toprep.domain.sync.SyncRecord
import java.time.Instant

sealed interface RemoteConfigError {
    data object MissingUrl : RemoteConfigError

    data object MissingPublishableKey : RemoteConfigError

    data object InvalidUrl : RemoteConfigError

    data object ServiceRoleKeyNotAllowed : RemoteConfigError
}

sealed interface RemoteError {
    data class NotConfigured(
        val errors: List<RemoteConfigError>,
    ) : RemoteError

    data object InvalidPayload : RemoteError

    data class Unauthorized(
        val statusCode: Int,
    ) : RemoteError

    data class HttpFailure(
        val statusCode: Int,
    ) : RemoteError

    data class NetworkFailure(
        val cause: Throwable,
    ) : RemoteError {
        override fun toString(): String = "NetworkFailure(cause=<redacted>)"
    }

    data class MalformedResponse(
        val cause: Throwable? = null,
    ) : RemoteError {
        override fun toString(): String = "MalformedResponse(cause=<redacted>)"
    }
}

sealed interface RemoteResult<out T> {
    data class Success<T>(
        val value: T,
    ) : RemoteResult<T>

    data class Failure(
        val error: RemoteError,
    ) : RemoteResult<Nothing>
}

/**
 * Remote boundary for synced aggregate documents.
 *
 * Pushes go through the `sync_apply` RPC; pulls are owner-scoped selects (RLS on `auth.uid()`)
 * filtered by the per-kind `updated_at` watermark. Feature/UI code must depend on the sync engine
 * rather than calling Supabase directly.
 */
interface SyncRemoteDataSource {
    suspend fun push(record: SyncRecord): RemoteResult<SyncRecord>

    suspend fun pull(
        kind: AggregateKind,
        since: Instant? = null,
    ): RemoteResult<List<SyncRecord>>
}
