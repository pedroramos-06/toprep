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
    destinationContent: @Composable (TopLevelDestination) -> Unit = { destination ->
        DefaultDestinationContent(destination = destination)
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
internal fun DefaultDestinationContent(destination: TopLevelDestination) {
    when (destination) {
        TopLevelDestination.Settings -> SettingsScreenRoute()

        TopLevelDestination.Routines,
        TopLevelDestination.History,
        TopLevelDestination.Exercises,
        -> FeaturePlaceholder(destination = destination)
    }
}
