package app.toprep.core.auth

import app.toprep.data.local.UserDataCleaner
import app.toprep.data.remote.auth.AccountDeletionRepository
import app.toprep.data.remote.auth.AccountDeletionResult
import app.toprep.data.remote.auth.AuthRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AccountDeletionState {
    data object Idle : AccountDeletionState

    data object InProgress : AccountDeletionState

    data object Failed : AccountDeletionState
}

/**
 * Runs the user-confirmed account-deletion flow in an application-scoped coroutine so navigating
 * away from Settings cannot cancel it mid-way.
 *
 * The server call runs first; local data and the session are cleared only after a 2xx result.
 * Any failure leaves the local data and session intact so the user can retry.
 */
class AccountDeletionCoordinator(
    private val accountDeletionRepository: AccountDeletionRepository,
    private val localDataCleaner: UserDataCleaner,
    private val authRepository: AuthRepository,
    private val scope: CoroutineScope,
) {
    private val lock = Any()
    private val _state = MutableStateFlow<AccountDeletionState>(AccountDeletionState.Idle)
    val state: StateFlow<AccountDeletionState> = _state.asStateFlow()

    fun deleteAccount() {
        synchronized(lock) {
            if (_state.value == AccountDeletionState.InProgress) return
            _state.value = AccountDeletionState.InProgress
        }
        scope.launch {
            try {
                when (accountDeletionRepository.deleteAccount()) {
                    AccountDeletionResult.Success -> {
                        localDataCleaner.clear()
                        authRepository.signOut()
                        _state.value = AccountDeletionState.Idle
                    }

                    is AccountDeletionResult.Failure -> {
                        _state.value = AccountDeletionState.Failed
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _state.value = AccountDeletionState.Failed
            }
        }
    }
}
