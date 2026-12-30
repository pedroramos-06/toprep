package app.toprep.core.design.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.toprep.R
import app.toprep.core.design.TopRepDarkColorScheme
import app.toprep.core.design.TopRepLightColorScheme
import app.toprep.core.design.TopRepSpacing
import app.toprep.core.design.TopRepTheme
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ButtonsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val label = "Log set"

    @Test
    fun filledButtonRendersAndInvokesOnClick() {
        assertButtonStyleInvokesClick(TopRepButtonStyle.Filled)
    }

    @Test
    fun tonalButtonRendersAndInvokesOnClick() {
        assertButtonStyleInvokesClick(TopRepButtonStyle.Tonal)
    }

    @Test
    fun outlinedButtonRendersAndInvokesOnClick() {
        assertButtonStyleInvokesClick(TopRepButtonStyle.Outlined)
    }

    @Test
    fun textButtonRendersAndInvokesOnClick() {
        assertButtonStyleInvokesClick(TopRepButtonStyle.Text)
    }

    @Test
    fun textMutedButtonRendersAndInvokesOnClick() {
        assertButtonStyleInvokesClick(TopRepButtonStyle.TextMuted)
    }

    @Test
    fun googleButtonRendersAndInvokesOnClick() {
        assertButtonStyleInvokesClick(TopRepButtonStyle.Google)
    }

    @Test
    fun googleButtonWithLeadingIconRendersLabelAndInvokesOnClick() {
        var clicks = 0
        composeRule.setContent {
            TopRepTheme {
                TopRepButton(
                    text = label,
                    onClick = { clicks += 1 },
                    style = TopRepButtonStyle.Google,
                    leadingIconRes = R.drawable.ic_google_g,
                )
            }
        }

        composeRule.onNodeWithText(label).assertIsDisplayed().performClick()
        assertThat(clicks).isEqualTo(1)
    }

    @Test
    fun destructiveButtonRendersAndInvokesOnClick() {
        assertButtonStyleInvokesClick(TopRepButtonStyle.Destructive)
    }

    @Test
    fun filledButtonTokensMatchDesignMapping() {
        assertButtonTokens(
            style = TopRepButtonStyle.Filled,
            scheme = TopRepLightColorScheme,
            expectedContainer = Color(0xFFC8102E),
            expectedContent = Color(0xFFFFFFFF),
        )
    }

    @Test
    fun tonalButtonTokensMatchDesignMapping() {
        assertButtonTokens(
            style = TopRepButtonStyle.Tonal,
            scheme = TopRepLightColorScheme,
            expectedContainer = Color(0xFFFFDAD6),
            expectedContent = Color(0xFF410005),
        )
    }

    @Test
    fun outlinedButtonTokensMatchDesignMapping() {
        assertButtonTokens(
            style = TopRepButtonStyle.Outlined,
            scheme = TopRepLightColorScheme,
            expectedContainer = Color(0xFFFBFAF6),
            expectedContent = Color(0xFFC8102E),
            expectedBorder =
                TopRepButtonBorder(
                    color = Color(0xFF73787D),
                    disabledColor = Color(0xFF73787D).copy(alpha = 0.38f),
                    width = 1.dp,
                ),
        )
    }

    @Test
    fun textButtonTokensMatchDesignMapping() {
        assertButtonTokens(
            style = TopRepButtonStyle.Text,
            scheme = TopRepLightColorScheme,
            expectedContainer = Color.Transparent,
            expectedContent = Color(0xFFC8102E),
            expectedHorizontalPadding = 12.dp,
            expectedDisabledContainer = Color.Transparent,
        )
    }

    @Test
    fun textMutedButtonTokensMatchDesignMapping() {
        assertButtonTokens(
            style = TopRepButtonStyle.TextMuted,
            scheme = TopRepLightColorScheme,
            expectedContainer = Color.Transparent,
            expectedContent = Color(0xFF484D52),
            expectedHorizontalPadding = 12.dp,
            expectedDisabledContainer = Color.Transparent,
        )
    }

    @Test
    fun googleButtonTokensMatchDesignMapping() {
        assertButtonTokens(
            style = TopRepButtonStyle.Google,
            scheme = TopRepLightColorScheme,
            expectedContainer = Color(0xFFFFFFFF),
            expectedContent = Color(0xFF1F1F1F),
            expectedBorder =
                TopRepButtonBorder(
                    color = Color(0xFF73787D),
                    disabledColor = Color(0xFF73787D).copy(alpha = 0.38f),
                    width = 1.dp,
                ),
            expectedDisabledContainer = Color(0xFFFFFFFF).copy(alpha = 0.12f),
            expectedDisabledContent = Color(0xFF1F1F1F).copy(alpha = 0.38f),
        )
    }

    @Test
    fun destructiveButtonTokensMatchDesignMapping() {
        assertButtonTokens(
            style = TopRepButtonStyle.Destructive,
            scheme = TopRepLightColorScheme,
            expectedContainer = Color(0xFF8A2020),
            expectedContent = Color(0xFFFFFFFF),
        )
    }

    @Test
    fun buttonTokensUseDarkSchemeRoles() {
        val scheme = TopRepDarkColorScheme

        assertButtonTokens(
            style = TopRepButtonStyle.Filled,
            scheme = scheme,
            expectedContainer = Color(0xFFFF8A80),
            expectedContent = Color(0xFF3D0004),
        )
        assertButtonTokens(
            style = TopRepButtonStyle.Tonal,
            scheme = scheme,
            expectedContainer = Color(0xFF7A001B),
            expectedContent = Color(0xFFFFDAD6),
        )
        assertButtonTokens(
            style = TopRepButtonStyle.Outlined,
            scheme = scheme,
            expectedContainer = Color(0xFF121517),
            expectedContent = Color(0xFFFF8A80),
            expectedBorder =
                TopRepButtonBorder(
                    color = Color(0xFF8B9298),
                    disabledColor = Color(0xFF8B9298).copy(alpha = 0.38f),
                    width = 1.dp,
                ),
        )
        assertButtonTokens(
            style = TopRepButtonStyle.Text,
            scheme = scheme,
            expectedContainer = Color.Transparent,
            expectedContent = Color(0xFFFF8A80),
            expectedHorizontalPadding = 12.dp,
            expectedDisabledContainer = Color.Transparent,
        )
        assertButtonTokens(
            style = TopRepButtonStyle.TextMuted,
            scheme = scheme,
            expectedContainer = Color.Transparent,
            expectedContent = Color(0xFFC1C7CC),
            expectedHorizontalPadding = 12.dp,
            expectedDisabledContainer = Color.Transparent,
        )
        assertButtonTokens(
            style = TopRepButtonStyle.Google,
            scheme = scheme,
            expectedContainer = Color(0xFFFFFFFF),
            expectedContent = Color(0xFF1F1F1F),
            expectedBorder =
                TopRepButtonBorder(
                    color = Color(0xFF8B9298),
                    disabledColor = Color(0xFF8B9298).copy(alpha = 0.38f),
                    width = 1.dp,
                ),
            expectedDisabledContainer = Color(0xFFFFFFFF).copy(alpha = 0.12f),
            expectedDisabledContent = Color(0xFF1F1F1F).copy(alpha = 0.38f),
        )
        assertButtonTokens(
            style = TopRepButtonStyle.Destructive,
            scheme = scheme,
            expectedContainer = Color(0xFFFFB4AB),
            expectedContent = Color(0xFF520005),
        )
    }

    @Test
    fun renderedButtonContainersUseStyleTokenColors() {
        val background = TopRepLightColorScheme.background
        val styles = TopRepButtonStyle.entries

        composeRule.setContent {
            TopRepTheme(darkTheme = false) {
                Column(
                    modifier =
                        Modifier
                            .background(background)
                            .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    styles.forEach { style ->
                        TopRepButton(
                            text = style.name,
                            onClick = {},
                            modifier = Modifier.testTag(style.name),
                            style = style,
                        )
                    }
                }
            }
        }

        val sampleX = (6 * composeRule.density.density).roundToInt()
        styles.forEach { style ->
            val expectedContainer =
                if (style == TopRepButtonStyle.Text || style == TopRepButtonStyle.TextMuted) {
                    background
                } else {
                    topRepButtonTokens(style, TopRepLightColorScheme).containerColor
                }
            val image = composeRule.onNodeWithTag(style.name).captureToImage()
            val pixel = image.toPixelMap()[sampleX, image.height / 2].toArgb()

            assertWithMessage("$style rendered container").that(pixel).isEqualTo(expectedContainer.toArgb())
        }
    }

    @Test
    fun disabledButtonIsNotEnabled() {
        composeRule.setContent {
            TopRepTheme {
                TopRepButton(text = label, onClick = {}, enabled = false)
            }
        }

        composeRule.onNodeWithText(label).assertIsDisplayed().assertIsNotEnabled()
    }

    @Test
    fun loadingButtonShowsProgressDescriptionAndIgnoresClicksUntilFinished() {
        var clicks = 0
        var loading by mutableStateOf(true)
        val loadingDescription = ApplicationProvider.getApplicationContext<Context>().getString(R.string.action_loading)

        composeRule.setContent {
            TopRepTheme {
                TopRepButton(
                    text = label,
                    onClick = { clicks += 1 },
                    loading = loading,
                )
            }
        }

        composeRule.onNodeWithContentDescription(loadingDescription).assertIsDisplayed()
        composeRule.onNodeWithText(label).assertDoesNotExist()
        composeRule.onNode(hasClickAction()).performClick()
        assertThat(clicks).isEqualTo(0)

        composeRule.runOnIdle { loading = false }

        composeRule.onNodeWithText(label).assertIsDisplayed().performClick()
        assertThat(clicks).isEqualTo(1)
    }

    private fun assertButtonTokens(
        style: TopRepButtonStyle,
        scheme: ColorScheme,
        expectedContainer: Color,
        expectedContent: Color,
        expectedBorder: TopRepButtonBorder? = null,
        expectedHorizontalPadding: Dp = TopRepSpacing.xl,
        expectedDisabledContainer: Color = scheme.onSurface.copy(alpha = 0.12f),
        expectedDisabledContent: Color = scheme.onSurface.copy(alpha = 0.38f),
    ) {
        val tokens = topRepButtonTokens(style, scheme)

        assertWithMessage("$style containerColor").that(tokens.containerColor).isEqualTo(expectedContainer)
        assertWithMessage("$style contentColor").that(tokens.contentColor).isEqualTo(expectedContent)
        assertWithMessage("$style disabledContainerColor")
            .that(tokens.disabledContainerColor)
            .isEqualTo(expectedDisabledContainer)
        assertWithMessage("$style disabledContentColor")
            .that(tokens.disabledContentColor)
            .isEqualTo(expectedDisabledContent)
        assertWithMessage("$style border").that(tokens.border).isEqualTo(expectedBorder)
        assertWithMessage("$style contentHorizontalPadding")
            .that(tokens.contentHorizontalPadding)
            .isEqualTo(expectedHorizontalPadding)
        assertWithMessage("$style focusRingColor").that(tokens.focusRingColor).isEqualTo(scheme.primary)
        assertWithMessage("$style focusRingWidth").that(tokens.focusRingWidth).isEqualTo(2.dp)
    }

    private fun assertButtonStyleInvokesClick(style: TopRepButtonStyle) {
        var clicks = 0
        composeRule.setContent {
            TopRepTheme {
                TopRepButton(text = label, onClick = { clicks += 1 }, style = style)
            }
        }

        composeRule.onNodeWithText(label).assertIsDisplayed().performClick()
        assertThat(clicks).isEqualTo(1)
    }
}
