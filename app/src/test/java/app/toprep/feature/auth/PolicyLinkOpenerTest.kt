package app.toprep.feature.auth

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import androidx.browser.customtabs.CustomTabsIntent
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PolicyLinkOpenerTest {
    private val activityContext: Context by lazy {
        Robolectric.buildActivity(Activity::class.java).setup().get()
    }

    @Test
    fun opensConfiguredHttpsUrlInCustomTabIntent() {
        val opener = CustomTabsPolicyLinkOpener()

        opener.open(activityContext, "https://toprep.example/privacy")

        val started = shadowOf(activityContext as Activity).nextStartedActivity
        assertThat(started).isNotNull()
        assertThat(started.action).isEqualTo(Intent.ACTION_VIEW)
        assertThat(started.data.toString()).isEqualTo("https://toprep.example/privacy")
        assertThat(started.hasExtra(CustomTabsIntent.EXTRA_SESSION)).isTrue()
    }

    @Test
    fun ignoresBlankAndNonHttpsUrls() {
        val opener = CustomTabsPolicyLinkOpener()

        opener.open(activityContext, "")
        opener.open(activityContext, "http://toprep.example/privacy")

        assertThat(shadowOf(activityContext as Activity).nextStartedActivity).isNull()
    }

    @Test
    fun ignoresMissingBrowserHandlerInsteadOfCrashing() {
        val opener = CustomTabsPolicyLinkOpener()
        val noBrowserContext =
            object : ContextWrapper(activityContext) {
                override fun startActivity(intent: Intent): Unit =
                    throw ActivityNotFoundException("no browser or Custom Tabs handler")

                override fun startActivity(
                    intent: Intent,
                    options: Bundle?,
                ): Unit = throw ActivityNotFoundException("no browser or Custom Tabs handler")
            }

        opener.open(noBrowserContext, "https://toprep.example/privacy")
    }
}
