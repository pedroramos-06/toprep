package app.toprep.core.navigation

/**
 * Placeholder auth gate state for the app shell.
 * The identity module will own real session handling and sign-in.
 */
sealed interface AuthState {
    data object SignedOut : AuthState

    data object SignedIn : AuthState
}
