package app.toprep.core.design

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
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
    fun lightSplashIconUsesLightSchemeInkToken() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        assertThat(ContextCompat.getColor(context, R.color.toprep_splash_background))
            .isEqualTo(Color.parseColor("#F4F2EC"))
        assertThat(ContextCompat.getColor(context, R.color.toprep_splash_icon))
            .isEqualTo(Color.parseColor("#14171A"))
    }

    @Test
    @Config(sdk = [35], qualifiers = "night")
    fun darkSplashIconUsesDarkSchemeInkToken() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        assertThat(ContextCompat.getColor(context, R.color.toprep_splash_background))
            .isEqualTo(Color.parseColor("#0E1011"))
        assertThat(ContextCompat.getColor(context, R.color.toprep_splash_icon))
            .isEqualTo(Color.parseColor("#E8E6DF"))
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

    private fun countRenderedPixels(drawable: Drawable): Int {
        val bitmap = Bitmap.createBitmap(RENDER_SIZE, RENDER_SIZE, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, RENDER_SIZE, RENDER_SIZE)
        drawable.draw(Canvas(bitmap))
        val pixels = IntArray(RENDER_SIZE * RENDER_SIZE)
        bitmap.getPixels(pixels, 0, RENDER_SIZE, 0, 0, RENDER_SIZE, RENDER_SIZE)
        return pixels.count { Color.alpha(it) > 0 }
    }

    private companion object {
        const val RENDER_SIZE = 96
        const val MIN_RENDERED_COVERAGE = 0.01f
    }
}
