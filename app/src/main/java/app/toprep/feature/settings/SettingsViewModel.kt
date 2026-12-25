package app.toprep.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.toprep.core.auth.AuthSignOutCoordinator
import app.toprep.core.auth.SignOutState
import app.toprep.data.settings.SettingsRepository
import app.toprep.domain.model.RepStyle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

sealed interface SettingsUiState {
    data object Loading : SettingsUiState

    data object Error : SettingsUiState

    data class Content(
        val defaultRepStyle: RepStyle,
        val isSigningOut: Boolean = false,
        val signOutError: Boolean = false,
    ) : SettingsUiState
}

@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
        private val signOutCoordinator: AuthSignOutCoordinator,
    ) : ViewModel() {
        private val mutableUiState = MutableStateFlow<SettingsUiState>(SettingsUiState.Loading)
        val uiState: StateFlow<SettingsUiState> = mutableUiState.asStateFlow()
        private var settingsJob: Job? = null

        init {
            observeSettings()
            observeSignOutState()
        }

        fun selectDefaultRepStyle(style: RepStyle) {
            viewModelScope.launch {
                try {
                    settingsRepository.setDefaultRepStyle(style)
                } catch (_: IOException) {
                    mutableUiState.value = SettingsUiState.Error
                }
            }
        }

        fun retry() {
            observeSettings()
        }

        fun signOut() {
            signOutCoordinator.signOut()
        }

        private fun observeSettings() {
            settingsJob?.cancel()
            mutableUiState.value = SettingsUiState.Loading
            settingsJob =
                viewModelScope.launch {
                    settingsRepository.settings
                        .catch { mutableUiState.value = SettingsUiState.Error }
                        .collect { settings ->
                            val signOutState = signOutCoordinator.state.value
                            mutableUiState.value =
                                SettingsUiState.Content(
                                    defaultRepStyle = settings.defaultRepStyle,
                                    isSigningOut = signOutState == SignOutState.InProgress,
                                    signOutError = signOutState == SignOutState.Failed,
                                )
                        }
                }
        }

        private fun observeSignOutState() {
            viewModelScope.launch {
                signOutCoordinator.state.collect { signOutState ->
                    val current = mutableUiState.value as? SettingsUiState.Content ?: return@collect
                    mutableUiState.value =
                        current.copy(
                            isSigningOut = signOutState == SignOutState.InProgress,
                            signOutError = signOutState == SignOutState.Failed,
                        )
                }
            }
        }
    }
