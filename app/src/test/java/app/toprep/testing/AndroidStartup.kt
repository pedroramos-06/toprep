package app.toprep.testing

import android.content.Context
import com.russhwolf.settings.SettingsInitializer

/**
 * Runs the AndroidX Startup initializers that the Supabase auth and settings libraries rely on.
 * Robolectric does not run manifest ContentProviders, so tests that construct the real Supabase
 * client need the application context registered first.
 *
 * `SettingsInitializer.create` is called directly because the `AppInitializer` singleton caches
 * initializers across Robolectric tests and would leave the previous test's application context
 * installed.
 *
 * Reflection is pinned to supabase-kt 3.9.0: `SupabaseInitializer` is internal to auth-kt, so the
 * real initializer is invoked by class name; update this if that library's startup wiring changes.
 */
object AndroidStartup {
    fun initialize(context: Context) {
        SettingsInitializer().create(context)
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
