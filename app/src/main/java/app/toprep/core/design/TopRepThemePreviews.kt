package app.toprep.core.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview

@Preview(name = "TopRep light", showBackground = true)
@Composable
private fun TopRepLightThemePreview() {
    TopRepTheme(darkTheme = false) {
        TopRepThemePreviewContent()
    }
}

@Preview(name = "TopRep dark", showBackground = true)
@Composable
private fun TopRepDarkThemePreview() {
    TopRepTheme(darkTheme = true) {
        TopRepThemePreviewContent()
    }
}

@Composable
private fun TopRepThemePreviewContent() {
    val colors = MaterialTheme.colorScheme
    val extended = MaterialTheme.topRepColors
    Surface(color = colors.background, contentColor = colors.onBackground) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(TopRepSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(TopRepSpacing.md),
        ) {
            Text(text = "TopRep", style = MaterialTheme.typography.headlineMedium)
            Text(text = "NEXT 82.5 kg", style = MaterialTheme.typography.titleLarge, color = colors.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(TopRepSpacing.sm)) {
                Swatch(colors.primary)
                Swatch(colors.primaryContainer)
                Swatch(colors.error)
                Swatch(extended.success)
                Swatch(extended.warning)
            }
            Surface(color = colors.surfaceContainerLow, shape = RoundedCornerShape(TopRepRadius.md)) {
                Text(
                    text = "Surface container low",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(TopRepSpacing.lg),
                )
            }
        }
    }
}

@Composable
private fun Swatch(color: Color) {
    Box(
        modifier =
            Modifier
                .size(TopRepSpacing.xl)
                .background(color, RoundedCornerShape(TopRepRadius.xs)),
    )
}
