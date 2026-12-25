package app.toprep.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.toprep.R
import app.toprep.core.design.TopRepRadius
import app.toprep.core.design.TopRepSpacing
import app.toprep.core.design.components.TopRepButton
import app.toprep.core.design.components.TopRepButtonStyle
import app.toprep.core.design.components.TopRepFormRow
import app.toprep.core.design.components.TopRepSelector
import app.toprep.core.ui.ErrorState
import app.toprep.core.ui.LoadingState
import app.toprep.core.ui.labelRes
import app.toprep.domain.model.RepStyle

internal const val SETTINGS_SIGN_OUT_TEST_TAG = "settingsSignOut"
internal const val SIGN_OUT_DIALOG_TEST_TAG = "signOutDialog"
internal const val SIGN_OUT_CONFIRM_TEST_TAG = "signOutConfirm"
internal const val SIGN_OUT_CANCEL_TEST_TAG = "signOutCancel"
internal const val SETTINGS_DELETE_ACCOUNT_TEST_TAG = "settingsDeleteAccount"
internal const val DELETE_ACCOUNT_DIALOG_TEST_TAG = "deleteAccountDialog"
internal const val DELETE_ACCOUNT_CONFIRM_TEST_TAG = "deleteAccountConfirm"
internal const val DELETE_ACCOUNT_CANCEL_TEST_TAG = "deleteAccountCancel"
internal const val DELETE_ACCOUNT_OFFLINE_TEST_TAG = "deleteAccountOffline"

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
        onConfirmSignOut = viewModel::signOut,
        onConfirmDeleteAccount = viewModel::deleteAccount,
        modifier = modifier,
    )
}

@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    onDefaultRepStyleSelected: (RepStyle) -> Unit,
    onRetry: () -> Unit,
    onConfirmSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    onConfirmDeleteAccount: () -> Unit = {},
) {
    when (uiState) {
        SettingsUiState.Loading -> {
            LoadingState(modifier = modifier)
        }

        SettingsUiState.Error -> {
            ErrorState(
                message = stringResource(R.string.settings_load_error),
                onRetry = onRetry,
                modifier = modifier.padding(TopRepSpacing.lg),
            )
        }

        is SettingsUiState.Content -> {
            SettingsContent(
                defaultRepStyle = uiState.defaultRepStyle,
                isSigningOut = uiState.isSigningOut,
                signOutError = uiState.signOutError,
                isDeletingAccount = uiState.isDeletingAccount,
                deleteAccountError = uiState.deleteAccountError,
                isOffline = uiState.isOffline,
                onDefaultRepStyleSelected = onDefaultRepStyleSelected,
                onConfirmSignOut = onConfirmSignOut,
                onConfirmDeleteAccount = onConfirmDeleteAccount,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun SettingsContent(
    defaultRepStyle: RepStyle,
    isSigningOut: Boolean,
    signOutError: Boolean,
    isDeletingAccount: Boolean,
    deleteAccountError: Boolean,
    isOffline: Boolean,
    onDefaultRepStyleSelected: (RepStyle) -> Unit,
    onConfirmSignOut: () -> Unit,
    onConfirmDeleteAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val choices = RepStyle.entries.map { style -> stringResource(style.labelRes()) }
    val selectedIndex = RepStyle.entries.indexOf(defaultRepStyle)
    var showSignOutDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteAccountDialog by rememberSaveable { mutableStateOf(false) }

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
            selectedOption = choices[selectedIndex],
            options = choices,
            onOptionSelected = { index -> onDefaultRepStyleSelected(RepStyle.entries[index]) },
        )
        TopRepFormRow(
            title = stringResource(R.string.settings_weight_unit_title),
            supportingText = stringResource(R.string.settings_weight_unit_supporting),
            value = stringResource(R.string.settings_weight_unit_value),
        )
        if (signOutError) {
            ErrorState(
                message = stringResource(R.string.settings_sign_out_error),
                onRetry = { showSignOutDialog = true },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TopRepSpacing.lg, vertical = TopRepSpacing.lg),
            )
        }
        TopRepButton(
            text = stringResource(R.string.settings_sign_out),
            onClick = { showSignOutDialog = true },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = TopRepSpacing.lg, top = TopRepSpacing.xl, end = TopRepSpacing.lg)
                    .testTag(SETTINGS_SIGN_OUT_TEST_TAG),
            style = TopRepButtonStyle.Outlined,
            enabled = !isSigningOut && !isDeletingAccount,
            loading = isSigningOut,
        )
        if (deleteAccountError) {
            ErrorState(
                message = stringResource(R.string.settings_delete_account_error),
                onRetry = { showDeleteAccountDialog = true },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TopRepSpacing.lg, vertical = TopRepSpacing.lg),
            )
        }
        if (isOffline) {
            Text(
                text = stringResource(R.string.settings_delete_account_offline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(start = TopRepSpacing.lg, top = TopRepSpacing.lg, end = TopRepSpacing.lg)
                        .testTag(DELETE_ACCOUNT_OFFLINE_TEST_TAG),
            )
        }
        TopRepButton(
            text = stringResource(R.string.settings_delete_account),
            onClick = { showDeleteAccountDialog = true },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TopRepSpacing.lg, vertical = TopRepSpacing.xl)
                    .testTag(SETTINGS_DELETE_ACCOUNT_TEST_TAG),
            style = TopRepButtonStyle.Destructive,
            enabled = !isDeletingAccount && !isSigningOut && !isOffline,
            loading = isDeletingAccount,
        )
    }

    if (showSignOutDialog) {
        SignOutConfirmationDialog(
            onDismiss = { showSignOutDialog = false },
            onConfirm = {
                showSignOutDialog = false
                onConfirmSignOut()
            },
        )
    }

    if (showDeleteAccountDialog) {
        DeleteAccountConfirmationDialog(
            isOffline = isOffline,
            onDismiss = { showDeleteAccountDialog = false },
            onConfirm = {
                showDeleteAccountDialog = false
                onConfirmDeleteAccount()
            },
        )
    }
}

