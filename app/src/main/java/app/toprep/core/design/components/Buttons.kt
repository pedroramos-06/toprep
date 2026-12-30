package app.toprep.core.design.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import app.toprep.R
import app.toprep.core.design.TopRepGoogleButtonColors
import app.toprep.core.design.TopRepRadius
import app.toprep.core.design.TopRepSpacing
import app.toprep.core.design.TopRepStroke

/** Button variants from DESIGN.md. [Filled] is the primary action; [Tonal] is the secondary action. */
enum class TopRepButtonStyle {
    Filled,
    Tonal,
    Outlined,
    Text,
    TextMuted,
    Google,
    Destructive,
}

private const val DISABLED_CONTAINER_ALPHA = 0.12f
private const val DISABLED_CONTENT_ALPHA = 0.38f

internal data class TopRepButtonBorder(
    val color: Color,
    val disabledColor: Color,
    val width: Dp,
)

internal data class TopRepButtonTokens(
    val containerColor: Color,
    val contentColor: Color,
    val disabledContainerColor: Color,
    val disabledContentColor: Color,
    val border: TopRepButtonBorder?,
    val contentHorizontalPadding: Dp,
    val focusRingColor: Color,
    val focusRingWidth: Dp,
)

internal fun topRepButtonTokens(
    style: TopRepButtonStyle,
    colors: ColorScheme,
): TopRepButtonTokens = when (style) {
    TopRepButtonStyle.Filled -> {
        buttonTokens(colors, colors.primary, colors.onPrimary)
    }

    TopRepButtonStyle.Tonal -> {
        buttonTokens(colors, colors.primaryContainer, colors.onPrimaryContainer)
    }

    TopRepButtonStyle.Outlined -> {
        buttonTokens(
            colors = colors,
            containerColor = colors.surface,
            contentColor = colors.primary,
            border =
                TopRepButtonBorder(
                    color = colors.outline,
                    disabledColor = colors.outline.copy(alpha = DISABLED_CONTENT_ALPHA),
                    width = TopRepStroke.hairline,
                ),
        )
    }

    TopRepButtonStyle.Text -> {
        buttonTokens(
            colors = colors,
            containerColor = Color.Transparent,
            contentColor = colors.primary,
            contentHorizontalPadding = TopRepSpacing.md,
            disabledContainerColor = Color.Transparent,
        )
    }

    TopRepButtonStyle.TextMuted -> {
        buttonTokens(
            colors = colors,
            containerColor = Color.Transparent,
            contentColor = colors.onSurfaceVariant,
            contentHorizontalPadding = TopRepSpacing.md,
            disabledContainerColor = Color.Transparent,
        )
    }

    TopRepButtonStyle.Google -> {
        buttonTokens(
            colors = colors,
            containerColor = TopRepGoogleButtonColors.container,
            contentColor = TopRepGoogleButtonColors.content,
            border =
                TopRepButtonBorder(
                    color = colors.outline,
                    disabledColor = colors.outline.copy(alpha = DISABLED_CONTENT_ALPHA),
                    width = TopRepStroke.hairline,
                ),
            disabledContainerColor = TopRepGoogleButtonColors.container.copy(alpha = DISABLED_CONTAINER_ALPHA),
            disabledContentColor = TopRepGoogleButtonColors.content.copy(alpha = DISABLED_CONTENT_ALPHA),
        )
    }

    TopRepButtonStyle.Destructive -> {
        buttonTokens(colors, colors.error, colors.onError)
    }
}

private fun buttonTokens(
    colors: ColorScheme,
    containerColor: Color,
    contentColor: Color,
    contentHorizontalPadding: Dp = TopRepSpacing.xl,
    border: TopRepButtonBorder? = null,
    disabledContainerColor: Color = colors.onSurface.copy(alpha = DISABLED_CONTAINER_ALPHA),
    disabledContentColor: Color = colors.onSurface.copy(alpha = DISABLED_CONTENT_ALPHA),
): TopRepButtonTokens = TopRepButtonTokens(
    containerColor = containerColor,
    contentColor = contentColor,
    disabledContainerColor = disabledContainerColor,
    disabledContentColor = disabledContentColor,
    border = border,
    contentHorizontalPadding = contentHorizontalPadding,
    focusRingColor = colors.primary,
    focusRingWidth = TopRepStroke.emphasis,
)

