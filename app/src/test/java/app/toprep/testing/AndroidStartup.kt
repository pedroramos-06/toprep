package app.toprep.testing

import android.content.Context
import androidx.startup.AppInitializer
import com.russhwolf.settings.SettingsInitializer

/**
 * Runs the AndroidX Startup initializers that the Supabase auth and settings libraries rely on.
 * Robolectric does not run manifest ContentProviders, so tests that construct the real Supabase
 * client need the application context registered first.
 */
object AndroidStartup {
    fun initialize(context: Context) {
        val appInitializer = AppInitializer.getInstance(context)
        appInitializer.initializeComponent(SettingsInitializer::class.java)
        val supabaseInitializer =
            Class
                .forName("io.github.jan.supabase.auth.SupabaseInitializer")
                .getDeclaredConstructor()
                .newInstance()
        supabaseInitializer.javaClass
            .getMethod("create", Context::class.java)
            .invoke(supabaseInitializer, context)
    }
}
