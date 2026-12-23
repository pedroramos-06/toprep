package app.toprep.core.design

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.toprep.R

val TopRepFontFamily =
    FontFamily(
        Font(R.font.archivo_regular, FontWeight.W400),
        Font(R.font.archivo_semibold, FontWeight.W600),
        Font(R.font.archivo_bold, FontWeight.W700),
    )

private const val TABULAR_NUMERALS = "tnum"

private fun topRepTextStyle(
    fontSize: Int,
    lineHeight: Int,
    fontWeight: FontWeight,
    letterSpacingEm: Double,
): TextStyle = TextStyle(
    fontFamily = TopRepFontFamily,
    fontWeight = fontWeight,
    fontSize = fontSize.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = (fontSize * letterSpacingEm).sp,
    fontFeatureSettings = TABULAR_NUMERALS,
)

val TopRepTypography =
    Typography(
        displayLarge = topRepTextStyle(40, 44, FontWeight.W700, -0.02),
        displayMedium = topRepTextStyle(36, 42, FontWeight.W700, -0.02),
        displaySmall = topRepTextStyle(32, 38, FontWeight.W700, -0.015),
        headlineLarge = topRepTextStyle(28, 34, FontWeight.W700, -0.01),
        headlineMedium = topRepTextStyle(24, 30, FontWeight.W700, -0.01),
        headlineSmall = topRepTextStyle(22, 28, FontWeight.W700, -0.01),
        titleLarge = topRepTextStyle(20, 26, FontWeight.W600, 0.0),
        titleMedium = topRepTextStyle(16, 22, FontWeight.W600, 0.0),
        titleSmall = topRepTextStyle(14, 20, FontWeight.W600, 0.0),
        bodyLarge = topRepTextStyle(16, 24, FontWeight.W400, 0.0),
        bodyMedium = topRepTextStyle(14, 20, FontWeight.W400, 0.0),
        bodySmall = topRepTextStyle(12, 16, FontWeight.W400, 0.0),
        labelLarge = topRepTextStyle(14, 18, FontWeight.W600, 0.01),
        labelMedium = topRepTextStyle(12, 16, FontWeight.W600, 0.04),
        labelSmall = topRepTextStyle(11, 14, FontWeight.W600, 0.04),
    )
