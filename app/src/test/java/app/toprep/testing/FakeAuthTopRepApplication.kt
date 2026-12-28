package app.toprep.testing

import androidx.compose.runtime.Composable
import app.toprep.core.auth.AuthState
import app.toprep.domain.model.RepStyle
import app.toprep.feature.auth.OnboardingScreen
import app.toprep.feature.auth.OnboardingUiState
import app.toprep.feature.auth.SignInScreen
import app.toprep.feature.auth.SignInUiState
import app.toprep.feature.settings.SettingsScreen
import app.toprep.feature.settings.SettingsUiState
import kotlinx.coroutines.flow.MutableStateFlow

object FakeAuthState {
    val flow: MutableStateFlow<AuthState> = MutableStateFlow(AuthState.Loading)

    fun reset(initial: AuthState = AuthState.Loading) {
        flow.value = initial
    }
}

@Composable
internal fun FakeSignInScreen() {
    SignInScreen(
        uiState = SignInUiState(privacyPolicyUrl = "", termsUrl = ""),
        onContinueWithGoogle = {},
        onRetry = {},
        onPrivacyPolicyClick = {},
        onTermsClick = {},
    )
}

@Composable
internal fun FakeOnboardingScreen() {
    OnboardingScreen(
        uiState = OnboardingUiState.Content(selectedStyle = RepStyle.HYPERTROPHY),
        onStyleSelected = {},
        onContinue = {},
        onRetry = {},
    )
}

@Composable
internal fun FakeSettingsScreen() {
    SettingsScreen(
        uiState = SettingsUiState.Content(defaultRepStyle = RepStyle.HYPERTROPHY),
        onDefaultRepStyleSelected = {},
        onRetry = {},
        onConfirmSignOut = {},
        onConfirmDeleteAccount = {},
    )
}
