package app.toprep.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import app.toprep.data.remote.RemoteError
import app.toprep.data.remote.SupabaseClientProvider
import app.toprep.data.remote.SupabaseClientState
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Runs the sync engine for [SyncWorker] on a background dispatcher.
 */
fun interface SyncRunner {
    suspend fun sync(userId: String): SyncResult
}

/**
 * Resolves the signed-in user for a sync run. The identity module owns real session handling; this
 * narrow boundary keeps the worker from calling Supabase Auth directly.
 */
interface SyncUserProvider {
    suspend fun currentUserId(): String?
}

class SupabaseSyncUserProvider(
    private val clientProvider: SupabaseClientProvider,
) : SyncUserProvider {
    override suspend fun currentUserId(): String? {
        val client =
            when (val state = clientProvider.client()) {
                is SupabaseClientState.Ready -> state.client
                is SupabaseClientState.NotConfigured -> return null
            }
        client.auth.awaitInitialization()
        return client.auth.currentUserOrNull()?.id
    }
}

/**
 * Unique WorkManager worker that executes the sync engine off the main thread.
 *
 * Transient transport/server failures return [ListenableWorker.Result.retry] so WorkManager
 * applies the request's exponential backoff; auth, config, payload, local, and convergence errors
 * return [ListenableWorker.Result.failure] so they never loop forever. Signed-out runs complete
 * without touching local or remote state; sign-in enqueues a fresh sync.
 */
@HiltWorker
class SyncWorker
    @AssistedInject
    constructor(
        @Assisted appContext: Context,
        @Assisted params: WorkerParameters,
        private val runner: SyncRunner,
        private val userProvider: SyncUserProvider,
    ) : CoroutineWorker(appContext, params) {
        override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
            val userId =
                try {
                    userProvider.currentUserId()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (failure: Exception) {
                    return@withContext Result.failure()
                }
            if (userId == null) return@withContext Result.success()
            val result =
                try {
                    runner.sync(userId)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (failure: Exception) {
                    return@withContext Result.failure()
                }
            result.toWorkResult()
        }
    }

internal fun SyncResult.toWorkResult(): ListenableWorker.Result = when (this) {
    SyncResult.Success -> {
        ListenableWorker.Result.success()
    }

    is SyncResult.Failure -> {
        error.toWorkResult()
    }
}

private fun SyncError.toWorkResult(): ListenableWorker.Result = when (this) {
    is SyncError.Remote -> {
        error.toWorkResult()
    }

    is SyncError.Local,
    is SyncError.PushNotConverged,
    -> {
        ListenableWorker.Result.failure()
    }
}

private fun RemoteError.toWorkResult(): ListenableWorker.Result = when (this) {
    is RemoteError.NetworkFailure -> {
        ListenableWorker.Result.retry()
    }

    is RemoteError.HttpFailure -> {
        if (statusCode == 408 || statusCode == 429 || statusCode >= 500) {
            ListenableWorker.Result.retry()
        } else {
            ListenableWorker.Result.failure()
        }
    }

    is RemoteError.Unauthorized,
    is RemoteError.NotConfigured,
    RemoteError.InvalidPayload,
    is RemoteError.MalformedResponse,
    -> {
        ListenableWorker.Result.failure()
    }
}
