package app.toprep.core.navigation

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.toprep.R
import app.toprep.core.auth.AuthState
import app.toprep.core.design.TopRepTheme
import app.toprep.core.design.components.TopRepButton
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ShellNavigationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val signedInState = AuthState.SignedIn(userId = "user-1", isNewUser = false)

    @Test
    fun signedOutEntryShowsSignInContentInsteadOfShell() {
        val signInText = string(R.string.sign_in_continue_google)
        composeRule.setContent {
            TopRepTheme {
                TopRepApp(
                    authState = AuthState.SignedOut,
                    signInContent = { Text(text = signInText) },
                )
            }
        }

        composeRule.onNodeWithText(signInText).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.routines_placeholder_title)).assertDoesNotExist()
        composeRule.onNode(hasText(string(R.string.nav_routines)) and hasClickAction()).assertDoesNotExist()
    }

    @Test
    fun signedInShellExposesFourTopLevelDestinationsWithPlaceholders() {
        composeRule.setContent {
            TopRepTheme {
                TopRepApp(
                    authState = signedInState,
                    destinationContent = { destination -> FeaturePlaceholder(destination = destination) },
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.routines_placeholder_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.routines_placeholder_message)).assertIsDisplayed()
        composeRule.onNode(hasText(string(R.string.nav_routines)) and hasClickAction()).assertIsDisplayed()
        assertSelectedTab(R.string.nav_routines)
        clickTab(R.string.nav_history)
        composeRule.onNodeWithText(string(R.string.history_placeholder_title)).assertIsDisplayed()
        assertSelectedTab(R.string.nav_history)
        clickTab(R.string.nav_exercises)
        composeRule.onNodeWithText(string(R.string.exercises_placeholder_title)).assertIsDisplayed()
        assertSelectedTab(R.string.nav_exercises)
        clickTab(R.string.nav_settings)
        composeRule.onNodeWithText(string(R.string.settings_placeholder_title)).assertIsDisplayed()
        assertSelectedTab(R.string.nav_settings)
    }

    @Test
    fun tabNavigationSwitchesVisiblePlaceholder() {
        composeRule.setContent {
            TopRepTheme {
                TopRepApp(
                    authState = signedInState,
                    destinationContent = { destination -> FeaturePlaceholder(destination = destination) },
                )
            }
        }

        clickTab(R.string.nav_history)
        composeRule.onNodeWithText(string(R.string.history_placeholder_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.routines_placeholder_title)).assertDoesNotExist()
        assertSelectedTab(R.string.nav_history)

        clickTab(R.string.nav_exercises)
        composeRule.onNodeWithText(string(R.string.exercises_placeholder_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.history_placeholder_title)).assertDoesNotExist()
        assertSelectedTab(R.string.nav_exercises)

        clickTab(R.string.nav_settings)
        composeRule.onNodeWithText(string(R.string.settings_placeholder_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.exercises_placeholder_title)).assertDoesNotExist()
        assertSelectedTab(R.string.nav_settings)

        clickTab(R.string.nav_routines)
        composeRule.onNodeWithText(string(R.string.routines_placeholder_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.settings_placeholder_title)).assertDoesNotExist()
        assertSelectedTab(R.string.nav_routines)
    }

    @Test
    fun backFromTopLevelTabReturnsToRoutines() {
        composeRule.setContent {
            TopRepTheme {
                TopRepApp(
                    authState = signedInState,
                    destinationContent = { destination -> FeaturePlaceholder(destination = destination) },
                )
            }
        }

        clickTab(R.string.nav_history)
        composeRule.onNodeWithText(string(R.string.history_placeholder_title)).assertIsDisplayed()
        pressBack()
        composeRule.onNodeWithText(string(R.string.routines_placeholder_title)).assertIsDisplayed()

        clickTab(R.string.nav_settings)
        clickTab(R.string.nav_exercises)
        composeRule.onNodeWithText(string(R.string.exercises_placeholder_title)).assertIsDisplayed()
        pressBack()
        composeRule.onNodeWithText(string(R.string.routines_placeholder_title)).assertIsDisplayed()
    }

    @Test
    fun topLevelDestinationsPreserveStateAcrossTabs() {
        composeRule.setContent {
            TopRepTheme {
                SignedInShell(
                    destinationContent = { destination ->
                        var taps by rememberSaveable { mutableIntStateOf(0) }
                        Column {
                            Text(text = "${stringResource(destination.labelRes)}: $taps")
                            TopRepButton(
                                text = "Increment",
                                onClick = { taps += 1 },
                            )
                        }
                    },
                )
            }
        }

        composeRule.onNodeWithText("Routines: 0").assertIsDisplayed()
        composeRule.onNodeWithText("Increment").performClick()
        composeRule.onNodeWithText("Routines: 1").assertIsDisplayed()

        clickTab(R.string.nav_history)
        composeRule.onNodeWithText("History: 0").assertIsDisplayed()
        composeRule.onNodeWithText("Increment").performClick()
        composeRule.onNodeWithText("History: 1").assertIsDisplayed()

        clickTab(R.string.nav_exercises)
        composeRule.onNodeWithText("Exercises: 0").assertIsDisplayed()

        clickTab(R.string.nav_routines)
        composeRule.onNodeWithText("Routines: 1").assertIsDisplayed()

        clickTab(R.string.nav_history)
        composeRule.onNodeWithText("History: 1").assertIsDisplayed()
    }

    @Test
    fun defaultDestinationContentShowsPlaceholdersForNonSettingsTabs() {
        composeRule.setContent {
            TopRepTheme {
                TopRepApp(authState = signedInState)
            }
        }

        composeRule.onNodeWithText(string(R.string.routines_placeholder_title)).assertIsDisplayed()
        clickTab(R.string.nav_history)
        composeRule.onNodeWithText(string(R.string.history_placeholder_title)).assertIsDisplayed()
        clickTab(R.string.nav_exercises)
        composeRule.onNodeWithText(string(R.string.exercises_placeholder_title)).assertIsDisplayed()
    }

    @Test
    fun settingsTabUsesInjectedSettingsContentInsteadOfPlaceholder() {
        composeRule.setContent {
            TopRepTheme {
                TopRepApp(
                    authState = signedInState,
                    settingsContent = { Text(text = "Settings content loaded") },
                )
            }
        }

        clickTab(R.string.nav_settings)

        composeRule.onNodeWithText("Settings content loaded").assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.settings_placeholder_title)).assertDoesNotExist()
        assertSelectedTab(R.string.nav_settings)
    }

    @Test
    fun offlineBannerIsPlacedUnderTopAppBarAcrossTabs() {
        composeRule.setContent {
            TopRepTheme {
                TopRepApp(
                    authState = signedInState,
                    isOffline = true,
                    hasPendingSync = true,
                    destinationContent = { destination -> FeaturePlaceholder(destination = destination) },
                )
            }
        }

        val bannerText = string(R.string.offline_banner_message)
        val appBar = composeRule.onNodeWithTag(TOP_APP_BAR_TEST_TAG)
        val banner = composeRule.onNodeWithText(bannerText).assertIsDisplayed()
        val contentTitle = composeRule.onNodeWithText(string(R.string.routines_placeholder_title))

        val appBarBounds = appBar.fetchSemanticsNode().boundsInRoot
        val bannerBounds = banner.fetchSemanticsNode().boundsInRoot
        val contentBounds = contentTitle.fetchSemanticsNode().boundsInRoot
        assertThat(bannerBounds.top).isAtLeast(appBarBounds.bottom)
        assertThat(bannerBounds.top).isLessThan(contentBounds.top)

        clickTab(R.string.nav_settings)
        composeRule.onNodeWithText(string(R.string.settings_placeholder_title)).assertIsDisplayed()
        composeRule.onNodeWithText(bannerText).assertIsDisplayed()
    }

    @Test
    fun signedOutEntryDoesNotShowOfflineBanner() {
        val signInText = string(R.string.sign_in_continue_google)
        composeRule.setContent {
            TopRepTheme {
                TopRepApp(
                    authState = AuthState.SignedOut,
                    isOffline = true,
                    hasPendingSync = true,
                    signInContent = { Text(text = signInText) },
                )
            }
        }

        composeRule.onNodeWithText(signInText).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.offline_banner_message)).assertDoesNotExist()
    }

    private fun clickTab(
        @StringRes labelRes: Int,
    ) {
        composeRule.onNode(hasText(string(labelRes)) and hasClickAction()).performClick()
    }

    private fun assertSelectedTab(
        @StringRes selectedLabelRes: Int,
    ) {
        TopLevelDestination.entries.forEach { destination ->
            val tab = composeRule.onNode(hasText(string(destination.labelRes)) and hasClickAction())
            if (destination.labelRes == selectedLabelRes) {
                tab.assertIsSelected()
            } else {
                tab.assertIsNotSelected()
            }
        }
    }

    private fun pressBack() {
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
    }

    private fun string(
        @StringRes resId: Int,
    ): String = ApplicationProvider.getApplicationContext<Context>().getString(resId)
}
