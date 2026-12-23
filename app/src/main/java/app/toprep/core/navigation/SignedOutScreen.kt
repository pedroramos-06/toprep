package app.toprep.core.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.toprep.R
import app.toprep.core.design.components.TopRepTopAppBar
import app.toprep.core.ui.EmptyState

@Composable
fun SignedOutScreen(modifier: Modifier = Modifier) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { TopRepTopAppBar(title = stringResource(R.string.app_name)) },
    ) { innerPadding ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            contentAlignment = Alignment.Center,
        ) {
            EmptyState(
                iconRes = R.drawable.ic_routines_filled,
                title = stringResource(R.string.signed_out_title),
                message = stringResource(R.string.signed_out_message),
            )
        }
    }
}
