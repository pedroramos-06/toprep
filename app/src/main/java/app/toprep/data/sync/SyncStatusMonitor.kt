package app.toprep.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import app.toprep.data.local.TopRepDatabaseProvider
import app.toprep.domain.sync.LocalSyncState
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

data class SyncStatus(
    val isOffline: Boolean = false,
    val hasPendingSync: Boolean = false,
)

fun interface ConnectivityMonitor {
    fun isOnline(): Flow<Boolean>
}

/**
 * Reports connectivity from [ConnectivityManager] as a cold flow. The default network callback is
 * registered only while the flow is collected and removed when collection ends.
 */
class AndroidConnectivityMonitor(
    context: Context,
    private val connectivityManagerProvider: (Context) -> ConnectivityManager? = { appContext ->
        appContext.getSystemService(ConnectivityManager::class.java)
    },
) : ConnectivityMonitor {
    private val appContext = context.applicationContext

    override fun isOnline(): Flow<Boolean> = callbackFlow {
        val connectivityManager = connectivityManagerProvider(appContext)
        if (connectivityManager == null) {
            trySend(false)
            awaitClose {}
            return@callbackFlow
        }

        fun currentlyOnline(): Boolean {
            val network = connectivityManager.activeNetwork ?: return false
            val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
            return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }

        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    trySend(currentlyOnline())
                }

                override fun onLost(network: Network) {
                    trySend(currentlyOnline())
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities,
                ) {
                    trySend(currentlyOnline())
                }
            }
        trySend(currentlyOnline())
        connectivityManager.registerDefaultNetworkCallback(callback)
        awaitClose { connectivityManager.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()
}

/**
 * Combines network availability with whether any local row is still pending so the offline banner
 * only shows when local writes truly cannot reach the server.
 */
class SyncStatusMonitor(
    connectivityMonitor: ConnectivityMonitor,
    databaseProvider: TopRepDatabaseProvider,
) {
    val status: Flow<SyncStatus> =
        combine(
            connectivityMonitor.isOnline(),
            databaseProvider.observeHasPending(LocalSyncState.PENDING),
        ) { online, pending ->
            SyncStatus(isOffline = !online, hasPendingSync = pending)
        }.distinctUntilChanged()
}
