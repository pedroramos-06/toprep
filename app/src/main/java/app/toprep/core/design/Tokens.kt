package app.toprep.core.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class TopRepExtendedColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
)

val TopRepLightExtendedColors =
    TopRepExtendedColors(
        success = Color(0xFF2E6B4E),
        onSuccess = Color(0xFFFFFFFF),
        successContainer = Color(0xFFC9E7D5),
        onSuccessContainer = Color(0xFF0B2E1D),
        warning = Color(0xFF8A5A00),
        onWarning = Color(0xFFFFFFFF),
        warningContainer = Color(0xFFFFE0A6),
        onWarningContainer = Color(0xFF2D1E00),
    )

val TopRepDarkExtendedColors =
    TopRepExtendedColors(
        success = Color(0xFF8ED6B2),
        onSuccess = Color(0xFF003826),
        successContainer = Color(0xFF154D39),
        onSuccessContainer = Color(0xFFAAF3CD),
        warning = Color(0xFFF2C464),
        onWarning = Color(0xFF453000),
        warningContainer = Color(0xFF614600),
        onWarningContainer = Color(0xFFFFE08F),
    )

object TopRepGoogleButtonColors {
    val container: Color = Color(0xFFFFFFFF)
    val content: Color = Color(0xFF1F1F1F)
}

object TopRepRadius {
    val xs: Dp = 4.dp
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val lg: Dp = 16.dp
    val xl: Dp = 24.dp
    val full: Dp = 999.dp
}

object TopRepSpacing {
    val xs: Dp = 4.dp
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val lg: Dp = 16.dp
    val xl: Dp = 24.dp
    val xxl: Dp = 32.dp
    val xxxl: Dp = 48.dp
}

object TopRepStroke {
    val hairline: Dp = 1.dp
    val emphasis: Dp = 2.dp
}
