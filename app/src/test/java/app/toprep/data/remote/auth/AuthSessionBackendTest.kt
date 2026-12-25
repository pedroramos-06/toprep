package app.toprep.data.remote.auth

import app.toprep.data.remote.SupabaseClientProvider
import app.toprep.data.remote.SupabaseConfig
import app.toprep.di.AuthModule
import com.google.common.truth.Truth.assertThat
import io.github.jan.supabase.auth.status.RefreshFailureCause
import io.github.jan.supabase.auth.status.SessionSource
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.auth.user.UserInfo
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Test

class AuthSessionBackendTest {
    @Test
    fun initializingRestoresStoredSessionUser(): Unit = runBlocking {
        val mapped = SessionStatus.Initializing.toAuthBackendStatus { "stored-user" }

        assertThat(mapped).isEqualTo(AuthBackendStatus.Authenticated(userId = "stored-user"))
    }

    @Test
    fun initializingWithoutStoredSessionReportsSignedOut(): Unit = runBlocking {
        val mapped = SessionStatus.Initializing.toAuthBackendStatus { null }

        assertThat(mapped).isEqualTo(AuthBackendStatus.NotAuthenticated(isSignOut = false))
    }

    @Test
    fun notAuthenticatedPreservesSignOutFlag(): Unit = runBlocking {
        val initial = SessionStatus.NotAuthenticated(isSignOut = false).toAuthBackendStatus { null }
        val signedOut = SessionStatus.NotAuthenticated(isSignOut = true).toAuthBackendStatus { null }

        assertThat(initial).isEqualTo(AuthBackendStatus.NotAuthenticated(isSignOut = false))
        assertThat(signedOut).isEqualTo(AuthBackendStatus.NotAuthenticated(isSignOut = true))
    }

    @Test
    fun authenticatedMapsToUserIdWithoutExposingSessionTokens(): Unit = runBlocking {
        val status =
            SessionStatus.Authenticated(
                session = session(userId = "user-7"),
                source = SessionSource.Storage,
            )

        val mapped = status.toAuthBackendStatus { null }

        assertThat(mapped).isEqualTo(AuthBackendStatus.Authenticated(userId = "user-7"))
        assertThat(mapped.toString()).doesNotContain(ACCESS_TOKEN)
        assertThat(mapped.toString()).doesNotContain(REFRESH_TOKEN)
    }

    @Test
    fun authenticatedWithoutUserFallbackToSignedOut(): Unit = runBlocking {
        val status =
            SessionStatus.Authenticated(
                session = session(userId = null),
                source = SessionSource.Storage,
            )

        assertThat(status.toAuthBackendStatus { null }).isEqualTo(
            AuthBackendStatus.NotAuthenticated(isSignOut = false),
        )
    }

    @Test
    fun refreshFailureNetworkErrorKeepsStoredUserSignedIn(): Unit = runBlocking {
        val status = SessionStatus.RefreshFailure(RefreshFailureCause.NetworkError(IllegalStateException("offline")))

        val mapped = status.toAuthBackendStatus { "stored-user" }

        assertThat(mapped).isEqualTo(AuthBackendStatus.RefreshFailed(userId = "stored-user"))
    }

    @Test
    fun notConfiguredBackendReportsSignedOutAndRefusesSignIn(): Unit = runBlocking {
        val backend =
            SupabaseAuthSessionBackend(
                SupabaseClientProvider(SupabaseConfig(url = "", publishableKey = "")),
            )

        assertThat(backend.status.toList())
            .containsExactly(
                AuthBackendStatus.Initializing,
                AuthBackendStatus.NotAuthenticated(isSignOut = false),
            ).inOrder()
        assertThat(backend.signInWithGoogle("id-token", "raw-nonce")).isEqualTo(
            AuthBackendSignInResult.NotConfigured,
        )
        assertThat(backend.isAutoRefreshRunning).isFalse()
        backend.stopAutoRefresh()
        backend.signOut()
        backend.clearSession()
    }

    @Test
    fun authModuleProvidesIdentityConfigAndSupabaseBackedSessionBackend(): Unit = run {
        assertThat(AuthModule.provideIdentityConfig()).isEqualTo(IdentityConfig.fromBuildConfig())
        val provider = SupabaseClientProvider(SupabaseConfig(url = "", publishableKey = ""))

        assertThat(AuthModule.provideAuthSessionBackend(provider)).isInstanceOf(
            SupabaseAuthSessionBackend::class.java,
        )
    }

    private fun session(userId: String?): UserSession = UserSession(
        accessToken = ACCESS_TOKEN,
        refreshToken = REFRESH_TOKEN,
        expiresIn = 3600,
        tokenType = "bearer",
        user = userId?.let { id -> UserInfo(aud = "authenticated", id = id, factors = emptyList()) },
    )

    private companion object {
        const val ACCESS_TOKEN = "test-access-token-secret"
        const val REFRESH_TOKEN = "test-refresh-token-secret"
    }
}
