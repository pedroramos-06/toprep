package app.toprep.di

import android.content.Context
import androidx.room.Room
import androidx.work.WorkManager
import app.toprep.data.local.TopRepDatabase
import app.toprep.data.remote.SupabaseClientProvider
import app.toprep.data.remote.SupabaseSyncRemoteDataSource
import app.toprep.data.remote.SyncRemoteDataSource
import app.toprep.data.settings.SettingsRepository
import app.toprep.data.sync.AndroidConnectivityMonitor
import app.toprep.data.sync.RoomSyncLocalStore
import app.toprep.data.sync.SupabaseSyncUserProvider
import app.toprep.data.sync.SyncEngine
import app.toprep.data.sync.SyncLocalStore
import app.toprep.data.sync.SyncRunner
import app.toprep.data.sync.SyncScheduler
import app.toprep.data.sync.SyncStatusMonitor
import app.toprep.data.sync.SyncTriggers
import app.toprep.data.sync.SyncUserProvider
import app.toprep.domain.sync.LocalSyncState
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
    fun provideTopRepDatabase(
        @ApplicationContext context: Context,
    ): TopRepDatabase = Room.databaseBuilder(context, TopRepDatabase::class.java, DATABASE_NAME).build()

    @Provides
    @Singleton
    fun provideSupabaseClientProvider(): SupabaseClientProvider = SupabaseClientProvider()

    @Provides
    @Singleton
    fun provideSyncRemoteDataSource(provider: SupabaseClientProvider): SyncRemoteDataSource =
        SupabaseSyncRemoteDataSource(provider)

    @Provides
    @Singleton
    fun provideSyncLocalStore(database: TopRepDatabase): SyncLocalStore = RoomSyncLocalStore(database)

    @Provides
    @Singleton
    fun provideSyncUserProvider(provider: SupabaseClientProvider): SyncUserProvider = SupabaseSyncUserProvider(provider)

    @Provides
    @Singleton
    fun provideSyncRunner(engine: SyncEngine): SyncRunner = SyncRunner { engine.sync() }

    @Provides
    @Singleton
    fun provideSyncEngine(
        localStore: SyncLocalStore,
        remote: SyncRemoteDataSource,
        settingsRepository: SettingsRepository,
        userProvider: SyncUserProvider,
    ): SyncEngine = SyncEngine(
        localStore = localStore,
        remote = remote,
        settingsRepository = settingsRepository,
        userIdProvider = {
            userProvider.currentUserId() ?: error("Sync engine ran without a signed-in user")
        },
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
    fun provideSyncStatusMonitor(
        @ApplicationContext context: Context,
        database: TopRepDatabase,
    ): SyncStatusMonitor = SyncStatusMonitor(
        isOnline = AndroidConnectivityMonitor(context).isOnline(),
        hasPendingSync = database.syncStateDao().observeHasPending(LocalSyncState.PENDING),
    )
}
