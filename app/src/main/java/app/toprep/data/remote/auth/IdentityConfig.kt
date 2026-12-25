package app.toprep.data.remote.auth

import app.toprep.BuildConfig
import java.net.URI

/**
 * Identity-specific configuration read from the gitignored local config at build time.
 *
 * Validation returns typed errors instead of throwing so callers can surface a clear configuration
 * failure without crashing. No real client IDs or policy URLs are committed to the repository.
 */
data class IdentityConfig(
    val googleServerClientId: String,
    val privacyPolicyUrl: String,
    val termsUrl: String,
) {
    fun normalized(): IdentityConfig = IdentityConfig(
        googleServerClientId = googleServerClientId.trim(),
        privacyPolicyUrl = privacyPolicyUrl.trim(),
        termsUrl = termsUrl.trim(),
    )

    fun validationErrors(): List<IdentityConfigError> {
        val normalized = normalized()
        val errors = mutableListOf<IdentityConfigError>()
        if (normalized.googleServerClientId.isBlank()) {
            errors += IdentityConfigError.MissingGoogleServerClientId
        }
        if (normalized.privacyPolicyUrl.isBlank()) {
            errors += IdentityConfigError.MissingPrivacyPolicyUrl
        } else if (!isValidHttpsUrl(normalized.privacyPolicyUrl)) {
            errors += IdentityConfigError.InvalidPrivacyPolicyUrl
        }
        if (normalized.termsUrl.isBlank()) {
            errors += IdentityConfigError.MissingTermsUrl
        } else if (!isValidHttpsUrl(normalized.termsUrl)) {
            errors += IdentityConfigError.InvalidTermsUrl
        }
        return errors
    }

    private fun isValidHttpsUrl(value: String): Boolean {
        val uri = runCatching { URI(value) }.getOrNull() ?: return false
        return uri.scheme == "https" && !uri.host.isNullOrBlank()
    }

    companion object {
        fun fromBuildConfig(): IdentityConfig = IdentityConfig(
            googleServerClientId = BuildConfig.GOOGLE_SERVER_CLIENT_ID,
            privacyPolicyUrl = BuildConfig.PRIVACY_POLICY_URL,
            termsUrl = BuildConfig.TERMS_URL,
        )
    }
}

sealed interface IdentityConfigError {
    data object MissingGoogleServerClientId : IdentityConfigError

    data object MissingPrivacyPolicyUrl : IdentityConfigError

    data object InvalidPrivacyPolicyUrl : IdentityConfigError

    data object MissingTermsUrl : IdentityConfigError

    data object InvalidTermsUrl : IdentityConfigError
}
