package app.toprep.data.sync

/**
 * Lifecycle hooks identity and app startup call to drive sync.
 *
 * Sign-in and app start enqueue the debounced unique job; sign-out cancels pending work so a
 * previous account's queued sync cannot run after the session ends.
 */
class SyncTriggers(
    private val scheduler: SyncScheduler,
) {
    fun onAppStart(): Unit = scheduler.enqueueDebouncedSync()

    fun onSignedIn(): Unit = scheduler.enqueueDebouncedSync()

    fun onSignedOut(): Unit = scheduler.cancelPendingSync()
}
