package app.toprep.feature.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.toprep.R
import app.toprep.core.design.TopRepSpacing
import app.toprep.core.design.TopRepStroke
import app.toprep.core.design.components.TopRepButton
import app.toprep.core.design.components.TopRepButtonStyle
import app.toprep.core.ui.ErrorState

internal const val SIGN_IN_BRAND_TEST_TAG = "signInBrand"
internal const val SIGN_IN_CONTINUE_TEST_TAG = "signInContinue"

@Composable
fun SignInScreenRoute(
    modifier: Modifier = Modifier,
    viewModel: AuthViewModel = hiltViewModel(),
    policyLinkOpener: PolicyLinkOpener = rememberPolicyLinkOpener(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activityContext = remember(context) { context.findActivity() }

    SignInScreen(
        uiState = uiState,
        onContinueWithGoogle = { viewModel.signIn(activityContext) },
        onRetry = { viewModel.signIn(activityContext) },
        onPrivacyPolicyClick = {
            policyLinkOpener.open(activityContext ?: context, uiState.privacyPolicyUrl)
        },
        onTermsClick = {
            policyLinkOpener.open(activityContext ?: context, uiState.termsUrl)
        },
        modifier = modifier,
    )
}

@Composable
private fun rememberPolicyLinkOpener(): PolicyLinkOpener = remember { CustomTabsPolicyLinkOpener() }

@Composable
fun SignInScreen(
    uiState: SignInUiState,
    onContinueWithGoogle: () -> Unit,
    onRetry: () -> Unit,
    onPrivacyPolicyClick: () -> Unit,
    onTermsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val status = uiState.status
    val isSigningIn = status == SignInStatus.SigningIn

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.background)
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TopRepSpacing.lg)
                .padding(top = TopRepSpacing.xl, bottom = TopRepSpacing.xl),
    ) {
        SignInBrandMark()
        Spacer(Modifier.height(TopRepSpacing.lg))
        HorizontalDivider(
            thickness = TopRepStroke.hairline,
            color = colors.outlineVariant,
        )
        Spacer(Modifier.height(TopRepSpacing.xl))
        Text(
            text = stringResource(R.string.sign_in_purpose),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onBackground,
        )
        Spacer(Modifier.height(TopRepSpacing.xl))
        if (status is SignInStatus.Error) {
            ErrorState(
                message = stringResource(status.messageRes),
                onRetry = onRetry,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(TopRepSpacing.lg))
        }
        TopRepButton(
            text = stringResource(R.string.sign_in_continue_google),
            onClick = onContinueWithGoogle,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag(SIGN_IN_CONTINUE_TEST_TAG),
            loading = isSigningIn,
        )
        Spacer(Modifier.height(TopRepSpacing.xl))
        HorizontalDivider(
            thickness = TopRepStroke.hairline,
            color = colors.outlineVariant,
        )
        Spacer(Modifier.height(TopRepSpacing.sm))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(TopRepSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(TopRepSpacing.xs),
        ) {
            TopRepButton(
                text = stringResource(R.string.sign_in_privacy_policy),
                onClick = onPrivacyPolicyClick,
                style = TopRepButtonStyle.Text,
            )
            TopRepButton(
                text = stringResource(R.string.sign_in_terms),
                onClick = onTermsClick,
                style = TopRepButtonStyle.Text,
            )
        }
    }
}

@Composable
private fun SignInBrandMark(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TopRepSpacing.md),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_splash),
            contentDescription = null,
            tint = colors.onBackground,
            modifier =
                Modifier
                    .size(TopRepSpacing.xxl)
                    .testTag(SIGN_IN_BRAND_TEST_TAG),
        )
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineLarge,
            color = colors.onBackground,
            modifier = Modifier.semantics { heading() },
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
