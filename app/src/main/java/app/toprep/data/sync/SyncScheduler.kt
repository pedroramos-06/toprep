package app.toprep.data.sync

import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.await
import java.util.concurrent.TimeUnit

/**
 * Enqueues the unique, debounced sync job.
 *
 * Every trigger replaces the pending work, so rapid app-start/sign-in triggers coalesce into one
 * delayed job. The job requires network connectivity and is cancelled when the user signs out.
 * The [WorkManager] is resolved lazily so app startup injection cannot initialize it before Hilt's
 * worker factory is ready.
 */
class SyncScheduler(
    private val workManagerProvider: () -> WorkManager,
) {
    constructor(workManager: WorkManager) : this({ workManager })

    fun enqueueDebouncedSync() {
        workManagerProvider().enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            buildSyncRequest(),
        )
    }

    /** Requests cancellation of the unique sync job and suspends until WorkManager confirms it. */
    suspend fun cancelPendingSyncAndAwait() {
        workManagerProvider().cancelUniqueWork(UNIQUE_WORK_NAME).await()
    }

    internal fun buildSyncRequest(): OneTimeWorkRequest = OneTimeWorkRequestBuilder<SyncWorker>()
        .setConstraints(
            Constraints
                .Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build(),
        ).setInitialDelay(DEBOUNCE_DELAY_SECONDS, TimeUnit.SECONDS)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_DELAY_SECONDS, TimeUnit.SECONDS)
        .build()

    companion object {
        const val UNIQUE_WORK_NAME = "toprep-sync"
        const val DEBOUNCE_DELAY_SECONDS = 2L
        const val BACKOFF_DELAY_SECONDS = 10L
    }
}
