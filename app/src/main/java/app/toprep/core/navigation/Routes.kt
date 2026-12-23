package app.toprep.core.navigation

import kotlinx.serialization.Serializable

/** Compile-time contract for the serializable routes of the four top-level destinations. */
sealed interface TopLevelRoute

@Serializable
data object RoutinesRoute : TopLevelRoute

@Serializable
data object HistoryRoute : TopLevelRoute

@Serializable
data object ExercisesRoute : TopLevelRoute

@Serializable
data object SettingsRoute : TopLevelRoute
