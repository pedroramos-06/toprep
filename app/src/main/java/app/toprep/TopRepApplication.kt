package app.toprep

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import app.toprep.core.auth.AuthState
import app.toprep.data.remote.auth.AuthRepository
import app.toprep.data.sync.SyncTriggers
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltAndroidApp
open class TopRepApplication :
    Application(),
    Configuration.Provider {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var syncTriggers: SyncTriggers

    @Inject
    lateinit var authRepository: Lazy<AuthRepository>

    /**
     * Application-scoped auth state source collected by the activity. Kept open so Robolectric
     * tests can substitute a controllable fake without replacing the real Hilt graph.
     */
    open val authState: StateFlow<AuthState>
        get() = authRepository.get().authState

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        syncTriggers.onAppStart()
    }
}
