package app.toprep.core.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.toprep.core.design.components.TopRepTopAppBar
import app.toprep.core.ui.OfflineBanner
import app.toprep.feature.settings.SettingsScreenRoute

internal const val TOP_APP_BAR_TEST_TAG = "topAppBar"

@Composable
fun SignedInShell(
    modifier: Modifier = Modifier,
    isOffline: Boolean = false,
    hasPendingSync: Boolean = false,
    navController: NavHostController = rememberNavController(),
    settingsContent: @Composable () -> Unit = { SettingsScreenRoute() },
    destinationContent: @Composable (TopLevelDestination) -> Unit = { destination ->
        DefaultDestinationContent(destination = destination, settingsContent = settingsContent)
    },
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination =
        TopLevelDestination.entries.firstOrNull { destination ->
            backStackEntry?.destination?.hasRoute(destination.route::class) == true
        } ?: TopLevelDestination.Routines
    val colors = MaterialTheme.colorScheme

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        topBar = {
            Column {
                TopRepTopAppBar(
                    title = stringResource(currentDestination.labelRes),
                    modifier = Modifier.testTag(TOP_APP_BAR_TEST_TAG),
                )
                OfflineBanner(
                    isOffline = isOffline,
                    hasPendingSync = hasPendingSync,
                )
            }
        },
        bottomBar = {
            NavigationBar(containerColor = colors.surfaceContainer) {
                TopLevelDestination.entries.forEach { destination ->
                    val selected = destination == currentDestination
                    NavigationBarItem(
                        selected = selected,
                        onClick = { navigateToTopLevel(navController, destination) },
                        icon = {
                            Icon(
                                painter =
                                    painterResource(
                                        if (selected) destination.selectedIconRes else destination.iconRes,
                                    ),
                                contentDescription = null,
                            )
                        },
                        label = { Text(text = stringResource(destination.labelRes)) },
                        colors =
                            NavigationBarItemDefaults.colors(
                                selectedIconColor = colors.onPrimaryContainer,
                                selectedTextColor = colors.onPrimaryContainer,
                                indicatorColor = colors.primaryContainer,
                                unselectedIconColor = colors.onSurfaceVariant,
                                unselectedTextColor = colors.onSurfaceVariant,
                            ),
                    )
                }
            }
        },
    ) { innerPadding ->
        TopRepNavHost(
            navController = navController,
            settingsContent = settingsContent,
            destinationContent = destinationContent,
            modifier = Modifier.padding(innerPadding),
        )
    }
}

private fun navigateToTopLevel(
    navController: NavHostController,
    destination: TopLevelDestination,
) {
    navController.navigate(destination.route) {
        popUpTo(navController.graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}
