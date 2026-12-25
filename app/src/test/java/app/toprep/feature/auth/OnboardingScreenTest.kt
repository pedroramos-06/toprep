package app.toprep.feature.auth

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import app.toprep.R
import app.toprep.core.auth.AuthState
import app.toprep.core.design.TopRepTheme
import app.toprep.data.settings.SettingsRepository
import app.toprep.domain.model.RepStyle
import app.toprep.testing.AuthUiSourceGuard
import app.toprep.testing.FakeAuthRepository
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OnboardingScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var job: Job
    private lateinit var settingsFile: File
    private lateinit var repository: SettingsRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        settingsFile = File(tempFolder.root, "onboarding-screen.preferences_pb")
        job = Job()
        repository = SettingsRepository(openDataStore(settingsFile, job))
    }

    @After
    fun tearDown() {
        job.cancel()
    }

    @Test
    fun rendersThreeRepStylesWithRangesFixedKgAndContinue() {
        showOnboarding()

        waitForText(string(R.string.onboarding_title))
        composeRule.onNodeWithText(string(R.string.onboarding_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.onboarding_supporting)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.rep_style_strength)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.onboarding_rep_style_strength_range)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.rep_style_hypertrophy)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.onboarding_rep_style_hypertrophy_range)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.rep_style_endurance)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.onboarding_rep_style_endurance_range)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.settings_weight_unit_title)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.settings_weight_unit_value)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.onboarding_continue)).performScrollTo().assertIsDisplayed()
        assertThat(composeRule.onAllNodesWithText("Skip", substring = true, ignoreCase = true).fetchSemanticsNodes())
            .isEmpty()
        composeRule.onNodeWithTag(ONBOARDING_STYLE_HYPERTROPHY_TEST_TAG).assertIsSelected()
        composeRule.onNodeWithTag(ONBOARDING_STYLE_STRENGTH_TEST_TAG).assertIsNotSelected()
        composeRule.onNodeWithTag(ONBOARDING_STYLE_ENDURANCE_TEST_TAG).assertIsNotSelected()
    }

    @Test
    fun displayedCopyComesFromStringResources() {
        showOnboarding()

        waitForText(string(R.string.onboarding_title))
        val expected =
            setOf(
                R.string.onboarding_title,
                R.string.onboarding_supporting,
                R.string.rep_style_strength,
                R.string.onboarding_rep_style_strength_range,
                R.string.rep_style_hypertrophy,
                R.string.onboarding_rep_style_hypertrophy_range,
                R.string.rep_style_endurance,
                R.string.onboarding_rep_style_endurance_range,
                R.string.settings_weight_unit_title,
                R.string.settings_weight_unit_supporting,
                R.string.settings_weight_unit_value,
                R.string.onboarding_continue,
            ).map { resId -> string(resId) }.toSet()
        val displayed =
            composeRule
                .onAllNodes(
                    SemanticsMatcher("has text") { node ->
                        node.config.contains(SemanticsProperties.Text)
                    },
                    useUnmergedTree = true,
                ).fetchSemanticsNodes()
                .flatMap { node ->
                    node.config
                        .getOrElseNullable(SemanticsProperties.Text) { emptyList() }
                        .orEmpty()
                        .map { text -> text.text }
                }.toSet()

        assertThat(displayed).isEqualTo(expected)
    }

    @Test
    fun selectingStrengthAndContinuePersistsStyleAndFlagAcrossRestart() {
        val viewModel = createViewModel()
        showOnboarding(viewModel)
        waitForText(string(R.string.onboarding_title))

        composeRule.onNodeWithTag(ONBOARDING_STYLE_STRENGTH_TEST_TAG).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ONBOARDING_STYLE_STRENGTH_TEST_TAG).assertIsSelected()
        composeRule.onNodeWithTag(ONBOARDING_STYLE_HYPERTROPHY_TEST_TAG).assertIsNotSelected()
        assertThat(runBlocking { repository.defaultRepStyle() }).isEqualTo(RepStyle.HYPERTROPHY)
        assertThat(runBlocking { repository.onboardingCompleted() }).isFalse()

        composeRule.onNodeWithTag(ONBOARDING_CONTINUE_TEST_TAG).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule
                .onAllNodesWithText(string(R.string.onboarding_continue))
                .fetchSemanticsNodes()
                .isEmpty()
        }
        runBlocking {
            withTimeout(5_000) {
                repository.settings.first { settings ->
                    settings.onboardingCompleted && settings.defaultRepStyle == RepStyle.STRENGTH
                }
            }
        }
        composeRule.onNodeWithContentDescription(string(R.string.action_loading)).assertIsDisplayed()

        runBlocking { job.cancelAndJoin() }
        val restartJob = Job()
        val restartedRepository = SettingsRepository(openDataStore(settingsFile, restartJob))
        assertThat(runBlocking { restartedRepository.defaultRepStyle() }).isEqualTo(RepStyle.STRENGTH)
        assertThat(runBlocking { restartedRepository.onboardingCompleted() }).isTrue()
        runBlocking { restartJob.cancelAndJoin() }
    }

    @Test
    fun recreatingRouteWithSameViewModelRetainsInProgressSelection() {
        val viewModel = createViewModel()
        var routeVisible by mutableStateOf(true)
        composeRule.setContent {
            TopRepTheme {
                if (routeVisible) {
                    OnboardingScreenRoute(viewModel = viewModel)
                }
            }
        }
        waitForText(string(R.string.onboarding_title))

        composeRule.onNodeWithTag(ONBOARDING_STYLE_STRENGTH_TEST_TAG).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ONBOARDING_STYLE_STRENGTH_TEST_TAG).assertIsSelected()

        composeRule.runOnIdle { routeVisible = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { routeVisible = true }
        waitForText(string(R.string.onboarding_title))
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(ONBOARDING_STYLE_STRENGTH_TEST_TAG).assertIsSelected()
        composeRule.onNodeWithTag(ONBOARDING_STYLE_HYPERTROPHY_TEST_TAG).assertIsNotSelected()
        assertThat(runBlocking { repository.onboardingCompleted() }).isFalse()
        assertThat(runBlocking { repository.defaultRepStyle() }).isEqualTo(RepStyle.HYPERTROPHY)
    }

    @Test
    fun reenteringAfterCompletedOnboardingReloadsFreshDefaults() {
        val viewModel = createViewModel()
        var routeVisible by mutableStateOf(true)
        composeRule.setContent {
            TopRepTheme {
                if (routeVisible) {
                    OnboardingScreenRoute(viewModel = viewModel)
                }
            }
        }
        waitForText(string(R.string.onboarding_title))
        composeRule.onNodeWithTag(ONBOARDING_STYLE_ENDURANCE_TEST_TAG).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ONBOARDING_CONTINUE_TEST_TAG).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule
                .onAllNodesWithText(string(R.string.onboarding_continue))
                .fetchSemanticsNodes()
                .isEmpty()
        }
        runBlocking {
            withTimeout(5_000) {
                repository.settings.first { settings -> settings.onboardingCompleted }
            }
        }
        runBlocking { repository.resetUserSettings() }

        composeRule.runOnIdle { routeVisible = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { routeVisible = true }
        waitForText(string(R.string.onboarding_title))
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(ONBOARDING_STYLE_HYPERTROPHY_TEST_TAG).assertIsSelected()
        composeRule.onNodeWithTag(ONBOARDING_STYLE_ENDURANCE_TEST_TAG).assertIsNotSelected()
        composeRule.onNodeWithText(string(R.string.onboarding_continue)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.action_loading)).assertDoesNotExist()
        assertThat(runBlocking { repository.onboardingCompleted() }).isFalse()
    }

    @Test
    fun saveErrorShowsMessageAndRetryActionAlongsideContinue() {
        var retries = 0
        composeRule.setContent {
            TopRepTheme {
                OnboardingScreen(
                    uiState =
                        OnboardingUiState.Content(
                            selectedStyle = RepStyle.ENDURANCE,
                            saveError = true,
                        ),
                    onStyleSelected = {},
                    onContinue = {},
                    onRetry = { retries += 1 },
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.onboarding_save_error)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.action_retry)).performScrollTo().performClick()
        composeRule.onNodeWithText(string(R.string.onboarding_continue)).performScrollTo().assertIsDisplayed()
        assertThat(retries).isEqualTo(1)
    }

    @Test
    fun loadErrorShowsMessageAndRetryActionWithoutContinue() {
        var retries = 0
        composeRule.setContent {
            TopRepTheme {
                OnboardingScreen(
                    uiState = OnboardingUiState.LoadError,
                    onStyleSelected = {},
                    onContinue = {},
                    onRetry = { retries += 1 },
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.onboarding_load_error)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.onboarding_continue)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.action_retry)).performClick()
        assertThat(retries).isEqualTo(1)
    }

    @Test
    fun loadingShowsLoadingState() {
        composeRule.setContent {
            TopRepTheme {
                OnboardingScreen(
                    uiState = OnboardingUiState.Loading,
                    onStyleSelected = {},
                    onContinue = {},
                    onRetry = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription(string(R.string.state_loading)).assertIsDisplayed()
    }

    @Test
    fun onboardingScreenSourceUsesStringResourcesAndDesignTokens() {
        val source = AuthUiSourceGuard.sanitizedAuthUiSource()

        assertWithMessage("raw color or dimension literals")
            .that(RAW_TOKEN_LITERAL.findAll(source).map { match -> match.value }.toList())
            .isEmpty()
        assertWithMessage("hard-coded text arguments")
            .that(HARD_CODED_TEXT_LITERAL.findAll(source).map { match -> match.value }.toList())
            .isEmpty()
    }

    private fun createViewModel(): OnboardingViewModel {
        val authRepository =
            FakeAuthRepository().apply {
                setAuthState(AuthState.SignedIn(userId = "user-1", isNewUser = true))
            }
        return OnboardingViewModel(repository, authRepository)
    }

    private fun showOnboarding(viewModel: OnboardingViewModel = createViewModel()) {
        composeRule.setContent {
            TopRepTheme {
                OnboardingScreenRoute(viewModel = viewModel)
            }
        }
    }

    private fun waitForText(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun string(
        @StringRes resId: Int,
    ): String = context.getString(resId)

    private fun openDataStore(
        target: File,
        scopeJob: Job,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        scope = CoroutineScope(scopeJob + Dispatchers.IO),
        produceFile = { target },
    )

    private companion object {
        val RAW_TOKEN_LITERAL = Regex("""Color\(0x|\b\d+(\.\d+)?\.(dp|sp)\b""")
        val HARD_CODED_TEXT_LITERAL = Regex("\"(?:\\\\.|[^\"\\\\])*\"")
    }
}
