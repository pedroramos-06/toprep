package app.toprep

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.toprep.core.auth.AuthState
import app.toprep.core.design.TopRepTheme
import app.toprep.core.navigation.TopRepApp
import app.toprep.data.sync.SyncStatus
import app.toprep.data.sync.SyncStatusMonitor
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Debug-only intent extra that renders the signed-in shell for live verification until real
 * sign-in is available on the verification device. Release builds ignore it.
 */
const val VERIFICATION_SIGNED_IN_EXTRA = "app.toprep.verification.SIGNED_IN"

private const val VERIFICATION_SIGNED_IN_USER_ID = "verification-user"

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var syncStatusMonitor: SyncStatusMonitor

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val authStateFlow = (application as TopRepApplication).authState
        val signedInOverride =
            BuildConfig.DEBUG && intent.getBooleanExtra(VERIFICATION_SIGNED_IN_EXTRA, false)
        setContent {
            val observedAuthState by authStateFlow.collectAsStateWithLifecycle(
                initialValue = authStateFlow.value,
            )
            val authState =
                if (signedInOverride) {
                    AuthState.SignedIn(
                        userId = VERIFICATION_SIGNED_IN_USER_ID,
                        isNewUser = false,
                    )
                } else {
                    observedAuthState
                }
            val syncStatus by syncStatusMonitor.status.collectAsStateWithLifecycle(
                initialValue = SyncStatus(),
            )
            TopRepTheme {
                TopRepApp(
                    authState = authState,
                    isOffline = syncStatus.isOffline,
                    hasPendingSync = syncStatus.hasPendingSync,
                )
            }
        }
    }
}
