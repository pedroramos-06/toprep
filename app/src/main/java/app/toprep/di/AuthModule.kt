package app.toprep.di

import android.content.Context
import app.toprep.core.auth.AccountDeletionCoordinator
import app.toprep.core.auth.AuthSessionCoordinator
import app.toprep.core.auth.AuthSignOutCoordinator
import app.toprep.data.local.CoilMemoryCacheCleaner
import app.toprep.data.local.InMemoryCacheCleaner
import app.toprep.data.local.LocalDataCleaner
import app.toprep.data.local.TopRepDatabaseProvider
import app.toprep.data.local.UserDataCleaner
import app.toprep.data.remote.SupabaseClientProvider
import app.toprep.data.remote.auth.AccountDeletionRepository
import app.toprep.data.remote.auth.AuthRepository
import app.toprep.data.remote.auth.AuthSessionBackend
import app.toprep.data.remote.auth.CredentialManagerGoogleTokenGateway
import app.toprep.data.remote.auth.GoogleTokenGateway
import app.toprep.data.remote.auth.IdentityConfig
import app.toprep.data.remote.auth.SupabaseAccountDeletionRepository
import app.toprep.data.remote.auth.SupabaseAuthRepository
import app.toprep.data.remote.auth.SupabaseAuthSessionBackend
import app.toprep.data.settings.SettingsRepository
import app.toprep.data.sync.ConnectivityMonitor
import app.toprep.data.sync.SyncTriggers
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AuthModule {
    @Provides
    @Singleton
    fun provideGoogleTokenGateway(
        @ApplicationContext context: Context,
    ): GoogleTokenGateway = CredentialManagerGoogleTokenGateway(context)

    @Provides
    @Singleton
    fun provideIdentityConfig(): IdentityConfig = IdentityConfig.fromBuildConfig()

    @Provides
    @Singleton
    fun provideAuthSessionBackend(clientProvider: SupabaseClientProvider): AuthSessionBackend =
        SupabaseAuthSessionBackend(clientProvider)

    @Provides
    @Singleton
    fun provideCoilMemoryCacheCleaner(
        @ApplicationContext context: Context,
    ): InMemoryCacheCleaner = CoilMemoryCacheCleaner(context)

    @Provides
    @Singleton
    fun provideLocalDataCleaner(
        databaseProvider: TopRepDatabaseProvider,
        settingsRepository: SettingsRepository,
        syncTriggers: SyncTriggers,
        cacheCleaner: InMemoryCacheCleaner,
    ): LocalDataCleaner = LocalDataCleaner(
        databaseProvider = databaseProvider,
        settingsRepository = settingsRepository,
        syncTriggers = syncTriggers,
        cacheCleaners = listOf(cacheCleaner),
    )

    @Provides
    @Singleton
    fun provideUserDataCleaner(localDataCleaner: LocalDataCleaner): UserDataCleaner = localDataCleaner

    @Provides
    @Singleton
    fun provideAuthSessionCoordinator(
        authRepository: AuthRepository,
        syncTriggers: SyncTriggers,
        localDataCleaner: LocalDataCleaner,
        settingsRepository: SettingsRepository,
    ): AuthSessionCoordinator = AuthSessionCoordinator(
        sourceAuthState = authRepository.authState,
        syncTriggers = syncTriggers,
        localDataCleaner = localDataCleaner,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        lastSignedInUserStore = settingsRepository,
    )

    @Provides
    @Singleton
    fun provideAuthRepository(
        googleTokenGateway: GoogleTokenGateway,
        authSessionBackend: AuthSessionBackend,
        settingsRepository: SettingsRepository,
        identityConfig: IdentityConfig,
    ): AuthRepository = SupabaseAuthRepository(
        googleTokenGateway = googleTokenGateway,
        authSessionBackend = authSessionBackend,
        settingsRepository = settingsRepository,
        identityConfig = identityConfig,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    @Provides
    @Singleton
    fun provideAuthSignOutCoordinator(
        localDataCleaner: UserDataCleaner,
        authRepository: AuthRepository,
    ): AuthSignOutCoordinator = AuthSignOutCoordinator(
        localDataCleaner = localDataCleaner,
        authRepository = authRepository,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    @Provides
    @Singleton
    fun provideAccountDeletionRepository(
        clientProvider: SupabaseClientProvider,
        connectivityMonitor: ConnectivityMonitor,
    ): AccountDeletionRepository = SupabaseAccountDeletionRepository(
        clientProvider = clientProvider,
        connectivityMonitor = connectivityMonitor,
    )

    @Provides
    @Singleton
    fun provideAccountDeletionCoordinator(
        accountDeletionRepository: AccountDeletionRepository,
        localDataCleaner: UserDataCleaner,
        authRepository: AuthRepository,
    ): AccountDeletionCoordinator = AccountDeletionCoordinator(
        accountDeletionRepository = accountDeletionRepository,
        localDataCleaner = localDataCleaner,
        authRepository = authRepository,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )
}
