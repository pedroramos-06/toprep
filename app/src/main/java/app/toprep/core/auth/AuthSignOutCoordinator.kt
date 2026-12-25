package app.toprep.core.auth

import app.toprep.data.local.UserDataCleaner
import app.toprep.data.remote.auth.AuthRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface SignOutState {
    data object Idle : SignOutState

    data object InProgress : SignOutState

    data object Failed : SignOutState
}

/**
 * Runs the user-confirmed sign-out flow in an application-scoped coroutine so navigating away
 * from Settings cannot cancel local clearing or session clearing mid-way.
 *
 * Order is deliberate: local data and pending sync are cleared first, then the session is cleared
 * so the auth gate moves to the sign-in screen only after user-scoped data is gone.
 */
class AuthSignOutCoordinator(
    private val localDataCleaner: UserDataCleaner,
    private val authRepository: AuthRepository,
    private val scope: CoroutineScope,
) {
    private val lock = Any()
    private val _state = MutableStateFlow<SignOutState>(SignOutState.Idle)
    val state: StateFlow<SignOutState> = _state.asStateFlow()

    fun signOut() {
        synchronized(lock) {
            if (_state.value == SignOutState.InProgress) return
            _state.value = SignOutState.InProgress
        }
        scope.launch {
            try {
                localDataCleaner.clear()
                authRepository.signOut()
                _state.value = SignOutState.Idle
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _state.value = SignOutState.Failed
            }
        }
    }
}
