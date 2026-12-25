package app.toprep.feature.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.toprep.R
import app.toprep.core.design.TopRepRadius
import app.toprep.core.design.TopRepSpacing
import app.toprep.core.design.TopRepStroke
import app.toprep.core.design.components.TopRepButton
import app.toprep.core.design.components.TopRepFormRow
import app.toprep.core.ui.ErrorState
import app.toprep.core.ui.LoadingState
import app.toprep.core.ui.labelRes
import app.toprep.core.ui.rangeRes
import app.toprep.domain.model.RepStyle

internal const val ONBOARDING_STYLE_STRENGTH_TEST_TAG = "onboardingStyleStrength"
internal const val ONBOARDING_STYLE_HYPERTROPHY_TEST_TAG = "onboardingStyleHypertrophy"
internal const val ONBOARDING_STYLE_ENDURANCE_TEST_TAG = "onboardingStyleEndurance"
internal const val ONBOARDING_CONTINUE_TEST_TAG = "onboardingContinue"

private const val ENABLED_ALPHA = 1f
private const val DISABLED_CONTENT_ALPHA = 0.38f

@Composable
fun OnboardingScreenRoute(
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.onRouteEntered()
    }

    OnboardingScreen(
        uiState = uiState,
        onStyleSelected = viewModel::selectStyle,
        onContinue = viewModel::submit,
        onRetry = viewModel::retry,
        modifier = modifier,
    )
}

@Composable
fun OnboardingScreen(
    uiState: OnboardingUiState,
    onStyleSelected: (RepStyle) -> Unit,
    onContinue: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.background)
                .systemBarsPadding(),
    ) {
        when (uiState) {
            OnboardingUiState.Loading -> {
                LoadingState(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter),
                )
            }

            OnboardingUiState.LoadError -> {
                ErrorState(
                    message = stringResource(R.string.onboarding_load_error),
                    onRetry = onRetry,
                    modifier =
                        Modifier
                            .align(Alignment.Center)
                            .padding(TopRepSpacing.lg),
                )
            }

            is OnboardingUiState.Content -> {
                OnboardingContent(
                    uiState = uiState,
                    onStyleSelected = onStyleSelected,
                    onContinue = onContinue,
                    onRetry = onRetry,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun OnboardingContent(
    uiState: OnboardingUiState.Content,
    onStyleSelected: (RepStyle) -> Unit,
    onContinue: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TopRepSpacing.lg)
                    .padding(top = TopRepSpacing.xl),
        ) {
            Text(
                text = stringResource(R.string.onboarding_title),
                style = MaterialTheme.typography.headlineLarge,
                color = colors.onBackground,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(TopRepSpacing.sm))
            Text(
                text = stringResource(R.string.onboarding_supporting),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onBackground,
            )
            Spacer(Modifier.height(TopRepSpacing.xl))
            RepStyleChoiceGroup(
                selectedStyle = uiState.selectedStyle,
                enabled = !uiState.isSaving,
                onStyleSelected = onStyleSelected,
            )
        }
        Spacer(Modifier.height(TopRepSpacing.xl))
        TopRepFormRow(
            title = stringResource(R.string.settings_weight_unit_title),
            supportingText = stringResource(R.string.settings_weight_unit_supporting),
            value = stringResource(R.string.settings_weight_unit_value),
        )
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TopRepSpacing.lg)
                    .padding(bottom = TopRepSpacing.xl),
        ) {
            if (uiState.saveError) {
                Spacer(Modifier.height(TopRepSpacing.lg))
                ErrorState(
                    message = stringResource(R.string.onboarding_save_error),
                    onRetry = onRetry,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(TopRepSpacing.xl))
            TopRepButton(
                text = stringResource(R.string.onboarding_continue),
                onClick = onContinue,
                loading = uiState.isSaving,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag(ONBOARDING_CONTINUE_TEST_TAG),
            )
        }
    }
}

@Composable
private fun RepStyleChoiceGroup(
    selectedStyle: RepStyle,
    enabled: Boolean,
    onStyleSelected: (RepStyle) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(TopRepRadius.md)

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .border(TopRepStroke.hairline, colors.outlineVariant, shape)
                .selectableGroup(),
    ) {
        RepStyle.entries.forEachIndexed { index, style ->
            RepStyleChoiceRow(
                style = style,
                selected = style == selectedStyle,
                enabled = enabled,
                onClick = { onStyleSelected(style) },
            )
            if (index < RepStyle.entries.lastIndex) {
                HorizontalDivider(
                    thickness = TopRepStroke.hairline,
                    color = colors.outlineVariant,
                )
            }
        }
    }
}

@Composable
private fun RepStyleChoiceRow(
    style: RepStyle,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val containerColor = if (selected) colors.primaryContainer else colors.surface
    val contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface
    val supportingColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = TopRepSpacing.xxxl + TopRepSpacing.xl)
                .alpha(if (enabled) ENABLED_ALPHA else DISABLED_CONTENT_ALPHA)
                .background(containerColor)
                .selectable(
                    selected = selected,
                    enabled = enabled,
                    role = Role.RadioButton,
                    onClick = onClick,
                ).padding(TopRepSpacing.lg)
                .testTag(style.choiceTestTag()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TopRepSpacing.md),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(TopRepSpacing.xs),
        ) {
            Text(
                text = stringResource(style.labelRes()),
                style = MaterialTheme.typography.titleMedium,
                color = contentColor,
            )
            Text(
                text = stringResource(style.rangeRes()),
                style = MaterialTheme.typography.bodyMedium,
                color = supportingColor,
            )
        }
        if (selected) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(TopRepSpacing.xl),
            )
        }
    }
}

private fun RepStyle.choiceTestTag(): String = when (this) {
    RepStyle.STRENGTH -> ONBOARDING_STYLE_STRENGTH_TEST_TAG
    RepStyle.HYPERTROPHY -> ONBOARDING_STYLE_HYPERTROPHY_TEST_TAG
    RepStyle.ENDURANCE -> ONBOARDING_STYLE_ENDURANCE_TEST_TAG
}
