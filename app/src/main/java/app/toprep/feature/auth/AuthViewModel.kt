package app.toprep.feature.auth

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.toprep.R
import app.toprep.data.remote.auth.AuthNotice
import app.toprep.data.remote.auth.AuthRepository
import app.toprep.data.remote.auth.IdentityConfig
import app.toprep.data.remote.auth.SignInError
import app.toprep.data.remote.auth.SignInResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface SignInStatus {
    data object Ready : SignInStatus

    data object SigningIn : SignInStatus

    data class Error(
        @StringRes val messageRes: Int,
    ) : SignInStatus
}

data class SignInUiState(
    val status: SignInStatus = SignInStatus.Ready,
    val privacyPolicyUrl: String,
    val termsUrl: String,
)

@HiltViewModel
class AuthViewModel
    @Inject
    constructor(
        private val authRepository: AuthRepository,
        identityConfig: IdentityConfig,
    ) : ViewModel() {
        private val config = identityConfig.normalized()
        private val mutableUiState =
            MutableStateFlow(
                SignInUiState(
                    privacyPolicyUrl = config.privacyPolicyUrl,
                    termsUrl = config.termsUrl,
                ),
            )
        val uiState: StateFlow<SignInUiState> = mutableUiState.asStateFlow()
        private var signInJob: Job? = null

        init {
            viewModelScope.launch {
                authRepository.notices.collect { notice ->
                    when (notice) {
                        AuthNotice.SessionExpired -> {
                            setStatus(
                                SignInStatus.Error(R.string.sign_in_notice_session_expired),
                            )
                        }
                    }
                }
            }
        }

        fun signIn(activityContext: Context?) {
            if (mutableUiState.value.status == SignInStatus.SigningIn) return
            if (activityContext == null) {
                setStatus(SignInStatus.Error(R.string.sign_in_error_unavailable))
                return
            }
            signInJob?.cancel()
            setStatus(SignInStatus.SigningIn)
            signInJob =
                viewModelScope.launch {
                    val status =
                        try {
                            when (val result = authRepository.signInWithGoogle(activityContext)) {
                                SignInResult.Success -> SignInStatus.Ready
                                is SignInResult.Failure -> SignInStatus.Error(result.error.messageRes())
                            }
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (_: Exception) {
                            SignInStatus.Error(R.string.sign_in_error_unexpected)
                        }
                    setStatus(status)
                }
        }

        private fun setStatus(status: SignInStatus) {
            mutableUiState.update { state -> state.copy(status = status) }
        }
    }

@StringRes
private fun SignInError.messageRes(): Int = when (this) {
    SignInError.Cancelled -> R.string.sign_in_error_cancelled
    SignInError.PlayServicesUnavailable -> R.string.sign_in_error_play_services
    SignInError.NoAccount -> R.string.sign_in_error_no_account
    SignInError.InvalidConfiguration -> R.string.sign_in_error_configuration
    SignInError.NetworkFailure -> R.string.sign_in_error_network
    SignInError.TokenExchangeRejected -> R.string.sign_in_error_token_rejected
    SignInError.Unexpected -> R.string.sign_in_error_unexpected
}
