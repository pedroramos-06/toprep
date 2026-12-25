package app.toprep.core.auth

import app.toprep.data.local.UserDataCleaner
import app.toprep.data.sync.SyncCancellation
import app.toprep.data.sync.SyncTrigger
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class AuthSessionCoordinatorTest {
    @Test
    fun signedOutAppStartEnqueuesNothingAndCancelsPendingSync(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.SignedOut)
        val trigger = RecordingSyncTrigger()
        val cleaner = RecordingUserDataCleaner()
        val store = RecordingLastSignedInUserStore()
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
                lastSignedInUserStore = store,
            )

        coordinator.start()
        runCurrent()

        assertThat(trigger.appStartCalls).isEqualTo(1)
        assertThat(trigger.enqueueCalls).isEqualTo(0)
        assertThat(trigger.signedOutCalls).isEqualTo(1)
        assertThat(cleaner.calls).isEqualTo(0)
        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedOut)
    }

    @Test
    fun restoredSessionStartEnqueuesOnlyAfterSignedIn(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.Loading)
        val trigger = RecordingSyncTrigger()
        val cleaner = RecordingUserDataCleaner()
        val store = RecordingLastSignedInUserStore()
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
                lastSignedInUserStore = store,
            )

        coordinator.start()
        coordinator.start()
        runCurrent()

        assertThat(coordinator.authState.value).isEqualTo(AuthState.Loading)
        assertThat(trigger.appStartCalls).isEqualTo(1)
        assertThat(trigger.enqueueCalls).isEqualTo(0)

        source.value = AuthState.SignedIn(userId = USER_A, isNewUser = false)
        runCurrent()

        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedIn(userId = USER_A, isNewUser = false))
        assertThat(trigger.enqueueCalls).isEqualTo(1)
        assertThat(trigger.signedInCalls).isEqualTo(1)
        assertThat(cleaner.calls).isEqualTo(0)
        assertThat(store.lastUserId).isEqualTo(USER_A)
        assertThat(store.writeCalls).isEqualTo(1)
    }

    @Test
    fun signInEnqueuesOncePerSessionAcrossSignedInEmissions(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.Loading)
        val trigger = RecordingSyncTrigger()
        val cleaner = RecordingUserDataCleaner()
        val store = RecordingLastSignedInUserStore()
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
                lastSignedInUserStore = store,
            )
        coordinator.start()
        runCurrent()

        source.value = AuthState.SignedIn(userId = USER_A, isNewUser = true)
        runCurrent()
        source.value = AuthState.SignedIn(userId = USER_A, isNewUser = false)
        runCurrent()

        assertThat(trigger.enqueueCalls).isEqualTo(1)
        assertThat(trigger.signedInCalls).isEqualTo(1)
        assertThat(cleaner.calls).isEqualTo(0)
        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedIn(userId = USER_A, isNewUser = false))
        assertThat(store.lastUserId).isEqualTo(USER_A)
        assertThat(store.writeCalls).isEqualTo(1)
    }

    @Test
    fun signOutCancelsSyncAndNextSignInEnqueuesAgain(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.SignedIn(userId = USER_A, isNewUser = false))
        val trigger = RecordingSyncTrigger()
        val cleaner = RecordingUserDataCleaner()
        val store = RecordingLastSignedInUserStore()
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
                lastSignedInUserStore = store,
            )
        coordinator.start()
        runCurrent()
        assertThat(trigger.appStartCalls).isEqualTo(0)
        assertThat(trigger.signedInCalls).isEqualTo(1)
        assertThat(trigger.enqueueCalls).isEqualTo(1)

        source.value = AuthState.SignedOut
        runCurrent()

        assertThat(trigger.signedOutCalls).isEqualTo(1)
        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedOut)

        source.value = AuthState.SignedIn(userId = USER_A, isNewUser = false)
        runCurrent()

        assertThat(trigger.enqueueCalls).isEqualTo(2)
        assertThat(trigger.signedInCalls).isEqualTo(2)
        assertThat(cleaner.calls).isEqualTo(0)
    }

    @Test
    fun sameUserRestartKeepsLocalData(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.SignedIn(userId = USER_A, isNewUser = false))
        val trigger = RecordingSyncTrigger()
        val cleaner = RecordingUserDataCleaner()
        val store = RecordingLastSignedInUserStore(lastUserId = USER_A)
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
                lastSignedInUserStore = store,
            )

        coordinator.start()
        runCurrent()

        assertThat(cleaner.calls).isEqualTo(0)
        assertThat(trigger.appStartCalls).isEqualTo(0)
        assertThat(trigger.signedInCalls).isEqualTo(1)
        assertThat(trigger.enqueueCalls).isEqualTo(1)
        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedIn(userId = USER_A, isNewUser = false))
        assertThat(store.readCalls).isEqualTo(1)
        assertThat(store.writeCalls).isEqualTo(0)
    }

    @Test
    fun differentUserAfterSignOutClearsLocalDataBeforeDeliveringSignedIn(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.SignedIn(userId = USER_A, isNewUser = false))
        val events = mutableListOf<String>()
        val gate = CompletableDeferred<Unit>()
        val trigger = RecordingSyncTrigger(events)
        val cleaner = RecordingUserDataCleaner(events, gate)
        val store = RecordingLastSignedInUserStore()
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
                lastSignedInUserStore = store,
            )
        coordinator.start()
        runCurrent()
        source.value = AuthState.SignedOut
        runCurrent()
        events.clear()

        source.value = AuthState.SignedIn(userId = USER_B, isNewUser = false)
        runCurrent()

        assertThat(cleaner.calls).isEqualTo(1)
        assertThat(coordinator.authState.value).isEqualTo(AuthState.Loading)
        assertThat(events).containsExactly("clear")
        assertThat(trigger.enqueueCalls).isEqualTo(1)

        gate.complete(Unit)
        runCurrent()

        assertThat(events).containsExactly("clear", "signedIn").inOrder()
        assertThat(trigger.enqueueCalls).isEqualTo(2)
        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedIn(userId = USER_B, isNewUser = false))
    }

    @Test
    fun differentUserDirectSwitchClearsLocalDataBeforeDeliveringSignedIn(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.SignedIn(userId = USER_A, isNewUser = false))
        val gate = CompletableDeferred<Unit>()
        val trigger = RecordingSyncTrigger()
        val cleaner = RecordingUserDataCleaner(gate = gate)
        val store = RecordingLastSignedInUserStore()
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
                lastSignedInUserStore = store,
            )
        coordinator.start()
        runCurrent()

        source.value = AuthState.SignedIn(userId = USER_B, isNewUser = false)
        runCurrent()

        assertThat(cleaner.calls).isEqualTo(1)
        assertThat(coordinator.authState.value).isEqualTo(AuthState.Loading)
        assertThat(trigger.enqueueCalls).isEqualTo(1)

        gate.complete(Unit)
        runCurrent()

        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedIn(userId = USER_B, isNewUser = false))
        assertThat(trigger.enqueueCalls).isEqualTo(2)
        assertThat(store.lastUserId).isEqualTo(USER_B)
    }

    @Test
    fun clearFailureKeepsCollectorAliveAtLoadingAndRetriesOnNextSignedInEmission(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.Loading)
        val events = mutableListOf<String>()
        val trigger = RecordingSyncTrigger(events)
        val cleaner = RecordingUserDataCleaner(events, failuresRemaining = 1)
        val store = RecordingLastSignedInUserStore()
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
                lastSignedInUserStore = store,
            )
        coordinator.start()
        runCurrent()
        source.value = AuthState.SignedIn(userId = USER_A, isNewUser = false)
        runCurrent()
        source.value = AuthState.SignedOut
        runCurrent()
        events.clear()

        source.value = AuthState.SignedIn(userId = USER_B, isNewUser = false)
        runCurrent()

        assertThat(cleaner.calls).isEqualTo(1)
        assertThat(coordinator.authState.value).isEqualTo(AuthState.Loading)
        assertThat(store.lastUserId).isEqualTo(USER_A)
        assertThat(store.writeCalls).isEqualTo(1)
        assertThat(trigger.enqueueCalls).isEqualTo(1)

        source.value = AuthState.SignedIn(userId = USER_B, isNewUser = true)
        runCurrent()

        assertThat(cleaner.calls).isEqualTo(2)
        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedIn(userId = USER_B, isNewUser = true))
        assertThat(store.lastUserId).isEqualTo(USER_B)
        assertThat(store.writeCalls).isEqualTo(2)
        assertThat(trigger.enqueueCalls).isEqualTo(2)
        assertThat(trigger.signedInCalls).isEqualTo(2)

        source.value = AuthState.SignedOut
        runCurrent()

        assertThat(trigger.signedOutCalls).isEqualTo(2)
        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedOut)
    }

    @Test
    fun coldStartRestoredDifferentUserClearsPersistedPreviousUserDataBeforeSignedIn(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.Loading)
        val events = mutableListOf<String>()
        val gate = CompletableDeferred<Unit>()
        val trigger = RecordingSyncTrigger(events)
        val cleaner = RecordingUserDataCleaner(events, gate)
        val store = RecordingLastSignedInUserStore(lastUserId = USER_A)
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
                lastSignedInUserStore = store,
            )
        coordinator.start()
        runCurrent()
        source.value = AuthState.SignedOut
        runCurrent()
        events.clear()

        source.value = AuthState.SignedIn(userId = USER_B, isNewUser = false)
        runCurrent()

        assertThat(cleaner.calls).isEqualTo(1)
        assertThat(coordinator.authState.value).isEqualTo(AuthState.Loading)
        assertThat(events).containsExactly("clear")
        assertThat(store.lastUserId).isEqualTo(USER_A)

        gate.complete(Unit)
        runCurrent()

        assertThat(events).containsExactly("clear", "signedIn").inOrder()
        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedIn(userId = USER_B, isNewUser = false))
        assertThat(store.lastUserId).isEqualTo(USER_B)
        assertThat(store.writeCalls).isEqualTo(1)
    }

    @Test
    fun signedInHookFailureKeepsSignedInAndRetriesEnqueueOnNextEmission(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.Loading)
        val trigger = RecordingSyncTrigger(signedInFailures = 1)
        val cleaner = RecordingUserDataCleaner()
        val store = RecordingLastSignedInUserStore()
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
                lastSignedInUserStore = store,
            )
        coordinator.start()
        runCurrent()

        source.value = AuthState.SignedIn(userId = USER_A, isNewUser = false)
        runCurrent()

        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedIn(userId = USER_A, isNewUser = false))
        assertThat(trigger.signedInCalls).isEqualTo(1)
        assertThat(trigger.enqueueCalls).isEqualTo(0)

        source.value = AuthState.SignedIn(userId = USER_A, isNewUser = true)
        runCurrent()

        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedIn(userId = USER_A, isNewUser = true))
        assertThat(trigger.signedInCalls).isEqualTo(2)
        assertThat(trigger.enqueueCalls).isEqualTo(1)
        assertThat(cleaner.calls).isEqualTo(0)
        assertThat(store.writeCalls).isEqualTo(1)
    }

    @Test
    fun signedInHookFailureRetriesEnqueueWithoutNewAuthEmission(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.Loading)
        val trigger = RecordingSyncTrigger(signedInFailures = 1)
        val cleaner = RecordingUserDataCleaner()
        val store = RecordingLastSignedInUserStore()
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
                lastSignedInUserStore = store,
            )
        coordinator.start()
        runCurrent()

        source.value = AuthState.SignedIn(userId = USER_A, isNewUser = false)
        runCurrent()

        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedIn(userId = USER_A, isNewUser = false))
        assertThat(trigger.signedInCalls).isEqualTo(1)
        assertThat(trigger.enqueueCalls).isEqualTo(0)

        advanceTimeBy(AuthSessionCoordinator.ENQUEUE_RETRY_DELAY_MILLIS)
        runCurrent()

        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedIn(userId = USER_A, isNewUser = false))
        assertThat(trigger.signedInCalls).isEqualTo(2)
        assertThat(trigger.enqueueCalls).isEqualTo(1)
        assertThat(cleaner.calls).isEqualTo(0)
        assertThat(store.writeCalls).isEqualTo(1)
    }

    @Test
    fun signOutCancelsPendingEnqueueRetry(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.Loading)
        val trigger = RecordingSyncTrigger(signedInFailures = 1)
        val cleaner = RecordingUserDataCleaner()
        val store = RecordingLastSignedInUserStore()
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
                lastSignedInUserStore = store,
            )
        coordinator.start()
        runCurrent()
        source.value = AuthState.SignedIn(userId = USER_A, isNewUser = false)
        runCurrent()
        assertThat(trigger.signedInCalls).isEqualTo(1)
        assertThat(trigger.enqueueCalls).isEqualTo(0)

        source.value = AuthState.SignedOut
        runCurrent()

        assertThat(trigger.signedOutCalls).isEqualTo(1)
        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedOut)

        advanceTimeBy(AuthSessionCoordinator.ENQUEUE_RETRY_DELAY_MILLIS)
        runCurrent()

        assertThat(trigger.signedInCalls).isEqualTo(1)
        assertThat(trigger.enqueueCalls).isEqualTo(0)
        assertThat(trigger.signedOutCalls).isEqualTo(1)
        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedOut)

        source.value = AuthState.SignedIn(userId = USER_A, isNewUser = false)
        runCurrent()

        assertThat(trigger.signedInCalls).isEqualTo(2)
        assertThat(trigger.enqueueCalls).isEqualTo(1)
    }

    @Test
    fun userSwitchInvalidatesPendingEnqueueRetryForPreviousUser(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.Loading)
        val trigger = RecordingSyncTrigger(signedInFailures = 1)
        val cleaner = RecordingUserDataCleaner()
        val store = RecordingLastSignedInUserStore()
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
                lastSignedInUserStore = store,
            )
        coordinator.start()
        runCurrent()
        source.value = AuthState.SignedIn(userId = USER_A, isNewUser = false)
        runCurrent()
        assertThat(trigger.signedInCalls).isEqualTo(1)
        assertThat(trigger.enqueueCalls).isEqualTo(0)

        source.value = AuthState.SignedIn(userId = USER_B, isNewUser = false)
        runCurrent()
        advanceTimeBy(AuthSessionCoordinator.ENQUEUE_RETRY_DELAY_MILLIS)
        runCurrent()

        assertThat(cleaner.calls).isEqualTo(1)
        assertThat(trigger.signedInCalls).isEqualTo(2)
        assertThat(trigger.enqueueCalls).isEqualTo(1)
        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedIn(userId = USER_B, isNewUser = false))
        assertThat(store.lastUserId).isEqualTo(USER_B)
    }

    @Test
    fun signedInHookFailureStopsRetryingAfterBoundedAttempts(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.Loading)
        val trigger = RecordingSyncTrigger(signedInFailures = 10)
        val cleaner = RecordingUserDataCleaner()
        val store = RecordingLastSignedInUserStore()
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
                lastSignedInUserStore = store,
            )
        coordinator.start()
        runCurrent()
        source.value = AuthState.SignedIn(userId = USER_A, isNewUser = false)
        runCurrent()

        advanceTimeBy(AuthSessionCoordinator.ENQUEUE_RETRY_DELAY_MILLIS)
        runCurrent()
        assertThat(trigger.signedInCalls).isEqualTo(2)

        advanceTimeBy(AuthSessionCoordinator.ENQUEUE_RETRY_DELAY_MILLIS)
        runCurrent()
        assertThat(trigger.signedInCalls).isEqualTo(AuthSessionCoordinator.MAX_ENQUEUE_ATTEMPTS)

        advanceTimeBy(AuthSessionCoordinator.ENQUEUE_RETRY_DELAY_MILLIS)
        runCurrent()
        assertThat(trigger.signedInCalls).isEqualTo(AuthSessionCoordinator.MAX_ENQUEUE_ATTEMPTS)
        assertThat(trigger.enqueueCalls).isEqualTo(0)
        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedIn(userId = USER_A, isNewUser = false))
    }

    @Test
    fun loadingHookFailureKeepsLoadingAndCollectorAlive(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.Loading)
        val trigger = RecordingSyncTrigger(appStartFailures = 1)
        val cleaner = RecordingUserDataCleaner()
        val store = RecordingLastSignedInUserStore()
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
                lastSignedInUserStore = store,
            )
        coordinator.start()
        runCurrent()

        assertThat(coordinator.authState.value).isEqualTo(AuthState.Loading)
        assertThat(trigger.appStartCalls).isEqualTo(1)
        assertThat(trigger.enqueueCalls).isEqualTo(0)

        source.value = AuthState.SignedIn(userId = USER_A, isNewUser = false)
        runCurrent()

        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedIn(userId = USER_A, isNewUser = false))
        assertThat(trigger.enqueueCalls).isEqualTo(1)
        assertThat(trigger.signedInCalls).isEqualTo(1)
    }

    @Test
    fun signedOutHookFailureKeepsSignedOutAndCollectorAlive(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.SignedOut)
        val trigger = RecordingSyncTrigger(signedOutFailures = 1)
        val cleaner = RecordingUserDataCleaner()
        val store = RecordingLastSignedInUserStore()
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
                lastSignedInUserStore = store,
            )
        coordinator.start()
        runCurrent()

        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedOut)
        assertThat(trigger.signedOutCalls).isEqualTo(1)

        source.value = AuthState.SignedIn(userId = USER_A, isNewUser = false)
        runCurrent()

        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedIn(userId = USER_A, isNewUser = false))
        assertThat(trigger.enqueueCalls).isEqualTo(1)

        source.value = AuthState.SignedOut
        runCurrent()

        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedOut)
        assertThat(trigger.signedOutCalls).isEqualTo(2)
    }

    @Test
    fun storeReadFailureKeepsLoadingAndRetriesOnNextSignedInEmission(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.Loading)
        val trigger = RecordingSyncTrigger()
        val cleaner = RecordingUserDataCleaner()
        val store = RecordingLastSignedInUserStore(readFailuresRemaining = 1)
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
                lastSignedInUserStore = store,
            )
        coordinator.start()
        runCurrent()

        source.value = AuthState.SignedIn(userId = USER_A, isNewUser = false)
        runCurrent()

        assertThat(coordinator.authState.value).isEqualTo(AuthState.Loading)
        assertThat(store.readCalls).isEqualTo(1)
        assertThat(store.writeCalls).isEqualTo(0)
        assertThat(trigger.enqueueCalls).isEqualTo(0)

        source.value = AuthState.SignedIn(userId = USER_A, isNewUser = true)
        runCurrent()

        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedIn(userId = USER_A, isNewUser = true))
        assertThat(store.readCalls).isEqualTo(2)
        assertThat(store.writeCalls).isEqualTo(1)
        assertThat(trigger.enqueueCalls).isEqualTo(1)
    }

    @Test
    fun storeWriteFailureKeepsLoadingAndRetriesOnNextSignedInEmission(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.Loading)
        val trigger = RecordingSyncTrigger()
        val cleaner = RecordingUserDataCleaner()
        val store = RecordingLastSignedInUserStore(writeFailuresRemaining = 1)
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
                lastSignedInUserStore = store,
            )
        coordinator.start()
        runCurrent()

        source.value = AuthState.SignedIn(userId = USER_A, isNewUser = false)
        runCurrent()

        assertThat(coordinator.authState.value).isEqualTo(AuthState.Loading)
        assertThat(store.writeCalls).isEqualTo(1)
        assertThat(store.lastUserId).isNull()
        assertThat(trigger.enqueueCalls).isEqualTo(0)

        source.value = AuthState.SignedIn(userId = USER_A, isNewUser = true)
        runCurrent()

        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedIn(userId = USER_A, isNewUser = true))
        assertThat(store.writeCalls).isEqualTo(2)
        assertThat(store.lastUserId).isEqualTo(USER_A)
        assertThat(trigger.enqueueCalls).isEqualTo(1)
    }

    private class RecordingSyncTrigger(
        private val events: MutableList<String> = mutableListOf(),
        private var appStartFailures: Int = 0,
        private var signedInFailures: Int = 0,
        private var signedOutFailures: Int = 0,
    ) : SyncTrigger {
        var appStartCalls: Int = 0
        var signedInCalls: Int = 0
        var signedOutCalls: Int = 0
        var enqueueCalls: Int = 0

        override fun onAppStart() {
            appStartCalls += 1
            if (appStartFailures > 0) {
                appStartFailures -= 1
                throw IOException("simulated app-start hook failure")
            }
        }

        override fun onSignedIn() {
            signedInCalls += 1
            if (signedInFailures > 0) {
                signedInFailures -= 1
                throw IOException("simulated signed-in hook failure")
            }
            enqueueCalls += 1
            events += "signedIn"
        }

        override fun onSignedOut(): SyncCancellation = SyncCancellation {
            signedOutCalls += 1
            if (signedOutFailures > 0) {
                signedOutFailures -= 1
                throw IOException("simulated signed-out hook failure")
            }
            events += "signedOut"
        }
    }

    private class RecordingLastSignedInUserStore(
        var lastUserId: String? = null,
        private var readFailuresRemaining: Int = 0,
        private var writeFailuresRemaining: Int = 0,
    ) : LastSignedInUserStore {
        var readCalls: Int = 0
        var writeCalls: Int = 0

        override suspend fun lastSignedInUserId(): String? {
            readCalls += 1
            if (readFailuresRemaining > 0) {
                readFailuresRemaining -= 1
                throw IOException("simulated last signed-in user read failure")
            }
            return lastUserId
        }

        override suspend fun setLastSignedInUserId(userId: String) {
            writeCalls += 1
            if (writeFailuresRemaining > 0) {
                writeFailuresRemaining -= 1
                throw IOException("simulated last signed-in user write failure")
            }
            lastUserId = userId
        }
    }

    private class RecordingUserDataCleaner(
        private val events: MutableList<String> = mutableListOf(),
        private val gate: CompletableDeferred<Unit>? = null,
        private var failuresRemaining: Int = 0,
    ) : UserDataCleaner {
        var calls: Int = 0

        override suspend fun clear() {
            calls += 1
            events += "clear"
            if (failuresRemaining > 0) {
                failuresRemaining -= 1
                throw IOException("simulated local data clear failure")
            }
            gate?.await()
        }
    }

    private companion object {
        const val USER_A = "user-a"
        const val USER_B = "user-b"
    }
}
