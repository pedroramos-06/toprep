package app.toprep.data.sync

/**
 * Sync lifecycle hooks the auth session coordinator calls.
 *
 * Sign-in enqueues the debounced unique job; sign-out cancels pending work so a previous account's
 * queued sync cannot run after the session ends.
 */
interface SyncTrigger {
    /**
     * App-start hook. Sync is only enqueued when a session was restored; a signed-out start must
     * not enqueue background work.
     */
    fun onAppStart(isSignedIn: Boolean)

    fun onSignedIn()

    fun onSignedOut(): SyncCancellation
}

class SyncTriggers(
    private val scheduler: SyncScheduler,
) : SyncTrigger {
    override fun onAppStart(isSignedIn: Boolean) {
        if (isSignedIn) scheduler.enqueueDebouncedSync()
    }

    override fun onSignedIn(): Unit = scheduler.enqueueDebouncedSync()

    override fun onSignedOut(): SyncCancellation = SyncCancellation { scheduler.cancelPendingSyncAndAwait() }
}
