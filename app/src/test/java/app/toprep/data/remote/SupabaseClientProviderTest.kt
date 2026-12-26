package app.toprep.data.remote

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.toprep.BuildConfig
import app.toprep.testing.AndroidStartup
import com.google.common.truth.Truth.assertThat
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.SettingsSessionManager
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.user.UserInfo
import io.github.jan.supabase.auth.user.UserSession
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.logging.LogLevel
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SupabaseClientProviderTest {
    @Before
    fun setUp() {
        AndroidStartup.initialize(ApplicationProvider.getApplicationContext<Context>())
    }

    @Test
    fun missingUrlAndKeyReportBothErrorsWithoutCreatingEngine(): Unit = run {
        var engineCreated = false
        val provider =
            SupabaseClientProvider(
                config = SupabaseConfig(url = "", publishableKey = ""),
                httpEngineFactory = {
                    engineCreated = true
                    error("engine should not be created")
                },
            )

        val state = provider.client()

        assertThat(state).isEqualTo(
            SupabaseClientState.NotConfigured(
                listOf(SupabaseConfigError.MissingUrl, SupabaseConfigError.MissingPublishableKey),
            ),
        )
        assertThat(engineCreated).isFalse()
    }

    @Test
    fun invalidUrlIsRejected(): Unit = run {
        val provider =
            SupabaseClientProvider(
                config = SupabaseConfig(url = "http://example.supabase.co", publishableKey = "test-publishable-key"),
                httpEngineFactory = { error("engine should not be created") },
            )

        assertThat(provider.client()).isEqualTo(
            SupabaseClientState.NotConfigured(listOf(SupabaseConfigError.InvalidUrl)),
        )
    }

    @Test
    fun serviceRolePrefixKeyIsRejected(): Unit = run {
        val provider =
            SupabaseClientProvider(
                config =
                    SupabaseConfig(
                        url = "https://example.supabase.co",
                        publishableKey = "sb_secret_do-not-ship",
                    ),
                httpEngineFactory = { error("engine should not be created") },
            )

        assertThat(provider.client()).isEqualTo(
            SupabaseClientState.NotConfigured(listOf(SupabaseConfigError.ServiceRoleKeyNotAllowed)),
        )
    }

    @Test
    fun serviceRoleJwtIsRejected(): Unit = run {
        val provider =
            SupabaseClientProvider(
                config =
                    SupabaseConfig(
                        url = "https://example.supabase.co",
                        publishableKey = jwt(role = "service_role"),
                    ),
                httpEngineFactory = { error("engine should not be created") },
            )

        assertThat(provider.client()).isEqualTo(
            SupabaseClientState.NotConfigured(listOf(SupabaseConfigError.ServiceRoleKeyNotAllowed)),
        )
    }

    @Test
    fun anonJwtIsAccepted(): Unit = run {
        val provider =
            SupabaseClientProvider(
                config =
                    SupabaseConfig(
                        url = "https://example.supabase.co/",
                        publishableKey = jwt(role = "anon"),
                    ),
            )

        val state = provider.client()

        assertThat(state).isInstanceOf(SupabaseClientState.Ready::class.java)
    }

    @Test
    fun readyClientUsesNormalizedConfigAndDisablesLogging(): Unit = run {
        val key = "sb_publishable_test-key"
        val provider =
            SupabaseClientProvider(
                config =
                    SupabaseConfig(
                        url = "https://example.supabase.co/",
                        publishableKey = " $key ",
                    ),
            )

        val state = provider.client()

        assertThat(state).isInstanceOf(SupabaseClientState.Ready::class.java)
        val client = (state as SupabaseClientState.Ready).client
        assertThat(client.supabaseHttpUrl).isEqualTo("https://example.supabase.co")
        assertThat(client.config.supabaseKey).isEqualTo(key)
        assertThat(client.config.loggingConfig.defaultLogLevel).isEqualTo(LogLevel.NONE)
    }

    @Test
    fun authPluginEnablesPersistentSessionsAndAutoRefreshWithLoggingDisabled(): Unit = run {
        val client = readyClient(url = "https://auth-config-test.supabase.co")
        val auth = client.auth

        assertThat(auth.config.autoLoadFromStorage).isTrue()
        assertThat(auth.config.autoSaveToStorage).isTrue()
        assertThat(auth.config.alwaysAutoRefresh).isTrue()
        assertThat(client.config.loggingConfig.defaultLogLevel).isEqualTo(LogLevel.NONE)
    }

    @Test
    fun functionsPluginRequiresAValidSession(): Unit = run {
        val client = readyClient(url = "https://auth-config-test.supabase.co")

        assertThat(client.functions.config.requireValidSession).isTrue()
        assertThat(client.config.loggingConfig.defaultLogLevel).isEqualTo(LogLevel.NONE)
    }

    @Test
    fun authSessionManagerUsesAndroidSettingsStorageAndPersistsSession(): Unit = runBlocking {
        val client = readyClient(url = "https://auth-session-test.supabase.co")
        val manager = client.auth.sessionManager
        assertThat(manager).isInstanceOf(SettingsSessionManager::class.java)
        val session =
            UserSession(
                accessToken = "test-access-token",
                refreshToken = "test-refresh-token",
                expiresIn = 3600,
                tokenType = "bearer",
                user = UserInfo(aud = "authenticated", id = "user-1", factors = emptyList()),
            )

        try {
            manager.saveSession(session)

            assertThat(manager.loadSession()).isEqualTo(session)
        } finally {
            manager.deleteSession()
        }
    }

    @Test
    fun configToStringRedactsPublishableKey(): Unit = run {
        val key = "sb_publishable_secret-looking-value"
        val config = SupabaseConfig(url = "https://example.supabase.co", publishableKey = key)

        assertThat(config.toString()).doesNotContain(key)
    }

    @Test
    fun fromBuildConfigReadsBuildConfigFields(): Unit = run {
        assertThat(SupabaseConfig.fromBuildConfig()).isEqualTo(
            SupabaseConfig(
                url = BuildConfig.SUPABASE_URL,
                publishableKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY,
            ),
        )
    }

    private fun readyClient(url: String): SupabaseClient {
        val provider =
            SupabaseClientProvider(
                config = SupabaseConfig(url = url, publishableKey = "sb_publishable_test-key"),
            )
        return (provider.client() as SupabaseClientState.Ready).client
    }

    private fun jwt(role: String): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val header = encoder.encodeToString("""{"alg":"HS256","typ":"JWT"}""".toByteArray())
        val payload = encoder.encodeToString("""{"role":"$role"}""".toByteArray())
        return "$header.$payload.signature"
    }
}
