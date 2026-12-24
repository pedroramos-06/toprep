package app.toprep.data.remote.auth

import android.content.Context
import app.toprep.core.auth.AuthState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * App-level authentication boundary.
 *
 * ViewModels and composables observe [authState] and one-shot [notices]; raw Supabase sessions,
 * access tokens, and refresh tokens are never exposed.
 */
interface AuthRepository {
    val authState: StateFlow<AuthState>

    /**
     * One-shot user-facing notices, such as a refresh token rejected by the server.
     *
     * Events are buffered until collected once and are not embedded in [AuthState].
     */
    val notices: Flow<AuthNotice>

    /**
     * Runs the Google ID token flow and exchanges the token for a Supabase session.
     *
     * [activityContext] must be Activity-backed for Credential Manager's Play Services UI.
     */
    suspend fun signInWithGoogle(activityContext: Context): SignInResult

    /**
     * Signs the user out locally even when the remote logout cannot be reached.
     */
    suspend fun signOut()
}

sealed interface SignInResult {
    data object Success : SignInResult

    data class Failure(
        val error: SignInError,
    ) : SignInResult
}

sealed interface SignInError {
    data object Cancelled : SignInError

    data object PlayServicesUnavailable : SignInError

    data object NoAccount : SignInError

    data object InvalidConfiguration : SignInError

    data object NetworkFailure : SignInError

    data object TokenExchangeRejected : SignInError

    data object Unexpected : SignInError
}

sealed interface AuthNotice {
    /**
     * The server rejected a session refresh, so the local session was cleared and the user must
     * sign in again.
     */
    data object SessionExpired : AuthNotice
}
