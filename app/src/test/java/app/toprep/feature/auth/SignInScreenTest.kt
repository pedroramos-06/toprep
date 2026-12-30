package app.toprep.feature.auth

import android.app.Activity
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.toprep.R
import app.toprep.core.design.TopRepTheme
import app.toprep.data.remote.auth.AuthNotice
import app.toprep.data.remote.auth.IdentityConfig
import app.toprep.data.remote.auth.SignInError
import app.toprep.data.remote.auth.SignInResult
import app.toprep.testing.AuthUiSourceGuard
import app.toprep.testing.FakeAuthRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SignInScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var repository: FakeAuthRepository
    private lateinit var policyLinkOpener: FakePolicyLinkOpener
    private lateinit var viewModel: AuthViewModel

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        repository = FakeAuthRepository(noticeBufferSize = 8)
        policyLinkOpener = FakePolicyLinkOpener()
        viewModel = AuthViewModel(repository, TEST_IDENTITY_CONFIG)
    }

    @Test
    fun rendersBrandPurposeGoogleButtonAndPolicyLinksWithoutForbiddenControls() {
        showSignIn()

        composeRule.onNodeWithTag(SIGN_IN_BRAND_TEST_TAG).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.app_name)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.app_tagline)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.sign_in_purpose)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.sign_in_continue_google)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.sign_in_privacy_policy)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.sign_in_terms)).assertIsDisplayed()
        assertThat(composeRule.onAllNodesWithText(string(R.string.sign_in_continue_google)).fetchSemanticsNodes())
            .hasSize(1)
        assertThat(composeRule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()).isEmpty()
        listOf("Email", "Password", "Guest", "Continue as guest").forEach { forbidden ->
            assertThat(
                composeRule
                    .onAllNodesWithText(forbidden, substring = true, ignoreCase = true)
                    .fetchSemanticsNodes(),
            ).isEmpty()
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h891dp")
    fun signInContentIsVerticallyCenteredAndLegalLinksAreSpaced() {
        showSignIn()

        val rootBounds = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val brandBounds = composeRule.onNodeWithTag(SIGN_IN_BRAND_TEST_TAG).fetchSemanticsNode().boundsInRoot
        val privacyBounds =
            composeRule
                .onNodeWithText(string(R.string.sign_in_privacy_policy))
                .fetchSemanticsNode()
                .boundsInRoot
        val termsBounds =
            composeRule
                .onNodeWithText(string(R.string.sign_in_terms))
                .fetchSemanticsNode()
                .boundsInRoot

        val contentCenter = (brandBounds.top + termsBounds.bottom) / 2f
        val rootCenter = (rootBounds.top + rootBounds.bottom) / 2f
        assertThat(contentCenter).isWithin(4f).of(rootCenter)
        assertThat(termsBounds.left - privacyBounds.right).isAtLeast(8f)
    }

    @Test
    fun signInScreenHasNoSignOutControl() {
        showSignIn()

        composeRule.onNodeWithText(string(R.string.settings_sign_out)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.settings_sign_out_title)).assertDoesNotExist()
    }

    @Test
    fun tappingContinueCallsRepositoryWithActivityContext() {
        showSignIn()

        composeRule.onNodeWithText(string(R.string.sign_in_continue_google)).performClick()
        composeRule.waitForIdle()

        assertThat(repository.signInContexts).hasSize(1)
        assertThat(repository.signInContexts.single()).isInstanceOf(Activity::class.java)
        assertThat(repository.signInContexts.single()).isSameInstanceAs(composeRule.activity)
    }

    @Test
    fun loadingShowsProgressAndIgnoresRepeatTaps() {
        val result = CompletableDeferred<SignInResult>()
        repository.onSignIn = { result.await() }
        showSignIn()

        composeRule.onNodeWithText(string(R.string.sign_in_continue_google)).performClick()
        waitForText(TextPresence.GONE, string(R.string.sign_in_continue_google))
        composeRule.onNodeWithContentDescription(string(R.string.action_loading)).assertIsDisplayed()

        composeRule.onNodeWithTag(SIGN_IN_CONTINUE_TEST_TAG).performClick()
        assertThat(repository.signInContexts).hasSize(1)

        composeRule.runOnIdle { result.complete(SignInResult.Success) }
        waitForText(TextPresence.PRESENT, string(R.string.sign_in_continue_google))
        composeRule.onNodeWithContentDescription(string(R.string.action_loading)).assertDoesNotExist()
    }

    @Test
    fun everyFailureStatusRendersItsMessageWithRetryAction() {
        var uiState by mutableStateOf(
            SignInUiState(
                status = SignInStatus.Error(R.string.sign_in_error_cancelled),
                privacyPolicyUrl = TEST_IDENTITY_CONFIG.privacyPolicyUrl,
                termsUrl = TEST_IDENTITY_CONFIG.termsUrl,
            ),
        )
        var retries = 0
        composeRule.setContent {
            TopRepTheme {
                SignInScreen(
                    uiState = uiState,
                    onContinueWithGoogle = {},
                    onRetry = { retries += 1 },
                    onPrivacyPolicyClick = {},
                    onTermsClick = {},
                )
            }
        }

        val messages =
            listOf(
                R.string.sign_in_error_cancelled,
                R.string.sign_in_error_play_services,
                R.string.sign_in_error_no_account,
                R.string.sign_in_error_configuration,
                R.string.sign_in_error_network,
                R.string.sign_in_error_token_rejected,
                R.string.sign_in_error_unexpected,
                R.string.sign_in_error_unavailable,
                R.string.sign_in_notice_session_expired,
            )
        messages.forEach { messageRes ->
            composeRule.runOnIdle {
                uiState = uiState.copy(status = SignInStatus.Error(messageRes))
            }
            composeRule.onNodeWithText(string(messageRes)).assertIsDisplayed()
            composeRule.onNodeWithText(string(R.string.action_retry)).assertIsDisplayed()
        }

        composeRule.onNodeWithText(string(R.string.action_retry)).performClick()
        assertThat(retries).isEqualTo(1)
    }

    @Test
    fun failureShowsMessageAndRetrySignsInAgain() {
        var attempt = 0
        repository.onSignIn = {
            attempt += 1
            if (attempt == 1) {
                SignInResult.Failure(SignInError.NetworkFailure)
            } else {
                SignInResult.Success
            }
        }
        showSignIn()

        composeRule.onNodeWithText(string(R.string.sign_in_continue_google)).performClick()
        waitForText(TextPresence.PRESENT, string(R.string.sign_in_error_network))
        composeRule.onNodeWithText(string(R.string.action_retry)).performClick()
        waitForText(TextPresence.GONE, string(R.string.sign_in_error_network))

        assertThat(repository.signInContexts).hasSize(2)
    }

    @Test
    fun sessionExpiredNoticeShowsMessageAndRetrySignsIn() {
        repository.onSignIn = { SignInResult.Success }
        showSignIn()
        waitForText(TextPresence.PRESENT, string(R.string.sign_in_purpose))

        composeRule.runOnIdle { repository.emitNotice(AuthNotice.SessionExpired) }
        waitForText(TextPresence.PRESENT, string(R.string.sign_in_notice_session_expired))

        composeRule.onNodeWithText(string(R.string.action_retry)).performClick()
        waitForText(TextPresence.GONE, string(R.string.sign_in_notice_session_expired))

        assertThat(repository.signInContexts).hasSize(1)
    }

    @Test
    fun signInScreenSourceUsesStringResourcesAndDesignTokens() {
        AuthUiSourceGuard.assertNoHardCodedCopyOrTokens()
    }

    @Test
    fun missingActivityContextShowsUnavailableErrorAndSkipsRepository() {
        composeRule.setContent {
            TopRepTheme {
                CompositionLocalProvider(LocalContext provides context) {
                    SignInScreenRoute(
                        viewModel = viewModel,
                        policyLinkOpener = policyLinkOpener,
                    )
                }
            }
        }

        composeRule.onNodeWithText(string(R.string.sign_in_continue_google)).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(string(R.string.sign_in_error_unavailable)).assertIsDisplayed()
        assertThat(repository.signInContexts).isEmpty()
    }

    @Test
    fun policyLinksOpenConfiguredUrlsThroughOpener() {
        showSignIn()

        composeRule.onNodeWithText(string(R.string.sign_in_privacy_policy)).performClick()
        composeRule.onNodeWithText(string(R.string.sign_in_terms)).performClick()

        assertThat(policyLinkOpener.openedContexts)
            .containsExactly(
                composeRule.activity,
                composeRule.activity,
            ).inOrder()
        assertThat(policyLinkOpener.openedUrls)
            .containsExactly(
                TEST_IDENTITY_CONFIG.privacyPolicyUrl,
                TEST_IDENTITY_CONFIG.termsUrl,
            ).inOrder()
    }

    private fun showSignIn() {
        composeRule.setContent {
            TopRepTheme {
                SignInScreenRoute(
                    viewModel = viewModel,
                    policyLinkOpener = policyLinkOpener,
                )
            }
        }
    }

    private fun string(
        @StringRes resId: Int,
    ): String = context.getString(resId)

    private fun waitForText(
        presence: TextPresence,
        text: String,
    ) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            val nodes = composeRule.onAllNodesWithText(text).fetchSemanticsNodes()
            when (presence) {
                TextPresence.PRESENT -> nodes.isNotEmpty()
                TextPresence.GONE -> nodes.isEmpty()
            }
        }
    }

    private enum class TextPresence {
        PRESENT,
        GONE,
    }

    private class FakePolicyLinkOpener : PolicyLinkOpener {
        val openedContexts = mutableListOf<Context>()
        val openedUrls = mutableListOf<String>()

        override fun open(
            context: Context,
            url: String,
        ) {
            openedContexts += context
            openedUrls += url
        }
    }

    private companion object {
        val TEST_IDENTITY_CONFIG =
            IdentityConfig(
                googleServerClientId = "server-client-id",
                privacyPolicyUrl = "https://toprep.example/privacy",
                termsUrl = "https://toprep.example/terms",
            )
    }
}
