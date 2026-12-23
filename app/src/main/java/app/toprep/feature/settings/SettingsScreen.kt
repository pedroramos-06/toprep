package app.toprep.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.toprep.R
import app.toprep.core.design.TopRepSpacing
import app.toprep.core.design.components.TopRepFormRow
import app.toprep.core.design.components.TopRepSelector
import app.toprep.core.ui.ErrorState
import app.toprep.core.ui.LoadingState
import app.toprep.domain.model.RepStyle

@Composable
fun SettingsScreenRoute(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    SettingsScreen(
        uiState = uiState,
        onDefaultRepStyleSelected = viewModel::selectDefaultRepStyle,
        onRetry = viewModel::retry,
        modifier = modifier,
    )
}

@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    onDefaultRepStyleSelected: (RepStyle) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (uiState) {
        SettingsUiState.Loading -> {
            LoadingState(modifier = modifier)
        }

        SettingsUiState.Error -> {
            ErrorState(
                message = stringResource(R.string.settings_load_error),
                onRetry = onRetry,
                modifier =
                    modifier
                        .fillMaxSize()
                        .padding(TopRepSpacing.lg),
            )
        }

        is SettingsUiState.Content -> {
            SettingsContent(
                defaultRepStyle = uiState.defaultRepStyle,
                onDefaultRepStyleSelected = onDefaultRepStyleSelected,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun SettingsContent(
    defaultRepStyle: RepStyle,
    onDefaultRepStyleSelected: (RepStyle) -> Unit,
    modifier: Modifier = Modifier,
) {
    val choices = RepStyle.entries.map { style -> style to stringResource(style.labelRes()) }
    val selectedLabel = stringResource(defaultRepStyle.labelRes())

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState()),
    ) {
        TopRepSelector(
            title = stringResource(R.string.settings_default_rep_style_title),
            supportingText = stringResource(R.string.settings_default_rep_style_supporting),
            selectedOption = selectedLabel,
            options = choices.map { (_, label) -> label },
            onOptionSelected = { label ->
                choices
                    .firstOrNull { (_, optionLabel) -> optionLabel == label }
                    ?.let { (style, _) -> onDefaultRepStyleSelected(style) }
            },
        )
        TopRepFormRow(
            title = stringResource(R.string.settings_weight_unit_title),
            supportingText = stringResource(R.string.settings_weight_unit_supporting),
            value = stringResource(R.string.settings_weight_unit_value),
        )
    }
}

@StringRes
private fun RepStyle.labelRes(): Int = when (this) {
    RepStyle.STRENGTH -> R.string.rep_style_strength
    RepStyle.HYPERTROPHY -> R.string.rep_style_hypertrophy
    RepStyle.ENDURANCE -> R.string.rep_style_endurance
}
