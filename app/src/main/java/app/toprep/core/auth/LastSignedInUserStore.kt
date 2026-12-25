package app.toprep.core.auth

/**
 * Device-scoped memory of the last user whose session was delivered to the app.
 *
 * It survives process restarts and user-settings resets so a restored or fresh sign-in for a
 * different user can clear the previous user's local data before that state reaches the gate.
 */
interface LastSignedInUserStore {
    suspend fun lastSignedInUserId(): String?

    suspend fun setLastSignedInUserId(userId: String)
}
