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

        iconFields.forEach { field ->
            val id = field.getInt(null)
            val drawable = requireNotNull(ContextCompat.getDrawable(context, id)) { "${field.name} did not inflate" }
            assertWithMessage("${field.name} width").that(drawable.intrinsicWidth).isGreaterThan(0)
            assertWithMessage("${field.name} height").that(drawable.intrinsicHeight).isGreaterThan(0)
            assertWithMessage("${field.name} rendered pixels").that(countRenderedPixels(drawable)).isGreaterThan(16)
        }
    }

    private fun countRenderedPixels(drawable: Drawable): Int {
        val size = 96
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(Canvas(bitmap))
        val pixels = IntArray(size * size)
        bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
        return pixels.count { Color.alpha(it) > 0 }
    }
}
