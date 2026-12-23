package app.toprep.core.design

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.ContextThemeWrapper
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ApplicationProvider
import app.toprep.R
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DesignAssetsTest {
    @Test
    fun bundledFontAndIconLicensesAreShippedInAssets() {
        val assets = ApplicationProvider.getApplicationContext<Context>().assets

        val archivoLicense = assets.open("licenses/Archivo-OFL.txt").bufferedReader().use { it.readText() }
        val phosphorLicense = assets.open("licenses/Phosphor-MIT.txt").bufferedReader().use { it.readText() }

        assertThat(archivoLicense).contains("SIL Open Font License")
        assertThat(archivoLicense).contains("Archivo Project Authors")
        assertThat(phosphorLicense).contains("MIT License")
        assertThat(phosphorLicense).contains("Phosphor Icons")
    }

    @Test
    fun archivoFontResourcesLoadForEveryUsedWeight() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        assertThat(ResourcesCompat.getFont(context, R.font.archivo_regular)).isNotNull()
        assertThat(ResourcesCompat.getFont(context, R.font.archivo_semibold)).isNotNull()
        assertThat(ResourcesCompat.getFont(context, R.font.archivo_bold)).isNotNull()
    }

    @Test
    fun lightSplashUsesLightSchemeInkTokenAndThemeIcon() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        assertSplashThemeIconResolvesToSplashDrawable(context)
        assertSplashIconColors(context, backgroundHex = "#F4F2EC", inkHex = "#14171A")
    }

    @Test
    @Config(sdk = [35], qualifiers = "night")
    fun darkSplashUsesDarkSchemeInkTokenAndThemeIcon() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        assertSplashThemeIconResolvesToSplashDrawable(context)
        assertSplashIconColors(context, backgroundHex = "#0E1011", inkHex = "#E8E6DF")
    }

    private fun assertSplashThemeIconResolvesToSplashDrawable(context: Context) {
        val splashIconAttr =
            context.resources.getIdentifier("windowSplashScreenAnimatedIcon", "attr", context.packageName)
        assertWithMessage("windowSplashScreenAnimatedIcon attr").that(splashIconAttr).isNotEqualTo(0)

        val themedContext = ContextThemeWrapper(context, R.style.Theme_TopRep_Starting)
        val value = TypedValue()
        val resolved = themedContext.theme.resolveAttribute(splashIconAttr, value, true)
        assertWithMessage("windowSplashScreenAnimatedIcon resolved").that(resolved).isTrue()
        assertWithMessage("windowSplashScreenAnimatedIcon drawable")
            .that(value.resourceId)
            .isEqualTo(R.drawable.ic_splash)
    }

    private fun assertSplashIconColors(
        context: Context,
        backgroundHex: String,
        inkHex: String,
    ) {
        assertThat(ContextCompat.getColor(context, R.color.toprep_splash_background))
            .isEqualTo(Color.parseColor(backgroundHex))
        assertThat(ContextCompat.getColor(context, R.color.toprep_splash_icon))
            .isEqualTo(Color.parseColor(inkHex))

        val drawable =
            requireNotNull(ContextCompat.getDrawable(context, R.drawable.ic_splash)) {
                "ic_splash did not inflate"
            }
        val pixels = renderPixels(drawable)
        val opaquePixels = pixels.filter { Color.alpha(it) == 255 }
        assertWithMessage("ic_splash opaque pixel count").that(opaquePixels).isNotEmpty()
        assertWithMessage("ic_splash opaque pixel colors")
            .that(opaquePixels.map { it and 0x00FFFFFF }.toSet())
            .containsExactly(Color.parseColor(inkHex) and 0x00FFFFFF)
    }

    @Test
    fun phosphorIconsAreBundledAs24dpVectorDrawables() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val iconFields = R.drawable::class.java.fields.filter { it.name.startsWith("ic_") }
        val iconNames = iconFields.map { it.name }.toSet()

        assertThat(iconNames)
            .containsAtLeast(
                "ic_routines",
                "ic_routines_filled",
                "ic_history",
                "ic_history_filled",
                "ic_exercises",
                "ic_exercises_filled",
                "ic_settings",
                "ic_settings_filled",
                "ic_cloud_slash",
                "ic_check",
                "ic_info",
                "ic_warning",
                "ic_plus",
                "ic_minus",
                "ic_caret_right",
                "ic_close",
                "ic_arrow_left",
                "ic_share",
                "ic_trash",
                "ic_edit",
                "ic_undo",
                "ic_search",
                "ic_filter",
            )

        val expectedIconSizePx = (24 * context.resources.displayMetrics.density).roundToInt()
        iconFields.forEach { field ->
            val id = field.getInt(null)
            val drawable = requireNotNull(ContextCompat.getDrawable(context, id)) { "${field.name} did not inflate" }
            assertWithMessage("${field.name} width").that(drawable.intrinsicWidth).isEqualTo(expectedIconSizePx)
            assertWithMessage("${field.name} height").that(drawable.intrinsicHeight).isEqualTo(expectedIconSizePx)
            val coverage = countRenderedPixels(drawable).toFloat() / (RENDER_SIZE * RENDER_SIZE)
            assertWithMessage("${field.name} rendered coverage").that(coverage).isGreaterThan(MIN_RENDERED_COVERAGE)
        }
    }

    private fun countRenderedPixels(drawable: Drawable): Int = renderPixels(drawable).count { Color.alpha(it) > 0 }

    private fun renderPixels(drawable: Drawable): IntArray {
        val bitmap = Bitmap.createBitmap(RENDER_SIZE, RENDER_SIZE, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, RENDER_SIZE, RENDER_SIZE)
        drawable.draw(Canvas(bitmap))
        val pixels = IntArray(RENDER_SIZE * RENDER_SIZE)
        bitmap.getPixels(pixels, 0, RENDER_SIZE, 0, 0, RENDER_SIZE, RENDER_SIZE)
        return pixels
    }

    private companion object {
        const val RENDER_SIZE = 96
        const val MIN_RENDERED_COVERAGE = 0.01f
    }
}
