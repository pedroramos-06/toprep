package app.toprep.data.remote.auth

/**
 * App-level boundary for deleting the signed-in user's account through the server-side
 * `delete-account` Edge Function.
 *
 * The repository never exposes access tokens or response bodies. It performs no local clearing
 * or session changes; callers run those only after [AccountDeletionResult.Success].
 */
interface AccountDeletionRepository {
    suspend fun deleteAccount(): AccountDeletionResult
}

sealed interface AccountDeletionResult {
    data object Success : AccountDeletionResult

    data class Failure(
        val error: AccountDeletionError,
    ) : AccountDeletionResult
}

sealed interface AccountDeletionError {
    data object Offline : AccountDeletionError

    data object NotSignedIn : AccountDeletionError

    data object NotConfigured : AccountDeletionError

    data object Unauthorized : AccountDeletionError

    data object Network : AccountDeletionError

    data object Server : AccountDeletionError

    data object Unexpected : AccountDeletionError
}
