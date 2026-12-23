package app.toprep.core.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import app.toprep.R
import app.toprep.core.design.TopRepTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OfflineBannerTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun rendersMessageWhenOfflineWithPendingSync() {
        composeRule.setContent {
            TopRepTheme {
                OfflineBanner(isOffline = true, hasPendingSync = true)
            }
        }

        composeRule.onNodeWithText(offlineMessage()).assertIsDisplayed()
    }

    @Test
    fun doesNotRenderWhenOnlineWithPendingSync() {
        composeRule.setContent {
            TopRepTheme {
                OfflineBanner(isOffline = false, hasPendingSync = true)
            }
        }

        composeRule.onNodeWithText(offlineMessage()).assertDoesNotExist()
    }

    @Test
    fun doesNotRenderWhenOfflineWithoutPendingSync() {
        composeRule.setContent {
            TopRepTheme {
                OfflineBanner(isOffline = true, hasPendingSync = false)
            }
        }

        composeRule.onNodeWithText(offlineMessage()).assertDoesNotExist()
    }

    @Test
    fun doesNotRenderWhenOnlineWithoutPendingSync() {
        composeRule.setContent {
            TopRepTheme {
                OfflineBanner(isOffline = false, hasPendingSync = false)
            }
        }

        composeRule.onNodeWithText(offlineMessage()).assertDoesNotExist()
    }

    private fun offlineMessage(): String =
        ApplicationProvider.getApplicationContext<Context>().getString(R.string.offline_banner_message)
}
