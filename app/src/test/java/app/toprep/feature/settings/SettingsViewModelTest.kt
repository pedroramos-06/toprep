package app.toprep.feature.settings

import android.app.Activity
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.toprep.core.auth.AccountDeletionCoordinator
import app.toprep.core.auth.AuthSignOutCoordinator
import app.toprep.core.auth.AuthState
import app.toprep.data.local.AggregateRepositoryImpl
import app.toprep.data.local.InMemoryCacheCleaner
import app.toprep.data.local.LocalDataCleaner
import app.toprep.data.local.TopRepDatabase
import app.toprep.data.local.TopRepDatabaseProvider
import app.toprep.data.local.UserDataCleaner
import app.toprep.data.remote.auth.AccountDeletionError
import app.toprep.data.remote.auth.AccountDeletionRepository
import app.toprep.data.remote.auth.AccountDeletionResult
import app.toprep.data.remote.auth.AuthBackendSignInResult
import app.toprep.data.remote.auth.AuthBackendStatus
import app.toprep.data.remote.auth.AuthRepository
import app.toprep.data.remote.auth.AuthSessionBackend
import app.toprep.data.remote.auth.GoogleIdToken
import app.toprep.data.remote.auth.GoogleTokenGateway
import app.toprep.data.remote.auth.GoogleTokenResult
import app.toprep.data.remote.auth.IdentityConfig
import app.toprep.data.remote.auth.SupabaseAuthRepository
import app.toprep.data.settings.SettingsRepository
import app.toprep.data.sync.ConnectivityMonitor
import app.toprep.data.sync.SyncCancellation
import app.toprep.data.sync.SyncTrigger
import app.toprep.domain.model.RepStyle
import app.toprep.domain.sync.AggregateKind
import app.toprep.testing.FakeAccountDeletionRepository
import app.toprep.testing.FakeAuthRepository
import app.toprep.testing.FakeUserDataCleaner
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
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
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsViewModelTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var dataStoreJob: Job
    private lateinit var signOutScope: CoroutineScope
    private lateinit var repository: SettingsRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        context = ApplicationProvider.getApplicationContext()
        dataStoreJob = Job()
        signOutScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dataStore =
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(dataStoreJob + Dispatchers.IO),
                produceFile = { File(tempFolder.root, "settings-view-model.preferences_pb") },
            )
        repository = SettingsRepository(dataStore)
    }

    @After
    fun tearDown() {
        signOutScope.cancel()
        Dispatchers.resetMain()
        runBlocking { dataStoreJob.cancelAndJoin() }
    }

    private fun createViewModel(
        authRepository: AuthRepository,
        cleaner: UserDataCleaner,
        accountDeletionRepository: AccountDeletionRepository = FakeAccountDeletionRepository(),
        connectivityMonitor: ConnectivityMonitor = ConnectivityMonitor { flowOf(true) },
    ): SettingsViewModel = SettingsViewModel(
        settingsRepository = repository,
        signOutCoordinator = AuthSignOutCoordinator(cleaner, authRepository, signOutScope),
        accountDeletionCoordinator =
            AccountDeletionCoordinator(
                accountDeletionRepository = accountDeletionRepository,
                localDataCleaner = cleaner,
                authRepository = authRepository,
                scope = signOutScope,
            ),
        connectivityMonitor = connectivityMonitor,
    )

    @Test
    fun signOutClearsLocalDataBeforeClearingSessionAndReturnsSignedOut() {
        val events = mutableListOf<String>()
        val authRepository =
            FakeAuthRepository().apply {
                setAuthState(AuthState.SignedIn(userId = USER_ONE, isNewUser = false))
                onSignOut = {
                    events += "session"
                    setAuthState(AuthState.SignedOut)
                }
            }
        val cleaner = FakeUserDataCleaner()
        cleaner.onClear = { events += "clear" }
        val viewModel = createViewModel(authRepository, cleaner)
        awaitContent(viewModel)

        viewModel.signOut()
        awaitAuthState(authRepository, AuthState.SignedOut)

        assertThat(cleaner.calls).isEqualTo(1)
        assertThat(authRepository.signOutCalls).isEqualTo(1)
        assertThat(events).containsExactly("clear", "session").inOrder()
        assertThat(authRepository.authState.value).isEqualTo(AuthState.SignedOut)
    }

    @Test
    fun signOutWhileInProgressIgnoresRepeatedCalls() {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val authRepository =
            FakeAuthRepository().apply {
                setAuthState(AuthState.SignedIn(userId = USER_ONE, isNewUser = false))
            }
        val cleaner = FakeUserDataCleaner()
        cleaner.onClear = {
            started.complete(Unit)
            release.await()
        }
        val viewModel = createViewModel(authRepository, cleaner)
        awaitContent(viewModel)

        viewModel.signOut()
        val inProgressState = awaitContentState(viewModel) { it.isSigningOut }
        assertThat(inProgressState.isSigningOut).isTrue()
        viewModel.signOut()
        assertThat(cleaner.calls).isEqualTo(1)

        release.complete(Unit)
        awaitContentState(viewModel) { !it.isSigningOut && !it.signOutError }
        assertThat(authRepository.signOutCalls).isEqualTo(1)
    }

    @Test
    fun leavingSettingsDuringSignOutStillCompletesLocalClearAndSessionClear() {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        val authRepository =
            FakeAuthRepository().apply {
                setAuthState(AuthState.SignedIn(userId = USER_ONE, isNewUser = false))
                onSignOut = {
                    events += "session"
                    setAuthState(AuthState.SignedOut)
                }
            }
        val cleaner = FakeUserDataCleaner()
        cleaner.onClear = {
            events += "clearStart"
            started.complete(Unit)
            release.await()
            events += "clearDone"
        }
        val viewModelStore = ViewModelStore()
        val viewModel = createViewModel(authRepository, cleaner)
        lateinit var storedViewModel: SettingsViewModel
        storedViewModel = viewModel
        ViewModelProvider(
            viewModelStore,
            object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    requireNotNull(modelClass.cast(storedViewModel))
            },
        ).get(SettingsViewModel::class.java)
        awaitContent(viewModel)

        viewModel.signOut()
        runBlocking { withTimeout(5_000) { started.await() } }
        viewModelStore.clear()
        release.complete(Unit)
        runBlocking {
            withTimeout(5_000) {
                while ("session" !in events) {
                    delay(10)
                }
            }
        }

        assertThat(events).containsExactly("clearStart", "clearDone", "session").inOrder()
        assertThat(authRepository.authState.value).isEqualTo(AuthState.SignedOut)
    }

    @Test
    fun signOutFailureKeepsSessionAndShowsErrorState() {
        val authRepository =
            FakeAuthRepository().apply {
                setAuthState(AuthState.SignedIn(userId = USER_ONE, isNewUser = false))
            }
        val cleaner = FakeUserDataCleaner().apply { failure = IOException("disk full") }
        val viewModel = createViewModel(authRepository, cleaner)
        awaitContent(viewModel)

        viewModel.signOut()

        val state = awaitContentState(viewModel) { !it.isSigningOut && it.signOutError }
        assertThat(cleaner.calls).isEqualTo(1)
        assertThat(authRepository.signOutCalls).isEqualTo(0)
        assertThat(state.isSigningOut).isFalse()
        assertThat(state.signOutError).isTrue()
        assertThat(authRepository.authState.value).isInstanceOf(AuthState.SignedIn::class.java)
    }

    @Test
    fun offlineSignOutStillClearsAllLocalUserDataAndSession() = runBlocking {
        val deviceId = repository.deviceId()
        repository.completeOnboarding(RepStyle.STRENGTH)
        repository.setWatermark(AggregateKind.ROUTINES, Instant.parse("2026-12-01T10:00:00Z"))

        val databaseProvider =
            TopRepDatabaseProvider {
                Room
                    .inMemoryDatabaseBuilder(context, TopRepDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            }
        val aggregateRepository =
            AggregateRepositoryImpl(
                databaseProvider = databaseProvider,
                deviceIdProvider = repository::deviceId,
                clock = Clock.fixed(Instant.parse("2026-12-25T10:00:00Z"), ZoneOffset.UTC),
            )
        val created = aggregateRepository.create(AggregateKind.ROUTINES, USER_ONE, """{"name":"Lower A"}""")
        assertThat(created).isInstanceOf(app.toprep.data.local.AggregateResult.Success::class.java)
        assertThat(databaseProvider.database().syncStateDao().allRoutines()).hasSize(1)

        val events = mutableListOf<String>()
        val trigger = RecordingSyncTrigger(events)
        val cleaner =
            LocalDataCleaner(
                databaseProvider = databaseProvider,
                settingsRepository = repository,
                syncTriggers = trigger,
                cacheCleaners = listOf(InMemoryCacheCleaner { events += "clearCache" }),
            )
        val backend = OfflineAuthSessionBackend(userId = USER_ONE, events = events)
        val authScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val authRepository =
            SupabaseAuthRepository(
                googleTokenGateway = UnusedGoogleTokenGateway,
                authSessionBackend = backend,
                settingsRepository = repository,
                identityConfig = TEST_IDENTITY_CONFIG,
                scope = authScope,
            )
        withTimeout(5_000) {
            authRepository.authState.first { state -> state is AuthState.SignedIn }
        }
        val viewModel = createViewModel(authRepository, cleaner)
        awaitContent(viewModel)

        try {
            viewModel.signOut()
            withTimeout(5_000) {
                authRepository.authState.first { state -> state == AuthState.SignedOut }
            }

            assertThat(trigger.signedOutCalls).isEqualTo(1)
            assertThat(backend.signOutCalls).isEqualTo(1)
            assertThat(backend.clearSessionCalls).isEqualTo(1)
            assertThat(events)
                .containsExactly("cancelSync", "clearCache", "sessionSignOut", "clearSession")
                .inOrder()
            assertThat(databaseProvider.database().syncStateDao().allRoutines()).isEmpty()
            assertThat(repository.deviceId()).isEqualTo(deviceId)
            assertThat(repository.defaultRepStyle()).isEqualTo(RepStyle.HYPERTROPHY)
            assertThat(repository.onboardingCompleted()).isFalse()
            assertThat(repository.watermarks()).isEmpty()
        } finally {
            authScope.cancel()
            runCatching { databaseProvider.database().close() }
        }
    }

    @Test
    fun deleteAccountSuccessClearsLocalDataThenSessionAndReturnsSignedOut() {
        val events = mutableListOf<String>()
        val authRepository =
            FakeAuthRepository().apply {
                setAuthState(AuthState.SignedIn(userId = USER_ONE, isNewUser = false))
                onSignOut = {
                    events += "session"
                    setAuthState(AuthState.SignedOut)
                }
            }
        val cleaner = FakeUserDataCleaner()
        cleaner.onClear = { events += "clear" }
        val deletionRepository =
            FakeAccountDeletionRepository().apply {
                onDelete = {
                    events += "delete"
                    AccountDeletionResult.Success
                }
            }
        val viewModel = createViewModel(authRepository, cleaner, deletionRepository)
        awaitContent(viewModel)

        viewModel.deleteAccount()
        awaitAuthState(authRepository, AuthState.SignedOut)

        assertThat(deletionRepository.calls).isEqualTo(1)
        assertThat(cleaner.calls).isEqualTo(1)
        assertThat(authRepository.signOutCalls).isEqualTo(1)
        assertThat(events).containsExactly("delete", "clear", "session").inOrder()
        assertThat(authRepository.authState.value).isEqualTo(AuthState.SignedOut)
    }

    @Test
    fun deleteAccountSuccessClearsLocalDataAndSessionThroughProductionCollaborators() = runBlocking {
        val deviceId = repository.deviceId()
        repository.completeOnboarding(RepStyle.STRENGTH)
        repository.setWatermark(AggregateKind.ROUTINES, Instant.parse("2026-12-01T10:00:00Z"))

        val databaseProvider =
            TopRepDatabaseProvider {
                Room
                    .inMemoryDatabaseBuilder(context, TopRepDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            }
        val aggregateRepository =
            AggregateRepositoryImpl(
                databaseProvider = databaseProvider,
                deviceIdProvider = repository::deviceId,
                clock = Clock.fixed(Instant.parse("2026-12-25T10:00:00Z"), ZoneOffset.UTC),
            )
        val created = aggregateRepository.create(AggregateKind.ROUTINES, USER_ONE, """{"name":"Lower A"}""")
        assertThat(created).isInstanceOf(app.toprep.data.local.AggregateResult.Success::class.java)
        assertThat(databaseProvider.database().syncStateDao().allRoutines()).hasSize(1)

        val events = mutableListOf<String>()
        val trigger = RecordingSyncTrigger(events)
        val cleaner =
            LocalDataCleaner(
                databaseProvider = databaseProvider,
                settingsRepository = repository,
                syncTriggers = trigger,
                cacheCleaners = listOf(InMemoryCacheCleaner { events += "clearCache" }),
            )
        val backend = OfflineAuthSessionBackend(userId = USER_ONE, events = events)
        val authScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val authRepository =
            SupabaseAuthRepository(
                googleTokenGateway = UnusedGoogleTokenGateway,
                authSessionBackend = backend,
                settingsRepository = repository,
                identityConfig = TEST_IDENTITY_CONFIG,
                scope = authScope,
            )
        withTimeout(5_000) {
            authRepository.authState.first { state -> state is AuthState.SignedIn }
        }
        val deletionRepository =
            FakeAccountDeletionRepository().apply {
                onDelete = {
                    events += "delete"
                    AccountDeletionResult.Success
                }
            }
        val viewModel = createViewModel(authRepository, cleaner, deletionRepository)
        awaitContent(viewModel)

        try {
            viewModel.deleteAccount()
            withTimeout(5_000) {
                authRepository.authState.first { state -> state == AuthState.SignedOut }
            }

            assertThat(deletionRepository.calls).isEqualTo(1)
            assertThat(trigger.signedOutCalls).isEqualTo(1)
            assertThat(backend.signOutCalls).isEqualTo(1)
            assertThat(backend.clearSessionCalls).isEqualTo(1)
            assertThat(events)
                .containsExactly("delete", "cancelSync", "clearCache", "sessionSignOut", "clearSession")
                .inOrder()
            assertThat(databaseProvider.database().syncStateDao().allRoutines()).isEmpty()
            assertThat(repository.deviceId()).isEqualTo(deviceId)
            assertThat(repository.defaultRepStyle()).isEqualTo(RepStyle.HYPERTROPHY)
            assertThat(repository.onboardingCompleted()).isFalse()
            assertThat(repository.watermarks()).isEmpty()
        } finally {
            authScope.cancel()
            runCatching { databaseProvider.database().close() }
        }
    }

    @Test
    fun deleteAccountFailureKeepsLocalDataAndSessionAndShowsError() {
        val authRepository =
            FakeAuthRepository().apply {
                setAuthState(AuthState.SignedIn(userId = USER_ONE, isNewUser = false))
            }
        val cleaner = FakeUserDataCleaner()
        val deletionRepository = FakeAccountDeletionRepository().fail(AccountDeletionError.Server)
        val viewModel = createViewModel(authRepository, cleaner, deletionRepository)
        awaitContent(viewModel)

        viewModel.deleteAccount()

        val state = awaitContentState(viewModel) { !it.isDeletingAccount && it.deleteAccountError }
        assertThat(deletionRepository.calls).isEqualTo(1)
        assertThat(cleaner.calls).isEqualTo(0)
        assertThat(authRepository.signOutCalls).isEqualTo(0)
        assertThat(state.isDeletingAccount).isFalse()
        assertThat(state.deleteAccountError).isTrue()
        assertThat(authRepository.authState.value).isInstanceOf(AuthState.SignedIn::class.java)
    }

    @Test
    fun deleteAccountOfflineFailureShowsErrorAndLeavesDataIntact() {
        val authRepository =
            FakeAuthRepository().apply {
                setAuthState(AuthState.SignedIn(userId = USER_ONE, isNewUser = false))
            }
        val cleaner = FakeUserDataCleaner()
        val deletionRepository = FakeAccountDeletionRepository().fail(AccountDeletionError.Offline)
        val viewModel =
            createViewModel(
                authRepository = authRepository,
                cleaner = cleaner,
                accountDeletionRepository = deletionRepository,
                connectivityMonitor = ConnectivityMonitor { flowOf(false) },
            )
        val content = awaitContentState(viewModel) { it.isOffline }
        assertThat(content.isOffline).isTrue()

        viewModel.deleteAccount()

        val state = awaitContentState(viewModel) { !it.isDeletingAccount && it.deleteAccountError }
        assertThat(deletionRepository.calls).isEqualTo(1)
        assertThat(cleaner.calls).isEqualTo(0)
        assertThat(authRepository.signOutCalls).isEqualTo(0)
        assertThat(state.deleteAccountError).isTrue()
        assertThat(state.isOffline).isTrue()
        assertThat(authRepository.authState.value).isInstanceOf(AuthState.SignedIn::class.java)
    }

    @Test
    fun deleteAccountRepositoryExceptionKeepsDataAndShowsError() {
        val authRepository =
            FakeAuthRepository().apply {
                setAuthState(AuthState.SignedIn(userId = USER_ONE, isNewUser = false))
            }
        val cleaner = FakeUserDataCleaner()
        val deletionRepository = FakeAccountDeletionRepository().throwError()
        val viewModel = createViewModel(authRepository, cleaner, deletionRepository)
        awaitContent(viewModel)

        viewModel.deleteAccount()

        val state = awaitContentState(viewModel) { !it.isDeletingAccount && it.deleteAccountError }
        assertThat(state.deleteAccountError).isTrue()
        assertThat(cleaner.calls).isEqualTo(0)
        assertThat(authRepository.signOutCalls).isEqualTo(0)
    }

    @Test
    fun retryAfterDeleteAccountFailureCanSucceedAndClearError() {
        val authRepository =
            FakeAuthRepository().apply {
                setAuthState(AuthState.SignedIn(userId = USER_ONE, isNewUser = false))
            }
        val cleaner = FakeUserDataCleaner()
        val deletionRepository = FakeAccountDeletionRepository().fail()
        val viewModel = createViewModel(authRepository, cleaner, deletionRepository)
        awaitContent(viewModel)
        viewModel.deleteAccount()
        val failedState = awaitContentState(viewModel) { !it.isDeletingAccount && it.deleteAccountError }
        assertThat(failedState.deleteAccountError).isTrue()

        deletionRepository.succeed()
        viewModel.deleteAccount()

        val state = awaitContentState(viewModel) { !it.isDeletingAccount && !it.deleteAccountError }
        assertThat(state.deleteAccountError).isFalse()
        assertThat(state.isDeletingAccount).isFalse()
        assertThat(deletionRepository.calls).isEqualTo(2)
        assertThat(cleaner.calls).isEqualTo(1)
        assertThat(authRepository.signOutCalls).isEqualTo(1)
    }

    @Test
    fun deleteAccountWhileInProgressIgnoresRepeatedCalls() {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val authRepository =
            FakeAuthRepository().apply {
                setAuthState(AuthState.SignedIn(userId = USER_ONE, isNewUser = false))
            }
        val cleaner = FakeUserDataCleaner()
        val deletionRepository =
            FakeAccountDeletionRepository().apply {
                onDelete = {
                    started.complete(Unit)
                    release.await()
                    AccountDeletionResult.Success
                }
            }
        val viewModel = createViewModel(authRepository, cleaner, deletionRepository)
        awaitContent(viewModel)

        viewModel.deleteAccount()
        val inProgressState = awaitContentState(viewModel) { it.isDeletingAccount }
        assertThat(inProgressState.isDeletingAccount).isTrue()
        viewModel.deleteAccount()
        assertThat(deletionRepository.calls).isEqualTo(1)
        assertThat(cleaner.calls).isEqualTo(0)

        release.complete(Unit)
        awaitContentState(viewModel) { !it.isDeletingAccount && !it.deleteAccountError }
        assertThat(cleaner.calls).isEqualTo(1)
        assertThat(authRepository.signOutCalls).isEqualTo(1)
    }

    @Test
    fun leavingSettingsDuringDeleteAccountStillCompletesLocalClearAndSessionClear() {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        val authRepository =
            FakeAuthRepository().apply {
                setAuthState(AuthState.SignedIn(userId = USER_ONE, isNewUser = false))
                onSignOut = {
                    events += "session"
                    setAuthState(AuthState.SignedOut)
                }
            }
        val cleaner = FakeUserDataCleaner()
        cleaner.onClear = {
            events += "clearStart"
            started.complete(Unit)
            release.await()
            events += "clearDone"
        }
        val deletionRepository =
            FakeAccountDeletionRepository().apply {
                onDelete = {
                    events += "delete"
                    AccountDeletionResult.Success
                }
            }
        val viewModelStore = ViewModelStore()
        val viewModel = createViewModel(authRepository, cleaner, deletionRepository)
        ViewModelProvider(
            viewModelStore,
            object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    requireNotNull(modelClass.cast(viewModel))
            },
        ).get(SettingsViewModel::class.java)
        awaitContent(viewModel)

        viewModel.deleteAccount()
        runBlocking { withTimeout(5_000) { started.await() } }
        viewModelStore.clear()
        release.complete(Unit)
        runBlocking {
            withTimeout(5_000) {
                while ("session" !in events) {
                    delay(10)
                }
            }
        }

        assertThat(events).containsExactly("delete", "clearStart", "clearDone", "session").inOrder()
        assertThat(authRepository.authState.value).isEqualTo(AuthState.SignedOut)
    }

    @Test
    fun connectivityMonitorFailureShowsOfflineState() {
        val authRepository = FakeAuthRepository()
        val viewModel =
            createViewModel(
                authRepository = authRepository,
                cleaner = FakeUserDataCleaner(),
                connectivityMonitor =
                    ConnectivityMonitor {
                        flow {
                            throw IOException("connectivity unavailable")
                        }
                    },
            )

        val content = awaitContentState(viewModel) { it.isOffline }

        assertThat(content.isOffline).isTrue()
    }

    private fun awaitContent(viewModel: SettingsViewModel): SettingsUiState.Content =
        awaitContentState(viewModel) { true }

    private fun awaitContentState(
        viewModel: SettingsViewModel,
        predicate: (SettingsUiState.Content) -> Boolean,
    ): SettingsUiState.Content = runBlocking {
        withTimeout(5_000) {
            viewModel.uiState.first { state ->
                state is SettingsUiState.Content && predicate(state)
            } as SettingsUiState.Content
        }
    }

    private fun awaitAuthState(
        authRepository: AuthRepository,
        expected: AuthState,
    ) {
        runBlocking {
            withTimeout(5_000) {
                authRepository.authState.first { state -> state == expected }
            }
        }
    }

    private class RecordingSyncTrigger(
        private val events: MutableList<String>,
    ) : SyncTrigger {
        var signedOutCalls = 0

        override fun onAppStart() = Unit

        override fun onSignedIn() = Unit

        override fun onSignedOut(): SyncCancellation {
            signedOutCalls += 1
            return SyncCancellation { events += "cancelSync" }
        }
    }

    private object UnusedGoogleTokenGateway : GoogleTokenGateway {
        override suspend fun getIdToken(
            serverClientId: String,
            activityContext: Activity,
        ): GoogleTokenResult = GoogleTokenResult.Success(GoogleIdToken(idToken = "unused", rawNonce = "unused"))
    }

    private class OfflineAuthSessionBackend(
        userId: String,
        private val events: MutableList<String>,
    ) : AuthSessionBackend {
        private val statuses = MutableStateFlow<AuthBackendStatus>(AuthBackendStatus.Authenticated(userId))
        override val status: Flow<AuthBackendStatus> = statuses
        override var isAutoRefreshRunning: Boolean = true
        var signOutCalls = 0
        var clearSessionCalls = 0

        override suspend fun signInWithGoogle(
            idToken: String,
            rawNonce: String,
        ): AuthBackendSignInResult = AuthBackendSignInResult.Unexpected

        override suspend fun signOut() {
            signOutCalls += 1
            events += "sessionSignOut"
            throw IOException("offline")
        }

        override suspend fun clearSession() {
            clearSessionCalls += 1
            events += "clearSession"
            statuses.value = AuthBackendStatus.NotAuthenticated(isSignOut = true)
            isAutoRefreshRunning = false
        }

        override fun stopAutoRefresh() {
            isAutoRefreshRunning = false
        }
    }

    private companion object {
        const val USER_ONE = "user-1"

        val TEST_IDENTITY_CONFIG =
            IdentityConfig(
                googleServerClientId = "server-client-id",
                privacyPolicyUrl = "https://toprep.example/privacy",
                termsUrl = "https://toprep.example/terms",
            )
    }
}
