package app.toprep.core.auth

import app.toprep.data.local.UserDataCleaner
import app.toprep.data.sync.SyncTrigger
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthSessionCoordinatorTest {
    @Test
    fun signedOutAppStartEnqueuesNothingAndCancelsPendingSync(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.SignedOut)
        val trigger = RecordingSyncTrigger()
        val cleaner = RecordingUserDataCleaner()
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
            )

        coordinator.start()
        runCurrent()

        assertThat(trigger.appStartCalls).containsExactly(false)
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
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
            )

        coordinator.start()
        coordinator.start()
        runCurrent()

        assertThat(coordinator.authState.value).isEqualTo(AuthState.Loading)
        assertThat(trigger.appStartCalls).containsExactly(false)
        assertThat(trigger.enqueueCalls).isEqualTo(0)

        source.value = AuthState.SignedIn(userId = USER_A, isNewUser = false)
        runCurrent()

        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedIn(userId = USER_A, isNewUser = false))
        assertThat(trigger.enqueueCalls).isEqualTo(1)
        assertThat(trigger.signedInCalls).isEqualTo(1)
        assertThat(cleaner.calls).isEqualTo(0)
    }

    @Test
    fun signInEnqueuesOncePerSessionAcrossSignedInEmissions(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.Loading)
        val trigger = RecordingSyncTrigger()
        val cleaner = RecordingUserDataCleaner()
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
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
    }

    @Test
    fun signOutCancelsSyncAndNextSignInEnqueuesAgain(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.SignedIn(userId = USER_A, isNewUser = false))
        val trigger = RecordingSyncTrigger()
        val cleaner = RecordingUserDataCleaner()
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
            )
        coordinator.start()
        runCurrent()
        assertThat(trigger.appStartCalls).containsExactly(true)
        assertThat(trigger.enqueueCalls).isEqualTo(1)

        source.value = AuthState.SignedOut
        runCurrent()

        assertThat(trigger.signedOutCalls).isEqualTo(1)
        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedOut)

        source.value = AuthState.SignedIn(userId = USER_A, isNewUser = false)
        runCurrent()

        assertThat(trigger.enqueueCalls).isEqualTo(2)
        assertThat(trigger.signedInCalls).isEqualTo(1)
        assertThat(cleaner.calls).isEqualTo(0)
    }

    @Test
    fun sameUserRestartKeepsLocalData(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.SignedIn(userId = USER_A, isNewUser = false))
        val trigger = RecordingSyncTrigger()
        val cleaner = RecordingUserDataCleaner()
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
            )

        coordinator.start()
        runCurrent()

        assertThat(cleaner.calls).isEqualTo(0)
        assertThat(trigger.appStartCalls).containsExactly(true)
        assertThat(trigger.enqueueCalls).isEqualTo(1)
        assertThat(coordinator.authState.value).isEqualTo(AuthState.SignedIn(userId = USER_A, isNewUser = false))
    }

    @Test
    fun differentUserAfterSignOutClearsLocalDataBeforeDeliveringSignedIn(): Unit = runTest {
        val source = MutableStateFlow<AuthState>(AuthState.SignedIn(userId = USER_A, isNewUser = false))
        val events = mutableListOf<String>()
        val gate = CompletableDeferred<Unit>()
        val trigger = RecordingSyncTrigger(events)
        val cleaner = RecordingUserDataCleaner(events, gate)
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
            )
        coordinator.start()
        runCurrent()
        source.value = AuthState.SignedOut
        runCurrent()
        events.clear()

        source.value = AuthState.SignedIn(userId = USER_B, isNewUser = false)
        runCurrent()

        assertThat(cleaner.calls).isEqualTo(1)
        assertThat(coordinator.authState.value).isNotInstanceOf(AuthState.SignedIn::class.java)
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
        val coordinator =
            AuthSessionCoordinator(
                sourceAuthState = source,
                syncTriggers = trigger,
                localDataCleaner = cleaner,
                scope = backgroundScope,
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
    }

    private class RecordingSyncTrigger(
        private val events: MutableList<String> = mutableListOf(),
    ) : SyncTrigger {
        val appStartCalls = mutableListOf<Boolean>()
        var signedInCalls: Int = 0
        var signedOutCalls: Int = 0
        var enqueueCalls: Int = 0

        override fun onAppStart(isSignedIn: Boolean) {
            appStartCalls += isSignedIn
            if (isSignedIn) {
                enqueueCalls += 1
                events += "signedIn"
            }
        }

        override fun onSignedIn() {
            signedInCalls += 1
            enqueueCalls += 1
            events += "signedIn"
        }

        override fun onSignedOut() {
            signedOutCalls += 1
            events += "signedOut"
        }
    }

    private class RecordingUserDataCleaner(
        private val events: MutableList<String> = mutableListOf(),
        private val gate: CompletableDeferred<Unit>? = null,
    ) : UserDataCleaner {
        var calls: Int = 0

        override suspend fun clear() {
            calls += 1
            events += "clear"
            gate?.await()
        }
    }

    private companion object {
        const val USER_A = "user-a"
        const val USER_B = "user-b"
    }
}