@Composable
fun TopRepButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: TopRepButtonStyle = TopRepButtonStyle.Filled,
    enabled: Boolean = true,
    loading: Boolean = false,
    @DrawableRes leadingIconRes: Int? = null,
) {
    val colors = MaterialTheme.colorScheme
    val tokens = topRepButtonTokens(style, colors)
    val shape = RoundedCornerShape(TopRepRadius.full)
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val buttonModifier =
        modifier
            .heightIn(min = TopRepSpacing.xxxl)
            .then(
                if (focused) {
                    Modifier.border(tokens.focusRingWidth, tokens.focusRingColor, shape)
                } else {
                    Modifier
                },
            )
    val contentPadding =
        PaddingValues(
            horizontal = tokens.contentHorizontalPadding,
            vertical = TopRepSpacing.sm,
        )
    val indicatorColor = if (enabled) tokens.contentColor else tokens.disabledContentColor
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
                        containerColor = tokens.containerColor,
                        contentColor = tokens.contentColor,
                        disabledContainerColor = tokens.disabledContainerColor,
                        disabledContentColor = tokens.disabledContentColor,
                    ),
                contentPadding = contentPadding,
                interactionSource = interactionSource,
            ) {
                ButtonLabel(
                    text = text,
                    loading = loading,
                    indicatorColor = indicatorColor,
                    leadingIconRes = leadingIconRes,
                )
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
                        containerColor = tokens.containerColor,
                        contentColor = tokens.contentColor,
                        disabledContainerColor = tokens.disabledContainerColor,
                        disabledContentColor = tokens.disabledContentColor,
                    ),
                contentPadding = contentPadding,
                interactionSource = interactionSource,
            ) {
                ButtonLabel(
                    text = text,
                    loading = loading,
                    indicatorColor = indicatorColor,
                    leadingIconRes = leadingIconRes,
                )
            }
        }

        TopRepButtonStyle.Outlined, TopRepButtonStyle.Google -> {
            OutlinedButton(
                onClick = handleClick,
                modifier = buttonModifier,
                enabled = enabled,
                shape = shape,
                colors =
                    ButtonDefaults.outlinedButtonColors(
                        containerColor = tokens.containerColor,
                        contentColor = tokens.contentColor,
                        disabledContainerColor = tokens.disabledContainerColor,
                        disabledContentColor = tokens.disabledContentColor,
                    ),
                border =
                    tokens.border?.let { border ->
                        BorderStroke(
                            width = border.width,
                            color = if (enabled) border.color else border.disabledColor,
                        )
                    },
                contentPadding = contentPadding,
                interactionSource = interactionSource,
            ) {
                ButtonLabel(
                    text = text,
                    loading = loading,
                    indicatorColor = indicatorColor,
                    leadingIconRes = leadingIconRes,
                )
            }
        }

        TopRepButtonStyle.Text, TopRepButtonStyle.TextMuted -> {
            TextButton(
                onClick = handleClick,
                modifier = buttonModifier,
                enabled = enabled,
                shape = shape,
                colors =
                    ButtonDefaults.textButtonColors(
                        containerColor = tokens.containerColor,
                        contentColor = tokens.contentColor,
                        disabledContainerColor = tokens.disabledContainerColor,
                        disabledContentColor = tokens.disabledContentColor,
                    ),
                contentPadding = contentPadding,
                interactionSource = interactionSource,
            ) {
                ButtonLabel(
                    text = text,
                    loading = loading,
                    indicatorColor = indicatorColor,
                    leadingIconRes = leadingIconRes,
                )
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
                        containerColor = tokens.containerColor,
                        contentColor = tokens.contentColor,
                        disabledContainerColor = tokens.disabledContainerColor,
                        disabledContentColor = tokens.disabledContentColor,
                    ),
                contentPadding = contentPadding,
                interactionSource = interactionSource,
            ) {
                ButtonLabel(
                    text = text,
                    loading = loading,
                    indicatorColor = indicatorColor,
                    leadingIconRes = leadingIconRes,
                )
            }
        }
    }
}

@Composable
private fun ButtonLabel(
    text: String,
    loading: Boolean,
    indicatorColor: Color,
    @DrawableRes leadingIconRes: Int?,
) {
    Box(contentAlignment = Alignment.Center) {
        Row(
            modifier =
                Modifier
                    .alpha(if (loading) 0f else 1f)
                    .then(if (loading) Modifier.clearAndSetSemantics {} else Modifier),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TopRepSpacing.sm),
        ) {
            if (leadingIconRes != null) {
                Icon(
                    painter = painterResource(leadingIconRes),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(TopRepSpacing.xl),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
            )
        }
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
