package app.toprep.core.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.toprep.R

enum class TopLevelDestination(
    val route: TopLevelRoute,
    @StringRes val labelRes: Int,
    @DrawableRes val iconRes: Int,
    @DrawableRes val selectedIconRes: Int,
    @StringRes val placeholderTitleRes: Int,
    @StringRes val placeholderMessageRes: Int,
) {
    Routines(
        route = RoutinesRoute,
        labelRes = R.string.nav_routines,
        iconRes = R.drawable.ic_routines,
        selectedIconRes = R.drawable.ic_routines_filled,
        placeholderTitleRes = R.string.routines_placeholder_title,
        placeholderMessageRes = R.string.routines_placeholder_message,
    ),
    History(
        route = HistoryRoute,
        labelRes = R.string.nav_history,
        iconRes = R.drawable.ic_history,
        selectedIconRes = R.drawable.ic_history_filled,
        placeholderTitleRes = R.string.history_placeholder_title,
        placeholderMessageRes = R.string.history_placeholder_message,
    ),
    Exercises(
        route = ExercisesRoute,
        labelRes = R.string.nav_exercises,
        iconRes = R.drawable.ic_exercises,
        selectedIconRes = R.drawable.ic_exercises_filled,
        placeholderTitleRes = R.string.exercises_placeholder_title,
        placeholderMessageRes = R.string.exercises_placeholder_message,
    ),
    Settings(
        route = SettingsRoute,
        labelRes = R.string.nav_settings,
        iconRes = R.drawable.ic_settings,
        selectedIconRes = R.drawable.ic_settings_filled,
        placeholderTitleRes = R.string.settings_placeholder_title,
        placeholderMessageRes = R.string.settings_placeholder_message,
    ),
}
