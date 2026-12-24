package app.toprep.core.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import app.toprep.R
import app.toprep.core.design.TopRepRadius
import app.toprep.core.design.TopRepSpacing
import app.toprep.core.design.components.TopRepButton
import app.toprep.core.design.components.TopRepButtonStyle

private const val LOADING_SKELETON_ROWS = 3
private const val LOADING_MIN_ALPHA = 0.55f
private const val LOADING_PULSE_MILLIS = 800

internal const val ERROR_STATE_TEST_TAG = "errorState"

@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    val loadingDescription = stringResource(R.string.state_loading)
    val transition = rememberInfiniteTransition(label = "loading-skeleton")
    val pulse =
        transition.animateFloat(
            initialValue = LOADING_MIN_ALPHA,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = LOADING_PULSE_MILLIS),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "loading-pulse",
        )

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(TopRepSpacing.lg)
                .semantics { contentDescription = loadingDescription },
        verticalArrangement = Arrangement.spacedBy(TopRepSpacing.sm),
    ) {
        repeat(LOADING_SKELETON_ROWS) {
            LoadingSkeletonRow(pulse = pulse)
        }
    }
}

@Composable
private fun LoadingSkeletonRow(pulse: State<Float>) {
    val colors = MaterialTheme.colorScheme
    val barShape = RoundedCornerShape(TopRepRadius.sm)

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = TopRepSpacing.xxxl + TopRepSpacing.sm)
                .graphicsLayer { alpha = pulse.value },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TopRepSpacing.md),
    ) {
        Box(
            modifier =
                Modifier
                    .size(TopRepSpacing.xl)
                    .background(colors.surfaceVariant, RoundedCornerShape(TopRepRadius.full)),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(TopRepSpacing.xs),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth(0.7f)
                        .height(TopRepSpacing.lg)
                        .background(colors.surfaceContainerHighest, barShape),
            )
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth(0.45f)
                        .height(TopRepSpacing.md)
                        .background(colors.surfaceVariant, barShape),
            )
        }
    }
}

@Composable
fun EmptyState(
    @DrawableRes iconRes: Int,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(TopRepSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(TopRepSpacing.sm),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(TopRepSpacing.xxl),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = colors.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            TopRepButton(
                text = actionLabel,
                onClick = onAction,
                modifier = Modifier.padding(top = TopRepSpacing.sm),
                style = TopRepButtonStyle.Filled,
            )
        }
    }
}

@Composable
fun ErrorState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    retryLabel: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val resolvedRetryLabel = retryLabel ?: stringResource(R.string.action_retry)

    Surface(
        modifier = modifier.fillMaxWidth().testTag(ERROR_STATE_TEST_TAG),
        color = colors.errorContainer,
        contentColor = colors.onErrorContainer,
        shape = RoundedCornerShape(TopRepRadius.md),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(TopRepSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(TopRepSpacing.md),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(TopRepSpacing.md),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_warning),
                    contentDescription = null,
                    tint = colors.onErrorContainer,
                    modifier = Modifier.size(TopRepSpacing.xl),
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onErrorContainer,
                    modifier = Modifier.weight(1f),
                )
            }
            TopRepButton(
                text = resolvedRetryLabel,
                onClick = onRetry,
                modifier = Modifier.align(Alignment.End),
                style = TopRepButtonStyle.Outlined,
            )
        }
    }
}
