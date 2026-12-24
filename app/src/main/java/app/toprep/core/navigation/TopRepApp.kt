package app.toprep.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.toprep.feature.settings.SettingsScreenRoute

@Composable
fun TopRepApp(
    authState: AuthState = AuthState.SignedOut,
    isOffline: Boolean = false,
    hasPendingSync: Boolean = false,
    modifier: Modifier = Modifier,
    settingsContent: @Composable () -> Unit = { SettingsScreenRoute() },
    destinationContent: @Composable (TopLevelDestination) -> Unit = { destination ->
        DefaultDestinationContent(destination = destination, settingsContent = settingsContent)
    },
) {
    when (authState) {
        AuthState.SignedOut -> {
            SignedOutScreen(modifier = modifier)
        }

        AuthState.SignedIn -> {
            SignedInShell(
                modifier = modifier,
                isOffline = isOffline,
                hasPendingSync = hasPendingSync,
                settingsContent = settingsContent,
                destinationContent = destinationContent,
            )
        }
    }
}
