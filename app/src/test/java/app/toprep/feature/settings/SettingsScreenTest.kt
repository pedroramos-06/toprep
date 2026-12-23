package app.toprep.feature.settings

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.core.app.ApplicationProvider
import app.toprep.R
import app.toprep.core.design.TopRepTheme
import app.toprep.data.settings.SettingsRepository
import app.toprep.domain.model.RepStyle
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var job: Job
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var repository: SettingsRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val file = File(tempFolder.root, "settings-screen.preferences_pb")
        job = Job()
        dataStore =
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(job + Dispatchers.IO),
                produceFile = { file },
            )
        repository = SettingsRepository(dataStore)
    }

    @After
    fun tearDown() {
        job.cancel()
    }

    @Test
    fun selectingDefaultRepStylePersistsSelectionAndShowsFixedKilograms() {
        val viewModel = SettingsViewModel(repository)
        composeRule.setContent {
            TopRepTheme {
                SettingsScreenRoute(viewModel = viewModel)
            }
        }

        waitForText(string(R.string.settings_default_rep_style_title))
        composeRule.onNodeWithText(string(R.string.rep_style_hypertrophy)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.settings_weight_unit_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.settings_weight_unit_value)).assertIsDisplayed()
        composeRule
            .onNodeWithText(string(R.string.settings_weight_unit_title))
            .assertHasNoClickAction()

        composeRule
            .onNodeWithText(string(R.string.settings_default_rep_style_title))
            .assertHasClickAction()
            .performClick()
        waitForText(string(R.string.rep_style_strength))
        composeRule.onNodeWithText(string(R.string.rep_style_strength)).performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(string(R.string.rep_style_hypertrophy)).fetchSemanticsNodes().isEmpty()
        }

        composeRule.onNodeWithText(string(R.string.rep_style_strength)).assertIsDisplayed()
        assertThat(runBlocking { repository.defaultRepStyle() }).isEqualTo(RepStyle.STRENGTH)
        val restartedRepository = SettingsRepository(dataStore)
        assertThat(runBlocking { restartedRepository.defaultRepStyle() }).isEqualTo(RepStyle.STRENGTH)

        composeRule.runOnIdle { viewModel.retry() }
        waitForText(string(R.string.rep_style_strength))
    }

    @Test
    fun writeFailureTransitionsToErrorState() {
        val viewModel = SettingsViewModel(SettingsRepository(FailingWriteDataStore()))
        composeRule.setContent {
            TopRepTheme {
                SettingsScreenRoute(viewModel = viewModel)
            }
        }

        waitForText(string(R.string.settings_default_rep_style_title))
        composeRule.runOnIdle { viewModel.selectDefaultRepStyle(RepStyle.STRENGTH) }
        waitForText(string(R.string.settings_load_error))
        composeRule.onNodeWithText(string(R.string.settings_load_error)).assertIsDisplayed()
    }

    @Test
    fun showsLoadingState() {
        composeRule.setContent {
            TopRepTheme {
                SettingsScreen(
                    uiState = SettingsUiState.Loading,
                    onDefaultRepStyleSelected = {},
                    onRetry = {},
                )
            }
        }

        composeRule
            .onNodeWithContentDescription(string(R.string.state_loading))
            .assertIsDisplayed()
    }

    @Test
    fun showsErrorStateAndRetries() {
        var retries = 0
        composeRule.setContent {
            TopRepTheme {
                SettingsScreen(
                    uiState = SettingsUiState.Error,
                    onDefaultRepStyleSelected = {},
                    onRetry = { retries += 1 },
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.settings_load_error)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.action_retry)).performClick()

        assertThat(retries).isEqualTo(1)
    }

    private fun waitForText(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun string(resId: Int): String = context.getString(resId)
}

private class FailingWriteDataStore : DataStore<Preferences> {
    override val data: Flow<Preferences> = flowOf(emptyPreferences())

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        throw IOException("settings write failed")
}
