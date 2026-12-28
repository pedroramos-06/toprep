package app.toprep.data.remote.auth

import android.app.Activity
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import app.cash.turbine.test
import app.toprep.core.auth.AuthState
import app.toprep.data.settings.SettingsRepository
import app.toprep.domain.model.RepStyle
import app.toprep.domain.sync.AggregateKind
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AuthRepositoryTest {
    private val activityContext: Activity by lazy {
        Robolectric.buildActivity(Activity::class.java).setup().get()
    }

    @Test
    fun startsLoadingThenSignedOutWhenBackendReportsNoSession(): Unit = runTest(UnconfinedTestDispatcher()) {
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(backend = backend)

        assertThat(repository.authState.value).isEqualTo(AuthState.Loading)

        backend.emit(AuthBackendStatus.NotAuthenticated(isSignOut = false))

        assertThat(repository.authState.value).isEqualTo(AuthState.SignedOut)
    }

    @Test
    fun successfulSignInExchangesGoogleTokenAndMapsFirstUserToSignedInNewUser(): Unit =
        runTest(UnconfinedTestDispatcher()) {
            val gateway = FakeGoogleTokenGateway()
            val backend = FakeAuthSessionBackend()
            val repository = createRepository(gateway = gateway, backend = backend)

            val result = repository.signInWithGoogle(activityContext)

            assertThat(result).isEqualTo(SignInResult.Success)
            assertThat(gateway.calls).isEqualTo(1)
            assertThat(gateway.lastServerClientId).isEqualTo(TEST_SERVER_CLIENT_ID)
            assertThat(gateway.lastContext).isSameInstanceAs(activityContext)
            assertThat(backend.signInCalls).isEqualTo(1)
            assertThat(backend.lastIdToken).isEqualTo(TEST_ID_TOKEN)
            assertThat(backend.lastRawNonce).isEqualTo(TEST_RAW_NONCE)
            assertThat(repository.authState.value).isEqualTo(
                AuthState.SignedIn(userId = "user-1", isNewUser = true),
            )
        }

    @Test
    fun returningUserWithCompletedOnboardingSkipsOnboarding(): Unit = runTest(UnconfinedTestDispatcher()) {
        val backend = FakeAuthSessionBackend()
        val settings = SettingsRepository(InMemoryPreferencesDataStore())
        settings.setOnboardingCompleted(true)
        val repository = createRepository(backend = backend, settings = settings)

        val result = repository.signInWithGoogle(activityContext)

        assertThat(result).isEqualTo(SignInResult.Success)
        assertThat(repository.authState.value).isEqualTo(
            AuthState.SignedIn(userId = "user-1", isNewUser = false),
        )
    }

    @Test
    fun completingOnboardingWhileSignedInUpdatesIsNewUser(): Unit = runTest(UnconfinedTestDispatcher()) {
        val backend = FakeAuthSessionBackend()
        val settings = SettingsRepository(InMemoryPreferencesDataStore())
        val repository = createRepository(backend = backend, settings = settings)
        repository.signInWithGoogle(activityContext)

        settings.setOnboardingCompleted(true)

        assertThat(repository.authState.value).isEqualTo(
            AuthState.SignedIn(userId = "user-1", isNewUser = false),
        )
    }

    @Test
    fun userCancelReturnsCancelledAndDoesNotCallBackend(): Unit = runTest(UnconfinedTestDispatcher()) {
        val gateway = FakeGoogleTokenGateway(result = GoogleTokenResult.Failure(GoogleTokenError.Cancelled))
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(gateway = gateway, backend = backend)

        val result = repository.signInWithGoogle(activityContext)

        assertThat(result).isEqualTo(SignInResult.Failure(SignInError.Cancelled))
        assertThat(backend.signInCalls).isEqualTo(0)
        assertThat(repository.authState.value).isEqualTo(AuthState.Loading)
    }

    @Test
    fun missingPlayServicesReturnsPlayServicesUnavailable(): Unit = runTest(UnconfinedTestDispatcher()) {
        val gateway =
            FakeGoogleTokenGateway(
                result = GoogleTokenResult.Failure(GoogleTokenError.PlayServicesUnavailable),
            )
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(gateway = gateway, backend = backend)

        val result = repository.signInWithGoogle(activityContext)

        assertThat(result).isEqualTo(SignInResult.Failure(SignInError.PlayServicesUnavailable))
        assertThat(backend.signInCalls).isEqualTo(0)
    }

    @Test
    fun noGoogleAccountReturnsNoAccount(): Unit = runTest(UnconfinedTestDispatcher()) {
        val gateway =
            FakeGoogleTokenGateway(
                result = GoogleTokenResult.Failure(GoogleTokenError.NoCredential),
            )
        val repository = createRepository(gateway = gateway)

        assertThat(repository.signInWithGoogle(activityContext)).isEqualTo(
            SignInResult.Failure(SignInError.NoAccount),
        )
    }

    @Test
    fun tokenExchangeNetworkFailureReturnsNetworkFailureAndStaysSignedOut(): Unit =
        runTest(UnconfinedTestDispatcher()) {
            val backend =
                FakeAuthSessionBackend().apply {
                    signInResult = AuthBackendSignInResult.NetworkFailure
                }
            val repository = createRepository(backend = backend)
            backend.emit(AuthBackendStatus.NotAuthenticated(isSignOut = false))

            val result = repository.signInWithGoogle(activityContext)

            assertThat(result).isEqualTo(SignInResult.Failure(SignInError.NetworkFailure))
            assertThat(repository.authState.value).isEqualTo(AuthState.SignedOut)
        }

    @Test
    fun tokenExchangeRejectionReturnsTokenExchangeRejected(): Unit = runTest(UnconfinedTestDispatcher()) {
        val backend =
            FakeAuthSessionBackend().apply {
                signInResult = AuthBackendSignInResult.TokenRejected
            }
        val repository = createRepository(backend = backend)

        val result = repository.signInWithGoogle(activityContext)

        assertThat(result).isEqualTo(SignInResult.Failure(SignInError.TokenExchangeRejected))
    }

    @Test
    fun gatewayExceptionDuringSignInReturnsUnexpectedWithoutCallingBackend(): Unit =
        runTest(UnconfinedTestDispatcher()) {
            val gateway =
                FakeGoogleTokenGateway().apply {
                    exception = IllegalStateException("gateway exploded")
                }
            val backend = FakeAuthSessionBackend()
            val repository = createRepository(gateway = gateway, backend = backend)

            assertThat(repository.signInWithGoogle(activityContext)).isEqualTo(
                SignInResult.Failure(SignInError.Unexpected),
            )
            assertThat(backend.signInCalls).isEqualTo(0)
        }

    @Test
    fun invalidServerClientIdTokenErrorReturnsInvalidConfiguration(): Unit = runTest(UnconfinedTestDispatcher()) {
        val gateway =
            FakeGoogleTokenGateway(
                result = GoogleTokenResult.Failure(GoogleTokenError.InvalidServerClientId),
            )
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(gateway = gateway, backend = backend)

        assertThat(repository.signInWithGoogle(activityContext)).isEqualTo(
            SignInResult.Failure(SignInError.InvalidConfiguration),
        )
        assertThat(backend.signInCalls).isEqualTo(0)
    }

    @Test
    fun unexpectedTokenErrorReturnsUnexpected(): Unit = runTest(UnconfinedTestDispatcher()) {
        val gateway =
            FakeGoogleTokenGateway(
                result = GoogleTokenResult.Failure(GoogleTokenError.Unexpected),
            )
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(gateway = gateway, backend = backend)

        assertThat(repository.signInWithGoogle(activityContext)).isEqualTo(
            SignInResult.Failure(SignInError.Unexpected),
        )
        assertThat(backend.signInCalls).isEqualTo(0)
    }

    @Test
    fun notConfiguredBackendReturnsInvalidConfiguration(): Unit = runTest(UnconfinedTestDispatcher()) {
        val backend =
            FakeAuthSessionBackend().apply {
                signInResult = AuthBackendSignInResult.NotConfigured
            }
        val repository = createRepository(backend = backend)

        assertThat(repository.signInWithGoogle(activityContext)).isEqualTo(
            SignInResult.Failure(SignInError.InvalidConfiguration),
        )
    }

    @Test
    fun backendExceptionDuringSignInReturnsUnexpected(): Unit = runTest(UnconfinedTestDispatcher()) {
        val backend =
            FakeAuthSessionBackend().apply {
                signInException = IllegalStateException("backend exploded")
            }
        val repository = createRepository(backend = backend)

        assertThat(repository.signInWithGoogle(activityContext)).isEqualTo(
            SignInResult.Failure(SignInError.Unexpected),
        )
    }

    @Test
    fun backendCancellationDuringSignInPropagates(): Unit = runTest(UnconfinedTestDispatcher()) {
        val backend =
            FakeAuthSessionBackend().apply {
                signInException = CancellationException("cancelled")
            }
        val gateway = FakeGoogleTokenGateway()
        val repository = createRepository(gateway = gateway, backend = backend)

        var propagated = false
        try {
            repository.signInWithGoogle(activityContext)
        } catch (cancellation: CancellationException) {
            propagated = true
            assertThat(cancellation.message).isEqualTo("cancelled")
        }

        assertThat(propagated).isTrue()
    }

    @Test
    fun missingServerClientIdReturnsInvalidConfigurationWithoutCallingGateway(): Unit =
        runTest(UnconfinedTestDispatcher()) {
            val gateway = FakeGoogleTokenGateway()
            val backend = FakeAuthSessionBackend()
            val repository =
                createRepository(
                    gateway = gateway,
                    backend = backend,
                    identityConfig =
                        IdentityConfig(
                            googleServerClientId = "",
                            privacyPolicyUrl = "https://toprep.example/privacy",
                            termsUrl = "https://toprep.example/terms",
                        ),
                )

            val result = repository.signInWithGoogle(activityContext)

            assertThat(result).isEqualTo(SignInResult.Failure(SignInError.InvalidConfiguration))
            assertThat(gateway.calls).isEqualTo(0)
            assertThat(backend.signInCalls).isEqualTo(0)
        }

    @Test
    fun existingSessionRestoredFromStorageSignsInReturningUser(): Unit = runTest(UnconfinedTestDispatcher()) {
        val settings = SettingsRepository(InMemoryPreferencesDataStore())
        settings.setOnboardingCompleted(true)
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(backend = backend, settings = settings)

        backend.emit(AuthBackendStatus.Authenticated(userId = "returning-user"))

        assertThat(repository.authState.value).isEqualTo(
            AuthState.SignedIn(userId = "returning-user", isNewUser = false),
        )
    }

    @Test
    fun existingSessionStaysSignedInOfflineAcrossRestartWhenRefreshFails(): Unit = runTest(UnconfinedTestDispatcher()) {
        val dataStore = InMemoryPreferencesDataStore()
        val firstSettings = SettingsRepository(dataStore)
        val firstBackend = FakeAuthSessionBackend()
        val firstRepository = createRepository(backend = firstBackend, settings = firstSettings)
        firstRepository.signInWithGoogle(activityContext)
        firstSettings.setOnboardingCompleted(true)

        val restartedSettings = SettingsRepository(dataStore)
        val restartedBackend = FakeAuthSessionBackend()
        val restartedRepository =
            createRepository(
                backend = restartedBackend,
                settings = restartedSettings,
            )
        restartedBackend.emit(AuthBackendStatus.RefreshFailed(userId = "user-1"))

        assertThat(restartedRepository.authState.value).isEqualTo(
            AuthState.SignedIn(userId = "user-1", isNewUser = false),
        )
    }

    @Test
    fun refreshFailureWithoutUserIdFallsBackToLastKnownUser(): Unit = runTest(UnconfinedTestDispatcher()) {
        val settings = SettingsRepository(InMemoryPreferencesDataStore())
        settings.setOnboardingCompleted(true)
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(backend = backend, settings = settings)
        backend.emit(AuthBackendStatus.Authenticated(userId = "user-1"))
        assertThat(repository.authState.value).isEqualTo(
            AuthState.SignedIn(userId = "user-1", isNewUser = false),
        )

        backend.emit(AuthBackendStatus.RefreshFailed(userId = null))

        assertThat(repository.authState.value).isEqualTo(
            AuthState.SignedIn(userId = "user-1", isNewUser = false),
        )
    }

    @Test
    fun refreshFailureWithoutAnyKnownUserStaysLoading(): Unit = runTest(UnconfinedTestDispatcher()) {
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(backend = backend)

        backend.emit(AuthBackendStatus.RefreshFailed(userId = null))

        assertThat(repository.authState.value).isEqualTo(AuthState.Loading)
    }

    @Test
    fun serverRejectedRefreshSignsOutAndEmitsOneShotNotice(): Unit = runTest(UnconfinedTestDispatcher()) {
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(backend = backend)
        repository.signInWithGoogle(activityContext)
        assertThat(repository.authState.value).isInstanceOf(AuthState.SignedIn::class.java)

        repository.notices.test {
            backend.emit(AuthBackendStatus.NotAuthenticated(isSignOut = true))

            assertThat(repository.authState.value).isEqualTo(AuthState.SignedOut)
            assertThat(awaitItem()).isEqualTo(AuthNotice.SessionExpired)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun serverRejectedStoredSessionAtLaunchEmitsNotice(): Unit = runTest(UnconfinedTestDispatcher()) {
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(backend = backend)

        repository.notices.test {
            backend.emit(AuthBackendStatus.NotAuthenticated(isSignOut = true))

            assertThat(repository.authState.value).isEqualTo(AuthState.SignedOut)
            assertThat(awaitItem()).isEqualTo(AuthNotice.SessionExpired)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun explicitSignOutSignsOutWithoutNoticeAndStopsAutoRefresh(): Unit = runTest(UnconfinedTestDispatcher()) {
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(backend = backend)
        repository.signInWithGoogle(activityContext)
        assertThat(backend.isAutoRefreshRunning).isTrue()

        repository.notices.test {
            repository.signOut()

            assertThat(repository.authState.value).isEqualTo(AuthState.SignedOut)
            assertThat(backend.signOutCalls).isEqualTo(1)
            assertThat(backend.isAutoRefreshRunning).isFalse()
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun explicitSignOutClearsOnboardingAndRepStyleSoNextSignInShowsOnboarding(): Unit =
        runTest(UnconfinedTestDispatcher()) {
            val settings = SettingsRepository(InMemoryPreferencesDataStore())
            val deviceId = settings.deviceId()
            settings.setDefaultRepStyle(RepStyle.ENDURANCE)
            settings.setOnboardingCompleted(true)
            val backend = FakeAuthSessionBackend()
            val repository = createRepository(backend = backend, settings = settings)

            repository.signInWithGoogle(activityContext)
            assertThat(repository.authState.value).isEqualTo(
                AuthState.SignedIn(userId = "user-1", isNewUser = false),
            )

            repository.signOut()

            assertThat(repository.authState.value).isEqualTo(AuthState.SignedOut)
            assertThat(settings.onboardingCompleted()).isFalse()
            assertThat(settings.defaultRepStyle()).isEqualTo(RepStyle.HYPERTROPHY)
            assertThat(settings.deviceId()).isEqualTo(deviceId)

            repository.signInWithGoogle(activityContext)

            assertThat(repository.authState.value).isEqualTo(
                AuthState.SignedIn(userId = "user-1", isNewUser = true),
            )
        }

    @Test
    fun serverRejectedRefreshDoesNotEmitTransientNewUserSignedInState(): Unit = runTest(UnconfinedTestDispatcher()) {
        val settings = SettingsRepository(InMemoryPreferencesDataStore())
        settings.setOnboardingCompleted(true)
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(backend = backend, settings = settings)

        repository.authState.test {
            assertThat(awaitItem()).isEqualTo(AuthState.Loading)
            backend.emit(AuthBackendStatus.Authenticated(userId = "user-1"))
            assertThat(awaitItem()).isEqualTo(
                AuthState.SignedIn(userId = "user-1", isNewUser = false),
            )
            backend.emit(AuthBackendStatus.NotAuthenticated(isSignOut = true))
            assertThat(awaitItem()).isEqualTo(AuthState.SignedOut)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun serverRejectedRefreshSurvivesSettingsResetFailureAndStillNotifies(): Unit =
        runTest(UnconfinedTestDispatcher()) {
            val dataStore = ToggleWritePreferencesDataStore()
            val settings = SettingsRepository(dataStore)
            settings.setOnboardingCompleted(true)
            dataStore.failWrites = true
            val backend = FakeAuthSessionBackend()
            val repository = createRepository(backend = backend, settings = settings)
            backend.emit(AuthBackendStatus.Authenticated(userId = "user-1"))
            assertThat(repository.authState.value).isEqualTo(
                AuthState.SignedIn(userId = "user-1", isNewUser = false),
            )

            backend.emit(AuthBackendStatus.NotAuthenticated(isSignOut = true))

            assertThat(repository.authState.value).isEqualTo(AuthState.SignedOut)
            assertThat(repository.notices.first()).isEqualTo(AuthNotice.SessionExpired)
            backend.emit(AuthBackendStatus.Authenticated(userId = "user-2"))
            assertThat(repository.authState.value).isEqualTo(
                AuthState.SignedIn(userId = "user-2", isNewUser = false),
            )
        }

    @Test
    fun explicitSignOutCompletesWhenSettingsResetFails(): Unit = runTest(UnconfinedTestDispatcher()) {
        val dataStore = ToggleWritePreferencesDataStore()
        val settings = SettingsRepository(dataStore)
        settings.setOnboardingCompleted(true)
        dataStore.failWrites = true
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(backend = backend, settings = settings)
        repository.signInWithGoogle(activityContext)
        assertThat(repository.authState.value).isEqualTo(
            AuthState.SignedIn(userId = "user-1", isNewUser = false),
        )

        repository.signOut()

        assertThat(repository.authState.value).isEqualTo(AuthState.SignedOut)
        assertThat(backend.signOutCalls).isEqualTo(1)
        repository.signInWithGoogle(activityContext)
        assertThat(repository.authState.value).isEqualTo(
            AuthState.SignedIn(userId = "user-1", isNewUser = false),
        )
    }

    @Test
    fun signedOutColdStartWithoutPendingResetPreservesStoredUserSettings(): Unit = runTest(UnconfinedTestDispatcher()) {
        val settings = SettingsRepository(InMemoryPreferencesDataStore())
        val watermark = Instant.parse("2026-12-20T00:00:00Z")
        settings.setDefaultRepStyle(RepStyle.ENDURANCE)
        settings.setOnboardingCompleted(true)
        settings.setWatermark(AggregateKind.ROUTINES, watermark)
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(backend = backend, settings = settings)

        backend.emit(AuthBackendStatus.NotAuthenticated(isSignOut = false))

        assertThat(repository.authState.value).isEqualTo(AuthState.SignedOut)
        assertThat(settings.onboardingCompleted()).isTrue()
        assertThat(settings.defaultRepStyle()).isEqualTo(RepStyle.ENDURANCE)
        assertThat(settings.watermark(AggregateKind.ROUTINES)).isEqualTo(watermark)
    }

    @Test
    fun failedSettingsResetRetriesOnLaterSignedOutInitialization(): Unit = runTest(UnconfinedTestDispatcher()) {
        val dataStore = ToggleWritePreferencesDataStore()
        val settings = SettingsRepository(dataStore)
        settings.setDefaultRepStyle(RepStyle.ENDURANCE)
        settings.setOnboardingCompleted(true)
        dataStore.failResetWrites = true
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(backend = backend, settings = settings)
        repository.signInWithGoogle(activityContext)

        repository.signOut()

        assertThat(repository.authState.value).isEqualTo(AuthState.SignedOut)
        assertThat(settings.onboardingCompleted()).isTrue()
        assertThat(settings.defaultRepStyle()).isEqualTo(RepStyle.ENDURANCE)
        assertThat(settings.userSettingsResetPending()).isTrue()

        dataStore.failResetWrites = false
        val restartedSettings = SettingsRepository(dataStore)
        val restartedBackend = FakeAuthSessionBackend()
        val restartedRepository = createRepository(backend = restartedBackend, settings = restartedSettings)
        restartedBackend.emit(AuthBackendStatus.NotAuthenticated(isSignOut = false))

        assertThat(settings.onboardingCompleted()).isFalse()
        assertThat(settings.defaultRepStyle()).isEqualTo(RepStyle.HYPERTROPHY)
        assertThat(settings.userSettingsResetPending()).isFalse()
        restartedRepository.signInWithGoogle(activityContext)
        assertThat(restartedRepository.authState.value).isEqualTo(
            AuthState.SignedIn(userId = "user-1", isNewUser = true),
        )
    }

    @Test
    fun failedSettingsResetRetriesOnNextSignOut(): Unit = runTest(UnconfinedTestDispatcher()) {
        val dataStore = ToggleWritePreferencesDataStore()
        val settings = SettingsRepository(dataStore)
        settings.setDefaultRepStyle(RepStyle.ENDURANCE)
        settings.setOnboardingCompleted(true)
        dataStore.failResetWrites = true
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(backend = backend, settings = settings)
        repository.signInWithGoogle(activityContext)

        repository.signOut()

        assertThat(settings.onboardingCompleted()).isTrue()
        assertThat(settings.defaultRepStyle()).isEqualTo(RepStyle.ENDURANCE)

        dataStore.failResetWrites = false
        repository.signOut()

        assertThat(settings.onboardingCompleted()).isFalse()
        assertThat(settings.defaultRepStyle()).isEqualTo(RepStyle.HYPERTROPHY)
        assertThat(settings.userSettingsResetPending()).isFalse()
    }

    @Test
    fun pendingResetReadFailureDoesNotCancelBackendStatusCollector(): Unit = runTest(UnconfinedTestDispatcher()) {
        val dataStore = ThrowingReadPreferencesDataStore()
        val settings = SettingsRepository(dataStore)
        settings.setOnboardingCompleted(true)
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(backend = backend, settings = settings)
        backend.emit(AuthBackendStatus.Authenticated(userId = "user-1"))
        assertThat(repository.authState.value).isEqualTo(
            AuthState.SignedIn(userId = "user-1", isNewUser = false),
        )

        dataStore.failReads = true
        backend.emit(AuthBackendStatus.NotAuthenticated(isSignOut = false))

        assertThat(repository.authState.value).isEqualTo(AuthState.SignedOut)
        dataStore.failReads = false
        assertThat(settings.onboardingCompleted()).isTrue()
        backend.emit(AuthBackendStatus.Authenticated(userId = "user-2"))

        assertThat(repository.authState.value).isEqualTo(
            AuthState.SignedIn(userId = "user-2", isNewUser = false),
        )
    }

    @Test
    fun successfulSignInClearsPendingResetMarkerWithoutWipingSettings(): Unit = runTest(UnconfinedTestDispatcher()) {
        val dataStore = ToggleWritePreferencesDataStore()
        val settings = SettingsRepository(dataStore)
        settings.setDefaultRepStyle(RepStyle.ENDURANCE)
        settings.setOnboardingCompleted(true)
        dataStore.failResetWrites = true
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(backend = backend, settings = settings)
        repository.signInWithGoogle(activityContext)
        repository.signOut()
        assertThat(settings.userSettingsResetPending()).isTrue()

        dataStore.failResetWrites = false
        repository.signInWithGoogle(activityContext)

        assertThat(settings.userSettingsResetPending()).isFalse()
        assertThat(settings.onboardingCompleted()).isTrue()
        assertThat(settings.defaultRepStyle()).isEqualTo(RepStyle.ENDURANCE)
    }

    @Test
    fun serverRejectedRefreshClearsOnboardingAndRepStyle(): Unit = runTest(UnconfinedTestDispatcher()) {
        val settings = SettingsRepository(InMemoryPreferencesDataStore())
        settings.setDefaultRepStyle(RepStyle.ENDURANCE)
        settings.setOnboardingCompleted(true)
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(backend = backend, settings = settings)
        backend.emit(AuthBackendStatus.Authenticated(userId = "user-1"))
        assertThat(repository.authState.value).isEqualTo(
            AuthState.SignedIn(userId = "user-1", isNewUser = false),
        )

        backend.emit(AuthBackendStatus.NotAuthenticated(isSignOut = true))

        assertThat(repository.authState.value).isEqualTo(AuthState.SignedOut)
        assertThat(settings.onboardingCompleted()).isFalse()
        assertThat(settings.defaultRepStyle()).isEqualTo(RepStyle.HYPERTROPHY)
    }

    @Test
    fun signOutFallsBackToClearingLocalSessionWhenRemoteSignOutFails(): Unit = runTest(UnconfinedTestDispatcher()) {
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(backend = backend)
        repository.signInWithGoogle(activityContext)
        backend.signOutException = IllegalStateException("offline")

        repository.notices.test {
            repository.signOut()

            assertThat(repository.authState.value).isEqualTo(AuthState.SignedOut)
            assertThat(backend.clearSessionCalls).isEqualTo(1)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun signOutWhileAlreadySignedOutStopsAutoRefreshWithoutNotice(): Unit = runTest(UnconfinedTestDispatcher()) {
        val backend = FakeAuthSessionBackend().apply { isAutoRefreshRunning = true }
        val repository = createRepository(backend = backend)
        backend.emit(AuthBackendStatus.NotAuthenticated(isSignOut = false))
        val stopCallsBeforeSignOut = backend.stopAutoRefreshCalls

        repository.notices.test {
            repository.signOut()

            assertThat(backend.stopAutoRefreshCalls).isGreaterThan(stopCallsBeforeSignOut)
            assertThat(backend.isAutoRefreshRunning).isFalse()
            assertThat(repository.authState.value).isEqualTo(AuthState.SignedOut)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun autoRefreshIsSuspendedWhileSignedOut(): Unit = runTest(UnconfinedTestDispatcher()) {
        val backend = FakeAuthSessionBackend().apply { isAutoRefreshRunning = true }
        val repository = createRepository(backend = backend)

        backend.emit(AuthBackendStatus.NotAuthenticated(isSignOut = false))

        assertThat(backend.stopAutoRefreshCalls).isAtLeast(1)
        assertThat(backend.isAutoRefreshRunning).isFalse()
        assertThat(repository.authState.value).isEqualTo(AuthState.SignedOut)

        repository.signInWithGoogle(activityContext)
        assertThat(backend.isAutoRefreshRunning).isTrue()

        backend.emit(AuthBackendStatus.NotAuthenticated(isSignOut = true))

        assertThat(backend.stopAutoRefreshCalls).isAtLeast(2)
        assertThat(backend.isAutoRefreshRunning).isFalse()
    }

    @Test
    fun explicitSignOutSuppressesExpiredNoticeWithConcurrentCollectors(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val backend =
                FakeAuthSessionBackend().apply {
                    emit(AuthBackendStatus.Authenticated(userId = "user-1"))
                }
            val repository =
                SupabaseAuthRepository(
                    googleTokenGateway = FakeGoogleTokenGateway(),
                    authSessionBackend = backend,
                    settingsRepository = SettingsRepository(InMemoryPreferencesDataStore()),
                    identityConfig =
                        IdentityConfig(
                            googleServerClientId = TEST_SERVER_CLIENT_ID,
                            privacyPolicyUrl = "https://toprep.example/privacy",
                            termsUrl = "https://toprep.example/terms",
                        ),
                    scope = scope,
                )
            withTimeout(5_000) {
                repository.authState.first { state -> state is AuthState.SignedIn }
            }
            val stopEntered = CompletableDeferred<Unit>()
            val releaseStop = CompletableDeferred<Unit>()
            backend.onStopAutoRefresh = {
                stopEntered.complete(Unit)
                runBlocking { releaseStop.await() }
            }

            val signOutJob = launch(Dispatchers.Default) { repository.signOut() }
            try {
                withTimeout(5_000) { stopEntered.await() }
                withTimeout(5_000) { signOutJob.join() }
            } finally {
                releaseStop.complete(Unit)
            }

            assertThat(withTimeoutOrNull(200) { repository.notices.first() }).isNull()
            assertThat(repository.authState.value).isEqualTo(AuthState.SignedOut)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun tokenAndNonceNeverAppearInAuthStateResultOrNotice(): Unit = runTest(UnconfinedTestDispatcher()) {
        val gateway =
            FakeGoogleTokenGateway(
                result =
                    GoogleTokenResult.Success(
                        GoogleIdToken(idToken = TEST_ID_TOKEN, rawNonce = TEST_RAW_NONCE),
                    ),
            )
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(gateway = gateway, backend = backend)

        val result = repository.signInWithGoogle(activityContext)
        val state = repository.authState.value.toString()
        backend.emit(AuthBackendStatus.NotAuthenticated(isSignOut = true))
        val notice = repository.notices.first()

        assertThat(backend.lastIdToken).isEqualTo(TEST_ID_TOKEN)
        assertThat(backend.lastRawNonce).isEqualTo(TEST_RAW_NONCE)
        assertThat(result.toString()).doesNotContain(TEST_ID_TOKEN)
        assertThat(result.toString()).doesNotContain(TEST_RAW_NONCE)
        assertThat(state).doesNotContain(TEST_ID_TOKEN)
        assertThat(state).doesNotContain(TEST_RAW_NONCE)
        assertThat(notice.toString()).doesNotContain(TEST_ID_TOKEN)
        assertThat(notice.toString()).doesNotContain(TEST_RAW_NONCE)
    }

    @Test
    fun noticesFlowYieldsBufferedRejectionNoticeToLaterSubscriber(): Unit = runTest(UnconfinedTestDispatcher()) {
        val backend = FakeAuthSessionBackend()
        val repository = createRepository(backend = backend)
        repository.signInWithGoogle(activityContext)
        backend.emit(AuthBackendStatus.NotAuthenticated(isSignOut = true))

        assertThat(repository.notices.first()).isEqualTo(AuthNotice.SessionExpired)
    }

    private fun TestScope.createRepository(
        gateway: FakeGoogleTokenGateway = FakeGoogleTokenGateway(),
        backend: FakeAuthSessionBackend = FakeAuthSessionBackend(),
        settings: SettingsRepository = SettingsRepository(InMemoryPreferencesDataStore()),
        identityConfig: IdentityConfig =
            IdentityConfig(
                googleServerClientId = TEST_SERVER_CLIENT_ID,
                privacyPolicyUrl = "https://toprep.example/privacy",
                termsUrl = "https://toprep.example/terms",
            ),
    ): SupabaseAuthRepository = SupabaseAuthRepository(
        googleTokenGateway = gateway,
        authSessionBackend = backend,
        settingsRepository = settings,
        identityConfig = identityConfig,
        scope = backgroundScope,
    )

    private class FakeGoogleTokenGateway(
        var result: GoogleTokenResult =
            GoogleTokenResult.Success(
                GoogleIdToken(idToken = TEST_ID_TOKEN, rawNonce = TEST_RAW_NONCE),
            ),
    ) : GoogleTokenGateway {
        var calls: Int = 0
        var lastServerClientId: String? = null
        var lastContext: Activity? = null
        var exception: Exception? = null

        override suspend fun getIdToken(
            serverClientId: String,
            activityContext: Activity,
        ): GoogleTokenResult {
            calls += 1
            lastServerClientId = serverClientId
            lastContext = activityContext
            exception?.let { throw it }
            return result
        }
    }

    private class FakeAuthSessionBackend : AuthSessionBackend {
        private val statuses = MutableStateFlow<AuthBackendStatus>(AuthBackendStatus.Initializing)
        override val status: Flow<AuthBackendStatus> = statuses
        override var isAutoRefreshRunning: Boolean = false
        var stopAutoRefreshCalls: Int = 0
        var signInCalls: Int = 0
        var lastIdToken: String? = null
        var lastRawNonce: String? = null
        var signInResult: AuthBackendSignInResult = AuthBackendSignInResult.Success
        var signInException: Exception? = null
        var signOutCalls: Int = 0
        var clearSessionCalls: Int = 0
        var signOutException: Exception? = null
        var onStopAutoRefresh: (() -> Unit)? = null

        fun emit(status: AuthBackendStatus) {
            statuses.value = status
        }

        override suspend fun signInWithGoogle(
            idToken: String,
            rawNonce: String,
        ): AuthBackendSignInResult {
            signInCalls += 1
            lastIdToken = idToken
            lastRawNonce = rawNonce
            signInException?.let { throw it }
            val result = signInResult
            if (result == AuthBackendSignInResult.Success) {
                statuses.value = AuthBackendStatus.Authenticated(userId = "user-1")
                isAutoRefreshRunning = true
            }
            return result
        }

        override suspend fun signOut() {
            signOutCalls += 1
            signOutException?.let { throw it }
            statuses.value = AuthBackendStatus.NotAuthenticated(isSignOut = true)
            isAutoRefreshRunning = false
        }

        override suspend fun clearSession() {
            clearSessionCalls += 1
            statuses.value = AuthBackendStatus.NotAuthenticated(isSignOut = true)
            isAutoRefreshRunning = false
        }

        override fun stopAutoRefresh() {
            stopAutoRefreshCalls += 1
            isAutoRefreshRunning = false
            onStopAutoRefresh?.invoke()
        }
    }

    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow<Preferences>(emptyPreferences())
        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }

    private class ToggleWritePreferencesDataStore : DataStore<Preferences> {
        var failWrites: Boolean = false
        var failResetWrites: Boolean = false
        private val state = MutableStateFlow<Preferences>(emptyPreferences())
        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            if (failWrites) {
                throw IOException("write failed")
            }
            val before = state.value
            val updated = transform(before)
            if (failResetWrites && removesKey(before, updated)) {
                throw IOException("write failed")
            }
            state.value = updated
            return updated
        }

        private fun removesKey(
            before: Preferences,
            after: Preferences,
        ): Boolean = before.asMap().keys.any { key -> key !in after.asMap().keys }
    }

    private class ThrowingReadPreferencesDataStore : DataStore<Preferences> {
        var failReads: Boolean = false
        private val state = MutableStateFlow<Preferences>(emptyPreferences())
        override val data: Flow<Preferences> =
            flow {
                if (failReads) {
                    throw IOException("read failed")
                }
                emitAll(state)
            }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }

    private companion object {
        const val TEST_SERVER_CLIENT_ID = "server-client-id"
        const val TEST_ID_TOKEN = "test-google-id-token-secret"
        const val TEST_RAW_NONCE = "test-raw-nonce-secret"
    }
}
