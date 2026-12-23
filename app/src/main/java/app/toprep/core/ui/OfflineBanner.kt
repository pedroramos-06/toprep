package app.toprep.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.toprep.R
import app.toprep.core.design.TopRepSpacing
import app.toprep.core.design.topRepColors

@Composable
fun OfflineBanner(
    isOffline: Boolean,
    hasPendingSync: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!isOffline || !hasPendingSync) return
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.topRepColors.warningContainer,
        contentColor = MaterialTheme.topRepColors.onWarningContainer,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TopRepSpacing.lg, vertical = TopRepSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TopRepSpacing.sm),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_cloud_slash),
                contentDescription = null,
                modifier = Modifier.size(TopRepSpacing.xl),
            )
            Text(
                text = stringResource(R.string.offline_banner_message),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
