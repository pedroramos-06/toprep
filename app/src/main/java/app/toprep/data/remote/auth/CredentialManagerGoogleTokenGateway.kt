package app.toprep.data.remote.auth

import android.content.Context
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import kotlinx.coroutines.CancellationException
import java.security.MessageDigest
import java.util.UUID

/**
 * [GoogleTokenGateway] backed by Android Credential Manager.
 *
 * Each call builds a [GetGoogleIdOption] for the supplied server client ID with a freshly generated
 * nonce. Only the SHA-256 hex digest of the nonce is sent to Google; the raw nonce is returned with
 * the ID token for Supabase's Google provider exchange. Neither value is logged or persisted here.
 * The Credential Manager instance is created from the application context, but each credential
 * request is made with the caller's Activity context so Credential Manager can launch its UI.
 */
class CredentialManagerGoogleTokenGateway(
    private val requestCredential: suspend (Context, GetCredentialRequest) -> GetCredentialResponse,
    private val rawNonceGenerator: () -> String = { UUID.randomUUID().toString() },
) : GoogleTokenGateway {
    constructor(applicationContext: Context) : this(
        requestCredential = credentialManagerRequester(applicationContext.applicationContext),
    )

    override suspend fun getIdToken(
        serverClientId: String,
        activityContext: Context,
    ): GoogleTokenResult {
        val clientId = serverClientId.trim()
        if (clientId.isEmpty()) {
            return GoogleTokenResult.Failure(GoogleTokenError.InvalidServerClientId)
        }
        val rawNonce = rawNonceGenerator()
        val option =
            GetGoogleIdOption
                .Builder()
                .setServerClientId(clientId)
                .setFilterByAuthorizedAccounts(false)
                .setAutoSelectEnabled(false)
                .setNonce(sha256Hex(rawNonce))
                .build()
        val request =
            GetCredentialRequest
                .Builder()
                .addCredentialOption(option)
                .build()
        val response =
            try {
                requestCredential(activityContext, request)
            } catch (exception: GetCredentialCancellationException) {
                return GoogleTokenResult.Failure(GoogleTokenError.Cancelled)
            } catch (exception: GetCredentialProviderConfigurationException) {
                return GoogleTokenResult.Failure(GoogleTokenError.PlayServicesUnavailable)
            } catch (exception: NoCredentialException) {
                return GoogleTokenResult.Failure(GoogleTokenError.NoCredential)
            } catch (exception: GetCredentialException) {
                return GoogleTokenResult.Failure(GoogleTokenError.Unexpected)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                return GoogleTokenResult.Failure(GoogleTokenError.Unexpected)
            }
        val idToken =
            extractIdToken(response.credential)
                ?: return GoogleTokenResult.Failure(GoogleTokenError.Unexpected)
        return GoogleTokenResult.Success(
            GoogleIdToken(idToken = idToken, rawNonce = rawNonce),
        )
    }
}

internal fun credentialManagerRequester(
    applicationContext: Context,
    createCredentialManager: (Context) -> CredentialManager = { context ->
        CredentialManager.create(context)
    },
): suspend (Context, GetCredentialRequest) -> GetCredentialResponse {
    val credentialManager =
        lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            createCredentialManager(applicationContext)
        }
    return { activityContext, request -> credentialManager.value.getCredential(activityContext, request) }
}

private fun extractIdToken(credential: Credential): String? {
    val googleCredential =
        when {
            credential is GoogleIdTokenCredential -> {
                credential
            }

            credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL -> {
                try {
                    GoogleIdTokenCredential.createFrom(credential.data)
                } catch (exception: GoogleIdTokenParsingException) {
                    return null
                }
            }

            else -> {
                return null
            }
        }
    return googleCredential.idToken.takeIf { it.isNotBlank() }
}

internal fun sha256Hex(value: String): String = MessageDigest
    .getInstance("SHA-256")
    .digest(value.toByteArray(Charsets.UTF_8))
    .joinToString(separator = "") { byte ->
        (byte.toInt() and 0xff).toString(16).padStart(2, '0')
    }
