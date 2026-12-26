package app.toprep.data.remote.auth

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.toprep.data.remote.SupabaseClientProvider
import app.toprep.data.remote.SupabaseClientState
import app.toprep.data.remote.SupabaseConfig
import app.toprep.data.sync.ConnectivityMonitor
import app.toprep.testing.AndroidStartup
import app.toprep.testing.FakeHttpEngine
import app.toprep.testing.RecordedRequest
import app.toprep.testing.StubResponse
import com.google.common.truth.Truth.assertThat
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.MemorySessionManager
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.user.UserInfo
import io.github.jan.supabase.auth.user.UserSession
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.logging.LogLevel
import io.github.jan.supabase.serializer.KotlinXSerializer
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AccountDeletionRepositoryTest {
    @Before
    fun setUp() {
        AndroidStartup.initialize(ApplicationProvider.getApplicationContext<Context>())
    }

    @Test
    fun onlineSignedInCallPostsToDeleteAccountWithUserJwtAndNoBody(): Unit = runBlocking {
        val (repository, engine, client) =
            repository { StubResponse(statusCode = 200, body = """{"status":"deleted"}""") }
        signIn(client, USER_TOKEN)

        val result = repository.deleteAccount()

        assertThat(result).isEqualTo(AccountDeletionResult.Success)
        val request = engine.requests.single()
        assertThat(request.method).isEqualTo(HttpMethod.Post)
        assertThat(request.url.encodedPath).isEqualTo("/functions/v1/delete-account")
        assertThat(request.headers["Authorization"]).isEqualTo("Bearer $USER_TOKEN")
        assertThat(request.headers["apikey"]).isEqualTo(TEST_PUBLISHABLE_KEY)
        assertThat(request.headers["Authorization"]).isNotEqualTo("Bearer $TEST_PUBLISHABLE_KEY")
        assertThat(request.body).isEmpty()
        assertThat(result.toString()).doesNotContain(USER_TOKEN)
    }

    @Test
    fun unauthorized401And403MapToUnauthorizedWithoutLeakingBodyOrToken(): Unit = runBlocking {
        val token = "secret-user-jwt"
        listOf(401, 403).forEach { status ->
            val (repository, engine, client) =
                repository { StubResponse(statusCode = status, body = """{"error":"invalid JWT $token"}""") }
            signIn(client, token)

            val result = repository.deleteAccount()

            assertThat(result).isEqualTo(AccountDeletionResult.Failure(AccountDeletionError.Unauthorized))
            assertThat(engine.requests).hasSize(1)
            assertThat(result.toString()).doesNotContain(token)
        }
    }

    @Test
    fun serverErrorMapsToServerWithoutLeakingDetails(): Unit = runBlocking {
        val token = "secret-user-jwt"
        val (repository, engine, client) =
            repository { StubResponse(statusCode = 500, body = """{"error":"deletion_failed $token"}""") }
        signIn(client, token)

        val result = repository.deleteAccount()

        assertThat(result).isEqualTo(AccountDeletionResult.Failure(AccountDeletionError.Server))
        assertThat(engine.requests).hasSize(1)
        assertThat(result.toString()).doesNotContain(token)
    }

    @Test
    fun unexpectedErrorStatusMapsToUnexpected(): Unit = runBlocking {
        val (repository, _, client) =
            repository { StubResponse(statusCode = 405, body = """{"error":"method_not_allowed"}""") }
        signIn(client, USER_TOKEN)

        val result = repository.deleteAccount()

        assertThat(result).isEqualTo(AccountDeletionResult.Failure(AccountDeletionError.Unexpected))
    }

    @Test
    fun networkIoFailureMapsToNetworkWithoutTokenLeak(): Unit = runBlocking {
        val token = "network-secret-jwt"
        val (repository, _, client) =
            repository { throw IOException("connection failed with $token") }
        signIn(client, token)

        val result = repository.deleteAccount()

        assertThat(result).isEqualTo(AccountDeletionResult.Failure(AccountDeletionError.Network))
        assertThat(result.toString()).doesNotContain(token)
    }

    @Test
    fun timeoutMapsToNetwork(): Unit = runBlocking {
        val (repository, _, client) =
            repository { throw HttpRequestTimeoutException("https://example.supabase.co", 1_000L) }
        signIn(client, USER_TOKEN)

        val result = repository.deleteAccount()

        assertThat(result).isEqualTo(AccountDeletionResult.Failure(AccountDeletionError.Network))
    }

    @Test
    fun httpRequestFailureMapsToNetwork(): Unit = runBlocking {
        val (repository, _, client) =
            repository {
                throw HttpRequestException("request failed", HttpRequestBuilder())
            }
        signIn(client, USER_TOKEN)

        val result = repository.deleteAccount()

        assertThat(result).isEqualTo(AccountDeletionResult.Failure(AccountDeletionError.Network))
    }

    @Test
    fun offlineRejectsWithoutNetworkCall(): Unit = runBlocking {
        val (repository, engine, _) =
            repository(online = flowOf(false)) {
                error("network should not be called while offline")
            }

        val result = repository.deleteAccount()

        assertThat(result).isEqualTo(AccountDeletionResult.Failure(AccountDeletionError.Offline))
        assertThat(engine.requests).isEmpty()
    }

    @Test
    fun connectivityFailureRejectsAsOfflineWithoutNetworkCall(): Unit = runBlocking {
        val (repository, engine, _) =
            repository(online = flow { throw IOException("connectivity unavailable") }) {
                error("network should not be called when connectivity cannot be read")
            }

        val result = repository.deleteAccount()

        assertThat(result).isEqualTo(AccountDeletionResult.Failure(AccountDeletionError.Offline))
        assertThat(engine.requests).isEmpty()
    }

    @Test
    fun missingSessionRejectsAsNotSignedInWithoutNetworkCall(): Unit = runBlocking {
        val (repository, engine, _) =
            repository {
                error("network should not be called without a session")
            }

        val result = repository.deleteAccount()

        assertThat(result).isEqualTo(AccountDeletionResult.Failure(AccountDeletionError.NotSignedIn))
        assertThat(engine.requests).isEmpty()
    }

    @Test
    fun blankAccessTokenRejectsAsNotSignedInWithoutNetworkCall(): Unit = runBlocking {
        val (repository, engine, client) =
            repository {
                error("network should not be called with a blank token")
            }
        signIn(client, " ")

        val result = repository.deleteAccount()

        assertThat(result).isEqualTo(AccountDeletionResult.Failure(AccountDeletionError.NotSignedIn))
        assertThat(engine.requests).isEmpty()
    }

    @Test
    fun notConfiguredClientFailsWithoutCreatingEngine(): Unit = runBlocking {
        var engineCreated = false
        val provider =
            SupabaseClientProvider(
                config = SupabaseConfig(url = "", publishableKey = ""),
                httpEngineFactory = {
                    engineCreated = true
                    FakeHttpEngine { StubResponse() }
                },
            )
        val repository = SupabaseAccountDeletionRepository(provider, ConnectivityMonitor { flowOf(true) })

        val result = repository.deleteAccount()

        assertThat(result).isEqualTo(AccountDeletionResult.Failure(AccountDeletionError.NotConfigured))
        assertThat(engineCreated).isFalse()
    }

    @Test
    fun cancellationPropagates(): Unit = runBlocking {
        val (repository, _, client) =
            repository { throw CancellationException("cancelled") }
        signIn(client, USER_TOKEN)

        val thrown = runCatching { repository.deleteAccount() }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(CancellationException::class.java)
    }

    private suspend fun signIn(
        client: SupabaseClient,
        accessToken: String,
    ) {
        client.auth.importSession(
            UserSession(
                accessToken = accessToken,
                refreshToken = "refresh-token",
                expiresIn = 3600,
                tokenType = "bearer",
                user = UserInfo(aud = "authenticated", id = "user-1", factors = emptyList()),
            ),
            autoRefresh = false,
        )
    }

    private fun repository(
        online: Flow<Boolean> = flowOf(true),
        respond: (RecordedRequest) -> StubResponse,
    ): Triple<SupabaseAccountDeletionRepository, FakeHttpEngine, SupabaseClient> {
        val engine = FakeHttpEngine(respond)
        val provider =
            SupabaseClientProvider(
                config = SupabaseConfig(url = "https://example.supabase.co", publishableKey = TEST_PUBLISHABLE_KEY),
                httpEngineFactory = { engine },
                clientFactory = { _, _, _ -> testClient(engine) },
            )
        val client = (provider.client() as SupabaseClientState.Ready).client
        val repository = SupabaseAccountDeletionRepository(provider, ConnectivityMonitor { online })
        return Triple(repository, engine, client)
    }

    private fun testClient(engine: HttpClientEngine): SupabaseClient = createSupabaseClient(
        supabaseUrl = "https://example.supabase.co",
        supabaseKey = TEST_PUBLISHABLE_KEY,
    ) {
        defaultLogLevel = LogLevel.NONE
        defaultSerializer = KotlinXSerializer(Json { ignoreUnknownKeys = true })
        httpEngine = engine
        install(Auth) {
            autoLoadFromStorage = false
            autoSaveToStorage = false
            alwaysAutoRefresh = false
            sessionManager = MemorySessionManager()
        }
        install(Functions) {
            requireValidSession = true
        }
    }

    private companion object {
        const val TEST_PUBLISHABLE_KEY = "sb_publishable_test-key"
        const val USER_TOKEN = "signed-in-user-jwt-secret"
    }
}
