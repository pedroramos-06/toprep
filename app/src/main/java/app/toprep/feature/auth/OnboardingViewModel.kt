package app.toprep.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.toprep.core.auth.AuthState
import app.toprep.data.remote.auth.AuthRepository
import app.toprep.data.settings.SettingsRepository
import app.toprep.domain.model.RepStyle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

sealed interface OnboardingUiState {
    data object Loading : OnboardingUiState

    data object LoadError : OnboardingUiState

    data class Content(
        val selectedStyle: RepStyle,
        val isSaving: Boolean = false,
        val saveError: Boolean = false,
        val isCompleted: Boolean = false,
    ) : OnboardingUiState
}

@HiltViewModel
class OnboardingViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
        private val authRepository: AuthRepository,
    ) : ViewModel() {
        private val mutableUiState = MutableStateFlow<OnboardingUiState>(OnboardingUiState.Loading)
        val uiState: StateFlow<OnboardingUiState> = mutableUiState.asStateFlow()
        private var loadJob: Job? = null
        private var routeEntered = false
        private var reloadOnNextEntry = false

        init {
            viewModelScope.launch {
                var previousState = authRepository.authState.value
                authRepository.authState.collect { state ->
                    if (previousState is AuthState.SignedIn && state == AuthState.SignedOut) {
                        reloadOnNextEntry = true
                    }
                    previousState = state
                }
            }
            load()
        }

        /**
         * Re-entering the route after a configuration change must keep an in-progress selection,
         * while returning after a completed submission or after a signed-out transition (for
         * example session expiry mid-onboarding) must reload the cleared local defaults so one
         * session's unpersisted choice is not carried to the next user.
         */
        fun onRouteEntered() {
            if (!routeEntered) {
                routeEntered = true
                return
            }
            val shouldReload =
                reloadOnNextEntry ||
                    when (val state = mutableUiState.value) {
                        OnboardingUiState.Loading -> loadJob?.isActive != true
                        OnboardingUiState.LoadError -> true
                        is OnboardingUiState.Content -> state.isCompleted
                    }
            if (shouldReload) {
                reloadOnNextEntry = false
                load()
            }
        }

        fun load() {
            loadJob?.cancel()
            mutableUiState.value = OnboardingUiState.Loading
            loadJob =
                viewModelScope.launch {
                    try {
                        val style = settingsRepository.defaultRepStyle()
                        mutableUiState.value = OnboardingUiState.Content(selectedStyle = style)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: IOException) {
                        mutableUiState.value = OnboardingUiState.LoadError
                    }
                }
        }

        fun selectStyle(style: RepStyle) {
            val current = mutableUiState.value as? OnboardingUiState.Content ?: return
            if (current.isSaving) return
            mutableUiState.value =
                current.copy(
                    selectedStyle = style,
                    saveError = false,
                )
        }

        fun submit() {
            val current = mutableUiState.value as? OnboardingUiState.Content ?: return
            if (current.isSaving) return
            val style = current.selectedStyle
            mutableUiState.value = current.copy(isSaving = true, saveError = false)
            viewModelScope.launch {
                try {
                    settingsRepository.completeOnboarding(style)
                    mutableUiState.value =
                        OnboardingUiState.Content(
                            selectedStyle = style,
                            isSaving = true,
                            isCompleted = true,
                        )
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: IOException) {
                    mutableUiState.value =
                        OnboardingUiState.Content(
                            selectedStyle = style,
                            isSaving = false,
                            saveError = true,
                        )
                }
            }
        }

        fun retry() {
            when (val state = mutableUiState.value) {
                OnboardingUiState.LoadError -> {
                    load()
                }

                is OnboardingUiState.Content -> {
                    if (state.saveError) submit()
                }

                OnboardingUiState.Loading -> {
                    Unit
                }
            }
        }
    }
