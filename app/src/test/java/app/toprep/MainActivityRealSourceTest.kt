package app.toprep

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.toprep.core.navigation.TopLevelDestination
import app.toprep.testing.AndroidStartup
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MainActivityRealSourceTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        AndroidStartup.initialize(context)
    }

    @Test
    fun realAuthSourceWithoutStoredSessionShowsSignInScreen() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule
                    .onAllNodesWithText(context.getString(R.string.sign_in_continue_google))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }

            composeRule
                .onNodeWithText(context.getString(R.string.sign_in_purpose))
                .assertIsDisplayed()
            TopLevelDestination.entries.forEach { destination ->
                composeRule
                    .onNode(hasText(context.getString(destination.labelRes)) and hasClickAction())
                    .assertDoesNotExist()
            }
        }
    }
}
