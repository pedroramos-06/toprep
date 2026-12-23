package app.toprep.core.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.toprep.testing.RepoRoot
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class DesignTokensTest {
    private val frontmatter: String = readDesignFrontmatter()

    @Test
    fun lightColorSchemeMatchesEveryDesignColorRole() {
        val expected = parseColors().filterKeys { !it.startsWith("dark-") }
        val designSchemeRoles = expected.keys - extendedColorRoles
        val extendedRoles = expected.keys.filter { it in extendedColorRoles }

        assertThat(designSchemeRoles).containsExactlyElementsIn(colorSchemeRoles)
        assertThat(extendedRoles).containsExactlyElementsIn(extendedColorRoles)

        expected.filterKeys { it in colorSchemeRoles }.forEach { (role, expectedColor) ->
            assertWithMessage(role).that(TopRepLightColorScheme.colorFor(role)).isEqualTo(expectedColor)
        }
        expected.filterKeys { it in extendedColorRoles }.forEach { (role, expectedColor) ->
            assertWithMessage(role).that(TopRepLightExtendedColors.colorFor(role)).isEqualTo(expectedColor)
        }
    }

    @Test
    fun darkColorSchemeMatchesEveryDesignDarkRole() {
        val expected = parseColors().filterKeys { it.startsWith("dark-") }.mapKeys { it.key.removePrefix("dark-") }
        val designSchemeRoles = expected.keys - extendedColorRoles
        val extendedRoles = expected.keys.filter { it in extendedColorRoles }

        assertThat(designSchemeRoles).containsExactlyElementsIn(colorSchemeRoles)
        assertThat(extendedRoles).containsExactlyElementsIn(extendedColorRoles)

        expected.filterKeys { it in colorSchemeRoles }.forEach { (role, expectedColor) ->
            assertWithMessage(role).that(TopRepDarkColorScheme.colorFor(role)).isEqualTo(expectedColor)
        }
        expected.filterKeys { it in extendedColorRoles }.forEach { (role, expectedColor) ->
            assertWithMessage("dark-$role").that(TopRepDarkExtendedColors.colorFor(role)).isEqualTo(expectedColor)
        }
    }

    @Test
    fun typographyMatchesEveryDesignTextStyle() {
        val expected = parseTypography()

        assertThat(expected.keys).containsExactlyElementsIn(typographyRoles)

        expected.forEach { (role, spec) ->
            val style = TopRepTypography.styleFor(role)
            assertWithMessage("$role fontFamily").that(style.fontFamily).isEqualTo(TopRepFontFamily)
            assertWithMessage("$role fontSize").that(style.fontSize).isEqualTo(spec.fontSizeSp.sp)
            assertWithMessage("$role lineHeight").that(style.lineHeight).isEqualTo(spec.lineHeightSp.sp)
            assertWithMessage("$role fontWeight").that(style.fontWeight).isEqualTo(FontWeight(spec.fontWeight))
            assertWithMessage("$role letterSpacing")
                .that(style.letterSpacing)
                .isEqualTo((spec.fontSizeSp * spec.letterSpacingEm).sp)
            assertWithMessage("$role fontFeature").that(style.fontFeatureSettings).isEqualTo(spec.fontFeature)
            assertWithMessage("$role fontStyle").that(style.fontStyle).isAnyOf(null, FontStyle.Normal)
        }
    }

    @Test
    fun fontWeightsUseOnlyRegularSemiboldAndBold() {
        val weights = parseTypography().values.map { it.fontWeight }.toSet()

        assertThat(weights).containsExactly(400, 600, 700)
    }

    @Test
    fun radiusTokensMatchDesignRoundedValues() {
        val expected = parseDimensions("rounded")

        assertThat(expected.keys).containsExactly("xs", "sm", "md", "lg", "xl", "full")
        assertThat(TopRepRadius.xs).isEqualTo(expected.getValue("xs").dp)
        assertThat(TopRepRadius.sm).isEqualTo(expected.getValue("sm").dp)
        assertThat(TopRepRadius.md).isEqualTo(expected.getValue("md").dp)
        assertThat(TopRepRadius.lg).isEqualTo(expected.getValue("lg").dp)
        assertThat(TopRepRadius.xl).isEqualTo(expected.getValue("xl").dp)
        assertThat(TopRepRadius.full).isEqualTo(expected.getValue("full").dp)
    }

    @Test
    fun spacingTokensMatchDesignSpacingValues() {
        val expected = parseDimensions("spacing")

        assertThat(expected.keys).containsExactly("xs", "sm", "md", "lg", "xl", "xxl", "xxxl")
        assertThat(TopRepSpacing.xs).isEqualTo(expected.getValue("xs").dp)
        assertThat(TopRepSpacing.sm).isEqualTo(expected.getValue("sm").dp)
        assertThat(TopRepSpacing.md).isEqualTo(expected.getValue("md").dp)
        assertThat(TopRepSpacing.lg).isEqualTo(expected.getValue("lg").dp)
        assertThat(TopRepSpacing.xl).isEqualTo(expected.getValue("xl").dp)
        assertThat(TopRepSpacing.xxl).isEqualTo(expected.getValue("xxl").dp)
        assertThat(TopRepSpacing.xxxl).isEqualTo(expected.getValue("xxxl").dp)
    }

    @Test
    fun strokeTokensMatchDesignBorderWidths() {
        val expected = parseDimensions("stroke")

        assertThat(expected.keys).containsExactly("hairline", "emphasis")
        assertThat(TopRepStroke.hairline).isEqualTo(expected.getValue("hairline").dp)
        assertThat(TopRepStroke.emphasis).isEqualTo(expected.getValue("emphasis").dp)
    }

    @Test
    fun colorSchemesPinSurfaceTintAndDeriveSurfaceBrightDimFromDesignRamp() {
        val colors = parseColors()
        val light = colors.filterKeys { !it.startsWith("dark-") }
        val dark = colors.filterKeys { it.startsWith("dark-") }.mapKeys { it.key.removePrefix("dark-") }

        listOf(
            Triple("light", TopRepLightColorScheme, light),
            Triple("dark", TopRepDarkColorScheme, dark),
        ).forEach { (schemeName, scheme, expected) ->
            assertWithMessage("$schemeName surfaceTint")
                .that(scheme.surfaceTint)
                .isEqualTo(expected.getValue("surface"))
            assertWithMessage("$schemeName surfaceTint must not be primary")
                .that(scheme.surfaceTint)
                .isNotEqualTo(expected.getValue("primary"))
        }
        assertThat(TopRepLightColorScheme.surfaceBright).isEqualTo(light.getValue("surface-container-lowest"))
        assertThat(TopRepLightColorScheme.surfaceDim).isEqualTo(light.getValue("surface-container-highest"))
        assertThat(TopRepDarkColorScheme.surfaceBright).isEqualTo(dark.getValue("surface-container-highest"))
        assertThat(TopRepDarkColorScheme.surfaceDim).isEqualTo(dark.getValue("surface-container-lowest"))
    }

    @Test
    fun shapesMapDesignRadiusScaleOntoMaterial3Slots() {
        assertThat(TopRepShapes.extraSmall).isEqualTo(RoundedCornerShape(TopRepRadius.xs))
        assertThat(TopRepShapes.small).isEqualTo(RoundedCornerShape(TopRepRadius.sm))
        assertThat(TopRepShapes.medium).isEqualTo(RoundedCornerShape(TopRepRadius.md))
        assertThat(TopRepShapes.large).isEqualTo(RoundedCornerShape(TopRepRadius.lg))
        assertThat(TopRepShapes.extraLarge).isEqualTo(RoundedCornerShape(TopRepRadius.xl))
    }

    private fun ColorScheme.colorFor(role: String): Color = when (role) {
        "primary" -> primary
        "on-primary" -> onPrimary
        "primary-container" -> primaryContainer
        "on-primary-container" -> onPrimaryContainer
        "secondary" -> secondary
        "on-secondary" -> onSecondary
        "secondary-container" -> secondaryContainer
        "on-secondary-container" -> onSecondaryContainer
        "tertiary" -> tertiary
        "on-tertiary" -> onTertiary
        "tertiary-container" -> tertiaryContainer
        "on-tertiary-container" -> onTertiaryContainer
        "error" -> error
        "on-error" -> onError
        "error-container" -> errorContainer
        "on-error-container" -> onErrorContainer
        "background" -> background
        "on-background" -> onBackground
        "surface" -> surface
        "on-surface" -> onSurface
        "surface-variant" -> surfaceVariant
        "on-surface-variant" -> onSurfaceVariant
        "surface-container-lowest" -> surfaceContainerLowest
        "surface-container-low" -> surfaceContainerLow
        "surface-container" -> surfaceContainer
        "surface-container-high" -> surfaceContainerHigh
        "surface-container-highest" -> surfaceContainerHighest
        "outline" -> outline
        "outline-variant" -> outlineVariant
        "inverse-surface" -> inverseSurface
        "inverse-on-surface" -> inverseOnSurface
        "inverse-primary" -> inversePrimary
        "scrim" -> scrim
        else -> throw AssertionError("Unmapped color scheme role: $role")
    }

    private fun TopRepExtendedColors.colorFor(role: String): Color = when (role) {
        "success" -> success
        "on-success" -> onSuccess
        "success-container" -> successContainer
        "on-success-container" -> onSuccessContainer
        "warning" -> warning
        "on-warning" -> onWarning
        "warning-container" -> warningContainer
        "on-warning-container" -> onWarningContainer
        else -> throw AssertionError("Unmapped extended color role: $role")
    }

    private fun Typography.styleFor(role: String): TextStyle = when (role) {
        "display-large" -> displayLarge
        "display-medium" -> displayMedium
        "display-small" -> displaySmall
        "headline-large" -> headlineLarge
        "headline-medium" -> headlineMedium
        "headline-small" -> headlineSmall
        "title-large" -> titleLarge
        "title-medium" -> titleMedium
        "title-small" -> titleSmall
        "body-large" -> bodyLarge
        "body-medium" -> bodyMedium
        "body-small" -> bodySmall
        "label-large" -> labelLarge
        "label-medium" -> labelMedium
        "label-small" -> labelSmall
        else -> throw AssertionError("Unmapped typography role: $role")
    }

    private fun parseColors(): Map<String, Color> {
        val colors = linkedMapOf<String, Color>()
        var inBlock = false
        for (line in frontmatter.lines()) {
            if (line == "colors:") {
                inBlock = true
                continue
            }
            if (!inBlock) continue
            if (!line.startsWith("  ")) break
            val match = Regex("""^  ([a-z-]+): "(#[0-9A-Fa-f]{6})"$""").matchEntire(line) ?: continue
            val hex = match.groupValues[2].removePrefix("#").toLong(16)
            colors[match.groupValues[1]] = Color(0xFF000000L or hex)
        }
        return colors
    }

    private fun parseTypography(): Map<String, TypographySpec> {
        val raw = linkedMapOf<String, MutableMap<String, String>>()
        var inBlock = false
        var current: String? = null
        for (line in frontmatter.lines()) {
            if (line == "typography:") {
                inBlock = true
                continue
            }
            if (!inBlock) continue
            if (!line.startsWith("  ")) break
            val heading = Regex("""^  ([a-z-]+):$""").matchEntire(line)
            if (heading != null) {
                current = heading.groupValues[1]
                raw[current] = linkedMapOf()
                continue
            }
            val property = Regex("""^    ([a-zA-Z]+): "?([^"]+)"?$""").matchEntire(line) ?: continue
            raw.getValue(current!!)[property.groupValues[1]] = property.groupValues[2]
        }
        return raw.mapValues { (role, properties) ->
            TypographySpec(
                fontSizeSp = properties.getValue("fontSize").removeSuffix("sp").toDouble(),
                lineHeightSp = properties.getValue("lineHeight").removeSuffix("sp").toDouble(),
                fontWeight = properties.getValue("fontWeight").toInt(),
                letterSpacingEm = properties.getValue("letterSpacing").removeSuffix("em").toDouble(),
                fontFeature = properties.getValue("fontFeature"),
            ).also {
                assertWithMessage("$role fontFamily").that(properties.getValue("fontFamily")).startsWith("Archivo")
            }
        }
    }

    private fun parseDimensions(section: String): Map<String, Double> {
        val dimensions = linkedMapOf<String, Double>()
        var inBlock = false
        for (line in frontmatter.lines()) {
            if (line == "$section:") {
                inBlock = true
                continue
            }
            if (!inBlock) continue
            if (!line.startsWith("  ")) break
            val match = Regex("""^  ([a-z]+): "(\d+(?:\.\d+)?)dp"$""").matchEntire(line) ?: continue
            dimensions[match.groupValues[1]] = match.groupValues[2].toDouble()
        }
        return dimensions
    }

    private fun readDesignFrontmatter(): String {
        val design = RepoRoot.file("DESIGN.md")
        check(design.isFile) { "DESIGN.md not found at ${design.absolutePath}" }
        val text = design.readText()
        check(text.startsWith("---\n")) { "DESIGN.md must start with YAML frontmatter" }
        return text.removePrefix("---\n").substringBefore("\n---")
    }

    private data class TypographySpec(
        val fontSizeSp: Double,
        val lineHeightSp: Double,
        val fontWeight: Int,
        val letterSpacingEm: Double,
        val fontFeature: String,
    )

    private companion object {
        val colorSchemeRoles =
            setOf(
                "primary",
                "on-primary",
                "primary-container",
                "on-primary-container",
                "secondary",
                "on-secondary",
                "secondary-container",
                "on-secondary-container",
                "tertiary",
                "on-tertiary",
                "tertiary-container",
                "on-tertiary-container",
                "error",
                "on-error",
                "error-container",
                "on-error-container",
                "background",
                "on-background",
                "surface",
                "on-surface",
                "surface-variant",
                "on-surface-variant",
                "surface-container-lowest",
                "surface-container-low",
                "surface-container",
                "surface-container-high",
                "surface-container-highest",
                "outline",
                "outline-variant",
                "inverse-surface",
                "inverse-on-surface",
                "inverse-primary",
                "scrim",
            )

        val extendedColorRoles =
            setOf(
                "success",
                "on-success",
                "success-container",
                "on-success-container",
                "warning",
                "on-warning",
                "warning-container",
                "on-warning-container",
            )

        val typographyRoles =
            setOf(
                "display-large",
                "display-medium",
                "display-small",
                "headline-large",
                "headline-medium",
                "headline-small",
                "title-large",
                "title-medium",
                "title-small",
                "body-large",
                "body-medium",
                "body-small",
                "label-large",
                "label-medium",
                "label-small",
            )
    }
}
