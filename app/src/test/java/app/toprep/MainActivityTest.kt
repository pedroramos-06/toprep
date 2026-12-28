package app.toprep

import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.toprep.core.auth.AuthState
import app.toprep.core.navigation.AUTH_GATE_SPLASH_TEST_TAG
import app.toprep.core.navigation.TopLevelDestination
import app.toprep.data.sync.SyncStatus
import app.toprep.testing.AndroidStartup
import app.toprep.testing.FakeAuthState
import app.toprep.testing.FakeOnboardingScreen
import app.toprep.testing.FakeSettingsScreen
import app.toprep.testing.FakeSignInScreen
import kotlinx.coroutines.flow.flowOf
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MainActivityTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        FakeAuthState.reset()
        AndroidStartup.initialize(context)
    }

    @Test
    fun loadingShowsSplashWithoutSignInOrShell() {
        FakeAuthState.reset(AuthState.Loading)

        launchContent().use {
            composeRule.onNodeWithTag(AUTH_GATE_SPLASH_TEST_TAG).assertIsDisplayed()
            composeRule
                .onNodeWithContentDescription(string(R.string.state_loading))
                .assertIsDisplayed()
            composeRule.onNodeWithText(string(R.string.sign_in_continue_google)).assertDoesNotExist()
            composeRule.onNodeWithText(string(R.string.routines_placeholder_title)).assertDoesNotExist()
            assertNoBottomNavigation()
        }
    }

    @Test
    fun signedOutShowsSignInScreenWithoutShellOrBottomNavigation() {
        FakeAuthState.reset(AuthState.SignedOut)

        launchContent(signInContent = { FakeSignInScreen() }).use {
            waitForText(string(R.string.sign_in_purpose))
            composeRule.onNodeWithText(string(R.string.app_name)).assertIsDisplayed()
            composeRule.onNodeWithText(string(R.string.sign_in_continue_google)).assertIsDisplayed()
            composeRule.onNodeWithText(string(R.string.sign_in_privacy_policy)).assertIsDisplayed()
            composeRule.onNodeWithText(string(R.string.sign_in_terms)).assertIsDisplayed()
            composeRule.onNodeWithTag(AUTH_GATE_SPLASH_TEST_TAG).assertDoesNotExist()
            composeRule.onNodeWithText(string(R.string.routines_placeholder_title)).assertDoesNotExist()
            composeRule.onNodeWithText(string(R.string.settings_sign_out)).assertDoesNotExist()
            assertNoBottomNavigation()
        }
    }

    @Test
    fun signedInShowsFourDestinationShell() {
        FakeAuthState.reset(AuthState.SignedIn(userId = "user-1", isNewUser = false))

        launchContent().use {
            composeRule.onNodeWithText(string(R.string.routines_placeholder_title)).assertIsDisplayed()
            TopLevelDestination.entries.forEach { destination ->
                composeRule
                    .onNode(hasText(string(destination.labelRes)) and hasClickAction())
                    .assertIsDisplayed()
            }
            composeRule.onNodeWithText(string(R.string.sign_in_continue_google)).assertDoesNotExist()
        }
    }

    @Test
    fun settingsSignOutIsReachableOnlyInSignedInShell() {
        FakeAuthState.reset(AuthState.SignedIn(userId = "user-1", isNewUser = false))

        launchContent(settingsContent = { FakeSettingsScreen() }).use {
            waitForText(string(R.string.routines_placeholder_title))
            composeRule
                .onNode(hasText(string(R.string.nav_settings)) and hasClickAction())
                .performClick()
            waitForText(string(R.string.settings_sign_out))

            composeRule.onNodeWithText(string(R.string.settings_sign_out)).assertIsDisplayed()
        }
    }

    @Test
    fun authStateChangesDriveGateTransitions() {
        FakeAuthState.reset(AuthState.Loading)

        launchContent(
            signInContent = { FakeSignInScreen() },
            onboardingContent = { FakeOnboardingScreen() },
        ).use {
            composeRule.onNodeWithTag(AUTH_GATE_SPLASH_TEST_TAG).assertIsDisplayed()

            composeRule.runOnIdle { FakeAuthState.flow.value = AuthState.SignedOut }
            waitForText(string(R.string.sign_in_continue_google))
            composeRule.onNodeWithTag(AUTH_GATE_SPLASH_TEST_TAG).assertDoesNotExist()
            assertNoBottomNavigation()

            composeRule.runOnIdle {
                FakeAuthState.flow.value = AuthState.SignedIn(userId = "user-1", isNewUser = true)
            }
            waitForText(string(R.string.onboarding_title))
            composeRule.onNodeWithText(string(R.string.sign_in_continue_google)).assertDoesNotExist()
            composeRule.onNodeWithText(string(R.string.routines_placeholder_title)).assertDoesNotExist()
            assertNoBottomNavigation()

            composeRule.runOnIdle {
                FakeAuthState.flow.value = AuthState.SignedIn(userId = "user-1", isNewUser = false)
            }
            waitForText(string(R.string.routines_placeholder_title))
            composeRule.onNodeWithText(string(R.string.onboarding_title)).assertDoesNotExist()
            assertBottomNavigationVisible()
        }
    }

    @Test
    fun signedInVerificationExtraDoesNotBypassAuthGate() {
        FakeAuthState.reset(AuthState.SignedOut)
        val intent =
            Intent(context, MainActivity::class.java)
                .putExtra("app.toprep.verification.SIGNED_IN", true)

        ActivityScenario.launch<MainActivity>(intent).use {
            waitForText(string(R.string.sign_in_purpose))
            composeRule.onNodeWithText(string(R.string.sign_in_continue_google)).assertIsDisplayed()
            composeRule.onNodeWithText(string(R.string.routines_placeholder_title)).assertDoesNotExist()
            composeRule.onNodeWithText(string(R.string.settings_sign_out)).assertDoesNotExist()
            assertNoBottomNavigation()
        }
    }

    private fun launchContent(
        signInContent: @Composable () -> Unit = {},
        onboardingContent: @Composable () -> Unit = {},
        settingsContent: @Composable () -> Unit = {},
    ): ActivityScenario<ComponentActivity> {
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        scenario.onActivity { activity ->
            activity.setContent {
                MainActivityContent(
                    authStateFlow = FakeAuthState.flow,
                    syncStatusFlow = flowOf(SyncStatus()),
                    signInContent = signInContent,
                    onboardingContent = onboardingContent,
                    settingsContent = settingsContent,
                )
            }
        }
        return scenario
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

    private fun waitForText(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun string(
        @androidx.annotation.StringRes resId: Int,
    ): String = context.getString(resId)
}
