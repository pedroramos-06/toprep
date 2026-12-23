package app.toprep.core.design.components

import android.content.Context
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.res.painterResource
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
class TopAppBarTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val title = "Routines"

    @Test
    fun rendersTitleAndInvokesBackAction() {
        var backClicks = 0
        val backDescription = backDescription()

        composeRule.setContent {
            TopRepTheme {
                TopRepTopAppBar(
                    title = title,
                    onNavigateBack = { backClicks += 1 },
                )
            }
        }

        composeRule.onNodeWithText(title).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(backDescription).assertIsDisplayed().performClick()
        assertThat(backClicks).isEqualTo(1)
    }

    @Test
    fun omitsBackIconWhenNoNavigationHandlerIsProvided() {
        composeRule.setContent {
            TopRepTheme {
                TopRepTopAppBar(title = title)
            }
        }

        composeRule.onNodeWithText(title).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(backDescription()).assertDoesNotExist()
    }

    @Test
    fun rendersActionSlotAndInvokesAction() {
        var actionClicks = 0
        val actionDescription = "Settings action"

        composeRule.setContent {
            TopRepTheme {
                TopRepTopAppBar(
                    title = title,
                    actions = {
                        IconButton(onClick = { actionClicks += 1 }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_settings),
                                contentDescription = actionDescription,
                            )
                        }
                    },
                )
            }
        }

        composeRule.onNodeWithContentDescription(actionDescription).assertIsDisplayed().performClick()
        assertThat(actionClicks).isEqualTo(1)
    }

    private fun backDescription(): String =
        ApplicationProvider.getApplicationContext<Context>().getString(R.string.navigate_back)
}
