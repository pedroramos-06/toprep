package app.toprep.core.auth

import app.toprep.data.local.UserDataCleaner
import app.toprep.data.remote.auth.AuthRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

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
    scope: CoroutineScope,
) {
    private val operation =
        SingleFlightCoordinator(
            scope = scope,
            idle = SignOutState.Idle,
            inProgress = SignOutState.InProgress,
            failed = SignOutState.Failed,
        )
    val state: StateFlow<SignOutState> = operation.state

    fun signOut() {
        operation.run {
            localDataCleaner.clear()
            authRepository.signOut()
            SingleFlightOutcome.Success
        }
    }
}
