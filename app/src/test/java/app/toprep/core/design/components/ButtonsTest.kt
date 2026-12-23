package app.toprep.core.design.components

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.toprep.R
import app.toprep.core.design.TopRepTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ButtonsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val label = "Log set"

    @Test
    fun filledButtonRendersAndInvokesOnClick() {
        assertButtonStyleInvokesClick(TopRepButtonStyle.Filled)
    }

    @Test
    fun tonalButtonRendersAndInvokesOnClick() {
        assertButtonStyleInvokesClick(TopRepButtonStyle.Tonal)
    }

    @Test
    fun outlinedButtonRendersAndInvokesOnClick() {
        assertButtonStyleInvokesClick(TopRepButtonStyle.Outlined)
    }

    @Test
    fun textButtonRendersAndInvokesOnClick() {
        assertButtonStyleInvokesClick(TopRepButtonStyle.Text)
    }

    @Test
    fun destructiveButtonRendersAndInvokesOnClick() {
        assertButtonStyleInvokesClick(TopRepButtonStyle.Destructive)
    }

    @Test
    fun disabledButtonIsNotEnabled() {
        composeRule.setContent {
            TopRepTheme {
                TopRepButton(text = label, onClick = {}, enabled = false)
            }
        }

        composeRule.onNodeWithText(label).assertIsDisplayed().assertIsNotEnabled()
    }

    @Test
    fun loadingButtonShowsProgressDescriptionAndIgnoresClicksUntilFinished() {
        var clicks = 0
        var loading by mutableStateOf(true)
        val loadingDescription = ApplicationProvider.getApplicationContext<Context>().getString(R.string.action_loading)

        composeRule.setContent {
            TopRepTheme {
                TopRepButton(
                    text = label,
                    onClick = { clicks += 1 },
                    loading = loading,
                )
            }
        }

        composeRule.onNodeWithContentDescription(loadingDescription).assertIsDisplayed()
        composeRule.onNodeWithText(label).assertDoesNotExist()
        composeRule.onNode(hasClickAction()).performClick()
        assertThat(clicks).isEqualTo(0)

        composeRule.runOnIdle { loading = false }

        composeRule.onNodeWithText(label).assertIsDisplayed().performClick()
        assertThat(clicks).isEqualTo(1)
    }

    private fun assertButtonStyleInvokesClick(style: TopRepButtonStyle) {
        var clicks = 0
        composeRule.setContent {
            TopRepTheme {
                TopRepButton(text = label, onClick = { clicks += 1 }, style = style)
            }
        }

        composeRule.onNodeWithText(label).assertIsDisplayed().performClick()
        assertThat(clicks).isEqualTo(1)
    }
}
