package app.toprep.data.remote.auth

import android.content.Context

/**
 * Requests a Google ID token for Supabase's Google sign-in exchange.
 *
 * Implementations generate a fresh raw nonce per attempt and return it alongside the ID token: the
 * hashed nonce is sent to Google and the raw nonce is passed to Supabase's Google provider. Neither
 * value may be logged or persisted by the gateway.
 */
interface GoogleTokenGateway {
    /**
     * Requests a Google ID token for [serverClientId].
     *
     * [activityContext] must be an Activity-based context: Credential Manager launches its
     * credential UI from the context passed to `getCredential`, which fails with an application
     * context on devices using the Play Services provider.
     */
    suspend fun getIdToken(
        serverClientId: String,
        activityContext: Context,
    ): GoogleTokenResult
}

/**
 * A Google ID token and the raw per-attempt nonce Supabase expects for the token exchange.
 *
 * [toString] is redacted so the values cannot leak into logs or test output.
 */
data class GoogleIdToken(
    val idToken: String,
    val rawNonce: String,
) {
    override fun toString(): String = "GoogleIdToken(idToken=<redacted>, rawNonce=<redacted>)"
}

sealed interface GoogleTokenResult {
    data class Success(
        val token: GoogleIdToken,
    ) : GoogleTokenResult

    data class Failure(
        val error: GoogleTokenError,
    ) : GoogleTokenResult
}

sealed interface GoogleTokenError {
    data object PlayServicesUnavailable : GoogleTokenError

    data object Cancelled : GoogleTokenError

    data object NoCredential : GoogleTokenError

    data object InvalidServerClientId : GoogleTokenError

    data object Unexpected : GoogleTokenError
}
