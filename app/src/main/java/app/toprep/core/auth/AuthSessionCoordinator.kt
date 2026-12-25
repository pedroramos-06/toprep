package app.toprep.core.auth

import app.toprep.data.local.UserDataCleaner
import app.toprep.data.sync.SyncTrigger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Owns auth-driven side effects and the auth state delivered to the app shell.
 *
 * Side effects are driven by the token-free [AuthState] stream only:
 * - a signed-in user session enqueues the debounced sync job once, even when `isNewUser` changes;
 * - signing out cancels pending sync work and re-arms the next sign-in session;
 * - a restored session at app start enqueues sync only after [AuthState.SignedIn] arrives;
 * - when a different non-null user id appears, user-scoped local data is cleared before the new
 *   [AuthState.SignedIn] state is delivered to the gate.
 */
class AuthSessionCoordinator(
    private val sourceAuthState: Flow<AuthState>,
    private val syncTriggers: SyncTrigger,
    private val localDataCleaner: UserDataCleaner,
    private val scope: CoroutineScope,
    private val lastSignedInUserStore: LastSignedInUserStore,
) {
    private val _authState = MutableStateFlow<AuthState>(AuthState.Loading)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private var collectionJob: Job? = null
    private var lastSignedInUserId: String? = null
    private var enqueuedUserId: String? = null
    private var isFirstObservation = true

    /** Starts collecting auth state; repeated calls while running are ignored. */
    fun start() {
        if (collectionJob?.isActive == true) return
        collectionJob =
            scope.launch {
                sourceAuthState.collect { state ->
                    try {
                        handleAuthState(state)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Exception) {
                        // A signed-out hook failure must not kill the collector; keep the same safe
                        // state so a later auth emission can retry.
                        _authState.value = safeStateAfterFailure(state)
                    }
                }
            }
    }

    private fun safeStateAfterFailure(state: AuthState): AuthState = when (state) {
        is AuthState.SignedIn -> AuthState.Loading
        AuthState.Loading, AuthState.SignedOut -> state
    }

    private suspend fun handleAuthState(state: AuthState) {
        when (state) {
            AuthState.Loading -> {
                reportSignedOutAppStart()
                _authState.value = AuthState.Loading
            }

            AuthState.SignedOut -> {
                reportSignedOutAppStart()
                enqueuedUserId = null
                syncTriggers.onSignedOut().await()
                _authState.value = AuthState.SignedOut
            }

            is AuthState.SignedIn -> {
                handleSignedIn(state)
            }
        }
    }

    private suspend fun handleSignedIn(state: AuthState.SignedIn) {
        try {
            val previousUserId = lastSignedInUserId ?: lastSignedInUserStore.lastSignedInUserId()
            if (previousUserId != null && previousUserId != state.userId) {
                // Hide the shell while the previous user's local data is cleared so none of it can be
                // shown to the new user.
                _authState.value = AuthState.Loading
                localDataCleaner.clear()
            }
            if (previousUserId != state.userId) {
                lastSignedInUserStore.setLastSignedInUserId(state.userId)
            }
            lastSignedInUserId = state.userId
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // Local clear/restore failed: keep the collector alive so a later auth emission can
            // retry, and never deliver SignedIn over uncleared data.
            _authState.value = safeStateAfterFailure(state)
            return
        }
        _authState.value = state
        isFirstObservation = false
        if (enqueuedUserId != state.userId) {
            val enqueued =
                try {
                    syncTriggers.onSignedIn()
                    true
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    false
                }
            if (enqueued) {
                enqueuedUserId = state.userId
            }
        }
    }

    private fun reportSignedOutAppStart() {
        if (!isFirstObservation) return
        isFirstObservation = false
        syncTriggers.onAppStart()
    }
}
