package app.toprep.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AndroidConnectivityMonitorTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun missingConnectivityManagerEmitsOffline(): Unit = runBlocking {
        val monitor = AndroidConnectivityMonitor(context) { null }

        assertThat(monitor.isOnline().first()).isFalse()
    }

    @Test
    fun reportsOnlineAndTracksCallbacksAndUnregistersOnCancel(): Unit = runBlocking {
        val connectivityManager = requireNotNull(context.getSystemService(ConnectivityManager::class.java))
        val shadow = shadowOf(connectivityManager)
        val networkInfo =
            ShadowNetworkInfo.newInstance(
                NetworkInfo.DetailedState.CONNECTED,
                ConnectivityManager.TYPE_WIFI,
                0,
                true,
                true,
            )
        shadow.setActiveNetworkInfo(networkInfo)
        val network = ShadowNetwork.newInstance(ConnectivityManager.TYPE_WIFI)
        val onlineCapabilities = ShadowNetworkCapabilities.newInstance()
        Shadow
            .extract<ShadowNetworkCapabilities>(onlineCapabilities)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadow.setNetworkCapabilities(network, onlineCapabilities)

        val monitor = AndroidConnectivityMonitor(context)
        monitor.isOnline().test {
            assertThat(awaitItem()).isTrue()
            val callback = shadow.networkCallbacks.single()

            callback.onAvailable(network)
            callback.onCapabilitiesChanged(network, onlineCapabilities)
            expectNoEvents()

            val offlineCapabilities = ShadowNetworkCapabilities.newInstance()
            shadow.setNetworkCapabilities(network, offlineCapabilities)
            callback.onCapabilitiesChanged(network, offlineCapabilities)
            assertThat(awaitItem()).isFalse()

            callback.onLost(network)
            expectNoEvents()

            shadow.setNetworkCapabilities(network, onlineCapabilities)
            callback.onAvailable(network)
            assertThat(awaitItem()).isTrue()

            cancelAndIgnoreRemainingEvents()
        }

        assertThat(shadow.networkCallbacks).isEmpty()
    }
}
