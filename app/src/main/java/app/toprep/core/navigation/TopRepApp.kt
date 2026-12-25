package app.toprep.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.toprep.core.auth.AuthState
import app.toprep.feature.auth.SignInScreenRoute
import app.toprep.feature.settings.SettingsScreenRoute

@Composable
fun TopRepApp(
    authState: AuthState,
    isOffline: Boolean = false,
    hasPendingSync: Boolean = false,
    modifier: Modifier = Modifier,
    signInContent: @Composable () -> Unit = { SignInScreenRoute(modifier = modifier) },
    settingsContent: @Composable () -> Unit = { SettingsScreenRoute() },
    destinationContent: @Composable (TopLevelDestination) -> Unit = { destination ->
        DefaultDestinationContent(destination = destination, settingsContent = settingsContent)
    },
) {
    AuthGate(
        authState = authState,
        modifier = modifier,
        signedOutContent = signInContent,
        signedInContent = {
            SignedInShell(
                modifier = modifier,
                isOffline = isOffline,
                hasPendingSync = hasPendingSync,
                settingsContent = settingsContent,
                destinationContent = destinationContent,
            )
        },
    )
}
