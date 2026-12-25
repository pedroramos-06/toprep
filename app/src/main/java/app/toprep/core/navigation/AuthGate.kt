package app.toprep.core.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.toprep.R
import app.toprep.core.auth.AuthState
import app.toprep.core.design.TopRepSpacing
import app.toprep.feature.auth.OnboardingScreenRoute
import app.toprep.feature.auth.SignInScreenRoute

internal const val AUTH_GATE_SPLASH_TEST_TAG = "authGateSplash"

/**
 * Entry gate for the app shell.
 *
 * Renders exactly one auth branch: splash while [AuthState.Loading], sign-in while
 * [AuthState.SignedOut] (no signed-in routes are composed), onboarding while signed in as a new
 * user, and the signed-in shell for returning users.
 */
@Composable
fun AuthGate(
    authState: AuthState,
    signedInContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    splashContent: @Composable () -> Unit = { AuthGateSplash() },
    signedOutContent: @Composable () -> Unit = { SignInScreenRoute() },
    onboardingContent: @Composable () -> Unit = { OnboardingScreenRoute() },
) {
    Box(modifier = modifier) {
        when (authState) {
            AuthState.Loading -> {
                splashContent()
            }

            AuthState.SignedOut -> {
                signedOutContent()
            }

            is AuthState.SignedIn -> {
                if (authState.isNewUser) onboardingContent() else signedInContent()
            }
        }
    }
}

@Composable
fun AuthGateSplash(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val loadingDescription = stringResource(R.string.state_loading)

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.background)
                .semantics { contentDescription = loadingDescription }
                .testTag(AUTH_GATE_SPLASH_TEST_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_splash),
            contentDescription = null,
            tint = colors.onBackground,
            modifier = Modifier.size(TopRepSpacing.xxl),
        )
    }
}
