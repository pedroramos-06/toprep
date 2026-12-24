package app.toprep.core.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import app.toprep.feature.settings.SettingsScreenRoute

@Composable
fun TopRepNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
    settingsContent: @Composable () -> Unit = { SettingsScreenRoute() },
    destinationContent: @Composable (TopLevelDestination) -> Unit = { destination ->
        DefaultDestinationContent(destination = destination, settingsContent = settingsContent)
    },
) {
    NavHost(
        navController = navController,
        startDestination = RoutinesRoute,
        modifier = modifier.fillMaxSize(),
    ) {
        composable<RoutinesRoute> { destinationContent(TopLevelDestination.Routines) }
        composable<HistoryRoute> { destinationContent(TopLevelDestination.History) }
        composable<ExercisesRoute> { destinationContent(TopLevelDestination.Exercises) }
        composable<SettingsRoute> { destinationContent(TopLevelDestination.Settings) }
    }
}

@Composable
internal fun DefaultDestinationContent(
    destination: TopLevelDestination,
    settingsContent: @Composable () -> Unit = { SettingsScreenRoute() },
) {
    when (destination) {
        TopLevelDestination.Settings -> settingsContent()

        TopLevelDestination.Routines,
        TopLevelDestination.History,
        TopLevelDestination.Exercises,
        -> FeaturePlaceholder(destination = destination)
    }
}
