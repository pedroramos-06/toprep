package app.toprep.testing

import app.toprep.TopRepApplication
import app.toprep.core.auth.AuthState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Robolectric test application that replaces the app's auth state source with a controllable fake
 * while keeping the real Hilt graph, theme, and activity wiring.
 */
class FakeAuthTopRepApplication : TopRepApplication() {
    override val authState: StateFlow<AuthState>
        get() = FakeAuthState.flow
}

object FakeAuthState {
    val flow: MutableStateFlow<AuthState> = MutableStateFlow(AuthState.Loading)

    fun reset(initial: AuthState = AuthState.Loading) {
        flow.value = initial
    }
}
