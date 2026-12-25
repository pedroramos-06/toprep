package app.toprep.data.remote.auth

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.toprep.data.remote.SupabaseClientProvider
import app.toprep.data.remote.SupabaseClientState
import app.toprep.data.remote.SupabaseConfig
import app.toprep.testing.AndroidStartup
import com.google.common.truth.Truth.assertThat
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.user.UserInfo
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SupabaseAuthSessionBackendTest {
    @Before
    fun setUp() {
        AndroidStartup.initialize(ApplicationProvider.getApplicationContext<Context>())
    }

    @Test
    fun readyClientWithoutStoredSessionStartsLoadingThenSignedOut(): Unit = runBlocking {
        val provider = provider()
        val client = readyClient(provider)
        try {
            client.auth.sessionManager.deleteSession()
            val backend = SupabaseAuthSessionBackend(provider)

            val statuses = withTimeout(5_000) { backend.status.take(2).toList() }

            assertThat(statuses)
                .containsExactly(
                    AuthBackendStatus.Initializing,
                    AuthBackendStatus.NotAuthenticated(isSignOut = false),
                ).inOrder()
        } finally {
            client.auth.stopAutoRefreshForCurrentSession()
            client.auth.sessionManager.deleteSession()
        }
    }

    @Test
    fun readyClientWithStoredSessionRestoresSignedInUser(): Unit = runBlocking {
        val provider = provider()
        val client = readyClient(provider)
        try {
            client.auth.sessionManager.deleteSession()
            client.auth.sessionManager.saveSession(
                UserSession(
                    accessToken = "test-access-token-secret",
                    refreshToken = "test-refresh-token-secret",
                    expiresIn = 3600,
                    tokenType = "bearer",
                    user = UserInfo(aud = "authenticated", id = "stored-user", factors = emptyList()),
                ),
            )
            val backend = SupabaseAuthSessionBackend(provider)

            val statuses = withTimeout(5_000) { backend.status.take(2).toList() }

            assertThat(statuses)
                .containsExactly(
                    AuthBackendStatus.Initializing,
                    AuthBackendStatus.Authenticated(userId = "stored-user"),
                ).inOrder()
            assertThat(statuses.toString()).doesNotContain("test-access-token-secret")
            assertThat(statuses.toString()).doesNotContain("test-refresh-token-secret")
        } finally {
            client.auth.stopAutoRefreshForCurrentSession()
            client.auth.sessionManager.deleteSession()
        }
    }

    @Test
    fun clearSessionOnReadyClientEmitsNotAuthenticatedSignOut(): Unit = runBlocking {
        val provider = provider()
        val client = readyClient(provider)
        try {
            client.auth.sessionManager.deleteSession()
            client.auth.sessionManager.saveSession(
                UserSession(
                    accessToken = "test-access-token-secret",
                    refreshToken = "test-refresh-token-secret",
                    expiresIn = 3600,
                    tokenType = "bearer",
                    user = UserInfo(aud = "authenticated", id = "stored-user", factors = emptyList()),
                ),
            )
            val backend = SupabaseAuthSessionBackend(provider)
            val authenticated = CompletableDeferred<Unit>()
            val signedOut = CompletableDeferred<Unit>()
            val statuses = mutableListOf<AuthBackendStatus>()
            val collector =
                launch(Dispatchers.Default) {
                    backend.status.collect { status ->
                        statuses += status
                        when {
                            status is AuthBackendStatus.Authenticated -> authenticated.complete(Unit)
                            status == AuthBackendStatus.NotAuthenticated(isSignOut = true) -> signedOut.complete(Unit)
                        }
                    }
                }
            try {
                withTimeout(5_000) { authenticated.await() }

                backend.clearSession()

                withTimeout(5_000) { signedOut.await() }
                assertThat(statuses.last()).isEqualTo(AuthBackendStatus.NotAuthenticated(isSignOut = true))
                assertThat(backend.isAutoRefreshRunning).isFalse()
            } finally {
                collector.cancelAndJoin()
            }
        } finally {
            client.auth.stopAutoRefreshForCurrentSession()
            client.auth.sessionManager.deleteSession()
        }
    }

    private fun provider(): SupabaseClientProvider = SupabaseClientProvider(
        SupabaseConfig(
            url = "https://auth-backend-test.supabase.co",
            publishableKey = "sb_publishable_test-key",
        ),
    )

    private fun readyClient(provider: SupabaseClientProvider): SupabaseClient {
        val state = provider.client()
        return (state as SupabaseClientState.Ready).client
    }
}
