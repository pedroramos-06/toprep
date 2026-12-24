package app.toprep.core.design.components

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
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
class FormControlsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun formRowRendersTitleSupportingTextAndValueAndInvokesClick() {
        var clicks = 0

        composeRule.setContent {
            TopRepTheme {
                TopRepFormRow(
                    title = "Default rep style",
                    supportingText = "Used for suggested targets",
                    value = "Hypertrophy",
                    onClick = { clicks += 1 },
                )
            }
        }

        composeRule.onNodeWithText("Default rep style").assertIsDisplayed()
        composeRule.onNodeWithText("Used for suggested targets").assertIsDisplayed()
        composeRule.onNodeWithText("Hypertrophy").assertIsDisplayed().performClick()
        assertThat(clicks).isEqualTo(1)
    }

    @Test
    fun formRowWithoutClickIsNotClickable() {
        composeRule.setContent {
            TopRepTheme {
                TopRepFormRow(
                    title = "Weight unit",
                    value = "kg",
                )
            }
        }

        composeRule.onNodeWithText("Weight unit").assertIsDisplayed().assertHasNoClickAction()
        composeRule.onNodeWithText("kg").assertIsDisplayed()
    }

    @Test
    fun selectorShowsSelectedOptionAndEmitsSelection() {
        val selectedDescription =
            ApplicationProvider.getApplicationContext<Context>().getString(R.string.status_selected)
        val options = listOf("Strength", "Hypertrophy", "Endurance")
        var selected by mutableStateOf("Hypertrophy")
        val selections = mutableListOf<String>()

        composeRule.setContent {
            TopRepTheme {
                TopRepSelector(
                    title = "Default rep style",
                    supportingText = "Used for suggested targets",
                    selectedOption = selected,
                    options = options,
                    onOptionSelected = { index ->
                        val option = options[index]
                        selections += option
                        selected = option
                    },
                )
            }
        }

        composeRule.onNodeWithText("Default rep style").assertIsDisplayed()
        composeRule.onNodeWithText("Strength").assertDoesNotExist()
        composeRule.onNodeWithText("Endurance").assertDoesNotExist()
        composeRule.onNodeWithText("Hypertrophy").assertIsDisplayed()

        composeRule.onNodeWithText("Default rep style").performClick()

        composeRule.onNodeWithText("Strength").assertIsDisplayed()
        composeRule.onNodeWithText("Endurance").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(selectedDescription).assertExists()

        composeRule.onNodeWithText("Strength").performClick()

        assertThat(selections).containsExactly("Strength")
        composeRule.onNodeWithText("Endurance").assertDoesNotExist()
        composeRule.onNodeWithText("Strength").assertIsDisplayed()
    }
}
