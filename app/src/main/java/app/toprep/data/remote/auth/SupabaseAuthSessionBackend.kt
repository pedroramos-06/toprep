package app.toprep.data.remote.auth

import app.toprep.data.remote.SupabaseClientProvider
import app.toprep.data.remote.SupabaseClientState
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.SignOutScope
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.IDToken
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * [AuthSessionBackend] backed by supabase-kt `auth-kt`.
 *
 * Maps `SessionStatus` to token-free [AuthBackendStatus] values. A stored session is treated as
 * signed in while the SDK initializes or refreshes offline; only an explicit server rejection
 * clears the session and surfaces as a sign-out. Tokens are never logged or exposed here.
 */
class SupabaseAuthSessionBackend(
    private val clientProvider: SupabaseClientProvider,
) : AuthSessionBackend {
    override val status: Flow<AuthBackendStatus> =
        flow {
            emit(AuthBackendStatus.Initializing)
            val client = readyClient()
            if (client == null) {
                emit(AuthBackendStatus.NotAuthenticated(isSignOut = false))
                return@flow
            }
            val auth = client.auth
            emitAll(
                auth.sessionStatus.map { sessionStatus ->
                    sessionStatus.toAuthBackendStatus {
                        storedUserId(auth)
                    }
                },
            )
        }

    override val isAutoRefreshRunning: Boolean
        get() = readyClient()?.auth?.isAutoRefreshRunning == true

    override suspend fun signInWithGoogle(
        idToken: String,
        rawNonce: String,
    ): AuthBackendSignInResult {
        val client = readyClient() ?: return AuthBackendSignInResult.NotConfigured
        return try {
            client.auth.signInWith(IDToken) {
                this.idToken = idToken
                provider = Google
                nonce = rawNonce
            }
            AuthBackendSignInResult.Success
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: RestException) {
            when {
                failure.statusCode in 400..499 -> AuthBackendSignInResult.TokenRejected
                failure.statusCode >= 500 -> AuthBackendSignInResult.NetworkFailure
                else -> AuthBackendSignInResult.Unexpected
            }
        } catch (failure: HttpRequestTimeoutException) {
            AuthBackendSignInResult.NetworkFailure
        } catch (failure: HttpRequestException) {
            AuthBackendSignInResult.NetworkFailure
        } catch (failure: IOException) {
            AuthBackendSignInResult.NetworkFailure
        } catch (failure: Exception) {
            AuthBackendSignInResult.Unexpected
        }
    }

    override suspend fun signOut() {
        val client = readyClient() ?: return
        client.auth.signOut(SignOutScope.LOCAL)
    }

    override suspend fun clearSession() {
        val client = readyClient() ?: return
        client.auth.clearSession()
    }

    override fun stopAutoRefresh() {
        readyClient()?.auth?.stopAutoRefreshForCurrentSession()
    }

    private fun readyClient(): SupabaseClient? = when (val state = clientProvider.client()) {
        is SupabaseClientState.Ready -> state.client
        is SupabaseClientState.NotConfigured -> null
    }
}

internal suspend fun SessionStatus.toAuthBackendStatus(loadStoredUserId: suspend () -> String?): AuthBackendStatus =
    when (this) {
        SessionStatus.Initializing -> {
            loadStoredUserId()?.let { userId -> AuthBackendStatus.Authenticated(userId) }
                ?: AuthBackendStatus.NotAuthenticated(isSignOut = false)
        }

        is SessionStatus.NotAuthenticated -> {
            AuthBackendStatus.NotAuthenticated(isSignOut)
        }

        is SessionStatus.Authenticated -> {
            val userId = session.user?.id?.takeIf { it.isNotBlank() }
            if (userId != null) {
                AuthBackendStatus.Authenticated(userId)
            } else {
                AuthBackendStatus.NotAuthenticated(isSignOut = false)
            }
        }

        is SessionStatus.RefreshFailure -> {
            AuthBackendStatus.RefreshFailed(loadStoredUserId())
        }
    }

private suspend fun storedUserId(auth: Auth): String? = try {
    auth.sessionManager
        .loadSessionOrNull()
        ?.user
        ?.id
        ?.takeIf { it.isNotBlank() }
} catch (cancellation: CancellationException) {
    throw cancellation
} catch (failure: Exception) {
    null
}
