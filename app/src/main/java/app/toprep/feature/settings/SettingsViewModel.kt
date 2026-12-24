package app.toprep.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
    ) : SettingsUiState
}

@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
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

        private fun observeSettings() {
            settingsJob?.cancel()
            mutableUiState.value = SettingsUiState.Loading
            settingsJob =
                viewModelScope.launch {
                    settingsRepository.settings
                        .catch { mutableUiState.value = SettingsUiState.Error }
                        .collect { settings ->
                            mutableUiState.value =
                                SettingsUiState.Content(defaultRepStyle = settings.defaultRepStyle)
                        }
                }
        }
    }
