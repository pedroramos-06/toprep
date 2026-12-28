package app.toprep.data.remote.auth

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CreateCredentialRequest
import androidx.credentials.CreateCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.CredentialManagerCallback
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.PrepareGetCredentialResponse
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.exceptions.NoCredentialException
import androidx.test.core.app.ApplicationProvider
import app.toprep.di.AuthModule
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.Executor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GoogleTokenGatewayTest {
    private val activityContext: Activity by lazy {
        Robolectric.buildActivity(Activity::class.java).setup().get()
    }

    @Test
    fun buildsGetGoogleIdOptionForConfiguredServerClientIdAndHashedNonce(): Unit = runBlocking {
        var capturedRequest: GetCredentialRequest? = null
        val gateway =
            CredentialManagerGoogleTokenGateway(
                requestCredential = { _, request ->
                    capturedRequest = request
                    GetCredentialResponse(customGoogleTokenCredential(TEST_ID_TOKEN))
                },
                rawNonceGenerator = { TEST_RAW_NONCE },
            )

        val result = gateway.getIdToken("  server-client-id  ", activityContext)

        assertThat(result).isInstanceOf(GoogleTokenResult.Success::class.java)
        val request = requireNotNull(capturedRequest)
        assertThat(request.credentialOptions).hasSize(1)
        val option = request.credentialOptions.single() as GetGoogleIdOption
        assertThat(option.serverClientId).isEqualTo("server-client-id")
        assertThat(option.nonce).isEqualTo(TEST_RAW_NONCE_SHA256)
        assertThat(option.nonce).isNotEqualTo(TEST_RAW_NONCE)
        assertThat(option.filterByAuthorizedAccounts).isFalse()
        assertThat(option.autoSelectEnabled).isFalse()
        val success = result as GoogleTokenResult.Success
        assertThat(success.token.idToken).isEqualTo(TEST_ID_TOKEN)
        assertThat(success.token.rawNonce).isEqualTo(TEST_RAW_NONCE)
    }

    @Test
    fun acceptsGoogleIdTokenCredentialReturnedDirectly(): Unit = runBlocking {
        val gateway =
            CredentialManagerGoogleTokenGateway(
                requestCredential = { _, _ -> GetCredentialResponse(googleTokenCredential(TEST_ID_TOKEN)) },
                rawNonceGenerator = { TEST_RAW_NONCE },
            )

        val result = gateway.getIdToken("server-client-id", activityContext)

        val success = result as GoogleTokenResult.Success
        assertThat(success.token.idToken).isEqualTo(TEST_ID_TOKEN)
        assertThat(success.token.rawNonce).isEqualTo(TEST_RAW_NONCE)
    }

    @Test
    fun generatesFreshRawNoncePerAttemptAndSendsItsSha256DigestToGoogle(): Unit = runBlocking {
        val requests = mutableListOf<GetCredentialRequest>()
        val rawNonces = listOf(TEST_RAW_NONCE, TEST_RAW_NONCE_2).iterator()
        val gateway =
            CredentialManagerGoogleTokenGateway(
                requestCredential = { _, request ->
                    requests += request
                    GetCredentialResponse(customGoogleTokenCredential(TEST_ID_TOKEN))
                },
                rawNonceGenerator = { rawNonces.next() },
            )

        val first = gateway.getIdToken("server-client-id", activityContext) as GoogleTokenResult.Success
        val second = gateway.getIdToken("server-client-id", activityContext) as GoogleTokenResult.Success

        assertThat(first.token.rawNonce).isEqualTo(TEST_RAW_NONCE)
        assertThat(second.token.rawNonce).isEqualTo(TEST_RAW_NONCE_2)
        assertThat(first.token.rawNonce).isNotEqualTo(second.token.rawNonce)
        val firstOption = requests[0].credentialOptions.single() as GetGoogleIdOption
        val secondOption = requests[1].credentialOptions.single() as GetGoogleIdOption
        assertThat(firstOption.nonce).isEqualTo(sha256Hex(first.token.rawNonce))
        assertThat(secondOption.nonce).isEqualTo(sha256Hex(second.token.rawNonce))
        assertThat(firstOption.nonce).isEqualTo(TEST_RAW_NONCE_SHA256)
        assertThat(secondOption.nonce).isEqualTo(TEST_RAW_NONCE_2_SHA256)
        assertThat(firstOption.nonce).isNotEqualTo(first.token.rawNonce)
        assertThat(secondOption.nonce).isNotEqualTo(second.token.rawNonce)
    }

    @Test
    fun providerConfigurationExceptionMapsToPlayServicesUnavailable(): Unit = runBlocking {
        val gateway =
            gatewayThrowing(
                GetCredentialProviderConfigurationException(
                    "this device requires a Google Play Services update",
                ),
            )

        assertThat(gateway.getIdToken("server-client-id", activityContext)).isEqualTo(
            GoogleTokenResult.Failure(GoogleTokenError.PlayServicesUnavailable),
        )
    }

    @Test
    fun cancellationExceptionMapsToCancelled(): Unit = runBlocking {
        val gateway = gatewayThrowing(GetCredentialCancellationException("user cancelled"))

        assertThat(gateway.getIdToken("server-client-id", activityContext)).isEqualTo(
            GoogleTokenResult.Failure(GoogleTokenError.Cancelled),
        )
    }

    @Test
    fun noCredentialExceptionMapsToNoCredential(): Unit = runBlocking {
        val gateway = gatewayThrowing(NoCredentialException("no accounts"))

        assertThat(gateway.getIdToken("server-client-id", activityContext)).isEqualTo(
            GoogleTokenResult.Failure(GoogleTokenError.NoCredential),
        )
    }

    @Test
    fun otherCredentialExceptionMapsToUnexpected(): Unit = runBlocking {
        val gateway = gatewayThrowing(GetCredentialUnknownException("unknown failure"))

        assertThat(gateway.getIdToken("server-client-id", activityContext)).isEqualTo(
            GoogleTokenResult.Failure(GoogleTokenError.Unexpected),
        )
    }

    @Test
    fun unexpectedRuntimeExceptionMapsToUnexpectedWithoutCrashing(): Unit = runBlocking {
        val gateway = gatewayThrowing(IllegalStateException("provider exploded"))

        assertThat(gateway.getIdToken("server-client-id", activityContext)).isEqualTo(
            GoogleTokenResult.Failure(GoogleTokenError.Unexpected),
        )
    }

    @Test
    fun coroutineCancellationPropagates(): Unit = run {
        val gateway = gatewayThrowing(CancellationException("cancelled"))

        assertThrows(CancellationException::class.java) {
            runBlocking { gateway.getIdToken("server-client-id", activityContext) }
        }
    }

    @Test
    fun blankServerClientIdIsRejectedWithoutRequestingCredential(): Unit = runBlocking {
        var requested = false
        val gateway =
            CredentialManagerGoogleTokenGateway(
                requestCredential = { _, _ ->
                    requested = true
                    error("credential request should not be made")
                },
            )

        assertThat(gateway.getIdToken("   ", activityContext)).isEqualTo(
            GoogleTokenResult.Failure(GoogleTokenError.InvalidServerClientId),
        )
        assertThat(requested).isFalse()
    }

    @Test
    fun nonGoogleCredentialMapsToUnexpected(): Unit = runBlocking {
        val gateway =
            gatewayReturning(
                GetCredentialResponse(CustomCredential("com.example.OTHER_CREDENTIAL", Bundle())),
            )

        assertThat(gateway.getIdToken("server-client-id", activityContext)).isEqualTo(
            GoogleTokenResult.Failure(GoogleTokenError.Unexpected),
        )
    }

    @Test
    fun malformedGoogleCredentialDataMapsToUnexpected(): Unit = runBlocking {
        val gateway =
            gatewayReturning(
                GetCredentialResponse(
                    CustomCredential(
                        GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL,
                        Bundle(),
                    ),
                ),
            )

        assertThat(gateway.getIdToken("server-client-id", activityContext)).isEqualTo(
            GoogleTokenResult.Failure(GoogleTokenError.Unexpected),
        )
    }

    @Test
    fun blankIdTokenMapsToUnexpected(): Unit = runBlocking {
        val data = Bundle(customGoogleTokenCredential(TEST_ID_TOKEN).data)
        val tokenKey = data.keySet().single { key -> data.getString(key) == TEST_ID_TOKEN }
        data.putString(tokenKey, "")
        val gateway =
            gatewayReturning(
                GetCredentialResponse(
                    CustomCredential(
                        GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL,
                        data,
                    ),
                ),
            )

        assertThat(gateway.getIdToken("server-client-id", activityContext)).isEqualTo(
            GoogleTokenResult.Failure(GoogleTokenError.Unexpected),
        )
    }

    @Test
    fun tokenAndNonceAreRedactedInToString(): Unit = run {
        val token = GoogleIdToken(idToken = TEST_ID_TOKEN, rawNonce = TEST_RAW_NONCE)
        val result = GoogleTokenResult.Success(token)

        assertThat(token.toString()).doesNotContain(TEST_ID_TOKEN)
        assertThat(token.toString()).doesNotContain(TEST_RAW_NONCE)
        assertThat(result.toString()).doesNotContain(TEST_ID_TOKEN)
        assertThat(result.toString()).doesNotContain(TEST_RAW_NONCE)
    }

    @Test
    fun forwardsPerCallActivityContextToCredentialManagerRequest(): Unit = runBlocking {
        var capturedContext: Context? = null
        val gateway =
            CredentialManagerGoogleTokenGateway(
                requestCredential = { context, _ ->
                    capturedContext = context
                    GetCredentialResponse(customGoogleTokenCredential(TEST_ID_TOKEN))
                },
                rawNonceGenerator = { TEST_RAW_NONCE },
            )

        val result = gateway.getIdToken("server-client-id", activityContext)

        assertThat(result).isInstanceOf(GoogleTokenResult.Success::class.java)
        assertThat(capturedContext).isSameInstanceAs(activityContext)
        assertThat(capturedContext).isNotSameInstanceAs(
            ApplicationProvider.getApplicationContext<Context>(),
        )
    }

    @Test
    fun authModuleProvidesCredentialManagerBackedGateway(): Unit = run {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val gateway = AuthModule.provideGoogleTokenGateway(context)

        assertThat(gateway).isInstanceOf(CredentialManagerGoogleTokenGateway::class.java)
    }

    @Test
    fun credentialManagerRequesterCreatesFromApplicationContextAndPassesActivityContextToGetCredential(): Unit =
        runBlocking {
            val applicationContext = ApplicationProvider.getApplicationContext<Context>()
            val response = GetCredentialResponse(googleTokenCredential(TEST_ID_TOKEN))
            val credentialManager = RecordingCredentialManager(response)
            var createdWith: Context? = null
            var createCalls = 0
            val requester =
                credentialManagerRequester(applicationContext) { context ->
                    createCalls += 1
                    createdWith = context
                    credentialManager
                }
            val request =
                GetCredentialRequest
                    .Builder()
                    .addCredentialOption(
                        GetGoogleIdOption
                            .Builder()
                            .setServerClientId("server-client-id")
                            .setNonce(TEST_RAW_NONCE_SHA256)
                            .build(),
                    ).build()

            val firstActual = requester(activityContext, request)
            val secondActual = requester(activityContext, request)

            assertThat(firstActual).isSameInstanceAs(response)
            assertThat(secondActual).isSameInstanceAs(response)
            assertThat(createCalls).isEqualTo(1)
            assertThat(createdWith).isSameInstanceAs(applicationContext)
            assertThat(credentialManager.requestedContexts).hasSize(2)
            assertThat(credentialManager.requestedContexts[0]).isSameInstanceAs(activityContext)
            assertThat(credentialManager.requestedContexts[1]).isSameInstanceAs(activityContext)
            assertThat(credentialManager.requestedContexts[0]).isNotSameInstanceAs(applicationContext)
            assertThat(credentialManager.requestedContexts[1]).isNotSameInstanceAs(applicationContext)
            assertThat(credentialManager.requestedRequests).hasSize(2)
            assertThat(credentialManager.requestedRequests[0]).isSameInstanceAs(request)
            assertThat(credentialManager.requestedRequests[1]).isSameInstanceAs(request)
        }

    private class RecordingCredentialManager(
        private val response: GetCredentialResponse,
    ) : CredentialManager {
        val requestedContexts = mutableListOf<Context>()
        val requestedRequests = mutableListOf<GetCredentialRequest>()

        override suspend fun getCredential(
            context: Context,
            request: GetCredentialRequest,
        ): GetCredentialResponse {
            requestedContexts += context
            requestedRequests += request
            return response
        }

        override fun getCredentialAsync(
            context: Context,
            request: GetCredentialRequest,
            cancellationSignal: CancellationSignal?,
            executor: Executor,
            callback: CredentialManagerCallback<GetCredentialResponse, GetCredentialException>,
        ): Unit = throw UnsupportedOperationException("not used in test")

        override fun getCredentialAsync(
            context: Context,
            pendingGetCredentialHandle: PrepareGetCredentialResponse.PendingGetCredentialHandle,
            cancellationSignal: CancellationSignal?,
            executor: Executor,
            callback: CredentialManagerCallback<GetCredentialResponse, GetCredentialException>,
        ): Unit = throw UnsupportedOperationException("not used in test")

        override fun prepareGetCredentialAsync(
            request: GetCredentialRequest,
            cancellationSignal: CancellationSignal?,
            executor: Executor,
            callback: CredentialManagerCallback<PrepareGetCredentialResponse, GetCredentialException>,
        ): Unit = throw UnsupportedOperationException("not used in test")

        override fun createCredentialAsync(
            context: Context,
            request: CreateCredentialRequest,
            cancellationSignal: CancellationSignal?,
            executor: Executor,
            callback: CredentialManagerCallback<CreateCredentialResponse, CreateCredentialException>,
        ): Unit = throw UnsupportedOperationException("not used in test")

        override fun clearCredentialStateAsync(
            request: ClearCredentialStateRequest,
            cancellationSignal: CancellationSignal?,
            executor: Executor,
            callback: CredentialManagerCallback<Void?, ClearCredentialException>,
        ): Unit = throw UnsupportedOperationException("not used in test")

        override fun createSettingsPendingIntent(): PendingIntent =
            throw UnsupportedOperationException("not used in test")
    }

    private fun gatewayThrowing(exception: Throwable): CredentialManagerGoogleTokenGateway =
        CredentialManagerGoogleTokenGateway(
            requestCredential = { _, _ -> throw exception },
            rawNonceGenerator = { TEST_RAW_NONCE },
        )

    private fun gatewayReturning(response: GetCredentialResponse): CredentialManagerGoogleTokenGateway =
        CredentialManagerGoogleTokenGateway(
            requestCredential = { _, _ -> response },
            rawNonceGenerator = { TEST_RAW_NONCE },
        )

    private fun googleTokenCredential(idToken: String): GoogleIdTokenCredential = GoogleIdTokenCredential
        .Builder()
        .setId("google-user-1")
        .setIdToken(idToken)
        .build()

    private fun customGoogleTokenCredential(idToken: String): CustomCredential = CustomCredential(
        GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL,
        googleTokenCredential(idToken).data,
    )

    private companion object {
        const val TEST_ID_TOKEN = "test-google-id-token-value"
        const val TEST_RAW_NONCE = "test-raw-nonce"
        const val TEST_RAW_NONCE_SHA256 =
            "8c3e0ad9731a649be51afa37753e4db2ab367707b3f92e183cce77e688b7722e"
        const val TEST_RAW_NONCE_2 = "test-raw-nonce-2"
        const val TEST_RAW_NONCE_2_SHA256 =
            "f8e443ce0c03a6e265d32bf75ff83bf86c2503c9e4faf7253793c5f740a8216a"
    }
}
