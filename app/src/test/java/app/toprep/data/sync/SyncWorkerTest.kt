package app.toprep.data.sync

import android.app.Application
import android.content.Context
import android.os.Looper
import android.util.Log
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.BackoffPolicy
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestDriver
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import app.cash.turbine.test
import app.toprep.data.local.CustomExerciseEntity
import app.toprep.data.local.RoutineEntity
import app.toprep.data.local.SessionEntity
import app.toprep.data.local.TopRepDatabase
import app.toprep.data.local.TopRepDatabaseProvider
import app.toprep.data.remote.RemoteError
import app.toprep.data.remote.SupabaseClientProvider
import app.toprep.data.remote.SupabaseConfig
import app.toprep.data.settings.SettingsRepository
import app.toprep.domain.sync.AggregateKind
import app.toprep.domain.sync.LocalRecord
import app.toprep.domain.sync.LocalSyncState
import app.toprep.domain.sync.RecordVersion
import app.toprep.domain.sync.SyncRecord
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SyncWorkerTest {
    private lateinit var context: Context
    private lateinit var workManager: WorkManager
    private lateinit var testDriver: TestDriver
    private lateinit var runner: FakeSyncRunner
    private lateinit var userProvider: FakeSyncUserProvider

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        runner = FakeSyncRunner()
        userProvider = FakeSyncUserProvider(USER_ID)
        val configuration =
            Configuration
                .Builder()
                .setMinimumLoggingLevel(Log.VERBOSE)
                .setExecutor(SynchronousExecutor())
                .setTaskExecutor(SynchronousExecutor())
                .setWorkerFactory(TestSyncWorkerFactory(runner, userProvider))
                .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, configuration)
        workManager = WorkManager.getInstance(context)
        testDriver = requireNotNull(WorkManagerTestInitHelper.getTestDriver(context))
    }

    @After
    fun tearDown() {
        WorkManagerTestInitHelper.closeWorkDatabase()
    }

    @Test
    fun schedulerEnqueuesUniqueWorkWithNetworkConstraintDebounceAndBackoff() {
        val scheduler = SyncScheduler(workManager)

        scheduler.enqueueDebouncedSync()

        val workInfos = workManager.getWorkInfosForUniqueWork(SyncScheduler.UNIQUE_WORK_NAME).get()
        assertThat(workInfos).hasSize(1)
        val workInfo = workInfos.single()
        assertThat(workInfo.state).isEqualTo(WorkInfo.State.ENQUEUED)
        assertThat(workInfo.constraints.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
        assertThat(workInfo.initialDelayMillis)
            .isEqualTo(TimeUnit.SECONDS.toMillis(SyncScheduler.DEBOUNCE_DELAY_SECONDS))
        assertThat(workInfo.workerClassName).isEqualTo(SyncWorker::class.java.name)

        val request = scheduler.buildSyncRequest()
        assertThat(request.workSpec.backoffPolicy).isEqualTo(BackoffPolicy.EXPONENTIAL)
        assertThat(request.workSpec.backoffDelayDuration)
            .isEqualTo(TimeUnit.SECONDS.toMillis(SyncScheduler.BACKOFF_DELAY_SECONDS))
        assertThat(request.workSpec.constraints.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
        assertThat(request.workSpec.initialDelay)
            .isEqualTo(TimeUnit.SECONDS.toMillis(SyncScheduler.DEBOUNCE_DELAY_SECONDS))
    }

    @Test
    fun schedulerReplacesPendingWorkOnRepeatedTriggers() {
        val scheduler = SyncScheduler(workManager)

        scheduler.enqueueDebouncedSync()
        val firstId =
            workManager
                .getWorkInfosForUniqueWork(SyncScheduler.UNIQUE_WORK_NAME)
                .get()
                .single()
                .id
        scheduler.enqueueDebouncedSync()

        val active = activeUniqueWork()
        assertThat(active).hasSize(1)
        assertThat(active.single().id).isNotEqualTo(firstId)
        val replaced = workManager.getWorkInfoById(firstId).get()
        assertThat(replaced == null || replaced.state == WorkInfo.State.CANCELLED).isTrue()
    }

    @Test
    fun appStartAndSignInTriggersEnqueueSyncWorkAndSignOutCancelsIt() {
        val triggers = SyncTriggers(SyncScheduler(workManager))

        triggers.onAppStart()
        val fromAppStart = activeUniqueWork()
        assertThat(fromAppStart).hasSize(1)

        triggers.onSignedIn()
        val fromSignIn = activeUniqueWork()
        assertThat(fromSignIn).hasSize(1)
        assertThat(fromSignIn.single().id).isNotEqualTo(fromAppStart.single().id)

        triggers.onSignedOut()

        val cancelledId = fromSignIn.single().id
        val cancelled = awaitWork(cancelledId) { info -> info.state == WorkInfo.State.CANCELLED }
        assertThat(cancelled.state).isEqualTo(WorkInfo.State.CANCELLED)
        assertThat(activeUniqueWork()).isEmpty()
    }

    @Test
    fun offlineWorkWaitsForNetworkConstraintThenRunsWhenOnline() {
        val scheduler = SyncScheduler(workManager)
        scheduler.enqueueDebouncedSync()
        val workId = activeUniqueWork().single().id

        testDriver.setInitialDelayMet(workId)

        assertThat(runner.calls).isEqualTo(0)
        assertThat(workManager.getWorkInfoById(workId).get()?.state).isEqualTo(WorkInfo.State.ENQUEUED)

        testDriver.setAllConstraintsMet(workId)

        val finished = awaitWork(workId) { info -> info.state == WorkInfo.State.SUCCEEDED }
        assertThat(finished.state).isEqualTo(WorkInfo.State.SUCCEEDED)
        assertThat(runner.calls).isEqualTo(1)
        assertThat(runner.calledOnMainThread).isFalse()
        assertThat(userProvider.calls).isEqualTo(1)
    }

    @Test
    fun transientFailureLeavesWorkEnqueuedForBackoffRetry() {
        runner.result =
            SyncResult.Failure(SyncError.Remote(RemoteError.NetworkFailure(IllegalStateException("offline"))))
        val scheduler = SyncScheduler(workManager)
        scheduler.enqueueDebouncedSync()
        val workId = activeUniqueWork().single().id

        testDriver.setInitialDelayMet(workId)
        testDriver.setAllConstraintsMet(workId)

        val retried = awaitWork(workId) { info -> info.state == WorkInfo.State.ENQUEUED && info.runAttemptCount >= 1 }
        assertThat(retried.state).isEqualTo(WorkInfo.State.ENQUEUED)
        assertThat(retried.runAttemptCount).isAtLeast(1)
        assertThat(runner.calls).isEqualTo(1)
    }

    @Test
    fun permanentAuthFailureMarksWorkFailedWithoutRetrying() {
        runner.result = SyncResult.Failure(SyncError.Remote(RemoteError.Unauthorized(401)))
        val scheduler = SyncScheduler(workManager)
        scheduler.enqueueDebouncedSync()
        val workId = activeUniqueWork().single().id

        testDriver.setInitialDelayMet(workId)
        testDriver.setAllConstraintsMet(workId)

        val failed = awaitWork(workId) { info -> info.state == WorkInfo.State.FAILED }
        assertThat(failed.state).isEqualTo(WorkInfo.State.FAILED)
        assertThat(runner.calls).isEqualTo(1)
    }

    @Test
    fun signedOutWorkerCompletesWithoutCallingSync() {
        userProvider.userId = null

        val result = runWorker(runner, userProvider)

        assertThat(result).isEqualTo(ListenableWorker.Result.success())
        assertThat(runner.calls).isEqualTo(0)
        assertThat(userProvider.calls).isEqualTo(1)
    }

    @Test
    fun workerRunsSyncOffMainThread() {
        val result = runWorker(runner, userProvider)

        assertThat(result).isEqualTo(ListenableWorker.Result.success())
        assertThat(runner.calls).isEqualTo(1)
        assertThat(runner.calledOnMainThread).isFalse()
        assertThat(runner.lastUserId).isEqualTo(USER_ID)
    }

    @Test
    fun workerRetriesTransientFailures() {
        val transientResults =
            listOf(
                SyncResult.Failure(
                    SyncError.Remote(RemoteError.NetworkFailure(IllegalStateException("offline"))),
                ),
                SyncResult.Failure(SyncError.Remote(RemoteError.HttpFailure(408))),
                SyncResult.Failure(SyncError.Remote(RemoteError.HttpFailure(429))),
                SyncResult.Failure(SyncError.Remote(RemoteError.HttpFailure(500))),
                SyncResult.Failure(SyncError.Remote(RemoteError.HttpFailure(503))),
            )

        transientResults.forEach { result ->
            val resultRunner = FakeSyncRunner().apply { this.result = result }

            val workResult = runWorker(resultRunner, FakeSyncUserProvider(USER_ID))

            assertThat(workResult).isEqualTo(ListenableWorker.Result.retry())
        }
    }

    @Test
    fun workerFailsPermanentlyOnPermanentAndAuthFailures() {
        val permanentResults =
            listOf(
                SyncResult.Failure(SyncError.Remote(RemoteError.Unauthorized(401))),
                SyncResult.Failure(SyncError.Remote(RemoteError.Unauthorized(403))),
                SyncResult.Failure(SyncError.Remote(RemoteError.HttpFailure(400))),
                SyncResult.Failure(SyncError.Remote(RemoteError.HttpFailure(404))),
                SyncResult.Failure(SyncError.Remote(RemoteError.NotConfigured(emptyList()))),
                SyncResult.Failure(SyncError.Remote(RemoteError.InvalidPayload)),
                SyncResult.Failure(SyncError.Remote(RemoteError.MalformedResponse())),
                SyncResult.Failure(SyncError.Local(IllegalStateException("disk full"))),
                SyncResult.Failure(SyncError.PushNotConverged(AggregateKind.ROUTINES, "routine-1")),
            )

        permanentResults.forEach { result ->
            val resultRunner = FakeSyncRunner().apply { this.result = result }

            val workResult = runWorker(resultRunner, FakeSyncUserProvider(USER_ID))

            assertThat(workResult).isEqualTo(ListenableWorker.Result.failure())
        }
    }

    @Test
    fun workerReturnsFailureInsteadOfCrashingWhenRunnerThrows() {
        val resultRunner = FakeSyncRunner().apply { failure = IllegalStateException("unexpected") }

        val workResult = runWorker(resultRunner, FakeSyncUserProvider(USER_ID))

        assertThat(workResult).isEqualTo(ListenableWorker.Result.failure())
    }

    @Test
    fun workerReturnsFailureInsteadOfCrashingWhenUserLookupThrows() {
        val throwingUserProvider =
            object : SyncUserProvider {
                override suspend fun currentUserId(): String? = error("auth storage unavailable")
            }

        val workResult = runWorker(FakeSyncRunner(), throwingUserProvider)

        assertThat(workResult).isEqualTo(ListenableWorker.Result.failure())
    }

    @Test
    fun workerResolvesUserIdOnceBeforeEngineMutations(): Unit = runBlocking {
        val countingUserProvider = FakeSyncUserProvider(USER_ID)
        val delegate = FakeSyncLocalStore()
        val record =
            SyncRecord(
                id = "routine-1",
                kind = AggregateKind.ROUTINES,
                data = """{"name":"Lower A"}""",
                schemaVersion = 1,
                version = RecordVersion(updatedAt = Instant.parse("2026-12-23T10:00:00.000Z"), deviceId = "device-1"),
            )
        delegate.seed(record, LocalSyncState.PENDING)
        val userCallsInsideMutation = mutableListOf<Int>()
        val localStore =
            object : SyncLocalStore by delegate {
                override suspend fun mutate(
                    kind: AggregateKind,
                    id: String,
                    decide: suspend (LocalRecord?) -> LocalMutation,
                ): LocalMutation {
                    userCallsInsideMutation += countingUserProvider.calls
                    return delegate.mutate(kind, id, decide)
                }
            }
        val engine =
            SyncEngine(
                localStore = localStore,
                remote = FakeSyncRemoteDataSource(),
                settingsRepository = SettingsRepository(FakePreferencesDataStore()),
            )
        val engineRunner = SyncRunner { userId -> engine.sync(userId) }

        val result = runWorker(engineRunner, countingUserProvider)

        assertThat(result).isEqualTo(ListenableWorker.Result.success())
        assertThat(countingUserProvider.calls).isEqualTo(1)
        assertThat(userCallsInsideMutation).containsExactly(1)
        assertThat(delegate.stored(AggregateKind.ROUTINES, record.id)?.state).isEqualTo(LocalSyncState.SYNCED)
    }

    @Test
    fun syncStatusMonitorReflectsPendingWritesWhileOffline(): Unit = runBlocking {
        val database =
            Room
                .inMemoryDatabaseBuilder(context, TopRepDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        try {
            val online = MutableStateFlow(false)
            val monitor =
                SyncStatusMonitor(
                    connectivityMonitor = ConnectivityMonitor { online },
                    databaseProvider = TopRepDatabaseProvider { database },
                )
            val initial =
                withTimeout(5_000) {
                    monitor.status.first { status ->
                        status == SyncStatus(isOffline = true, hasPendingSync = false)
                    }
                }
            assertThat(initial).isEqualTo(SyncStatus(isOffline = true, hasPendingSync = false))

            database.routineDao().upsert(
                RoutineEntity(
                    id = "routine-1",
                    userId = USER_ID,
                    data = """{"name":"Lower A"}""",
                    schemaVersion = 1,
                    updatedAt = Instant.parse("2026-12-23T10:00:00.000Z"),
                    updatedBy = "device-1",
                    deletedAt = null,
                    syncState = LocalSyncState.PENDING,
                ),
            )
            val pendingOffline =
                withTimeout(5_000) {
                    monitor.status.first { status -> status.hasPendingSync }
                }
            assertThat(pendingOffline).isEqualTo(SyncStatus(isOffline = true, hasPendingSync = true))

            online.value = true
            val pendingOnline =
                withTimeout(5_000) {
                    monitor.status.first { status ->
                        status == SyncStatus(isOffline = false, hasPendingSync = true)
                    }
                }
            assertThat(pendingOnline).isEqualTo(SyncStatus(isOffline = false, hasPendingSync = true))

            database.syncStateDao().setRoutineState("routine-1", LocalSyncState.SYNCED)
            val synced =
                withTimeout(5_000) {
                    monitor.status.first { status -> !status.hasPendingSync }
                }
            assertThat(synced).isEqualTo(SyncStatus(isOffline = false, hasPendingSync = false))
        } finally {
            database.close()
        }
    }

    @Test
    fun pendingFlowUpdatesWhenPendingRowChanges(): Unit = runBlocking {
        val database =
            Room
                .inMemoryDatabaseBuilder(context, TopRepDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        try {
            val dao = database.syncStateDao()
            dao.observeHasPending(LocalSyncState.PENDING).test {
                assertThat(awaitItem()).isFalse()

                database.routineDao().upsert(
                    RoutineEntity(
                        id = "routine-1",
                        userId = USER_ID,
                        data = """{"name":"Lower A"}""",
                        schemaVersion = 1,
                        updatedAt = Instant.parse("2026-12-23T10:00:00.000Z"),
                        updatedBy = "device-1",
                        deletedAt = null,
                        syncState = LocalSyncState.PENDING,
                    ),
                )
                assertThat(awaitItem()).isTrue()

                dao.setRoutineState("routine-1", LocalSyncState.SYNCED)
                assertThat(awaitItem()).isFalse()

                cancelAndIgnoreRemainingEvents()
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun supabaseUserProviderReturnsNullWhenClientIsNotConfigured(): Unit = runBlocking {
        val provider =
            SupabaseSyncUserProvider(
                SupabaseClientProvider(SupabaseConfig(url = "", publishableKey = "")),
            )

        assertThat(provider.currentUserId()).isNull()
    }

    @Test
    fun pendingQueryIncludesPendingTombstonesAcrossEveryAggregateKind(): Unit = runBlocking {
        val database =
            Room
                .inMemoryDatabaseBuilder(context, TopRepDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        try {
            val dao = database.syncStateDao()
            assertThat(dao.observeHasPending(LocalSyncState.PENDING).first()).isFalse()

            val deletedAt = Instant.parse("2026-12-23T11:00:00.000Z")
            database.customExerciseDao().upsert(
                CustomExerciseEntity(
                    id = "exercise-1",
                    userId = USER_ID,
                    data = """{"name":"Face Pull"}""",
                    schemaVersion = 1,
                    updatedAt = deletedAt,
                    updatedBy = "device-1",
                    deletedAt = deletedAt,
                    syncState = LocalSyncState.PENDING,
                ),
            )
            assertThat(dao.observeHasPending(LocalSyncState.PENDING).first()).isTrue()
            dao.setCustomExerciseState("exercise-1", LocalSyncState.SYNCED)
            assertThat(dao.observeHasPending(LocalSyncState.PENDING).first()).isFalse()

            database.routineDao().upsert(
                RoutineEntity(
                    id = "routine-1",
                    userId = USER_ID,
                    data = """{"name":"Lower A"}""",
                    schemaVersion = 1,
                    updatedAt = deletedAt,
                    updatedBy = "device-1",
                    deletedAt = deletedAt,
                    syncState = LocalSyncState.PENDING,
                ),
            )
            assertThat(dao.observeHasPending(LocalSyncState.PENDING).first()).isTrue()
            dao.setRoutineState("routine-1", LocalSyncState.SYNCED)
            assertThat(dao.observeHasPending(LocalSyncState.PENDING).first()).isFalse()

            database.sessionDao().upsert(
                SessionEntity(
                    id = "session-1",
                    userId = USER_ID,
                    data = """{"status":"DONE"}""",
                    schemaVersion = 1,
                    updatedAt = deletedAt,
                    updatedBy = "device-1",
                    deletedAt = deletedAt,
                    syncState = LocalSyncState.PENDING,
                ),
            )
            assertThat(dao.observeHasPending(LocalSyncState.PENDING).first()).isTrue()
            dao.setSessionState("session-1", LocalSyncState.SYNCED)
            assertThat(dao.observeHasPending(LocalSyncState.PENDING).first()).isFalse()
        } finally {
            database.close()
        }
    }

    private fun runWorker(
        syncRunner: SyncRunner,
        syncUserProvider: SyncUserProvider,
    ): ListenableWorker.Result {
        val worker =
            TestListenableWorkerBuilder<SyncWorker>(context)
                .setWorkerFactory(TestSyncWorkerFactory(syncRunner, syncUserProvider))
                .build()
        return worker.startWork().get(5, TimeUnit.SECONDS)
    }

    private fun activeUniqueWork(): List<WorkInfo> = workManager
        .getWorkInfosForUniqueWork(SyncScheduler.UNIQUE_WORK_NAME)
        .get()
        .filter { info -> info.state == WorkInfo.State.ENQUEUED }

    private fun awaitWork(
        workId: UUID,
        predicate: (WorkInfo) -> Boolean,
    ): WorkInfo {
        val deadline = System.currentTimeMillis() + 5_000
        var last: WorkInfo? = null
        while (System.currentTimeMillis() < deadline) {
            last = workManager.getWorkInfoById(workId).get()
            if (last != null && predicate(last)) return last
            Thread.sleep(10)
        }
        error("Timed out waiting for work $workId; last state=$last")
    }

    private class FakeSyncRunner : SyncRunner {
        var calls: Int = 0
        var result: SyncResult = SyncResult.Success
        var failure: Throwable? = null
        var calledOnMainThread: Boolean? = null
        var lastUserId: String? = null

        override suspend fun sync(userId: String): SyncResult {
            calls += 1
            lastUserId = userId
            calledOnMainThread = Looper.getMainLooper().isCurrentThread
            failure?.let { throw it }
            return result
        }
    }

    private class FakeSyncUserProvider(
        var userId: String?,
    ) : SyncUserProvider {
        var calls: Int = 0

        override suspend fun currentUserId(): String? {
            calls += 1
            return userId
        }
    }

    private class TestSyncWorkerFactory(
        private val runner: SyncRunner,
        private val userProvider: SyncUserProvider,
    ) : WorkerFactory() {
        override fun createWorker(
            appContext: Context,
            workerClassName: String,
            workerParameters: WorkerParameters,
        ): ListenableWorker? = if (workerClassName == SyncWorker::class.java.name) {
            SyncWorker(
                appContext = appContext,
                params = workerParameters,
                runner = runner,
                userProvider = userProvider,
            )
        } else {
            null
        }
    }

    private companion object {
        const val USER_ID = "user-1"
    }
}
