package app.toprep.core.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.toprep.core.ui.EmptyState

@Composable
fun FeaturePlaceholder(
    destination: TopLevelDestination,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        EmptyState(
            iconRes = destination.iconRes,
            title = stringResource(destination.placeholderTitleRes),
            message = stringResource(destination.placeholderMessageRes),
        )
    }
}
