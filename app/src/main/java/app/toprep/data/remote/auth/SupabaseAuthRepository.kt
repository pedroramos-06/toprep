package app.toprep.data.remote.auth

import android.content.Context
import app.toprep.core.auth.AuthState
import app.toprep.data.settings.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Default [AuthRepository] over [GoogleTokenGateway], [AuthSessionBackend], and local settings.
 *
 * Session lifecycle rules:
 * - `Loading` while the backend initializes, then `SignedOut` or `SignedIn(userId, isNewUser)`.
 * - `isNewUser` is derived from the local `onboardingCompleted` flag and updates live.
 * - A stored session stays `SignedIn` when refresh fails offline; only a server-rejected refresh
 *   clears it, emits one [AuthNotice.SessionExpired], and stops auto-refresh.
 * - Explicit sign-out clears the session locally even if the remote logout fails, without a
 *   rejection notice, and stops auto-refresh.
 * - Signing out clears user-scoped onboarding settings and rep style so the next sign-in starts
 *   onboarding again (Option A), while keeping the device id.
 */
class SupabaseAuthRepository(
    private val googleTokenGateway: GoogleTokenGateway,
    private val authSessionBackend: AuthSessionBackend,
    private val settingsRepository: SettingsRepository,
    private val identityConfig: IdentityConfig,
    scope: CoroutineScope,
) : AuthRepository {
    private val _authState = MutableStateFlow<AuthState>(AuthState.Loading)
    override val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val noticeChannel = Channel<AuthNotice>(Channel.CONFLATED)
    override val notices: Flow<AuthNotice> = noticeChannel.receiveAsFlow()

    private val backendStatus = MutableStateFlow<AuthBackendStatus>(AuthBackendStatus.Initializing)
    private val lastKnownUserId = MutableStateFlow<String?>(null)
    private val explicitSignOutInProgress = AtomicBoolean(false)
    private val signOutMutex = Mutex()

    private val onboardingCompleted: Flow<Boolean> =
        settingsRepository.settings
            .map { settings -> settings.onboardingCompleted }
            .distinctUntilChanged()

    init {
        scope.launch {
            authSessionBackend.status.collect { status ->
                handleBackendStatus(status)
            }
        }
        scope.launch {
            combine(
                backendStatus,
                lastKnownUserId,
                onboardingCompleted,
            ) { status, lastUserId, completed ->
                toAuthState(status, lastUserId, completed)
            }.distinctUntilChanged()
                .collect { state ->
                    _authState.value = state
                }
        }
    }

    override suspend fun signInWithGoogle(activityContext: Context): SignInResult {
        val config = identityConfig.normalized()
        if (IdentityConfigError.MissingGoogleServerClientId in config.validationErrors()) {
            return SignInResult.Failure(SignInError.InvalidConfiguration)
        }
        val tokenResult =
            try {
                googleTokenGateway.getIdToken(config.googleServerClientId, activityContext)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                return SignInResult.Failure(SignInError.Unexpected)
            }
        val token =
            when (tokenResult) {
                is GoogleTokenResult.Success -> tokenResult.token
                is GoogleTokenResult.Failure -> return SignInResult.Failure(tokenResult.error.toSignInError())
            }
        val backendResult =
            try {
                authSessionBackend.signInWithGoogle(token.idToken, token.rawNonce)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                AuthBackendSignInResult.Unexpected
            }
        return when (backendResult) {
            AuthBackendSignInResult.Success -> SignInResult.Success
            AuthBackendSignInResult.TokenRejected -> SignInResult.Failure(SignInError.TokenExchangeRejected)
            AuthBackendSignInResult.NetworkFailure -> SignInResult.Failure(SignInError.NetworkFailure)
            AuthBackendSignInResult.NotConfigured -> SignInResult.Failure(SignInError.InvalidConfiguration)
            AuthBackendSignInResult.Unexpected -> SignInResult.Failure(SignInError.Unexpected)
        }
    }

    override suspend fun signOut() {
        signOutMutex.withLock {
            if (authState.value !is AuthState.SignedIn) {
                authSessionBackend.stopAutoRefresh()
                resetUserSettingsSafely()
                return@withLock
            }
            explicitSignOutInProgress.set(true)
            try {
                try {
                    authSessionBackend.signOut()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (failure: Exception) {
                    authSessionBackend.clearSession()
                }
                authState.first { state -> state is AuthState.SignedOut }
                resetUserSettingsSafely()
            } finally {
                explicitSignOutInProgress.set(false)
            }
        }
    }

    private suspend fun handleBackendStatus(status: AuthBackendStatus) {
        when (status) {
            AuthBackendStatus.Initializing -> {
                backendStatus.value = status
            }

            is AuthBackendStatus.NotAuthenticated -> {
                val consumedExplicitSignOut =
                    status.isSignOut && explicitSignOutInProgress.compareAndSet(true, false)
                val serverRejectedSignOut = status.isSignOut && !consumedExplicitSignOut
                lastKnownUserId.value = null
                backendStatus.value = status
                authSessionBackend.stopAutoRefresh()
                if (serverRejectedSignOut) {
                    noticeChannel.trySend(AuthNotice.SessionExpired)
                    resetUserSettingsSafely()
                } else if (!consumedExplicitSignOut) {
                    retryPendingUserSettingsReset()
                }
            }

            is AuthBackendStatus.Authenticated -> {
                lastKnownUserId.value = status.userId
                backendStatus.value = status
                clearPendingUserSettingsResetSafely()
            }

            is AuthBackendStatus.RefreshFailed -> {
                status.userId?.let { userId -> lastKnownUserId.value = userId }
                backendStatus.value = status
            }
        }
    }

    private suspend fun retryPendingUserSettingsReset() {
        try {
            if (settingsRepository.userSettingsResetPending()) {
                resetUserSettingsSafely()
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: IOException) {
            // A pending reset marker is retried on the next signed-out initialization.
        }
    }

    private suspend fun resetUserSettingsSafely() {
        try {
            settingsRepository.resetUserSettings()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: IOException) {
            markUserSettingsResetPendingSafely()
        }
    }

    private suspend fun markUserSettingsResetPendingSafely() {
        try {
            settingsRepository.markUserSettingsResetPending()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: IOException) {
            // Sign-out and session expiry must still complete when local settings cannot be rewritten.
        }
    }

    private suspend fun clearPendingUserSettingsResetSafely() {
        try {
            if (settingsRepository.userSettingsResetPending()) {
                settingsRepository.clearUserSettingsResetPending()
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: IOException) {
            // A pending reset marker is retried on the next signed-out initialization.
        }
    }

    private fun toAuthState(
        status: AuthBackendStatus,
        lastUserId: String?,
        onboardingCompleted: Boolean,
    ): AuthState = when (status) {
        AuthBackendStatus.Initializing -> {
            AuthState.Loading
        }

        is AuthBackendStatus.NotAuthenticated -> {
            AuthState.SignedOut
        }

        is AuthBackendStatus.Authenticated -> {
            AuthState.SignedIn(
                userId = status.userId,
                isNewUser = !onboardingCompleted,
            )
        }

        is AuthBackendStatus.RefreshFailed -> {
            val userId = status.userId ?: lastUserId
            if (userId != null) {
                AuthState.SignedIn(
                    userId = userId,
                    isNewUser = !onboardingCompleted,
                )
            } else {
                AuthState.Loading
            }
        }
    }
}

private fun GoogleTokenError.toSignInError(): SignInError = when (this) {
    GoogleTokenError.Cancelled -> SignInError.Cancelled
    GoogleTokenError.PlayServicesUnavailable -> SignInError.PlayServicesUnavailable
    GoogleTokenError.NoCredential -> SignInError.NoAccount
    GoogleTokenError.InvalidServerClientId -> SignInError.InvalidConfiguration
    GoogleTokenError.Unexpected -> SignInError.Unexpected
}
