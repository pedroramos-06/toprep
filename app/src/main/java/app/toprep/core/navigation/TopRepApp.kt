package app.toprep.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun TopRepApp(
    authState: AuthState = AuthState.SignedOut,
    isOffline: Boolean = false,
    hasPendingSync: Boolean = false,
    modifier: Modifier = Modifier,
    destinationContent: @Composable (TopLevelDestination) -> Unit = { destination ->
        DefaultDestinationContent(destination = destination)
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
                destinationContent = destinationContent,
            )
        }
    }
}
