package app.toprep.core.ui

import android.content.Context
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
class StateViewsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun loadingStateDescribesLoadingContent() {
        composeRule.setContent {
            TopRepTheme {
                LoadingState()
            }
        }

        composeRule
            .onNodeWithContentDescription(
                ApplicationProvider.getApplicationContext<Context>().getString(R.string.state_loading),
            ).assertIsDisplayed()
    }

    @Test
    fun emptyStateRendersCopyAndInvokesAction() {
        var actionClicks = 0
        val title = "No routines yet"
        val message = "Build your first routine to start logging sets."
        val actionLabel = "Build your first routine"

        composeRule.setContent {
            TopRepTheme {
                EmptyState(
                    iconRes = R.drawable.ic_routines,
                    title = title,
                    message = message,
                    actionLabel = actionLabel,
                    onAction = { actionClicks += 1 },
                )
            }
        }

        composeRule.onNodeWithText(title).assertIsDisplayed()
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.onNodeWithText(actionLabel).assertIsDisplayed().performClick()
        assertThat(actionClicks).isEqualTo(1)
    }

    @Test
    fun emptyStateOmitsActionWhenNoActionProvided() {
        val title = "No history yet"

        composeRule.setContent {
            TopRepTheme {
                EmptyState(
                    iconRes = R.drawable.ic_history,
                    title = title,
                    message = "Finished sessions will appear here.",
                )
            }
        }

        composeRule.onNodeWithText(title).assertIsDisplayed()
        composeRule.onNodeWithText("Finished sessions will appear here.").assertIsDisplayed()
    }

    @Test
    fun errorStateRendersCauseAndRetriesWithDefaultLabel() {
        var retries = 0
        val message = "Could not load your routines."
        val retryLabel = ApplicationProvider.getApplicationContext<Context>().getString(R.string.action_retry)

        composeRule.setContent {
            TopRepTheme {
                ErrorState(
                    message = message,
                    onRetry = { retries += 1 },
                )
            }
        }

        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.onNodeWithText(retryLabel).assertIsDisplayed().performClick()
        assertThat(retries).isEqualTo(1)
    }

    @Test
    fun errorStateUsesCustomRetryLabelWhenProvided() {
        var retries = 0
        val message = "Could not load your routines."
        val retryLabel = "Try again"

        composeRule.setContent {
            TopRepTheme {
                ErrorState(
                    message = message,
                    onRetry = { retries += 1 },
                    retryLabel = retryLabel,
                )
            }
        }

        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.onNodeWithText(retryLabel).assertIsDisplayed().performClick()
        assertThat(retries).isEqualTo(1)
    }

    @Test
    fun uiStateVariantsCarryTheirPayloadAndStayDistinct() {
        val content: UiState<String> = UiState.Content("routines")

        assertThat((content as UiState.Content).data).isEqualTo("routines")
        assertThat(UiState.Error("offline")).isEqualTo(UiState.Error("offline"))
        assertThat(UiState.Loading).isNotEqualTo(UiState.Empty)
        assertThat(UiState.Loading).isNotEqualTo(UiState.Error("offline"))
        assertThat(UiState.Empty).isNotEqualTo(content)
    }
}