@Composable
private fun SignOutConfirmationDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(SIGN_OUT_DIALOG_TEST_TAG),
        containerColor = colors.surfaceContainerHigh,
        shape = RoundedCornerShape(TopRepRadius.xl),
        title = {
            Text(
                text = stringResource(R.string.settings_sign_out_title),
                style = MaterialTheme.typography.headlineSmall,
                color = colors.onSurface,
            )
        },
        text = {
            Text(
                text = stringResource(R.string.settings_sign_out_dialog_body),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        },
        confirmButton = {
            // Sign-out irreversibly clears local (including unsynced) data, so it uses the
            // destructive error label required by DESIGN.md.
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                modifier = Modifier.testTag(SIGN_OUT_CONFIRM_TEST_TAG),
            ) {
                Text(
                    text = stringResource(R.string.settings_sign_out),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(SIGN_OUT_CANCEL_TEST_TAG),
            ) {
                Text(
                    text = stringResource(R.string.action_cancel),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
    )
}

@Composable
private fun DeleteAccountConfirmationDialog(
    isOffline: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(DELETE_ACCOUNT_DIALOG_TEST_TAG),
        containerColor = colors.surfaceContainerHigh,
        shape = RoundedCornerShape(TopRepRadius.xl),
        title = {
            Text(
                text = stringResource(R.string.settings_delete_account_title),
                style = MaterialTheme.typography.headlineSmall,
                color = colors.onSurface,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(TopRepSpacing.sm)) {
                Text(
                    text = stringResource(R.string.settings_delete_account_dialog_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                if (isOffline) {
                    Text(
                        text = stringResource(R.string.settings_delete_account_offline),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !isOffline,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                modifier = Modifier.testTag(DELETE_ACCOUNT_CONFIRM_TEST_TAG),
            ) {
                Text(
                    text = stringResource(R.string.settings_delete_account),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(DELETE_ACCOUNT_CANCEL_TEST_TAG),
            ) {
                Text(
                    text = stringResource(R.string.action_cancel),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
    )
}
