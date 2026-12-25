package app.toprep.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.toprep.data.local.UserDataCleaner
import app.toprep.data.remote.auth.AuthRepository
import app.toprep.data.settings.SettingsRepository
import app.toprep.domain.model.RepStyle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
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
        private val authRepository: AuthRepository,
        private val localDataCleaner: UserDataCleaner,
    ) : ViewModel() {
        private val mutableUiState = MutableStateFlow<SettingsUiState>(SettingsUiState.Loading)
        val uiState: StateFlow<SettingsUiState> = mutableUiState.asStateFlow()
        private var settingsJob: Job? = null

        init {
            observeSettings()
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
            val current = mutableUiState.value as? SettingsUiState.Content ?: return
            if (current.isSigningOut) return
            mutableUiState.value = current.copy(isSigningOut = true, signOutError = false)
            viewModelScope.launch {
                try {
                    localDataCleaner.clear()
                    authRepository.signOut()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    val state = mutableUiState.value as? SettingsUiState.Content ?: return@launch
                    mutableUiState.value = state.copy(isSigningOut = false, signOutError = true)
                }
            }
        }

        private fun observeSettings() {
            settingsJob?.cancel()
            mutableUiState.value = SettingsUiState.Loading
            settingsJob =
                viewModelScope.launch {
                    settingsRepository.settings
                        .catch { mutableUiState.value = SettingsUiState.Error }
                        .collect { settings ->
                            val current = mutableUiState.value as? SettingsUiState.Content
                            mutableUiState.value =
                                SettingsUiState.Content(
                                    defaultRepStyle = settings.defaultRepStyle,
                                    isSigningOut = current?.isSigningOut == true,
                                    signOutError = current?.signOutError == true,
                                )
                        }
                }
        }
    }
