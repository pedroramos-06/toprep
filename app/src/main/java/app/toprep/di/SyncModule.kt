package app.toprep.di

import android.content.Context
import androidx.room.Room
import androidx.work.WorkManager
import app.toprep.data.local.TopRepDatabase
import app.toprep.data.local.TopRepDatabaseProvider
import app.toprep.data.remote.SupabaseClientProvider
import app.toprep.data.remote.SupabaseSyncRemoteDataSource
import app.toprep.data.remote.SyncRemoteDataSource
import app.toprep.data.settings.SettingsRepository
import app.toprep.data.sync.AndroidConnectivityMonitor
import app.toprep.data.sync.ConnectivityMonitor
import app.toprep.data.sync.RoomSyncLocalStore
import app.toprep.data.sync.SupabaseSyncUserProvider
import app.toprep.data.sync.SyncEngine
import app.toprep.data.sync.SyncLocalStore
import app.toprep.data.sync.SyncRunner
import app.toprep.data.sync.SyncScheduler
import app.toprep.data.sync.SyncStatusMonitor
import app.toprep.data.sync.SyncTriggers
import app.toprep.data.sync.SyncUserProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SyncModule {
    private const val DATABASE_NAME = "toprep.db"

    @Provides
    @Singleton
    fun provideTopRepDatabaseProvider(
        @ApplicationContext context: Context,
    ): TopRepDatabaseProvider = TopRepDatabaseProvider {
        Room.databaseBuilder(context, TopRepDatabase::class.java, DATABASE_NAME).build()
    }

    @Provides
    @Singleton
    fun provideSupabaseClientProvider(): SupabaseClientProvider = SupabaseClientProvider()

    @Provides
    @Singleton
    fun provideSyncRemoteDataSource(provider: SupabaseClientProvider): SyncRemoteDataSource =
        SupabaseSyncRemoteDataSource(provider)

    @Provides
    @Singleton
    fun provideSyncLocalStore(databaseProvider: TopRepDatabaseProvider): SyncLocalStore =
        RoomSyncLocalStore(databaseProvider)

    @Provides
    @Singleton
    fun provideSyncUserProvider(provider: SupabaseClientProvider): SyncUserProvider = SupabaseSyncUserProvider(provider)

    @Provides
    @Singleton
    fun provideSyncRunner(engine: SyncEngine): SyncRunner = SyncRunner { userId -> engine.sync(userId) }

    @Provides
    @Singleton
    fun provideSyncEngine(
        localStore: SyncLocalStore,
        remote: SyncRemoteDataSource,
        settingsRepository: SettingsRepository,
    ): SyncEngine = SyncEngine(
        localStore = localStore,
        remote = remote,
        settingsRepository = settingsRepository,
    )

    @Provides
    @Singleton
    fun provideSyncScheduler(
        @ApplicationContext context: Context,
    ): SyncScheduler = SyncScheduler { WorkManager.getInstance(context) }

    @Provides
    @Singleton
    fun provideSyncTriggers(scheduler: SyncScheduler): SyncTriggers = SyncTriggers(scheduler)

    @Provides
    @Singleton
    fun provideConnectivityMonitor(
        @ApplicationContext context: Context,
    ): ConnectivityMonitor = AndroidConnectivityMonitor(context)

    @Provides
    @Singleton
    fun provideSyncStatusMonitor(
        connectivityMonitor: ConnectivityMonitor,
        databaseProvider: TopRepDatabaseProvider,
    ): SyncStatusMonitor = SyncStatusMonitor(
        connectivityMonitor = connectivityMonitor,
        databaseProvider = databaseProvider,
    )
}
