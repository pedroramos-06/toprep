package app.toprep.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.toprep.core.auth.AccountDeletionCoordinator
import app.toprep.core.auth.AccountDeletionState
import app.toprep.core.auth.AuthSignOutCoordinator
import app.toprep.core.auth.SignOutState
import app.toprep.data.settings.SettingsRepository
import app.toprep.data.sync.ConnectivityMonitor
import app.toprep.domain.model.RepStyle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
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
        val isDeletingAccount: Boolean = false,
        val deleteAccountError: Boolean = false,
        val isOffline: Boolean = false,
    ) : SettingsUiState
}

@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
        private val signOutCoordinator: AuthSignOutCoordinator,
        private val accountDeletionCoordinator: AccountDeletionCoordinator,
        private val connectivityMonitor: ConnectivityMonitor,
    ) : ViewModel() {
        private val mutableUiState = MutableStateFlow<SettingsUiState>(SettingsUiState.Loading)
        val uiState: StateFlow<SettingsUiState> = mutableUiState.asStateFlow()
        private val isOnline = MutableStateFlow(true)
        private var settingsJob: Job? = null

        init {
            observeConnectivity()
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
            signOutCoordinator.signOut()
        }

        fun deleteAccount() {
            accountDeletionCoordinator.deleteAccount()
        }

        private fun observeConnectivity() {
            viewModelScope.launch {
                connectivityMonitor
                    .isOnline()
                    .catch { emit(false) }
                    .collect { online -> isOnline.value = online }
            }
        }

        private fun observeSettings() {
            settingsJob?.cancel()
            mutableUiState.value = SettingsUiState.Loading
            settingsJob =
                viewModelScope.launch {
                    combine(
                        settingsRepository.settings,
                        signOutCoordinator.state,
                        accountDeletionCoordinator.state,
                        isOnline,
                    ) { settings, signOutState, deletionState, online ->
                        SettingsUiState.Content(
                            defaultRepStyle = settings.defaultRepStyle,
                            isSigningOut = signOutState == SignOutState.InProgress,
                            signOutError = signOutState == SignOutState.Failed,
                            isDeletingAccount = deletionState == AccountDeletionState.InProgress,
                            deleteAccountError = deletionState == AccountDeletionState.Failed,
                            isOffline = !online,
                        )
                    }.catch { mutableUiState.value = SettingsUiState.Error }
                        .collect { state -> mutableUiState.value = state }
                }
        }
    }
