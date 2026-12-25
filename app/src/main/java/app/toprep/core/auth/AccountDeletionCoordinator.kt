package app.toprep.core.auth

import app.toprep.data.local.UserDataCleaner
import app.toprep.data.remote.auth.AccountDeletionRepository
import app.toprep.data.remote.auth.AccountDeletionResult
import app.toprep.data.remote.auth.AuthRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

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
    scope: CoroutineScope,
) {
    private val operation =
        SingleFlightCoordinator(
            scope = scope,
            idle = AccountDeletionState.Idle,
            inProgress = AccountDeletionState.InProgress,
            failed = AccountDeletionState.Failed,
        )
    val state: StateFlow<AccountDeletionState> = operation.state

    fun deleteAccount() {
        operation.run {
            when (accountDeletionRepository.deleteAccount()) {
                AccountDeletionResult.Success -> {
                    localDataCleaner.clear()
                    authRepository.signOut()
                    SingleFlightOutcome.Success
                }

                is AccountDeletionResult.Failure -> {
                    SingleFlightOutcome.Failure
                }
            }
        }
    }
}
