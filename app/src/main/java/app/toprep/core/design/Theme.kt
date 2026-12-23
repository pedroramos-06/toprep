package app.toprep.core.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val TopRepLightColorScheme: ColorScheme =
    lightColorScheme(
        primary = Color(0xFFC8102E),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDAD6),
        onPrimaryContainer = Color(0xFF410005),
        secondary = Color(0xFF4A565C),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFD8E2E8),
        onSecondaryContainer = Color(0xFF111C21),
        tertiary = Color(0xFF3E5D78),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFD0E4F8),
        onTertiaryContainer = Color(0xFF0C2C44),
        error = Color(0xFF8A2020),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD5),
        onErrorContainer = Color(0xFF3F0000),
        background = Color(0xFFF4F2EC),
        onBackground = Color(0xFF14171A),
        surface = Color(0xFFFBFAF6),
        onSurface = Color(0xFF14171A),
        surfaceVariant = Color(0xFFE3E1DA),
        onSurfaceVariant = Color(0xFF484D52),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF4F2EC),
        surfaceContainer = Color(0xFFEEECE5),
        surfaceContainerHigh = Color(0xFFE7E5DE),
        surfaceContainerHighest = Color(0xFFE0DED7),
        outline = Color(0xFF73787D),
        outlineVariant = Color(0xFFC5C6C0),
        inverseSurface = Color(0xFF2A2F33),
        inverseOnSurface = Color(0xFFF3F1EA),
        inversePrimary = Color(0xFFFF8A80),
        scrim = Color(0xFF000000),
        surfaceTint = Color(0xFFFBFAF6),
        surfaceBright = Color(0xFFFFFFFF),
        surfaceDim = Color(0xFFE0DED7),
    )

val TopRepDarkColorScheme: ColorScheme =
    darkColorScheme(
        primary = Color(0xFFFF8A80),
        onPrimary = Color(0xFF3D0004),
        primaryContainer = Color(0xFF7A001B),
        onPrimaryContainer = Color(0xFFFFDAD6),
        secondary = Color(0xFFBCC8CF),
        onSecondary = Color(0xFF253137),
        secondaryContainer = Color(0xFF3B484E),
        onSecondaryContainer = Color(0xFFD8E2E8),
        tertiary = Color(0xFFA9CBEA),
        onTertiary = Color(0xFF0E344F),
        tertiaryContainer = Color(0xFF274B67),
        onTertiaryContainer = Color(0xFFCEE5FA),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF520005),
        errorContainer = Color(0xFF6E0012),
        onErrorContainer = Color(0xFFFFDAD5),
        background = Color(0xFF0E1011),
        onBackground = Color(0xFFE8E6DF),
        surface = Color(0xFF121517),
        onSurface = Color(0xFFE8E6DF),
        surfaceVariant = Color(0xFF3D4348),
        onSurfaceVariant = Color(0xFFC1C7CC),
        surfaceContainerLowest = Color(0xFF0A0C0D),
        surfaceContainerLow = Color(0xFF16191B),
        surfaceContainer = Color(0xFF1B1F21),
        surfaceContainerHigh = Color(0xFF252A2D),
        surfaceContainerHighest = Color(0xFF30363A),
        outline = Color(0xFF8B9298),
        outlineVariant = Color(0xFF3F464B),
        inverseSurface = Color(0xFFE8E6DF),
        inverseOnSurface = Color(0xFF2A2F33),
        inversePrimary = Color(0xFFC8102E),
        scrim = Color(0xFF000000),
        surfaceTint = Color(0xFF121517),
        surfaceBright = Color(0xFF30363A),
        surfaceDim = Color(0xFF0A0C0D),
    )

val TopRepShapes: Shapes =
    Shapes(
        extraSmall = RoundedCornerShape(TopRepRadius.xs),
        small = RoundedCornerShape(TopRepRadius.sm),
        medium = RoundedCornerShape(TopRepRadius.md),
        large = RoundedCornerShape(TopRepRadius.lg),
        extraLarge = RoundedCornerShape(TopRepRadius.xl),
    )

val LocalTopRepColors = staticCompositionLocalOf { TopRepLightExtendedColors }

val MaterialTheme.topRepColors: TopRepExtendedColors
    @Composable
    @ReadOnlyComposable
    get() = LocalTopRepColors.current

object TopRepTheme {
    @Composable
    operator fun invoke(
        darkTheme: Boolean = isSystemInDarkTheme(),
        content: @Composable () -> Unit,
    ) {
        CompositionLocalProvider(
            LocalTopRepColors provides if (darkTheme) TopRepDarkExtendedColors else TopRepLightExtendedColors,
        ) {
            MaterialTheme(
                colorScheme = if (darkTheme) TopRepDarkColorScheme else TopRepLightColorScheme,
                typography = TopRepTypography,
                shapes = TopRepShapes,
                content = content,
            )
        }
    }
}
