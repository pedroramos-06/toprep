package app.toprep.data.remote.auth

import app.toprep.BuildConfig
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class IdentityConfigTest {
    @Test
    fun validConfigHasNoValidationErrors() {
        val config =
            IdentityConfig(
                googleServerClientId = "1234567890-abcdef.apps.googleusercontent.com",
                privacyPolicyUrl = "https://toprep.example/privacy",
                termsUrl = "https://toprep.example/terms",
            )

        assertThat(config.validationErrors()).isEmpty()
    }

    @Test
    fun surroundingWhitespaceIsIgnoredDuringValidationAndNormalization() {
        val config =
            IdentityConfig(
                googleServerClientId = "  1234567890-abcdef.apps.googleusercontent.com  ",
                privacyPolicyUrl = "  https://toprep.example/privacy  ",
                termsUrl = "  https://toprep.example/terms  ",
            )

        assertThat(config.validationErrors()).isEmpty()
        assertThat(config.normalized()).isEqualTo(
            IdentityConfig(
                googleServerClientId = "1234567890-abcdef.apps.googleusercontent.com",
                privacyPolicyUrl = "https://toprep.example/privacy",
                termsUrl = "https://toprep.example/terms",
            ),
        )
    }

    @Test
    fun missingValuesReportEveryMissingField() {
        val config =
            IdentityConfig(
                googleServerClientId = "",
                privacyPolicyUrl = "",
                termsUrl = "",
            )

        assertThat(config.validationErrors()).containsExactly(
            IdentityConfigError.MissingGoogleServerClientId,
            IdentityConfigError.MissingPrivacyPolicyUrl,
            IdentityConfigError.MissingTermsUrl,
        )
    }

    @Test
    fun blankGoogleServerClientIdIsRejected() {
        val config =
            validConfig().copy(googleServerClientId = "   ")

        assertThat(config.validationErrors()).containsExactly(
            IdentityConfigError.MissingGoogleServerClientId,
        )
    }

    @Test
    fun blankPolicyUrlsAreRejected() {
        val config =
            validConfig().copy(
                privacyPolicyUrl = " ",
                termsUrl = "\t",
            )

        assertThat(config.validationErrors()).containsExactly(
            IdentityConfigError.MissingPrivacyPolicyUrl,
            IdentityConfigError.MissingTermsUrl,
        )
    }

    @Test
    fun malformedOrNonHttpsPrivacyPolicyUrlIsRejected() {
        listOf(
            "http://toprep.example/privacy",
            "ftp://toprep.example/privacy",
            "https://",
            "not a url",
            "/privacy",
        ).forEach { url ->
            val config = validConfig().copy(privacyPolicyUrl = url)

            assertThat(config.validationErrors()).containsExactly(
                IdentityConfigError.InvalidPrivacyPolicyUrl,
            )
        }
    }

    @Test
    fun malformedOrNonHttpsTermsUrlIsRejected() {
        listOf(
            "http://toprep.example/terms",
            "ftp://toprep.example/terms",
            "https://",
            "not a url",
            "/terms",
        ).forEach { url ->
            val config = validConfig().copy(termsUrl = url)

            assertThat(config.validationErrors()).containsExactly(
                IdentityConfigError.InvalidTermsUrl,
            )
        }
    }

    @Test
    fun malformedUrlsReportEveryInvalidField() {
        val config =
            IdentityConfig(
                googleServerClientId = "client-id",
                privacyPolicyUrl = "http://toprep.example/privacy",
                termsUrl = "http://toprep.example/terms",
            )

        assertThat(config.validationErrors()).containsExactly(
            IdentityConfigError.InvalidPrivacyPolicyUrl,
            IdentityConfigError.InvalidTermsUrl,
        )
    }

    @Test
    fun fromBuildConfigReadsBuildConfigFields() {
        assertThat(IdentityConfig.fromBuildConfig()).isEqualTo(
            IdentityConfig(
                googleServerClientId = BuildConfig.GOOGLE_SERVER_CLIENT_ID,
                privacyPolicyUrl = BuildConfig.PRIVACY_POLICY_URL,
                termsUrl = BuildConfig.TERMS_URL,
            ),
        )
    }

    private fun validConfig(): IdentityConfig = IdentityConfig(
        googleServerClientId = "1234567890-abcdef.apps.googleusercontent.com",
        privacyPolicyUrl = "https://toprep.example/privacy",
        termsUrl = "https://toprep.example/terms",
    )
}
