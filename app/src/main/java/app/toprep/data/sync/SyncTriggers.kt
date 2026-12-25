package app.toprep.data.sync

/**
 * Sync lifecycle hooks the auth session coordinator calls.
 *
 * [onSignedIn] owns all signed-in enqueue paths, including restored sessions; a signed-out app
 * start pauses sync without enqueueing background work. Sign-out cancels pending work so a previous
 * account's queued sync cannot run after the session ends.
 */
interface SyncTrigger {
    /** Signed-out app-start hook: pauses app-start sync without enqueueing background work. */
    fun onAppStart()

    fun onSignedIn()

    fun onSignedOut(): SyncCancellation
}

class SyncTriggers(
    private val scheduler: SyncScheduler,
) : SyncTrigger {
    override fun onAppStart() = Unit

    override fun onSignedIn(): Unit = scheduler.enqueueDebouncedSync()

    override fun onSignedOut(): SyncCancellation = SyncCancellation { scheduler.cancelPendingSyncAndAwait() }
}
