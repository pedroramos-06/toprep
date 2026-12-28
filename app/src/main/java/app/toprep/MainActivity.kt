package app.toprep

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.toprep.core.auth.AuthSessionCoordinator
import app.toprep.core.auth.AuthState
import app.toprep.core.design.TopRepTheme
import app.toprep.core.navigation.TopRepApp
import app.toprep.data.sync.SyncStatus
import app.toprep.data.sync.SyncStatusMonitor
import app.toprep.feature.auth.OnboardingScreenRoute
import app.toprep.feature.auth.SignInScreenRoute
import app.toprep.feature.settings.SettingsScreenRoute
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var syncStatusMonitor: SyncStatusMonitor

    @Inject
    lateinit var authSessionCoordinator: AuthSessionCoordinator

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        authSessionCoordinator.start()
        setContent {
            MainActivityContent(
                authStateFlow = authSessionCoordinator.authState,
                syncStatusFlow = syncStatusMonitor.status,
            )
        }
    }
}

@Composable
internal fun MainActivityContent(
    authStateFlow: StateFlow<AuthState>,
    syncStatusFlow: Flow<SyncStatus>,
    modifier: Modifier = Modifier,
    signInContent: @Composable () -> Unit = { SignInScreenRoute() },
    onboardingContent: @Composable () -> Unit = { OnboardingScreenRoute() },
    settingsContent: @Composable () -> Unit = { SettingsScreenRoute() },
) {
    val authState by authStateFlow.collectAsStateWithLifecycle()
    val syncStatus by syncStatusFlow.collectAsStateWithLifecycle(initialValue = SyncStatus())
    TopRepTheme {
        TopRepApp(
            authState = authState,
            isOffline = syncStatus.isOffline,
            hasPendingSync = syncStatus.hasPendingSync,
            modifier = modifier,
            signInContent = signInContent,
            onboardingContent = onboardingContent,
            settingsContent = settingsContent,
        )
    }
}
