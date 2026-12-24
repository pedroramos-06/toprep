package app.toprep

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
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

    @Test
    fun launchesToSignedOutEntryAfterSplash() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.onNodeWithText(context.getString(R.string.app_name)).assertIsDisplayed()
            composeRule.onNodeWithText(context.getString(R.string.signed_out_title)).assertIsDisplayed()
        }
    }

    @Test
    fun verificationSignedInExtraShowsSignedInShell() {
        val intent =
            Intent(context, MainActivity::class.java).putExtra(VERIFICATION_SIGNED_IN_EXTRA, true)

        ActivityScenario.launch<MainActivity>(intent).use {
            composeRule.onNodeWithText(context.getString(R.string.routines_placeholder_title)).assertIsDisplayed()
            composeRule.onNodeWithText(context.getString(R.string.nav_settings)).assertIsDisplayed()
        }
    }
}
