package app.toprep

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import app.toprep.core.auth.AuthSessionCoordinator
import app.toprep.core.auth.AuthState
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
    lateinit var authSessionCoordinator: Lazy<AuthSessionCoordinator>

    /**
     * Application-scoped auth state source collected by the activity. Kept open so Robolectric
     * tests can substitute a controllable fake without replacing the real Hilt graph.
     */
    open val authState: StateFlow<AuthState>
        get() = authSessionCoordinator.get().also { coordinator -> coordinator.start() }.authState

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()
}
