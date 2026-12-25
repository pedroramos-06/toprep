package app.toprep.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import app.toprep.data.sync.ConnectivityMonitor
import app.toprep.data.sync.LocalMutation
import app.toprep.data.sync.RoomSyncLocalStore
import app.toprep.data.sync.SyncStatus
import app.toprep.data.sync.SyncStatusMonitor
import app.toprep.domain.sync.AggregateKind
import app.toprep.domain.sync.LocalSyncState
import app.toprep.domain.sync.RecordVersion
import app.toprep.domain.sync.SyncRecord
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TopRepDatabaseProviderTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val baseTime: Instant = Instant.parse("2026-12-25T10:00:00.000Z")

    @Test
    fun databaseOpensLazilyCachesAndResetClosesAndReopens(): Unit = runBlocking {
        val opened = mutableListOf<TopRepDatabase>()
        val provider =
            TopRepDatabaseProvider {
                openInMemory().also { opened += it }
            }

        assertThat(opened).isEmpty()
        val first = provider.database()
        assertThat(provider.database()).isSameInstanceAs(first)
        openForUse(first)
        assertThat(first.isOpen).isTrue()
        assertThat(opened).hasSize(1)

        val second = provider.reset()

        assertThat(second).isNotSameInstanceAs(first)
        assertThat(first.isOpen).isFalse()
        openForUse(second)
        assertThat(second.isOpen).isTrue()
        assertThat(provider.database()).isSameInstanceAs(second)
        assertThat(opened).hasSize(2)
        second.close()
    }

    @Test
    fun resetBeforeFirstUseAndAfterExternalCloseOpensUsableDatabase(): Unit = runBlocking {
        val provider = TopRepDatabaseProvider { openInMemory() }

        val first = provider.reset()
        openForUse(first)
        assertThat(first.isOpen).isTrue()
        first.close()

        val second = provider.reset()
        assertThat(second).isNotSameInstanceAs(first)
        openForUse(second)
        assertThat(second.isOpen).isTrue()
        second.close()
    }

    @Test
    fun resetFailureLeavesNoStaleClosedInstanceAndNextUseRecovers(): Unit = runBlocking {
        val opened = mutableListOf<TopRepDatabase>()
        var failNextOpen = false
        val provider =
            TopRepDatabaseProvider {
                if (failNextOpen) {
                    failNextOpen = false
                    throw IllegalStateException("open failed")
                }
                openInMemory().also { opened += it }
            }
        val first = provider.database()
        openForUse(first)
        failNextOpen = true

        val failure = runCatching { provider.reset() }.exceptionOrNull()

        assertThat(failure).isInstanceOf(IllegalStateException::class.java)
        assertThat(failure?.message).isEqualTo("open failed")
        assertThat(first.isOpen).isFalse()
        assertThat(opened).hasSize(1)

        val recovered = provider.database()
        assertThat(recovered).isNotSameInstanceAs(first)
        openForUse(recovered)
        assertThat(recovered.isOpen).isTrue()
        assertThat(opened).hasSize(2)
        recovered.close()
    }

    @Test
    fun repositoryStoreAndPendingFlowUseFreshDatabaseAfterReset(): Unit = runBlocking {
        val provider = TopRepDatabaseProvider { openInMemory() }
        val repository =
            AggregateRepositoryImpl(
                databaseProvider = provider,
                deviceIdProvider = { "device-1" },
                clock = Clock.fixed(baseTime, ZoneOffset.UTC),
            )
        val store = RoomSyncLocalStore(provider)
        val first = provider.database()
        val userOneRecord =
            (
                repository.create(
                    AggregateKind.ROUTINES,
                    "user-1",
                    """{"name":"Lower A"}""",
                ) as AggregateResult.Success
            ).value
        assertThat(store.allLocalRecords().map { it.record.id }).containsExactly(userOneRecord.id)
        assertThat(provider.observeHasPending(LocalSyncState.PENDING).first()).isTrue()

        val fresh = provider.reset()

        assertThat(fresh).isNotSameInstanceAs(first)
        assertThat(first.isOpen).isFalse()
        assertThat(repository.getActive(AggregateKind.ROUTINES, userOneRecord.id).successValue()).isNull()
        assertThat(store.allLocalRecords()).isEmpty()
        assertThat(provider.observeHasPending(LocalSyncState.PENDING).first()).isFalse()

        val userTwoRecord =
            (
                repository.create(
                    AggregateKind.SESSIONS,
                    "user-2",
                    """{"status":"DONE"}""",
                ) as AggregateResult.Success
            ).value
        assertThat(repository.getActive(AggregateKind.SESSIONS, userTwoRecord.id).successValue())
            .isEqualTo(userTwoRecord)
        assertThat(store.localRecord(AggregateKind.SESSIONS, userTwoRecord.id)?.record?.id)
            .isEqualTo(userTwoRecord.id)
        assertThat(store.allLocalRecords().map { it.record.id }).containsExactly(userTwoRecord.id)
        assertThat(provider.observeHasPending(LocalSyncState.PENDING).first()).isTrue()

        store.mutate(AggregateKind.SESSIONS, userTwoRecord.id) { current ->
            if (current == null) LocalMutation.None else LocalMutation.MarkSynced
        }

        assertThat(store.localRecord(AggregateKind.SESSIONS, userTwoRecord.id)?.state)
            .isEqualTo(LocalSyncState.SYNCED)
        assertThat(provider.observeHasPending(LocalSyncState.PENDING).first()).isFalse()
        provider.database().close()
    }

    @Test
    fun observeActiveFlowSwitchesToFreshDatabaseAfterReset(): Unit = runBlocking {
        val provider = TopRepDatabaseProvider { openInMemory() }
        val repository =
            AggregateRepositoryImpl(
                databaseProvider = provider,
                deviceIdProvider = { "device-1" },
                clock = Clock.fixed(baseTime, ZoneOffset.UTC),
            )
        val userOneRecord =
            (
                repository.create(
                    AggregateKind.ROUTINES,
                    "user-1",
                    """{"name":"Lower A"}""",
                ) as AggregateResult.Success
            ).value

        repository.observeActive(AggregateKind.ROUTINES).test {
            assertThat(awaitItem().successValue()).containsExactly(userOneRecord)

            provider.reset()
            assertThat(awaitItem().successValue()).isEmpty()

            val userTwoRecord =
                (
                    repository.create(
                        AggregateKind.ROUTINES,
                        "user-2",
                        """{"name":"Upper A"}""",
                    ) as AggregateResult.Success
                ).value
            assertThat(awaitItem().successValue()).containsExactly(userTwoRecord)

            cancelAndIgnoreRemainingEvents()
        }
        provider.database().close()
    }

    @Test
    fun syncStatusMonitorFollowsPendingWritesAcrossReset(): Unit = runBlocking {
        val provider = TopRepDatabaseProvider { openInMemory() }
        val monitor =
            SyncStatusMonitor(
                connectivityMonitor = ConnectivityMonitor { MutableStateFlow(true) },
                databaseProvider = provider,
            )

        monitor.status.test {
            assertThat(awaitItem()).isEqualTo(SyncStatus(isOffline = false, hasPendingSync = false))

            provider.database().routineDao().upsert(pendingRoutine("routine-before-reset"))
            assertThat(awaitItem()).isEqualTo(SyncStatus(isOffline = false, hasPendingSync = true))

            provider.reset()
            assertThat(awaitItem()).isEqualTo(SyncStatus(isOffline = false, hasPendingSync = false))

            provider.database().routineDao().upsert(pendingRoutine("routine-after-reset"))
            assertThat(awaitItem()).isEqualTo(SyncStatus(isOffline = false, hasPendingSync = true))

            cancelAndIgnoreRemainingEvents()
        }
        provider.database().close()
    }

    @Test
    fun resetWaitsForActiveWithDatabaseBlock(): Unit = runBlocking {
        val provider = TopRepDatabaseProvider { openInMemory() }
        val first = provider.database()
        openForUse(first)
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val work =
            async(Dispatchers.Default) {
                provider.withDatabase { database ->
                    assertThat(database).isSameInstanceAs(first)
                    entered.complete(Unit)
                    release.await()
                    database.routineDao().upsert(pendingRoutine("routine-old"))
                }
            }
        entered.await()

        val reset = async(Dispatchers.Default) { provider.reset() }

        assertThat(withTimeoutOrNull(100) { reset.await() }).isNull()
        assertThat(first.isOpen).isTrue()
        release.complete(Unit)
        work.await()
        val fresh = reset.await()
        assertThat(fresh).isNotSameInstanceAs(first)
        assertThat(first.isOpen).isFalse()
        assertThat(fresh.routineDao().byIdIncludingDeleted("routine-old")).isNull()
        fresh.close()
    }

    @Test
    fun resetDuringUpdateDoesNotWriteIntoFreshDatabase(): Unit = runBlocking {
        val provider = TopRepDatabaseProvider { openInMemory() }
        val repository =
            AggregateRepositoryImpl(
                databaseProvider = provider,
                deviceIdProvider = { "device-1" },
                clock = Clock.fixed(baseTime, ZoneOffset.UTC),
            )
        repeat(5) {
            val created =
                (
                    repository.create(
                        AggregateKind.ROUTINES,
                        "user-1",
                        """{"name":"Lower A"}""",
                    ) as AggregateResult.Success
                ).value
            val update =
                async(Dispatchers.Default) {
                    repository.update(
                        AggregateKind.ROUTINES,
                        created.id,
                        """{"name":"Stale Lower A"}""",
                    )
                }
            val reset = async(Dispatchers.Default) { provider.reset() }

            update.await()
            reset.await()
            assertThat(repository.getActive(AggregateKind.ROUTINES, created.id).successValue()).isNull()
        }
        provider.database().close()
    }

    @Test
    fun resetDuringMutateDoesNotWriteIntoFreshDatabase(): Unit = runBlocking {
        val provider = TopRepDatabaseProvider { openInMemory() }
        val store = RoomSyncLocalStore(provider)
        val oldDatabase = provider.database()
        openForUse(oldDatabase)
        val original =
            SyncRecord(
                id = "routine-1",
                kind = AggregateKind.ROUTINES,
                data = """{"name":"Lower A"}""",
                schemaVersion = 1,
                version = RecordVersion(updatedAt = baseTime, deviceId = "device-1"),
            )
        store.mutate(AggregateKind.ROUTINES, original.id) {
            LocalMutation.Save(original, userId = "user-1", state = LocalSyncState.PENDING)
        }
        val mutationEntered = CompletableDeferred<Unit>()
        val releaseMutation = CompletableDeferred<Unit>()
        val staleUpdate =
            original.copy(
                data = """{"name":"Stale Lower A"}""",
                version = RecordVersion(updatedAt = baseTime.plusSeconds(5), deviceId = "device-1"),
            )
        val mutation =
            async(Dispatchers.Default) {
                store.mutate(AggregateKind.ROUTINES, original.id) { current ->
                    mutationEntered.complete(Unit)
                    releaseMutation.await()
                    if (current == null) {
                        LocalMutation.None
                    } else {
                        LocalMutation.Save(staleUpdate, userId = "user-1", state = LocalSyncState.PENDING)
                    }
                }
            }
        mutationEntered.await()

        val reset = async(Dispatchers.Default) { provider.reset() }
        val earlyReset = withTimeoutOrNull(100) { reset.await() }

        assertThat(earlyReset).isNull()
        assertThat(oldDatabase.isOpen).isTrue()
        releaseMutation.complete(Unit)
        assertThat(mutation.await())
            .isEqualTo(LocalMutation.Save(staleUpdate, userId = "user-1", state = LocalSyncState.PENDING))
        val fresh = reset.await()
        assertThat(fresh).isNotSameInstanceAs(oldDatabase)
        assertThat(oldDatabase.isOpen).isFalse()
        assertThat(store.localRecord(AggregateKind.ROUTINES, original.id)).isNull()
        assertThat(store.allLocalRecords()).isEmpty()
        fresh.close()
    }

    @Test
    fun concurrentResetsAreSerialized(): Unit = runBlocking {
        val activeOpens = AtomicInteger(0)
        val maxActiveOpens = AtomicInteger(0)
        val opened = CopyOnWriteArrayList<TopRepDatabase>()
        val provider =
            TopRepDatabaseProvider {
                val active = activeOpens.incrementAndGet()
                maxActiveOpens.updateAndGet { max -> maxOf(max, active) }
                try {
                    Thread.sleep(5)
                    openInMemory().also { opened += it }
                } finally {
                    activeOpens.decrementAndGet()
                }
            }
        provider.database()

        coroutineScope {
            List(8) { async(Dispatchers.Default) { provider.reset() } }.awaitAll()
        }

        assertThat(maxActiveOpens.get()).isEqualTo(1)
        assertThat(opened).hasSize(9)
        val current = provider.database()
        openForUse(current)
        assertThat(current.isOpen).isTrue()
        assertThat(opened.count { database -> database.isOpen }).isEqualTo(1)
        opened.forEach { database -> if (database.isOpen) database.close() }
    }

    private suspend fun openForUse(database: TopRepDatabase) {
        database.syncStateDao().customExercisesInState(LocalSyncState.PENDING)
    }

    private fun openInMemory(): TopRepDatabase = Room
        .inMemoryDatabaseBuilder(context, TopRepDatabase::class.java)
        .allowMainThreadQueries()
        .build()

    private fun pendingRoutine(id: String): RoutineEntity = RoutineEntity(
        id = id,
        userId = "user-1",
        data = """{"name":"Lower A"}""",
        schemaVersion = 1,
        updatedAt = baseTime,
        updatedBy = "device-1",
        deletedAt = null,
        syncState = LocalSyncState.PENDING,
    )

    private fun <T> AggregateResult<T>.successValue(): T = when (this) {
        is AggregateResult.Success -> value
        is AggregateResult.Failure -> error("Expected Success but was $this")
    }
}
