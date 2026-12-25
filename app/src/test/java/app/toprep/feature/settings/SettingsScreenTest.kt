package app.toprep.feature.settings

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.core.app.ApplicationProvider
import app.toprep.R
import app.toprep.core.auth.AccountDeletionCoordinator
import app.toprep.core.auth.AuthSignOutCoordinator
import app.toprep.core.auth.AuthState
import app.toprep.core.design.TopRepTheme
import app.toprep.core.navigation.TopRepApp
import app.toprep.core.ui.ERROR_STATE_TEST_TAG
import app.toprep.data.local.UserDataCleaner
import app.toprep.data.remote.auth.AccountDeletionError
import app.toprep.data.remote.auth.AccountDeletionRepository
import app.toprep.data.remote.auth.AccountDeletionResult
import app.toprep.data.settings.SettingsRepository
import app.toprep.data.sync.ConnectivityMonitor
import app.toprep.domain.model.RepStyle
import app.toprep.testing.FakeAccountDeletionRepository
import app.toprep.testing.FakeAuthRepository
import app.toprep.testing.FakeUserDataCleaner
import app.toprep.testing.RepoRoot
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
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
    private lateinit var settingsFile: File
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var repository: SettingsRepository
    private lateinit var signOutScope: CoroutineScope
    private lateinit var authRepository: FakeAuthRepository
    private lateinit var userDataCleaner: FakeUserDataCleaner

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        settingsFile = File(tempFolder.root, "settings-screen.preferences_pb")
        job = Job()
        signOutScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        dataStore =
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(job + Dispatchers.IO),
                produceFile = { settingsFile },
            )
        repository = SettingsRepository(dataStore)
        authRepository = FakeAuthRepository()
        userDataCleaner = FakeUserDataCleaner()
    }

    private fun createViewModel(
        settingsRepository: SettingsRepository = repository,
        authRepository: FakeAuthRepository = this.authRepository,
        userDataCleaner: FakeUserDataCleaner = this.userDataCleaner,
        accountDeletionRepository: AccountDeletionRepository = FakeAccountDeletionRepository(),
        connectivityMonitor: ConnectivityMonitor = ConnectivityMonitor { flowOf(true) },
    ): SettingsViewModel = SettingsViewModel(
        settingsRepository = settingsRepository,
        signOutCoordinator = AuthSignOutCoordinator(userDataCleaner, authRepository, signOutScope),
        accountDeletionCoordinator =
            AccountDeletionCoordinator(
                accountDeletionRepository = accountDeletionRepository,
                localDataCleaner = userDataCleaner,
                authRepository = authRepository,
                scope = signOutScope,
            ),
        connectivityMonitor = connectivityMonitor,
    )

    @After
    fun tearDown() {
        signOutScope.cancel()
        job.cancel()
    }

    @Test
    fun selectingDefaultRepStylePersistsSelectionAndShowsFixedKilograms() {
        val viewModel = createViewModel()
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

        composeRule.runOnIdle { viewModel.retry() }
        waitForText(string(R.string.rep_style_strength))

        runBlocking { job.cancelAndJoin() }
        val restartJob = Job()
        val restartedStore =
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(restartJob + Dispatchers.IO),
                produceFile = { settingsFile },
            )
        val restartedRepository = SettingsRepository(restartedStore)
        assertThat(runBlocking { restartedRepository.defaultRepStyle() }).isEqualTo(RepStyle.STRENGTH)
        runBlocking { restartJob.cancelAndJoin() }
    }

    @Test
    fun writeFailureTransitionsToErrorState() {
        val viewModel = createViewModel(SettingsRepository(FailingWriteDataStore()))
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
    fun readFailureShowsErrorStateAndRetryRecovers() {
        val flakyStore = FlakyReadDataStore()
        val viewModel = createViewModel(SettingsRepository(flakyStore))
        composeRule.setContent {
            TopRepTheme {
                SettingsScreenRoute(viewModel = viewModel)
            }
        }

        waitForText(string(R.string.settings_load_error))
        composeRule.onNodeWithText(string(R.string.settings_load_error)).assertIsDisplayed()

        flakyStore.readFailure = null
        composeRule.runOnIdle { viewModel.retry() }
        waitForText(string(R.string.settings_default_rep_style_title))
        composeRule.onNodeWithText(string(R.string.rep_style_hypertrophy)).assertIsDisplayed()
    }

    @Test
    fun errorStateKeepsItsCardShapeInsteadOfFillingTheViewport() {
        composeRule.setContent {
            TopRepTheme {
                SettingsScreen(
                    uiState = SettingsUiState.Error,
                    onDefaultRepStyleSelected = {},
                    onRetry = {},
                    onConfirmSignOut = {},
                    onConfirmDeleteAccount = {},
                )
            }
        }

        val rootBounds = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val cardBounds = composeRule.onNodeWithTag(ERROR_STATE_TEST_TAG).fetchSemanticsNode().boundsInRoot
        assertThat(cardBounds.height).isLessThan(rootBounds.height)
        assertThat(cardBounds.top - rootBounds.top).isLessThan(rootBounds.height / 2f)
    }

    @Test
    fun showsLoadingState() {
        composeRule.setContent {
            TopRepTheme {
                SettingsScreen(
                    uiState = SettingsUiState.Loading,
                    onDefaultRepStyleSelected = {},
                    onRetry = {},
                    onConfirmSignOut = {},
                    onConfirmDeleteAccount = {},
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
                    onConfirmSignOut = {},
                    onConfirmDeleteAccount = {},
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.settings_load_error)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.action_retry)).performClick()

        assertThat(retries).isEqualTo(1)
    }

    @Test
    fun signOutActionOpensConfirmationDialogAndCancelLeavesStateAndDataUntouched() {
        runBlocking { repository.completeOnboarding(RepStyle.STRENGTH) }
        val viewModel = createViewModel()
        composeRule.setContent {
            TopRepTheme {
                SettingsScreenRoute(viewModel = viewModel)
            }
        }

        waitForText(string(R.string.settings_default_rep_style_title))
        composeRule.onNodeWithTag(SETTINGS_SIGN_OUT_TEST_TAG).assertIsDisplayed().performClick()

        composeRule.onNodeWithTag(SIGN_OUT_DIALOG_TEST_TAG).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.settings_sign_out_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.settings_sign_out_dialog_body)).assertIsDisplayed()
        composeRule.onNodeWithTag(SIGN_OUT_CONFIRM_TEST_TAG).assertIsDisplayed().assertHasClickAction()
        composeRule
            .onNodeWithTag(SIGN_OUT_CANCEL_TEST_TAG)
            .assertIsDisplayed()
            .assertHasClickAction()
            .performClick()

        composeRule.onNodeWithTag(SIGN_OUT_DIALOG_TEST_TAG).assertDoesNotExist()
        composeRule.onNodeWithTag(SETTINGS_SIGN_OUT_TEST_TAG).assertIsDisplayed()
        assertThat(userDataCleaner.calls).isEqualTo(0)
        assertThat(authRepository.signOutCalls).isEqualTo(0)
        assertThat(runBlocking { repository.defaultRepStyle() }).isEqualTo(RepStyle.STRENGTH)
        assertThat(runBlocking { repository.onboardingCompleted() }).isTrue()
    }

    @Test
    fun confirmingSignOutRunsSignOutFlowAndReturnsToSignIn() {
        val events = mutableListOf<String>()
        runBlocking { repository.completeOnboarding(RepStyle.STRENGTH) }
        val sessionRepository = FakeAuthRepository()
        sessionRepository.setAuthState(AuthState.SignedIn(userId = "user-1", isNewUser = false))
        sessionRepository.onSignOut = {
            events += "session"
            sessionRepository.setAuthState(AuthState.SignedOut)
        }
        val cleaner =
            object : UserDataCleaner {
                override suspend fun clear() {
                    events += "clear"
                    repository.resetUserSettings()
                }
            }
        val viewModel =
            SettingsViewModel(
                settingsRepository = repository,
                signOutCoordinator = AuthSignOutCoordinator(cleaner, sessionRepository, signOutScope),
                accountDeletionCoordinator =
                    AccountDeletionCoordinator(
                        accountDeletionRepository = FakeAccountDeletionRepository(),
                        localDataCleaner = cleaner,
                        authRepository = sessionRepository,
                        scope = signOutScope,
                    ),
                connectivityMonitor = ConnectivityMonitor { flowOf(true) },
            )
        val authState = sessionRepository.authState
        composeRule.setContent {
            TopRepTheme {
                val state by authState.collectAsState()
                TopRepApp(
                    authState = state,
                    signInContent = { Text(text = string(R.string.sign_in_continue_google)) },
                    settingsContent = { SettingsScreenRoute(viewModel = viewModel) },
                )
            }
        }

        composeRule.onNode(hasText(string(R.string.nav_settings)) and hasClickAction()).performClick()
        waitForText(string(R.string.settings_default_rep_style_title))
        composeRule.onNodeWithTag(SETTINGS_SIGN_OUT_TEST_TAG).performClick()
        composeRule.onNodeWithTag(SIGN_OUT_CONFIRM_TEST_TAG).performClick()

        waitForText(string(R.string.sign_in_continue_google))
        composeRule.onNodeWithText(string(R.string.settings_default_rep_style_title)).assertDoesNotExist()
        assertThat(events).containsExactly("clear", "session").inOrder()
        assertThat(sessionRepository.authState.value).isEqualTo(AuthState.SignedOut)
    }

    @Test
    fun signOutFailureShowsErrorAndRetryReopensConfirmationDialog() {
        var signOutCalls = 0
        composeRule.setContent {
            TopRepTheme {
                SettingsScreen(
                    uiState =
                        SettingsUiState.Content(
                            defaultRepStyle = RepStyle.HYPERTROPHY,
                            signOutError = true,
                        ),
                    onDefaultRepStyleSelected = {},
                    onRetry = {},
                    onConfirmSignOut = { signOutCalls += 1 },
                    onConfirmDeleteAccount = {},
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.settings_sign_out_error)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.action_retry)).performClick()
        composeRule.onNodeWithTag(SIGN_OUT_DIALOG_TEST_TAG).assertIsDisplayed()
        assertThat(signOutCalls).isEqualTo(0)

        composeRule.onNodeWithTag(SIGN_OUT_CONFIRM_TEST_TAG).performClick()
        assertThat(signOutCalls).isEqualTo(1)
    }

    @Test
    fun signOutDialogBackDismissalLeavesStateAndDataUntouched() {
        runBlocking { repository.completeOnboarding(RepStyle.STRENGTH) }
        val viewModel = createViewModel()
        composeRule.setContent {
            TopRepTheme {
                SettingsScreenRoute(viewModel = viewModel)
            }
        }

        waitForText(string(R.string.settings_default_rep_style_title))
        composeRule.onNodeWithTag(SETTINGS_SIGN_OUT_TEST_TAG).performClick()
        composeRule.onNodeWithTag(SIGN_OUT_DIALOG_TEST_TAG).assertIsDisplayed()

        composeRule.runOnUiThread {
            val dialog = ShadowDialog.getLatestDialog() as ComponentDialog
            dialog.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(SIGN_OUT_DIALOG_TEST_TAG).assertDoesNotExist()
        composeRule.onNodeWithTag(SETTINGS_SIGN_OUT_TEST_TAG).assertIsDisplayed()
        assertThat(userDataCleaner.calls).isEqualTo(0)
        assertThat(authRepository.signOutCalls).isEqualTo(0)
        assertThat(runBlocking { repository.defaultRepStyle() }).isEqualTo(RepStyle.STRENGTH)
        assertThat(runBlocking { repository.onboardingCompleted() }).isTrue()
    }

    @Test
    fun settingsSignOutSourceUsesStringResourcesAndDesignTokens() {
        val source = RepoRoot.file("app/src/main/java/app/toprep/feature/settings/SettingsScreen.kt").readText()
        val signOutDialogSource =
            source
                .substringAfter("private fun SignOutConfirmationDialog")
                .substringBefore("private fun DeleteAccountConfirmationDialog")

        assertThat(source).doesNotContain("\"Sign out\"")
        assertThat(source).doesNotContain("\"Cancel\"")
        assertThat(source).contains("stringResource(R.string.settings_sign_out")
        assertThat(source).contains("colors.surfaceContainerHigh")
        assertThat(source).contains("TopRepRadius.xl")
        assertThat(source).contains("MaterialTheme.typography.headlineSmall")
        assertThat(source).contains("MaterialTheme.typography.bodyMedium")
        assertThat(signOutDialogSource).contains("AlertDialog(")
        assertThat(Regex("""\bTextButton\(""").findAll(signOutDialogSource).count()).isEqualTo(2)
        assertThat(signOutDialogSource).contains("ButtonDefaults.textButtonColors(contentColor = colors.error)")
        assertThat(Regex("""\b\d+(\.\d+)?\.(dp|sp)\b|Color\(0x""").containsMatchIn(source)).isFalse()
    }

    @Test
    fun deleteAccountActionOpensDestructiveDialogAndCancelLeavesStateAndDataUntouched() {
        runBlocking { repository.completeOnboarding(RepStyle.STRENGTH) }
        val deletionRepository = FakeAccountDeletionRepository()
        val viewModel = createViewModel(accountDeletionRepository = deletionRepository)
        composeRule.setContent {
            TopRepTheme {
                SettingsScreenRoute(viewModel = viewModel)
            }
        }

        waitForText(string(R.string.settings_default_rep_style_title))
        composeRule.onNodeWithTag(SETTINGS_DELETE_ACCOUNT_TEST_TAG).assertIsDisplayed().performClick()

        composeRule.onNodeWithTag(DELETE_ACCOUNT_DIALOG_TEST_TAG).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.settings_delete_account_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.settings_delete_account_dialog_body)).assertIsDisplayed()
        composeRule
            .onNodeWithTag(DELETE_ACCOUNT_CONFIRM_TEST_TAG)
            .assertIsDisplayed()
            .assertHasClickAction()
        composeRule
            .onNodeWithTag(DELETE_ACCOUNT_CANCEL_TEST_TAG)
            .assertIsDisplayed()
            .assertHasClickAction()
            .performClick()

        composeRule.onNodeWithTag(DELETE_ACCOUNT_DIALOG_TEST_TAG).assertDoesNotExist()
        composeRule.onNodeWithTag(SETTINGS_DELETE_ACCOUNT_TEST_TAG).assertIsDisplayed()
        assertThat(deletionRepository.calls).isEqualTo(0)
        assertThat(userDataCleaner.calls).isEqualTo(0)
        assertThat(authRepository.signOutCalls).isEqualTo(0)
        assertThat(runBlocking { repository.defaultRepStyle() }).isEqualTo(RepStyle.STRENGTH)
        assertThat(runBlocking { repository.onboardingCompleted() }).isTrue()
    }

    @Test
    fun confirmingDeleteAccountRequiresConfirmThenClearsAndReturnsToSignIn() {
        val events = mutableListOf<String>()
        runBlocking { repository.completeOnboarding(RepStyle.STRENGTH) }
        val sessionRepository = FakeAuthRepository()
        sessionRepository.setAuthState(AuthState.SignedIn(userId = "user-1", isNewUser = false))
        sessionRepository.onSignOut = {
            events += "session"
            sessionRepository.setAuthState(AuthState.SignedOut)
        }
        val deletionRepository =
            FakeAccountDeletionRepository().apply {
                onDelete = {
                    events += "delete"
                    AccountDeletionResult.Success
                }
            }
        val cleaner =
            object : UserDataCleaner {
                override suspend fun clear() {
                    events += "clear"
                    repository.resetUserSettings()
                }
            }
        val viewModel =
            SettingsViewModel(
                settingsRepository = repository,
                signOutCoordinator = AuthSignOutCoordinator(cleaner, sessionRepository, signOutScope),
                accountDeletionCoordinator =
                    AccountDeletionCoordinator(
                        accountDeletionRepository = deletionRepository,
                        localDataCleaner = cleaner,
                        authRepository = sessionRepository,
                        scope = signOutScope,
                    ),
                connectivityMonitor = ConnectivityMonitor { flowOf(true) },
            )
        val authState = sessionRepository.authState
        composeRule.setContent {
            TopRepTheme {
                val state by authState.collectAsState()
                TopRepApp(
                    authState = state,
                    signInContent = { Text(text = string(R.string.sign_in_continue_google)) },
                    settingsContent = { SettingsScreenRoute(viewModel = viewModel) },
                )
            }
        }

        composeRule.onNode(hasText(string(R.string.nav_settings)) and hasClickAction()).performClick()
        waitForText(string(R.string.settings_default_rep_style_title))
        composeRule.onNodeWithTag(SETTINGS_DELETE_ACCOUNT_TEST_TAG).performClick()
        assertThat(deletionRepository.calls).isEqualTo(0)

        composeRule.onNodeWithTag(DELETE_ACCOUNT_CONFIRM_TEST_TAG).performClick()

        waitForText(string(R.string.sign_in_continue_google))
        composeRule.onNodeWithText(string(R.string.settings_default_rep_style_title)).assertDoesNotExist()
        assertThat(events).containsExactly("delete", "clear", "session").inOrder()
        assertThat(sessionRepository.authState.value).isEqualTo(AuthState.SignedOut)
    }

    @Test
    fun deleteAccountFailureShowsErrorAndKeepsDataAndSession() {
        runBlocking { repository.completeOnboarding(RepStyle.STRENGTH) }
        val sessionRepository = FakeAuthRepository()
        sessionRepository.setAuthState(AuthState.SignedIn(userId = "user-1", isNewUser = false))
        val deletionRepository = FakeAccountDeletionRepository().fail(AccountDeletionError.Server)
        val viewModel =
            createViewModel(
                authRepository = sessionRepository,
                accountDeletionRepository = deletionRepository,
            )
        composeRule.setContent {
            TopRepTheme {
                SettingsScreenRoute(viewModel = viewModel)
            }
        }

        waitForText(string(R.string.settings_default_rep_style_title))
        composeRule.onNodeWithTag(SETTINGS_DELETE_ACCOUNT_TEST_TAG).performClick()
        composeRule.onNodeWithTag(DELETE_ACCOUNT_CONFIRM_TEST_TAG).performClick()

        waitForText(string(R.string.settings_delete_account_error))
        composeRule.onNodeWithText(string(R.string.settings_delete_account_error)).assertIsDisplayed()
        assertThat(deletionRepository.calls).isEqualTo(1)
        assertThat(userDataCleaner.calls).isEqualTo(0)
        assertThat(sessionRepository.signOutCalls).isEqualTo(0)
        assertThat(sessionRepository.authState.value).isInstanceOf(AuthState.SignedIn::class.java)
        assertThat(runBlocking { repository.defaultRepStyle() }).isEqualTo(RepStyle.STRENGTH)
        assertThat(runBlocking { repository.onboardingCompleted() }).isTrue()

        composeRule.onNodeWithText(string(R.string.action_retry)).performClick()
        composeRule.onNodeWithTag(DELETE_ACCOUNT_DIALOG_TEST_TAG).assertIsDisplayed()
        assertThat(deletionRepository.calls).isEqualTo(1)
    }

    @Test
    fun deleteAccountIsDisabledWithClearMessageWhenOffline() {
        var deleteCalls = 0
        composeRule.setContent {
            TopRepTheme {
                SettingsScreen(
                    uiState =
                        SettingsUiState.Content(
                            defaultRepStyle = RepStyle.HYPERTROPHY,
                            isOffline = true,
                        ),
                    onDefaultRepStyleSelected = {},
                    onRetry = {},
                    onConfirmSignOut = {},
                    onConfirmDeleteAccount = { deleteCalls += 1 },
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.settings_delete_account_offline)).assertIsDisplayed()
        composeRule
            .onNodeWithTag(SETTINGS_DELETE_ACCOUNT_TEST_TAG)
            .assertIsDisplayed()
            .assertIsNotEnabled()
        assertThat(deleteCalls).isEqualTo(0)
    }

    @Test
    fun deleteAccountDialogConfirmDisablesWhenConnectionDrops() {
        var deleteCalls = 0
        var isOffline by mutableStateOf(false)
        composeRule.setContent {
            TopRepTheme {
                SettingsScreen(
                    uiState =
                        SettingsUiState.Content(
                            defaultRepStyle = RepStyle.HYPERTROPHY,
                            isOffline = isOffline,
                        ),
                    onDefaultRepStyleSelected = {},
                    onRetry = {},
                    onConfirmSignOut = {},
                    onConfirmDeleteAccount = { deleteCalls += 1 },
                )
            }
        }

        composeRule.onNodeWithTag(SETTINGS_DELETE_ACCOUNT_TEST_TAG).performClick()
        composeRule.onNodeWithTag(DELETE_ACCOUNT_DIALOG_TEST_TAG).assertIsDisplayed()
        composeRule.runOnIdle { isOffline = true }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(DELETE_ACCOUNT_CONFIRM_TEST_TAG).assertIsNotEnabled()
        assertThat(
            composeRule.onAllNodesWithText(string(R.string.settings_delete_account_offline)).fetchSemanticsNodes(),
        ).isNotEmpty()
        assertThat(deleteCalls).isEqualTo(0)
    }

    @Test
    fun deleteAccountLoadingDisablesActions() {
        composeRule.setContent {
            TopRepTheme {
                SettingsScreen(
                    uiState =
                        SettingsUiState.Content(
                            defaultRepStyle = RepStyle.HYPERTROPHY,
                            isDeletingAccount = true,
                        ),
                    onDefaultRepStyleSelected = {},
                    onRetry = {},
                    onConfirmSignOut = {},
                    onConfirmDeleteAccount = {},
                )
            }
        }

        composeRule.onNodeWithTag(SETTINGS_DELETE_ACCOUNT_TEST_TAG).assertIsNotEnabled()
        composeRule.onNodeWithTag(SETTINGS_SIGN_OUT_TEST_TAG).assertIsNotEnabled()
    }

    @Test
    fun settingsDeleteAccountSourceUsesStringResourcesAndErrorTokens() {
        val source = RepoRoot.file("app/src/main/java/app/toprep/feature/settings/SettingsScreen.kt").readText()

        assertThat(source).doesNotContain("\"Delete account\"")
        assertThat(source).doesNotContain("\"Delete account?\"")
        assertThat(source).contains("stringResource(R.string.settings_delete_account")
        assertThat(source).contains("TopRepButtonStyle.Destructive")
        assertThat(source).contains("colors.error")
        assertThat(source).contains("colors.surfaceContainerHigh")
        assertThat(source).contains("TopRepRadius.xl")
        assertThat(Regex("""\b\d+(\.\d+)?\.(dp|sp)\b|Color\(0x""").containsMatchIn(source)).isFalse()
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

private class FlakyReadDataStore : DataStore<Preferences> {
    var readFailure: IOException? = IOException("settings read failed")
    private val state = MutableStateFlow<Preferences>(emptyPreferences())
    private val mutex = Mutex()

    override val data: Flow<Preferences> =
        flow {
            readFailure?.let { failure -> throw failure }
            emitAll(state)
        }

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = mutex.withLock {
        val updated = transform(state.value)
        state.value = updated
        updated
    }
}
