package app.toprep.core.auth

/**
 * User-visible authentication state.
 *
 * [SignedIn] exposes only the stable user identifier and whether first-run onboarding is needed;
 * raw sessions, access tokens, and refresh tokens never leave the auth data layer.
 */
sealed interface AuthState {
    data object Loading : AuthState

    data object SignedOut : AuthState

    data class SignedIn(
        val userId: String,
        val isNewUser: Boolean,
    ) : AuthState
}
