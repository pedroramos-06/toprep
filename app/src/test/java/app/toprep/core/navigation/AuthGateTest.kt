package app.toprep.core.navigation

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.toprep.R
import app.toprep.core.auth.AuthState
import app.toprep.core.design.TopRepTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AuthGateTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun modifierAppliesToEveryBranchIncludingCustomSignedInContent() {
        var authState by mutableStateOf<AuthState>(AuthState.Loading)
        composeRule.setContent {
            TopRepTheme {
                AuthGate(
                    authState = authState,
                    modifier = Modifier.testTag(AUTH_GATE_TEST_TAG),
                    splashContent = { MarkerText(FAKE_SPLASH) },
                    signedOutContent = { MarkerText(FAKE_SIGN_IN) },
                    onboardingContent = { MarkerText(FAKE_ONBOARDING) },
                    signedInContent = { MarkerText(FAKE_SHELL) },
                )
            }
        }

        listOf(
            AuthState.Loading,
            AuthState.SignedOut,
            AuthState.SignedIn(userId = "user-1", isNewUser = true),
            AuthState.SignedIn(userId = "user-1", isNewUser = false),
        ).forEach { state ->
            composeRule.runOnIdle { authState = state }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(AUTH_GATE_TEST_TAG).assertIsDisplayed()
        }
    }

    @Test
    fun loadingShowsSplashWithoutSignInOrShell() {
        composeRule.setContent {
            TopRepTheme {
                AuthGate(
                    authState = AuthState.Loading,
                    signedOutContent = { MarkerText(FAKE_SIGN_IN) },
                    signedInContent = { MarkerText(FAKE_SHELL) },
                )
            }
        }

        composeRule.onNodeWithTag(AUTH_GATE_SPLASH_TEST_TAG).assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(string(R.string.state_loading))
            .assertIsDisplayed()
        composeRule.onNodeWithText(FAKE_SIGN_IN).assertDoesNotExist()
        composeRule.onNodeWithText(FAKE_SHELL).assertDoesNotExist()
        assertNoBottomNavigation()
    }

    @Test
    fun signedOutShowsOnlySignInContentWithoutShellOrBottomNavigation() {
        composeRule.setContent {
            TopRepTheme {
                AuthGate(
                    authState = AuthState.SignedOut,
                    signedOutContent = { MarkerText(FAKE_SIGN_IN) },
                    signedInContent = { MarkerText(FAKE_SHELL) },
                )
            }
        }

        composeRule.onNodeWithText(FAKE_SIGN_IN).assertIsDisplayed()
        composeRule.onNodeWithTag(AUTH_GATE_SPLASH_TEST_TAG).assertDoesNotExist()
        composeRule.onNodeWithText(FAKE_SHELL).assertDoesNotExist()
        assertNoBottomNavigation()
    }

    @Test
    fun signedInReturningUserSkipsOnboardingAndShowsShell() {
        showTopRepApp(authState = AuthState.SignedIn(userId = "user-1", isNewUser = false))

        composeRule.onNodeWithText(FAKE_SHELL).assertIsDisplayed()
        composeRule.onNodeWithText(FAKE_ONBOARDING).assertDoesNotExist()
        composeRule.onNodeWithText(FAKE_SIGN_IN).assertDoesNotExist()
        assertBottomNavigationVisible()
    }

    @Test
    fun signedInNewUserShowsOnboardingInsteadOfShell() {
        showTopRepApp(authState = AuthState.SignedIn(userId = "user-1", isNewUser = true))

        composeRule.onNodeWithText(FAKE_ONBOARDING).assertIsDisplayed()
        composeRule.onNodeWithText(FAKE_SHELL).assertDoesNotExist()
        composeRule.onNodeWithText(FAKE_SIGN_IN).assertDoesNotExist()
        assertNoBottomNavigation()
    }

    @Test
    fun backFromOnboardingExitsInsteadOfReachingShell() {
        showTopRepApp(authState = AuthState.SignedIn(userId = "user-1", isNewUser = true))

        composeRule.onNodeWithText(FAKE_ONBOARDING).assertIsDisplayed()
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        assertThat(composeRule.activity.isFinishing).isTrue()
        composeRule.onNodeWithText(FAKE_SHELL).assertDoesNotExist()
    }

    @Test
    fun signOutRemovesShellSoBackCannotReturnToDataRoutes() {
        var authState by mutableStateOf<AuthState>(
            AuthState.SignedIn(userId = "user-1", isNewUser = false),
        )
        composeRule.setContent {
            TopRepTheme {
                TopRepApp(
                    authState = authState,
                    signInContent = { MarkerText(FAKE_SIGN_IN) },
                    settingsContent = { MarkerText(FAKE_SETTINGS) },
                    destinationContent = { destination -> MarkerText("SHELL_${destination.name}") },
                )
            }
        }

        composeRule.onNodeWithText("SHELL_Routines").assertIsDisplayed()
        composeRule.onNode(hasText(string(R.string.nav_settings)) and hasClickAction()).performClick()
        composeRule.onNodeWithText("SHELL_Settings").assertIsDisplayed()

        composeRule.runOnIdle { authState = AuthState.SignedOut }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(FAKE_SIGN_IN).assertIsDisplayed()
        composeRule.onNodeWithText("SHELL_Settings").assertDoesNotExist()
        composeRule.onNodeWithText("SHELL_Routines").assertDoesNotExist()
        assertNoBottomNavigation()

        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        assertThat(composeRule.activity.isFinishing).isTrue()
    }

    private fun showTopRepApp(authState: AuthState) {
        composeRule.setContent {
            TopRepTheme {
                TopRepApp(
                    authState = authState,
                    signInContent = { MarkerText(FAKE_SIGN_IN) },
                    onboardingContent = { MarkerText(FAKE_ONBOARDING) },
                    settingsContent = { MarkerText(FAKE_SETTINGS) },
                    destinationContent = { MarkerText(FAKE_SHELL) },
                )
            }
        }
    }

    @Composable
    private fun MarkerText(text: String) {
        Text(text = text)
    }

    private fun assertNoBottomNavigation() {
        TopLevelDestination.entries.forEach { destination ->
            composeRule
                .onNode(hasText(string(destination.labelRes)) and hasClickAction())
                .assertDoesNotExist()
        }
    }

    private fun assertBottomNavigationVisible() {
        TopLevelDestination.entries.forEach { destination ->
            composeRule
                .onNode(hasText(string(destination.labelRes)) and hasClickAction())
                .assertIsDisplayed()
        }
    }

    private fun string(
        @StringRes resId: Int,
    ): String = context.getString(resId)

    private companion object {
        const val AUTH_GATE_TEST_TAG = "authGate"
        const val FAKE_SPLASH = "FAKE_SPLASH"
        const val FAKE_SIGN_IN = "FAKE_SIGN_IN"
        const val FAKE_ONBOARDING = "FAKE_ONBOARDING"
        const val FAKE_SHELL = "FAKE_SHELL"
        const val FAKE_SETTINGS = "FAKE_SETTINGS"
    }
}
