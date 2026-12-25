package app.toprep.data.local

import android.app.Application
import android.content.Context
import android.graphics.Canvas
import android.util.Log
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import app.toprep.data.settings.SettingsRepository
import app.toprep.data.sync.SyncCancellation
import app.toprep.data.sync.SyncScheduler
import app.toprep.data.sync.SyncTrigger
import app.toprep.data.sync.SyncTriggers
import app.toprep.di.AuthModule
import app.toprep.domain.model.RepStyle
import app.toprep.domain.sync.AggregateKind
import app.toprep.domain.sync.LocalSyncState
import app.toprep.testing.activeUniqueWork
import app.toprep.testing.awaitWork
import coil3.Image
import coil3.ImageLoader
import coil3.memory.MemoryCache
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LocalDataCleanerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var workManager: WorkManager
    private lateinit var dataStoreJob: Job
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var databaseProvider: TopRepDatabaseProvider
    private lateinit var scheduler: SyncScheduler
    private lateinit var triggers: SyncTriggers
    private lateinit var repository: AggregateRepositoryImpl

    private val baseTime: Instant = Instant.parse("2026-12-25T10:00:00.000Z")

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val configuration =
            Configuration
                .Builder()
                .setMinimumLoggingLevel(Log.VERBOSE)
                .setExecutor(SynchronousExecutor())
                .setTaskExecutor(SynchronousExecutor())
                .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, configuration)
        workManager = WorkManager.getInstance(context)
        dataStoreJob = Job()
        val dataStore =
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(dataStoreJob + Dispatchers.IO),
                produceFile = { File(tempFolder.root, "local-data-cleaner.preferences_pb") },
            )
        settingsRepository = SettingsRepository(dataStore)
        databaseProvider =
            TopRepDatabaseProvider {
                Room
                    .databaseBuilder(context, TopRepDatabase::class.java, DATABASE_NAME)
                    .allowMainThreadQueries()
                    .build()
            }
        scheduler = SyncScheduler(workManager)
        triggers = SyncTriggers(scheduler)
        repository =
            AggregateRepositoryImpl(
                databaseProvider = databaseProvider,
                deviceIdProvider = settingsRepository::deviceId,
                clock = Clock.fixed(baseTime, ZoneOffset.UTC),
            )
    }

    @After
    fun tearDown() {
        runBlocking {
            runCatching { databaseProvider.database().close() }
            dataStoreJob.cancelAndJoin()
        }
        WorkManagerTestInitHelper.closeWorkDatabase()
        context.deleteDatabase(DATABASE_NAME)
    }

    @Test
    fun clearRemovesAllUserDataKeepsDeviceIdAndLeavesDatabaseReusable(): Unit = runBlocking {
        val deviceId = settingsRepository.deviceId()
        settingsRepository.completeOnboarding(RepStyle.STRENGTH)
        settingsRepository.setWatermark(AggregateKind.CUSTOM_EXERCISES, Instant.parse("2026-12-01T10:00:00Z"))
        settingsRepository.setWatermark(AggregateKind.ROUTINES, Instant.parse("2026-12-02T10:00:00Z"))
        settingsRepository.setWatermark(AggregateKind.SESSIONS, Instant.parse("2026-12-03T10:00:00Z"))
        settingsRepository.markUserSettingsResetPending()

        val customExercise =
            repository
                .create(AggregateKind.CUSTOM_EXERCISES, USER_ONE, """{"name":"Face Pull"}""")
                .successValue()
        val syncedRoutine =
            repository
                .create(AggregateKind.ROUTINES, USER_ONE, """{"name":"Lower A"}""")
                .successValue()
        val deletedRoutine =
            repository
                .create(AggregateKind.ROUTINES, USER_ONE, """{"name":"Upper A"}""")
                .successValue()
        repository.delete(AggregateKind.ROUTINES, deletedRoutine.id)
        val session =
            repository
                .create(AggregateKind.SESSIONS, USER_ONE, """{"status":"DONE"}""")
                .successValue()

        val oldDatabase = databaseProvider.database()
        oldDatabase.syncStateDao().setCustomExerciseState(customExercise.id, LocalSyncState.SYNCED)
        oldDatabase.syncStateDao().setSessionState(session.id, LocalSyncState.SYNCED)
        assertThat(oldDatabase.syncStateDao().allCustomExercises()).hasSize(1)
        assertThat(oldDatabase.syncStateDao().allRoutines().map { it.id })
            .containsExactly(syncedRoutine.id, deletedRoutine.id)
        assertThat(oldDatabase.syncStateDao().allSessions()).hasSize(1)
        assertThat(oldDatabase.routineDao().byIdIncludingDeleted(deletedRoutine.id)?.deletedAt).isNotNull()

        triggers.onSignedIn()
        val workId = activeUniqueWork().single().id
        val clearedCaches = mutableListOf<String>()
        val cleaner =
            LocalDataCleaner(
                databaseProvider = databaseProvider,
                settingsRepository = settingsRepository,
                syncTriggers = triggers,
                cacheCleaners =
                    listOf(
                        InMemoryCacheCleaner { clearedCaches += "coil" },
                        InMemoryCacheCleaner { clearedCaches += "session" },
                    ),
            )

        cleaner.clear()

        val cancelled = awaitWork(workManager, workId) { info -> info.state == WorkInfo.State.CANCELLED }
        assertThat(cancelled.state).isEqualTo(WorkInfo.State.CANCELLED)
        assertThat(activeUniqueWork()).isEmpty()
        assertThat(oldDatabase.isOpen).isFalse()
        val fresh = databaseProvider.database()
        assertThat(fresh).isNotSameInstanceAs(oldDatabase)
        assertThat(fresh.syncStateDao().allCustomExercises()).isEmpty()
        assertThat(fresh.syncStateDao().allRoutines()).isEmpty()
        assertThat(fresh.syncStateDao().allSessions()).isEmpty()
        assertThat(fresh.isOpen).isTrue()

        assertThat(settingsRepository.deviceId()).isEqualTo(deviceId)
        assertThat(settingsRepository.defaultRepStyle()).isEqualTo(RepStyle.HYPERTROPHY)
        assertThat(settingsRepository.onboardingCompleted()).isFalse()
        assertThat(settingsRepository.watermarks()).isEmpty()
        assertThat(settingsRepository.userSettingsResetPending()).isFalse()
        assertThat(clearedCaches).containsExactly("coil", "session").inOrder()

        val newUserSession =
            repository
                .create(AggregateKind.SESSIONS, USER_TWO, """{"status":"IN_PROGRESS"}""")
                .successValue()
        assertThat(repository.getActive(AggregateKind.SESSIONS, newUserSession.id).successValue())
            .isEqualTo(newUserSession)
        assertThat(fresh.syncStateDao().allSessions().map { it.id }).containsExactly(newUserSession.id)
        assertThat(fresh.syncStateDao().allRoutines()).isEmpty()
        assertThat(fresh.syncStateDao().allCustomExercises()).isEmpty()
    }

    @Test
    fun clearAwaitsSyncCancellationBeforeClearingLocalData(): Unit = runBlocking {
        repository.create(AggregateKind.ROUTINES, USER_ONE, """{"name":"Lower A"}""")
        val oldDatabase = databaseProvider.database()
        val cancellationStarted = CompletableDeferred<Unit>()
        val releaseCancellation = CompletableDeferred<Unit>()
        val cleaner =
            LocalDataCleaner(
                databaseProvider = databaseProvider,
                settingsRepository = settingsRepository,
                syncTriggers =
                    object : SyncTrigger {
                        override fun onAppStart(isSignedIn: Boolean): Unit = Unit

                        override fun onSignedIn(): Unit = Unit

                        override fun onSignedOut(): SyncCancellation = SyncCancellation {
                            cancellationStarted.complete(Unit)
                            releaseCancellation.await()
                        }
                    },
                cacheCleaners = emptyList(),
            )

        val clearJob = launch(Dispatchers.Default) { cleaner.clear() }
        withTimeout(5_000) { cancellationStarted.await() }

        assertThat(oldDatabase.isOpen).isTrue()
        assertThat(oldDatabase.syncStateDao().allRoutines()).hasSize(1)

        releaseCancellation.complete(Unit)
        withTimeout(5_000) { clearJob.join() }

        assertThat(oldDatabase.isOpen).isFalse()
        assertThat(databaseProvider.database().syncStateDao().allRoutines()).isEmpty()
    }

    @Test
    fun coilMemoryCacheCleanerClearsMemoryCache() {
        val memoryCache = MemoryCache.Builder().maxSizeBytes(1024L * 1024L).build()
        val imageLoader = ImageLoader.Builder(context).memoryCache(memoryCache).build()
        try {
            val key = MemoryCache.Key("user-image")
            memoryCache.set(key, MemoryCache.Value(FakeImage()))
            assertThat(memoryCache.keys).contains(key)

            CoilMemoryCacheCleaner { imageLoader }.clear()

            assertThat(memoryCache.keys).isEmpty()
        } finally {
            imageLoader.shutdown()
        }
    }

    @Test
    fun authModuleProvidesWiredLocalDataCleaner(): Unit = runBlocking {
        val deviceId = settingsRepository.deviceId()
        settingsRepository.completeOnboarding(RepStyle.ENDURANCE)
        repository.create(AggregateKind.ROUTINES, USER_ONE, """{"name":"Lower A"}""")
        triggers.onSignedIn()

        val cacheCleaner = AuthModule.provideCoilMemoryCacheCleaner(context)
        assertThat(cacheCleaner is CoilMemoryCacheCleaner).isTrue()
        val cleaner =
            AuthModule.provideLocalDataCleaner(
                databaseProvider = databaseProvider,
                settingsRepository = settingsRepository,
                syncTriggers = triggers,
                cacheCleaner = cacheCleaner,
            )

        cleaner.clear()

        assertThat(databaseProvider.database().syncStateDao().allRoutines()).isEmpty()
        assertThat(settingsRepository.defaultRepStyle()).isEqualTo(RepStyle.HYPERTROPHY)
        assertThat(settingsRepository.onboardingCompleted()).isFalse()
        assertThat(settingsRepository.deviceId()).isEqualTo(deviceId)
        assertThat(activeUniqueWork()).isEmpty()
    }

    private fun activeUniqueWork(): List<WorkInfo> = activeUniqueWork(workManager, SyncScheduler.UNIQUE_WORK_NAME)

    private fun <T> AggregateResult<T>.successValue(): T = when (this) {
        is AggregateResult.Success -> value
        is AggregateResult.Failure -> error("Expected Success but was $this")
    }

    private class FakeImage : Image {
        override val size: Long = 1L

        override val width: Int = 1

        override val height: Int = 1

        override val shareable: Boolean = true

        override fun draw(canvas: Canvas): Unit = Unit
    }

    private companion object {
        const val DATABASE_NAME = "local-data-cleaner-test.db"
        const val USER_ONE = "user-1"
        const val USER_TWO = "user-2"
    }
}
