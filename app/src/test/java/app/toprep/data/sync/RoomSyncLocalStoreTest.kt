package app.toprep.data.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.toprep.data.local.CustomExerciseEntity
import app.toprep.data.local.RoutineEntity
import app.toprep.data.local.SessionEntity
import app.toprep.data.local.SyncState
import app.toprep.data.local.TopRepDatabase
import app.toprep.domain.sync.AggregateKind
import app.toprep.domain.sync.LocalRecord
import app.toprep.domain.sync.LocalSyncState
import app.toprep.domain.sync.RecordVersion
import app.toprep.domain.sync.SyncRecord
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoomSyncLocalStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var database: TopRepDatabase
    private lateinit var store: RoomSyncLocalStore
    private val baseTime: Instant = Instant.parse("2026-12-23T10:00:00.000Z")

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        database =
            Room
                .databaseBuilder(
                    context,
                    TopRepDatabase::class.java,
                    File(tempFolder.root, "sync-local-store-test.db").absolutePath,
                ).allowMainThreadQueries()
                .build()
        store = RoomSyncLocalStore(database)
    }

    @After
    fun tearDown() {
        if (database.isOpen) database.close()
    }

    @Test
    fun allLocalRecordsIncludesAllKindsStatesAndTombstonesInDeterministicOrder(): Unit = runBlocking {
        val deletedAt = baseTime.plusSeconds(5)
        database.customExerciseDao().upsert(
            CustomExerciseEntity(
                id = "exercise-b",
                userId = "user-1",
                data = """{"name":"Face Pull"}""",
                schemaVersion = 1,
                updatedAt = baseTime,
                updatedBy = "device-1",
                deletedAt = null,
                syncState = SyncState.PENDING,
            ),
        )
        database.customExerciseDao().upsert(
            CustomExerciseEntity(
                id = "exercise-a",
                userId = "user-1",
                data = """{"name":"Face Pull"}""",
                schemaVersion = 2,
                updatedAt = deletedAt,
                updatedBy = "device-2",
                deletedAt = deletedAt,
                syncState = SyncState.SYNCED,
            ),
        )
        database.routineDao().upsert(
            RoutineEntity(
                id = "routine-a",
                userId = "user-1",
                data = """{"name":"Lower A"}""",
                schemaVersion = 1,
                updatedAt = baseTime,
                updatedBy = "device-1",
                deletedAt = null,
                syncState = SyncState.SYNCED,
            ),
        )
        database.sessionDao().upsert(
            SessionEntity(
                id = "session-a",
                userId = "user-1",
                data = """{"status":"DONE"}""",
                schemaVersion = 1,
                updatedAt = deletedAt,
                updatedBy = "device-3",
                deletedAt = deletedAt,
                syncState = SyncState.PENDING,
            ),
        )

        val records = store.allLocalRecords()

        assertThat(records.map { it.record.kind to it.record.id })
            .containsExactly(
                AggregateKind.CUSTOM_EXERCISES to "exercise-a",
                AggregateKind.CUSTOM_EXERCISES to "exercise-b",
                AggregateKind.ROUTINES to "routine-a",
                AggregateKind.SESSIONS to "session-a",
            ).inOrder()
        assertThat(records[0]).isEqualTo(
            LocalRecord(
                record =
                    SyncRecord(
                        id = "exercise-a",
                        kind = AggregateKind.CUSTOM_EXERCISES,
                        data = """{"name":"Face Pull"}""",
                        schemaVersion = 2,
                        version = RecordVersion(updatedAt = deletedAt, deviceId = "device-2"),
                        deletedAt = deletedAt,
                    ),
                state = LocalSyncState.SYNCED,
            ),
        )
        assertThat(records[1].state).isEqualTo(LocalSyncState.PENDING)
        assertThat(records[2].state).isEqualTo(LocalSyncState.SYNCED)
        assertThat(records[3]).isEqualTo(
            LocalRecord(
                record =
                    SyncRecord(
                        id = "session-a",
                        kind = AggregateKind.SESSIONS,
                        data = """{"status":"DONE"}""",
                        schemaVersion = 1,
                        version = RecordVersion(updatedAt = deletedAt, deviceId = "device-3"),
                        deletedAt = deletedAt,
                    ),
                state = LocalSyncState.PENDING,
            ),
        )
    }

    @Test
    fun localRecordIncludesTombstonesAndReturnsNullWhenMissing(): Unit = runBlocking {
        val deletedAt = baseTime.plusSeconds(5)
        database.routineDao().upsert(
            RoutineEntity(
                id = "routine-tombstone",
                userId = "user-1",
                data = """{"name":"Deleted"}""",
                schemaVersion = 1,
                updatedAt = deletedAt,
                updatedBy = "device-2",
                deletedAt = deletedAt,
                syncState = SyncState.PENDING,
            ),
        )

        val tombstone = store.localRecord(AggregateKind.ROUTINES, "routine-tombstone")

        assertThat(tombstone).isEqualTo(
            LocalRecord(
                record =
                    SyncRecord(
                        id = "routine-tombstone",
                        kind = AggregateKind.ROUTINES,
                        data = """{"name":"Deleted"}""",
                        schemaVersion = 1,
                        version = RecordVersion(updatedAt = deletedAt, deviceId = "device-2"),
                        deletedAt = deletedAt,
                    ),
                state = LocalSyncState.PENDING,
            ),
        )
        assertThat(store.localRecord(AggregateKind.ROUTINES, "missing")).isNull()
        assertThat(store.localRecord(AggregateKind.SESSIONS, "routine-tombstone")).isNull()
    }

    @Test
    fun saveUpsertsRecordWithUserIdVersionAndSyncStateForEveryKind(): Unit = runBlocking {
        AggregateKind.entries.forEach { kind ->
            val id = "record-${kind.wireName}"
            val first =
                SyncRecord(
                    id = id,
                    kind = kind,
                    data = """{"v":1}""",
                    schemaVersion = 1,
                    version = RecordVersion(updatedAt = baseTime, deviceId = "device-1"),
                )

            store.save(first, userId = "user-1", state = LocalSyncState.PENDING)

            assertThat(store.localRecord(kind, id))
                .isEqualTo(LocalRecord(first, LocalSyncState.PENDING))
            assertThat(storedUserId(kind, id)).isEqualTo("user-1")

            val deletedAt = baseTime.plusSeconds(10)
            val updated =
                SyncRecord(
                    id = id,
                    kind = kind,
                    data = """{"v":2}""",
                    schemaVersion = 2,
                    version = RecordVersion(updatedAt = deletedAt, deviceId = "device-2"),
                    deletedAt = deletedAt,
                )

            store.save(updated, userId = "user-2", state = LocalSyncState.SYNCED)

            assertThat(store.localRecord(kind, id))
                .isEqualTo(LocalRecord(updated, LocalSyncState.SYNCED))
            assertThat(storedUserId(kind, id)).isEqualTo("user-2")
            assertThat(store.allLocalRecords().count { it.record.id == id }).isEqualTo(1)
        }
    }

    @Test
    fun markSyncedUpdatesOnlyTargetRowAcrossKinds(): Unit = runBlocking {
        database.customExerciseDao().upsert(
            CustomExerciseEntity(
                id = "exercise-1",
                userId = "user-1",
                data = """{"v":1}""",
                schemaVersion = 1,
                updatedAt = baseTime,
                updatedBy = "device-1",
                syncState = SyncState.PENDING,
            ),
        )
        database.routineDao().upsert(
            RoutineEntity(
                id = "routine-1",
                userId = "user-1",
                data = """{"v":1}""",
                schemaVersion = 1,
                updatedAt = baseTime,
                updatedBy = "device-1",
                syncState = SyncState.PENDING,
            ),
        )
        database.sessionDao().upsert(
            SessionEntity(
                id = "session-1",
                userId = "user-1",
                data = """{"v":1}""",
                schemaVersion = 1,
                updatedAt = baseTime,
                updatedBy = "device-1",
                syncState = SyncState.PENDING,
            ),
        )

        store.markSynced(AggregateKind.ROUTINES, "routine-1")

        assertThat(store.localRecord(AggregateKind.ROUTINES, "routine-1")?.state)
            .isEqualTo(LocalSyncState.SYNCED)
        assertThat(store.localRecord(AggregateKind.CUSTOM_EXERCISES, "exercise-1")?.state)
            .isEqualTo(LocalSyncState.PENDING)
        assertThat(store.localRecord(AggregateKind.SESSIONS, "session-1")?.state)
            .isEqualTo(LocalSyncState.PENDING)

        store.markSynced(AggregateKind.CUSTOM_EXERCISES, "exercise-1")
        store.markSynced(AggregateKind.SESSIONS, "session-1")
        store.markSynced(AggregateKind.ROUTINES, "missing")

        assertThat(store.localRecord(AggregateKind.CUSTOM_EXERCISES, "exercise-1")?.state)
            .isEqualTo(LocalSyncState.SYNCED)
        assertThat(store.localRecord(AggregateKind.SESSIONS, "session-1")?.state)
            .isEqualTo(LocalSyncState.SYNCED)
        assertThat(store.localRecord(AggregateKind.ROUTINES, "missing")).isNull()
    }

    private suspend fun storedUserId(
        kind: AggregateKind,
        id: String,
    ): String? = when (kind) {
        AggregateKind.CUSTOM_EXERCISES -> database.customExerciseDao().byIdIncludingDeleted(id)?.userId
        AggregateKind.ROUTINES -> database.routineDao().byIdIncludingDeleted(id)?.userId
        AggregateKind.SESSIONS -> database.sessionDao().byIdIncludingDeleted(id)?.userId
    }
}
