package app.toprep

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppScaffoldTest {
    @Test
    fun applicationUsesAppToprepPackageAndTopRepApplication() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        assertThat(context.packageName).isEqualTo("app.toprep")
        assertThat(context.applicationContext).isInstanceOf(TopRepApplication::class.java)
    }

    @Test
    fun mainActivityIsDeclaredAsLauncherActivity() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val launchIntent = context.packageManager.getLaunchIntentForPackage("app.toprep")

        assertThat(launchIntent).isNotNull()
        assertThat(launchIntent?.component?.className).isEqualTo(MainActivity::class.java.name)
    }
}
