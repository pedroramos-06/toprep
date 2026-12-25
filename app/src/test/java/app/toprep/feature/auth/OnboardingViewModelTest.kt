package app.toprep.feature.auth

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import app.toprep.core.auth.AuthState
import app.toprep.data.settings.SettingsRepository
import app.toprep.domain.model.RepStyle
import app.toprep.testing.FakeAuthRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OnboardingViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var dataStore: FakePreferencesDataStore
    private lateinit var repository: SettingsRepository
    private lateinit var authRepository: FakeAuthRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        dataStore = FakePreferencesDataStore()
        repository = SettingsRepository(dataStore)
        authRepository =
            FakeAuthRepository().apply {
                setAuthState(AuthState.SignedIn(userId = "user-1", isNewUser = true))
            }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun firstSignInStartsWithHypertrophySelectedAndReady(): Unit = runTest(dispatcher) {
        val viewModel = createViewModel()

        assertThat(viewModel.uiState.value).isEqualTo(
            OnboardingUiState.Content(selectedStyle = RepStyle.HYPERTROPHY),
        )
    }

    @Test
    fun existingSavedStyleIsPreselected(): Unit = runTest(dispatcher) {
        repository.setDefaultRepStyle(RepStyle.ENDURANCE)

        val viewModel = createViewModel()

        assertThat(viewModel.uiState.value).isEqualTo(
            OnboardingUiState.Content(selectedStyle = RepStyle.ENDURANCE),
        )
    }

    @Test
    fun selectionUpdatesInMemoryAndPersistsOnlyAfterContinue(): Unit = runTest(dispatcher) {
        val viewModel = createViewModel()

        viewModel.selectStyle(RepStyle.STRENGTH)

        assertThat(viewModel.uiState.value).isEqualTo(
            OnboardingUiState.Content(selectedStyle = RepStyle.STRENGTH),
        )
        assertThat(repository.defaultRepStyle()).isEqualTo(RepStyle.HYPERTROPHY)
        assertThat(repository.onboardingCompleted()).isFalse()

        viewModel.submit()

        assertThat(repository.defaultRepStyle()).isEqualTo(RepStyle.STRENGTH)
        assertThat(repository.onboardingCompleted()).isTrue()
        assertThat(viewModel.uiState.value).isEqualTo(
            OnboardingUiState.Content(
                selectedStyle = RepStyle.STRENGTH,
                isSaving = true,
                isCompleted = true,
            ),
        )
    }

    @Test
    fun submitThenRepeatedSubmitAndSelectionWhileSavingAreIgnored(): Unit = runTest(dispatcher) {
        val viewModel = createViewModel()
        viewModel.selectStyle(RepStyle.ENDURANCE)

        viewModel.submit()
        viewModel.submit()
        viewModel.selectStyle(RepStyle.STRENGTH)

        assertThat(viewModel.uiState.value).isEqualTo(
            OnboardingUiState.Content(
                selectedStyle = RepStyle.ENDURANCE,
                isSaving = true,
                isCompleted = true,
            ),
        )
        assertThat(repository.defaultRepStyle()).isEqualTo(RepStyle.ENDURANCE)
    }

    @Test
    fun firstRouteEntryDoesNotDoubleLoadAndReentryWhileEditingPreservesSelection(): Unit = runTest(dispatcher) {
        val viewModel = createViewModel()
        viewModel.onRouteEntered()
        val collectionsAfterFirstEntry = dataStore.collections

        viewModel.selectStyle(RepStyle.STRENGTH)
        viewModel.onRouteEntered()

        assertThat(dataStore.collections).isEqualTo(collectionsAfterFirstEntry)
        assertThat(viewModel.uiState.value).isEqualTo(
            OnboardingUiState.Content(selectedStyle = RepStyle.STRENGTH),
        )
    }

    @Test
    fun reloadAfterSignOutStartsFreshForTheNextSignIn(): Unit = runTest(dispatcher) {
        val viewModel = createViewModel()
        viewModel.onRouteEntered()
        viewModel.selectStyle(RepStyle.ENDURANCE)
        viewModel.submit()
        assertThat(viewModel.uiState.value).isEqualTo(
            OnboardingUiState.Content(
                selectedStyle = RepStyle.ENDURANCE,
                isSaving = true,
                isCompleted = true,
            ),
        )

        repository.resetUserSettings()
        viewModel.onRouteEntered()

        assertThat(viewModel.uiState.value).isEqualTo(
            OnboardingUiState.Content(selectedStyle = RepStyle.HYPERTROPHY),
        )
        assertThat(repository.onboardingCompleted()).isFalse()
    }

    @Test
    fun reloadAfterSignedOutMidOnboardingDiscardsPreviousSessionSelection(): Unit = runTest(dispatcher) {
        val viewModel = createViewModel()
        viewModel.onRouteEntered()
        viewModel.selectStyle(RepStyle.STRENGTH)
        assertThat(viewModel.uiState.value).isEqualTo(
            OnboardingUiState.Content(selectedStyle = RepStyle.STRENGTH),
        )

        authRepository.setAuthState(AuthState.SignedOut)
        repository.resetUserSettings()
        authRepository.setAuthState(AuthState.SignedIn(userId = "user-2", isNewUser = true))
        viewModel.onRouteEntered()

        assertThat(viewModel.uiState.value).isEqualTo(
            OnboardingUiState.Content(selectedStyle = RepStyle.HYPERTROPHY),
        )
        assertThat(repository.onboardingCompleted()).isFalse()
    }

    @Test
    fun saveFailureShowsErrorAndRetryCompletesWithSameSelection(): Unit = runTest(dispatcher) {
        dataStore.failWrites = 1
        val viewModel = createViewModel()
        viewModel.selectStyle(RepStyle.ENDURANCE)

        viewModel.submit()

        assertThat(viewModel.uiState.value).isEqualTo(
            OnboardingUiState.Content(
                selectedStyle = RepStyle.ENDURANCE,
                isSaving = false,
                saveError = true,
            ),
        )
        assertThat(repository.onboardingCompleted()).isFalse()

        viewModel.retry()

        assertThat(repository.defaultRepStyle()).isEqualTo(RepStyle.ENDURANCE)
        assertThat(repository.onboardingCompleted()).isTrue()
        assertThat(viewModel.uiState.value).isEqualTo(
            OnboardingUiState.Content(
                selectedStyle = RepStyle.ENDURANCE,
                isSaving = true,
                isCompleted = true,
            ),
        )
    }

    @Test
    fun loadFailureShowsLoadErrorAndRetryLoadsChoices(): Unit = runTest(dispatcher) {
        dataStore.failReads = 1
        val viewModel = createViewModel()

        assertThat(viewModel.uiState.value).isEqualTo(OnboardingUiState.LoadError)

        viewModel.retry()

        assertThat(viewModel.uiState.value).isEqualTo(
            OnboardingUiState.Content(selectedStyle = RepStyle.HYPERTROPHY),
        )
    }

    private fun createViewModel(): OnboardingViewModel = OnboardingViewModel(repository, authRepository)

    private class FakePreferencesDataStore : DataStore<Preferences> {
        var failReads: Int = 0
        var failWrites: Int = 0
        var collections: Int = 0
        private val state = MutableStateFlow<Preferences>(emptyPreferences())

        override val data: Flow<Preferences> =
            flow {
                collections += 1
                if (failReads > 0) {
                    failReads -= 1
                    throw IOException("read failed")
                }
                emitAll(state)
            }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            if (failWrites > 0) {
                failWrites -= 1
                throw IOException("write failed")
            }
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }
}
