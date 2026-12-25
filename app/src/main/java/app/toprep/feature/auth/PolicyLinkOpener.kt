package app.toprep.feature.auth

import android.content.Context
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent

/** Opens legal policy links outside the app in a browser Custom Tab. */
interface PolicyLinkOpener {
    fun open(
        context: Context,
        url: String,
    )
}

/**
 * Opens HTTPS policy links in a Custom Tab.
 *
 * Blank or non-HTTPS URLs from incomplete configuration are ignored instead of crashing the app.
 */
class CustomTabsPolicyLinkOpener : PolicyLinkOpener {
    override fun open(
        context: Context,
        url: String,
    ) {
        val uri = Uri.parse(url.trim())
        if (uri.scheme != "https" || uri.host.isNullOrBlank()) return
        CustomTabsIntent.Builder().build().launchUrl(context, uri)
    }
}
