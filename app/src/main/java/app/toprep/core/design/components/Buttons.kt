package app.toprep.core.design.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.toprep.R
import app.toprep.core.design.TopRepRadius
import app.toprep.core.design.TopRepSpacing
import app.toprep.core.design.TopRepStroke

/** Button variants from DESIGN.md. [Filled] is the primary action; [Tonal] is the secondary action. */
enum class TopRepButtonStyle {
    Filled,
    Tonal,
    Outlined,
    Text,
    Destructive,
}

private const val DISABLED_CONTAINER_ALPHA = 0.12f
private const val DISABLED_CONTENT_ALPHA = 0.38f

@Composable
fun TopRepButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: TopRepButtonStyle = TopRepButtonStyle.Filled,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(TopRepRadius.full)
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val buttonModifier =
        modifier
            .heightIn(min = TopRepSpacing.xxxl)
            .then(
                if (focused) {
                    Modifier.border(TopRepStroke.emphasis, colors.primary, shape)
                } else {
                    Modifier
                },
            )
    val contentPadding =
        PaddingValues(
            horizontal = if (style == TopRepButtonStyle.Text) TopRepSpacing.md else TopRepSpacing.xl,
            vertical = TopRepSpacing.sm,
        )
    val disabledContainer = colors.onSurface.copy(alpha = DISABLED_CONTAINER_ALPHA)
    val disabledContent = colors.onSurface.copy(alpha = DISABLED_CONTENT_ALPHA)
    val contentColor =
        when (style) {
            TopRepButtonStyle.Filled -> colors.onPrimary
            TopRepButtonStyle.Tonal -> colors.onPrimaryContainer
            TopRepButtonStyle.Outlined, TopRepButtonStyle.Text -> colors.primary
            TopRepButtonStyle.Destructive -> colors.onError
        }
    val indicatorColor = if (enabled) contentColor else disabledContent
    val handleClick = { if (!loading && enabled) onClick() }

    when (style) {
        TopRepButtonStyle.Filled -> {
            Button(
                onClick = handleClick,
                modifier = buttonModifier,
                enabled = enabled,
                shape = shape,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                        disabledContainerColor = disabledContainer,
                        disabledContentColor = disabledContent,
                    ),
                contentPadding = contentPadding,
                interactionSource = interactionSource,
            ) {
                ButtonLabel(text = text, loading = loading, indicatorColor = indicatorColor)
            }
        }

        TopRepButtonStyle.Tonal -> {
            FilledTonalButton(
                onClick = handleClick,
                modifier = buttonModifier,
                enabled = enabled,
                shape = shape,
                colors =
                    ButtonDefaults.filledTonalButtonColors(
                        containerColor = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                        disabledContainerColor = disabledContainer,
                        disabledContentColor = disabledContent,
                    ),
                contentPadding = contentPadding,
                interactionSource = interactionSource,
            ) {
                ButtonLabel(text = text, loading = loading, indicatorColor = indicatorColor)
            }
        }

        TopRepButtonStyle.Outlined -> {
            OutlinedButton(
                onClick = handleClick,
                modifier = buttonModifier,
                enabled = enabled,
                shape = shape,
                colors =
                    ButtonDefaults.outlinedButtonColors(
                        containerColor = colors.surface,
                        contentColor = colors.primary,
                        disabledContainerColor = disabledContainer,
                        disabledContentColor = disabledContent,
                    ),
                border =
                    BorderStroke(
                        width = TopRepStroke.hairline,
                        color = if (enabled) colors.outline else colors.outline.copy(alpha = DISABLED_CONTENT_ALPHA),
                    ),
                contentPadding = contentPadding,
                interactionSource = interactionSource,
            ) {
                ButtonLabel(text = text, loading = loading, indicatorColor = indicatorColor)
            }
        }

        TopRepButtonStyle.Text -> {
            TextButton(
                onClick = handleClick,
                modifier = buttonModifier,
                enabled = enabled,
                shape = shape,
                colors =
                    ButtonDefaults.textButtonColors(
                        contentColor = colors.primary,
                        disabledContentColor = disabledContent,
                    ),
                contentPadding = contentPadding,
                interactionSource = interactionSource,
            ) {
                ButtonLabel(text = text, loading = loading, indicatorColor = indicatorColor)
            }
        }

        TopRepButtonStyle.Destructive -> {
            Button(
                onClick = handleClick,
                modifier = buttonModifier,
                enabled = enabled,
                shape = shape,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colors.error,
                        contentColor = colors.onError,
                        disabledContainerColor = disabledContainer,
                        disabledContentColor = disabledContent,
                    ),
                contentPadding = contentPadding,
                interactionSource = interactionSource,
            ) {
                ButtonLabel(text = text, loading = loading, indicatorColor = indicatorColor)
            }
        }
    }
}

@Composable
private fun ButtonLabel(
    text: String,
    loading: Boolean,
    indicatorColor: Color,
) {
    Box(contentAlignment = Alignment.Center) {
        val labelModifier =
            Modifier
                .alpha(if (loading) 0f else 1f)
                .then(if (loading) Modifier.clearAndSetSemantics {} else Modifier)
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            modifier = labelModifier,
        )
        if (loading) {
            val loadingDescription = stringResource(R.string.action_loading)
            CircularProgressIndicator(
                modifier =
                    Modifier
                        .size(TopRepSpacing.lg)
                        .semantics { contentDescription = loadingDescription },
                color = indicatorColor,
                strokeWidth = TopRepStroke.emphasis,
            )
        }
    }
}
