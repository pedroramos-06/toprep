package app.toprep.core.auth

import app.toprep.data.local.UserDataCleaner
import app.toprep.data.sync.SyncTrigger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Owns auth-driven side effects and the auth state delivered to the app shell.
 *
 * Side effects are driven by the token-free [AuthState] stream only:
 * - a signed-in user session enqueues the debounced sync job once, even when `isNewUser` changes;
 *   a failed enqueue retries with bounded backoff without waiting for a new auth emission;
 * - signing out cancels pending sync work and invalidates pending enqueue retries before re-arming
 *   the next sign-in session;
 * - a restored session at app start enqueues sync only after [AuthState.SignedIn] arrives;
 * - when a different non-null user id appears, user-scoped local data is cleared and pending
 *   enqueue retries for the previous user are invalidated before the new [AuthState.SignedIn]
 *   state is delivered to the gate.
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
    private val enqueueMutex = Mutex()
    private var enqueueRetryJob: Job? = null
    private var enqueueGeneration = 0L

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
                invalidateEnqueueState()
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
                // Stop any pending retry for the previous user before clearing their local data so
                // stale sync cannot be enqueued once the new user session starts.
                invalidateEnqueueState()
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
        enqueueSyncIfNeeded(state.userId)
    }

    private suspend fun enqueueSyncIfNeeded(userId: String) {
        enqueueMutex.withLock {
            if (enqueuedUserId == userId) return@withLock
            cancelPendingRetryLocked()
            attemptEnqueueLocked(userId, attempt = 1)
        }
    }

    private fun attemptEnqueueLocked(
        userId: String,
        attempt: Int,
    ) {
        if (tryEnqueueSignedIn()) {
            enqueuedUserId = userId
            enqueueRetryJob = null
            return
        }
        if (attempt >= MAX_ENQUEUE_ATTEMPTS) {
            enqueueRetryJob = null
            return
        }
        val generation = enqueueGeneration
        enqueueRetryJob =
            scope.launch {
                delay(ENQUEUE_RETRY_DELAY_MILLIS)
                retryEnqueue(userId, generation, attempt + 1)
            }
    }

    private suspend fun retryEnqueue(
        userId: String,
        generation: Long,
        attempt: Int,
    ) {
        enqueueMutex.withLock {
            if (generation != enqueueGeneration) return@withLock
            attemptEnqueueLocked(userId, attempt)
        }
    }

    private fun tryEnqueueSignedIn(): Boolean = try {
        syncTriggers.onSignedIn()
        true
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        false
    }

    private fun cancelPendingRetryLocked() {
        enqueueGeneration += 1
        enqueueRetryJob?.cancel()
        enqueueRetryJob = null
    }

    private suspend fun invalidateEnqueueState() {
        val pending =
            enqueueMutex.withLock {
                enqueueGeneration += 1
                enqueuedUserId = null
                val job = enqueueRetryJob
                enqueueRetryJob = null
                job
            }
        pending?.cancelAndJoin()
    }

    private fun reportSignedOutAppStart() {
        if (!isFirstObservation) return
        isFirstObservation = false
        syncTriggers.onAppStart()
    }

    companion object {
        internal const val MAX_ENQUEUE_ATTEMPTS = 3
        internal const val ENQUEUE_RETRY_DELAY_MILLIS = 1_000L
    }
}
