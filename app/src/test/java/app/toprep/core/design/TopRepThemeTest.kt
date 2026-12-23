package app.toprep.core.design

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TopRepThemeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun lightThemeRendersWithDesignColorAndTypographyTokens() {
        var primary: Color? = null
        var background: Color? = null
        var success: Color? = null
        var titleStyle: TextStyle? = null

        composeRule.setContent {
            TopRepTheme(darkTheme = false) {
                primary = MaterialTheme.colorScheme.primary
                background = MaterialTheme.colorScheme.background
                success = MaterialTheme.topRepColors.success
                titleStyle = MaterialTheme.typography.titleLarge
                Text(text = "TopRep", style = MaterialTheme.typography.titleLarge)
            }
        }

        composeRule.onNodeWithText("TopRep").assertIsDisplayed()
        assertThat(primary).isEqualTo(Color(0xFFC8102E))
        assertThat(background).isEqualTo(Color(0xFFF4F2EC))
        assertThat(success).isEqualTo(Color(0xFF2E6B4E))
        assertThat(titleStyle?.fontSize).isEqualTo(20.sp)
        assertThat(titleStyle?.fontFamily).isEqualTo(TopRepFontFamily)
    }

    @Test
    fun darkThemeRendersWithDesignColorAndTypographyTokens() {
        var primary: Color? = null
        var background: Color? = null
        var onBackground: Color? = null
        var success: Color? = null
        var titleStyle: TextStyle? = null

        composeRule.setContent {
            TopRepTheme(darkTheme = true) {
                primary = MaterialTheme.colorScheme.primary
                background = MaterialTheme.colorScheme.background
                onBackground = MaterialTheme.colorScheme.onBackground
                success = MaterialTheme.topRepColors.success
                titleStyle = MaterialTheme.typography.titleLarge
                Text(text = "TopRep", style = MaterialTheme.typography.titleLarge)
            }
        }

        composeRule.onNodeWithText("TopRep").assertIsDisplayed()
        assertThat(primary).isEqualTo(Color(0xFFFF8A80))
        assertThat(background).isEqualTo(Color(0xFF0E1011))
        assertThat(onBackground).isEqualTo(Color(0xFFE8E6DF))
        assertThat(success).isEqualTo(Color(0xFF8ED6B2))
        assertThat(titleStyle?.fontSize).isEqualTo(20.sp)
        assertThat(titleStyle?.fontFamily).isEqualTo(TopRepFontFamily)
    }
}
