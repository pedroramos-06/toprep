package app.toprep.data.sync

/**
 * Handle for a requested sync cancellation that callers can suspend on before clearing local data.
 */
fun interface SyncCancellation {
    suspend fun await()
}
