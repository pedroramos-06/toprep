package app.toprep.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.toprep.domain.sync.LocalSyncState
import app.toprep.testing.RepoRoot
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TopRepDatabaseTest {
    private lateinit var database: TopRepDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database =
            Room
                .inMemoryDatabaseBuilder(context, TopRepDatabase::class.java)
                .allowMainThreadQueries()
                .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun customExerciseInsertUpdateAndTombstoneRoundTrip(): Unit = runBlocking {
        val dao = database.customExerciseDao()
        val createdAt = Instant.parse("2026-12-23T09:00:00.123Z")
        val updatedAt = Instant.parse("2026-12-23T09:05:00.456Z")
        val deletedAt = Instant.parse("2026-12-23T09:10:00.789Z")
        val original =
            CustomExerciseEntity(
                id = "11111111-1111-4111-8111-111111111111",
                userId = "user-1",
                data = """{"name":"Face Pull","defaultIncrementKg":2.5}""",
                schemaVersion = 1,
                updatedAt = createdAt,
                updatedBy = "device-1",
            )

        dao.upsert(original)

        assertThat(dao.activeById(original.id)).isEqualTo(original)
        assertThat(dao.observeActive().first()).containsExactly(original)

        val edited =
            original.copy(
                data = """{"name":"Rope Face Pull","defaultIncrementKg":5.0}""",
                updatedAt = updatedAt,
                updatedBy = "device-2",
                syncState = LocalSyncState.SYNCED,
            )
        dao.upsert(edited)

        assertThat(dao.activeById(original.id)).isEqualTo(edited)
        assertThat(dao.observeActive().first()).containsExactly(edited)
        assertThat(dao.byIdIncludingDeleted(original.id)).isEqualTo(edited)

        assertThat(dao.markTombstone(original.id, deletedAt, "device-2")).isEqualTo(1)

        assertThat(dao.activeById(original.id)).isNull()
        assertThat(dao.observeActive().first()).isEmpty()
        val tombstone = dao.byIdIncludingDeleted(original.id)
        assertThat(tombstone?.deletedAt).isEqualTo(deletedAt)
        assertThat(tombstone?.updatedAt).isEqualTo(deletedAt)
        assertThat(tombstone?.updatedBy).isEqualTo("device-2")
        assertThat(tombstone?.syncState).isEqualTo(LocalSyncState.PENDING)
        assertThat(tombstone?.data).isEqualTo(edited.data)
    }

    @Test
    fun routineInsertUpdateAndTombstoneRoundTrip(): Unit = runBlocking {
        val dao = database.routineDao()
        val createdAt = Instant.parse("2026-12-23T11:00:00.001Z")
        val deletedAt = Instant.parse("2026-12-23T11:30:00.002Z")
        val original =
            RoutineEntity(
                id = "22222222-2222-4222-8222-222222222222",
                userId = "user-1",
                data = """{"name":"Lower A","slots":[]}""",
                schemaVersion = 1,
                updatedAt = createdAt,
                updatedBy = "device-1",
            )

        dao.upsert(original)

        assertThat(dao.activeById(original.id)).isEqualTo(original)
        assertThat(dao.observeActive().first()).containsExactly(original)

        val edited =
            original.copy(
                data = """{"name":"Lower A v2","slots":[]}""",
                updatedAt = createdAt.plusSeconds(60),
                updatedBy = "device-2",
                syncState = LocalSyncState.SYNCED,
            )
        dao.upsert(edited)

        assertThat(dao.activeById(original.id)).isEqualTo(edited)
        assertThat(dao.byIdIncludingDeleted(original.id)).isEqualTo(edited)

        assertThat(dao.markTombstone(original.id, deletedAt, "device-2")).isEqualTo(1)

        assertThat(dao.activeById(original.id)).isNull()
        assertThat(dao.observeActive().first()).isEmpty()
        val tombstone = dao.byIdIncludingDeleted(original.id)
        assertThat(tombstone?.deletedAt).isEqualTo(deletedAt)
        assertThat(tombstone?.updatedAt).isEqualTo(deletedAt)
        assertThat(tombstone?.syncState).isEqualTo(LocalSyncState.PENDING)
    }

    @Test
    fun sessionPayloadKeepsKgDoubleAndUtcMillisecondTimestamps(): Unit = runBlocking {
        val dao = database.sessionDao()
        val updatedAt = Instant.parse("2026-12-23T10:15:30.123Z")
        val deletedAt = Instant.parse("2026-12-23T10:45:30.456Z")
        val payload =
            buildJsonObject {
                put("exerciseId", "builtin:back-squat")
                put("weightKg", 82.5)
            }
        val session =
            SessionEntity(
                id = "33333333-3333-4333-8333-333333333333",
                userId = "user-1",
                data = payload.toString(),
                schemaVersion = 1,
                updatedAt = updatedAt,
                updatedBy = "device-1",
            )

        dao.upsert(session)

        val restored = dao.activeById(session.id)
        assertThat(restored).isNotNull()
        assertThat(restored?.updatedAt).isEqualTo(updatedAt)
        assertThat(restored?.updatedAt?.toEpochMilli()).isEqualTo(updatedAt.toEpochMilli())
        val restoredPayload = Json.parseToJsonElement(restored!!.data).jsonObject
        assertThat(restoredPayload["weightKg"]?.jsonPrimitive?.double).isEqualTo(82.5)
        assertThat(dao.observeActive().first()).containsExactly(session)

        val edited = session.copy(updatedAt = updatedAt.plusSeconds(30), syncState = LocalSyncState.SYNCED)
        dao.upsert(edited)
        assertThat(dao.activeById(session.id)).isEqualTo(edited)
        assertThat(dao.byIdIncludingDeleted(session.id)).isEqualTo(edited)

        assertThat(dao.markTombstone(session.id, deletedAt, "device-2")).isEqualTo(1)

        assertThat(dao.activeById(session.id)).isNull()
        assertThat(dao.observeActive().first()).isEmpty()
        val tombstone = dao.byIdIncludingDeleted(session.id)
        assertThat(tombstone?.deletedAt).isEqualTo(deletedAt)
        assertThat(tombstone?.updatedAt).isEqualTo(deletedAt)
        assertThat(tombstone?.updatedBy).isEqualTo("device-2")
        assertThat(tombstone?.syncState).isEqualTo(LocalSyncState.PENDING)
    }

    @Test
    fun syncStateQueriesAreScopedPerKindAndIncludeTombstones(): Unit = runBlocking {
        val customDao = database.customExerciseDao()
        val routineDao = database.routineDao()
        val sessionDao = database.sessionDao()
        val syncStateDao = database.syncStateDao()
        val timestamp = Instant.parse("2026-12-23T12:00:00.000Z")

        val pendingCustom =
            CustomExerciseEntity(
                id = "c-pending",
                userId = "user-1",
                data = """{"name":"Pending Custom"}""",
                schemaVersion = 1,
                updatedAt = timestamp,
                updatedBy = "device-1",
            )
        val syncedCustom =
            pendingCustom.copy(
                id = "c-synced",
                syncState = LocalSyncState.SYNCED,
            )
        val tombstonedPendingCustom =
            pendingCustom.copy(
                id = "c-tombstone",
                deletedAt = timestamp.plusSeconds(5),
                updatedAt = timestamp.plusSeconds(5),
            )
        listOf(pendingCustom, syncedCustom, tombstonedPendingCustom).forEach { customDao.upsert(it) }

        val pendingRoutine =
            RoutineEntity(
                id = "r-pending",
                userId = "user-1",
                data = """{"name":"Pending Routine"}""",
                schemaVersion = 1,
                updatedAt = timestamp,
                updatedBy = "device-1",
            )
        val syncedRoutine = pendingRoutine.copy(id = "r-synced", syncState = LocalSyncState.SYNCED)
        listOf(pendingRoutine, syncedRoutine).forEach { routineDao.upsert(it) }

        val pendingSession =
            SessionEntity(
                id = "s-pending",
                userId = "user-1",
                data = """{"status":"IN_PROGRESS"}""",
                schemaVersion = 1,
                updatedAt = timestamp,
                updatedBy = "device-1",
            )
        val syncedSession = pendingSession.copy(id = "s-synced", syncState = LocalSyncState.SYNCED)
        val tombstonedPendingSession =
            pendingSession.copy(
                id = "s-tombstone",
                deletedAt = timestamp.plusSeconds(10),
                updatedAt = timestamp.plusSeconds(10),
            )
        listOf(pendingSession, syncedSession, tombstonedPendingSession).forEach { sessionDao.upsert(it) }

        assertThat(syncStateDao.customExercisesInState(LocalSyncState.PENDING))
            .containsExactly(pendingCustom, tombstonedPendingCustom)
        assertThat(syncStateDao.customExercisesInState(LocalSyncState.SYNCED)).containsExactly(syncedCustom)
        assertThat(syncStateDao.routinesInState(LocalSyncState.PENDING)).containsExactly(pendingRoutine)
        assertThat(syncStateDao.routinesInState(LocalSyncState.SYNCED)).containsExactly(syncedRoutine)
        assertThat(syncStateDao.sessionsInState(LocalSyncState.PENDING))
            .containsExactly(pendingSession, tombstonedPendingSession)
        assertThat(syncStateDao.sessionsInState(LocalSyncState.SYNCED)).containsExactly(syncedSession)

        assertThat(syncStateDao.setCustomExerciseState(pendingCustom.id, LocalSyncState.SYNCED)).isEqualTo(1)
        assertThat(syncStateDao.setRoutineState(pendingRoutine.id, LocalSyncState.SYNCED)).isEqualTo(1)
        assertThat(syncStateDao.setSessionState(tombstonedPendingSession.id, LocalSyncState.SYNCED)).isEqualTo(1)

        assertThat(syncStateDao.customExercisesInState(LocalSyncState.PENDING)).containsExactly(tombstonedPendingCustom)
        assertThat(syncStateDao.customExercisesInState(LocalSyncState.SYNCED))
            .containsExactly(pendingCustom.copy(syncState = LocalSyncState.SYNCED), syncedCustom)
        assertThat(syncStateDao.routinesInState(LocalSyncState.PENDING)).isEmpty()
        assertThat(syncStateDao.routinesInState(LocalSyncState.SYNCED))
            .containsExactly(pendingRoutine.copy(syncState = LocalSyncState.SYNCED), syncedRoutine)
        assertThat(syncStateDao.sessionsInState(LocalSyncState.PENDING)).containsExactly(pendingSession)
        assertThat(syncStateDao.sessionsInState(LocalSyncState.SYNCED))
            .containsExactly(tombstonedPendingSession.copy(syncState = LocalSyncState.SYNCED), syncedSession)
    }

    @Test
    fun exportedSchemaJsonContainsAggregateMirrorTablesAndSyncColumns() {
        val schemaFile = RepoRoot.file("app/schemas/app.toprep.data.local.TopRepDatabase/1.json")

        assertThat(schemaFile.isFile).isTrue()
        val schema = Json.parseToJsonElement(schemaFile.readText()).jsonObject
        val databaseJson = schema["database"]?.jsonObject
        assertThat(databaseJson?.get("version")?.jsonPrimitive?.content).isEqualTo("1")

        val tables =
            databaseJson?.get("entities")?.jsonArray.orEmpty().associate { entity ->
                val entityObject = entity.jsonObject
                val tableName = entityObject["tableName"]?.jsonPrimitive?.content.orEmpty()
                val columns =
                    entityObject["fields"]
                        ?.jsonArray
                        .orEmpty()
                        .map { field ->
                            field.jsonObject["columnName"]
                                ?.jsonPrimitive
                                ?.content
                                .orEmpty()
                        }.toSet()
                tableName to columns
            }

        val expectedColumns =
            setOf(
                "id",
                "user_id",
                "data",
                "schema_version",
                "updated_at",
                "updated_by",
                "deleted_at",
                "sync_state",
            )
        assertThat(tables.keys).containsExactly("custom_exercises", "routines", "sessions")
        tables.values.forEach { columns ->
            assertThat(columns).containsExactlyElementsIn(expectedColumns)
        }
    }
}
