package app.toprep

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.toprep.core.design.TopRepTheme
import app.toprep.core.navigation.TopRepApp
import app.toprep.data.sync.SyncStatus
import app.toprep.data.sync.SyncStatusMonitor
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var syncStatusMonitor: SyncStatusMonitor

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val syncStatus by syncStatusMonitor.status.collectAsStateWithLifecycle(
                initialValue = SyncStatus(),
            )
            TopRepTheme {
                TopRepApp(
                    isOffline = syncStatus.isOffline,
                    hasPendingSync = syncStatus.hasPendingSync,
                )
            }
        }
    }
}
