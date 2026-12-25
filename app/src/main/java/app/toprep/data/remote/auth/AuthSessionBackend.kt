package app.toprep.data.remote.auth

import kotlinx.coroutines.flow.Flow

/**
 * Narrow fakeable seam around Supabase Auth session handling.
 *
 * Tokens stay inside the backend implementation; statuses expose only the user identifier needed
 * to derive [app.toprep.core.auth.AuthState].
 */
interface AuthSessionBackend {
    val status: Flow<AuthBackendStatus>

    val isAutoRefreshRunning: Boolean

    suspend fun signInWithGoogle(
        idToken: String,
        rawNonce: String,
    ): AuthBackendSignInResult

    suspend fun signOut()

    suspend fun clearSession()

    fun stopAutoRefresh()
}

sealed interface AuthBackendStatus {
    data object Initializing : AuthBackendStatus

    data class NotAuthenticated(
        val isSignOut: Boolean,
    ) : AuthBackendStatus

    data class Authenticated(
        val userId: String,
    ) : AuthBackendStatus

    data class RefreshFailed(
        val userId: String?,
    ) : AuthBackendStatus
}

sealed interface AuthBackendSignInResult {
    data object Success : AuthBackendSignInResult

    data object TokenRejected : AuthBackendSignInResult

    data object NetworkFailure : AuthBackendSignInResult

    data object NotConfigured : AuthBackendSignInResult

    data object Unexpected : AuthBackendSignInResult
}
