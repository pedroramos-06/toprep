package app.toprep.feature.auth

import android.app.Activity
import app.toprep.R
import app.toprep.data.remote.auth.AuthNotice
import app.toprep.data.remote.auth.IdentityConfig
import app.toprep.data.remote.auth.SignInError
import app.toprep.data.remote.auth.SignInResult
import app.toprep.testing.FakeAuthRepository
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AuthViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val context: Activity by lazy {
        Robolectric.buildActivity(Activity::class.java).setup().get()
    }
    private lateinit var repository: FakeAuthRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        repository = FakeAuthRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun startsReadyWithNormalizedPolicyUrlsFromConfig() {
        val viewModel =
            createViewModel(
                IdentityConfig(
                    googleServerClientId = " server-client-id ",
                    privacyPolicyUrl = " https://toprep.example/privacy ",
                    termsUrl = " https://toprep.example/terms ",
                ),
            )

        val state = viewModel.uiState.value

        assertThat(state.status).isEqualTo(SignInStatus.Ready)
        assertThat(state.privacyPolicyUrl).isEqualTo("https://toprep.example/privacy")
        assertThat(state.termsUrl).isEqualTo("https://toprep.example/terms")
    }

    @Test
    fun signInShowsLoadingIgnoresRepeatCallsAndReturnsReadyOnSuccess() {
        val result = CompletableDeferred<SignInResult>()
        repository.onSignIn = { result.await() }
        val viewModel = createViewModel()

        viewModel.signIn(context)
        assertThat(viewModel.uiState.value.status).isEqualTo(SignInStatus.SigningIn)
        assertThat(repository.signInContexts).hasSize(1)
        assertThat(repository.signInContexts.single()).isSameInstanceAs(context)

        viewModel.signIn(context)
        assertThat(repository.signInContexts).hasSize(1)

        result.complete(SignInResult.Success)
        dispatcher.scheduler.runCurrent()

        assertThat(viewModel.uiState.value.status).isEqualTo(SignInStatus.Ready)
    }

    @Test
    fun everySignInErrorMapsToItsUserFacingMessage() {
        val cases =
            listOf(
                SignInError.Cancelled to R.string.sign_in_error_cancelled,
                SignInError.PlayServicesUnavailable to R.string.sign_in_error_play_services,
                SignInError.NoAccount to R.string.sign_in_error_no_account,
                SignInError.InvalidConfiguration to R.string.sign_in_error_configuration,
                SignInError.NetworkFailure to R.string.sign_in_error_network,
                SignInError.TokenExchangeRejected to R.string.sign_in_error_token_rejected,
                SignInError.Unexpected to R.string.sign_in_error_unexpected,
            )

        cases.forEach { (error, expectedMessageRes) ->
            repository.onSignIn = { SignInResult.Failure(error) }
            val viewModel = createViewModel()

            viewModel.signIn(context)

            assertWithMessage(error.toString()).that(viewModel.uiState.value.status).isEqualTo(
                SignInStatus.Error(expectedMessageRes),
            )
        }
    }

    @Test
    fun retryAfterFailureCallsRepositoryAgainAndReturnsReadyOnSuccess() {
        var attempt = 0
        repository.onSignIn = {
            attempt += 1
            if (attempt == 1) {
                SignInResult.Failure(SignInError.NetworkFailure)
            } else {
                SignInResult.Success
            }
        }
        val viewModel = createViewModel()

        viewModel.signIn(context)
        assertThat(viewModel.uiState.value.status).isEqualTo(
            SignInStatus.Error(R.string.sign_in_error_network),
        )

        viewModel.signIn(context)

        assertThat(repository.signInContexts).hasSize(2)
        assertThat(viewModel.uiState.value.status).isEqualTo(SignInStatus.Ready)
    }

    @Test
    fun sessionExpiredNoticeShowsExpiredMessage() {
        val viewModel = createViewModel()

        repository.emitNotice(AuthNotice.SessionExpired)

        assertThat(viewModel.uiState.value.status).isEqualTo(
            SignInStatus.Error(R.string.sign_in_notice_session_expired),
        )
    }

    @Test
    fun repositoryExceptionMapsToUnexpectedMessageInsteadOfCrashing() {
        repository.onSignIn = { throw IllegalStateException("repository exploded") }
        val viewModel = createViewModel()

        viewModel.signIn(context)

        assertThat(viewModel.uiState.value.status).isEqualTo(
            SignInStatus.Error(R.string.sign_in_error_unexpected),
        )
    }

    @Test
    fun signInWithoutActivityContextShowsUnavailableErrorWithoutCallingRepository() {
        val viewModel = createViewModel()

        viewModel.signIn(null)

        assertThat(repository.signInContexts).isEmpty()
        assertThat(viewModel.uiState.value.status).isEqualTo(
            SignInStatus.Error(R.string.sign_in_error_unavailable),
        )
    }

    private fun createViewModel(identityConfig: IdentityConfig = TEST_IDENTITY_CONFIG): AuthViewModel = AuthViewModel(
        authRepository = repository,
        identityConfig = identityConfig,
    )

    private companion object {
        val TEST_IDENTITY_CONFIG =
            IdentityConfig(
                googleServerClientId = "server-client-id",
                privacyPolicyUrl = "https://toprep.example/privacy",
                termsUrl = "https://toprep.example/terms",
            )
    }
}
