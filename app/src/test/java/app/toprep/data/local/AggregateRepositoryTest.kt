package app.toprep.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.toprep.domain.sync.AggregateKind
import app.toprep.domain.sync.LocalSyncState
import app.toprep.testing.assertNoStoredRows
import app.toprep.testing.assertStoredState
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
@Config(sdk = [35])
class AggregateRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var databaseFile: File
    private lateinit var database: TopRepDatabase
    private lateinit var databaseProvider: TopRepDatabaseProvider
    private val openedDatabases = mutableListOf<TopRepDatabase>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        databaseFile = File(tempFolder.root, "toprep-test.db")
        databaseProvider = TopRepDatabaseProvider { openDatabase(databaseFile) }
        database = runBlocking { databaseProvider.database() }
    }

    @After
    fun tearDown() {
        openedDatabases.forEach { db -> if (db.isOpen) db.close() }
    }

    @Test
    fun createSetsUuidV4TimestampDeviceAndPendingStateForEveryKind(): Unit = runBlocking {
        val now = Instant.parse("2026-12-23T12:00:00.123Z")
        val repository = repositoryAt(now, "device-1")

        AggregateKind.entries.forEach { kind ->
            val payload = """{"kind":"${kind.wireName}"}"""
            val document =
                repository
                    .create(
                        kind = kind,
                        userId = "user-1",
                        data = payload,
                        schemaVersion = 1,
                    ).successValue()

            assertThat(UUID.fromString(document.id).version()).isEqualTo(4)
            assertThat(document.kind).isEqualTo(kind)
            assertThat(document.userId).isEqualTo("user-1")
            assertThat(document.data).isEqualTo(payload)
            assertThat(document.schemaVersion).isEqualTo(1)
            assertThat(document.updatedAt).isEqualTo(now)
            assertThat(document.updatedBy).isEqualTo("device-1")
            assertThat(document.deletedAt).isNull()
            assertThat(document.syncState).isEqualTo(LocalSyncState.PENDING)

            assertThat(repository.getActive(kind, document.id).successValue()).isEqualTo(document)
            assertThat(repository.observeActive(kind).first().successValue()).containsExactly(document)
        }
    }

    @Test
    fun createTruncatesTimestampsToUtcMillisecondsAndKeepsKgDoublePayload(): Unit = runBlocking {
        val now = Instant.parse("2026-12-23T12:00:00.123987654Z")
        val repository = repositoryAt(now, "device-1")
        val payload = """{"exerciseId":"builtin:back-squat","sets":[{"weightKg":82.5}]}"""

        val created = repository.create(AggregateKind.SESSIONS, "user-1", payload).successValue()

        val expectedTimestamp = Instant.parse("2026-12-23T12:00:00.123Z")
        assertThat(created.updatedAt).isEqualTo(expectedTimestamp)

        val restored = repository.getActive(AggregateKind.SESSIONS, created.id).successValue()
        assertThat(restored).isEqualTo(created)
        val weightKg =
            Json
                .parseToJsonElement(restored!!.data)
                .jsonObject
                .getValue("sets")
                .jsonArray
                .single()
                .jsonObject
                .getValue("weightKg")
                .jsonPrimitive
                .double
        assertThat(weightKg).isEqualTo(82.5)
    }

    @Test
    fun updateRefreshesTimestampDeviceAndResetsSyncStateToPending(): Unit = runBlocking {
        val createdAt = Instant.parse("2026-12-23T12:00:00.000Z")
        val updatedAt = Instant.parse("2026-12-23T12:05:00.456Z")
        val creator = repositoryAt(createdAt, "device-1")
        val created =
            creator
                .create(AggregateKind.ROUTINES, "user-1", """{"name":"Lower A"}""")
                .successValue()
        assertThat(database.syncStateDao().setRoutineState(created.id, LocalSyncState.SYNCED)).isEqualTo(1)

        val updater = repositoryAt(updatedAt, "device-2")
        val updated =
            updater
                .update(
                    kind = AggregateKind.ROUTINES,
                    id = created.id,
                    data = """{"name":"Lower A v2"}""",
                ).successValue()

        assertThat(updated.id).isEqualTo(created.id)
        assertThat(updated.kind).isEqualTo(AggregateKind.ROUTINES)
        assertThat(updated.userId).isEqualTo("user-1")
        assertThat(updated.data).isEqualTo("""{"name":"Lower A v2"}""")
        assertThat(updated.schemaVersion).isEqualTo(created.schemaVersion)
        assertThat(updated.updatedAt).isEqualTo(updatedAt)
        assertThat(updated.updatedBy).isEqualTo("device-2")
        assertThat(updated.deletedAt).isNull()
        assertThat(updated.syncState).isEqualTo(LocalSyncState.PENDING)
        assertThat(updater.getActive(AggregateKind.ROUTINES, created.id).successValue()).isEqualTo(updated)
        assertThat(updater.observeActive(AggregateKind.ROUTINES).first().successValue()).containsExactly(updated)
    }

    @Test
    fun updateAndDeleteInSameMillisecondGetStrictlyIncreasingTimestamps(): Unit = runBlocking {
        val sameInstant = Instant.parse("2026-12-23T12:00:00.123Z")
        val repository = repositoryAt(sameInstant, "device-1")
        val created =
            repository
                .create(AggregateKind.ROUTINES, "user-1", """{"name":"Lower A"}""")
                .successValue()
        assertThat(created.updatedAt).isEqualTo(sameInstant)

        val updated =
            repository
                .update(AggregateKind.ROUTINES, created.id, """{"name":"Lower A v2"}""")
                .successValue()
        assertThat(updated.updatedAt).isEqualTo(sameInstant.plusMillis(1))
        assertThat(updated.updatedBy).isEqualTo("device-1")

        val deleted = repository.delete(AggregateKind.ROUTINES, created.id).successValue()
        assertThat(deleted.updatedAt).isEqualTo(sameInstant.plusMillis(2))
        assertThat(deleted.deletedAt).isEqualTo(sameInstant.plusMillis(2))
        assertThat(deleted.updatedBy).isEqualTo("device-1")
    }

    @Test
    fun monotonicTimestampGuardSurvivesProcessRestartAndClockRollback(): Unit = runBlocking {
        val writtenAt = Instant.parse("2026-12-23T12:00:00.500Z")
        val created =
            repositoryAt(writtenAt, "device-1")
                .create(AggregateKind.SESSIONS, "user-1", """{"status":"IN_PROGRESS"}""")
                .successValue()

        database.close()
        val reopened = openDatabase(databaseFile)
        val restartedWithEarlierClock =
            repositoryAt(writtenAt.minusSeconds(5), "device-1", provider = providerFor(reopened))

        val updated =
            restartedWithEarlierClock
                .update(AggregateKind.SESSIONS, created.id, """{"status":"DONE"}""")
                .successValue()

        assertThat(updated.updatedAt).isEqualTo(writtenAt.plusMillis(1))
        assertThat(updated.updatedBy).isEqualTo("device-1")
        assertThat(updated.syncState).isEqualTo(LocalSyncState.PENDING)
    }

    @Test
    fun updateAndDeleteWorkForEveryAggregateKind(): Unit = runBlocking {
        val createdAt = Instant.parse("2026-12-23T08:00:00.000Z")
        val updatedAt = Instant.parse("2026-12-23T08:10:00.000Z")
        val deletedAt = Instant.parse("2026-12-23T08:20:00.000Z")
        val creator = repositoryAt(createdAt, "device-1")
        val editor = repositoryAt(updatedAt, "device-2")
        val deleter = repositoryAt(deletedAt, "device-3")

        AggregateKind.entries.forEach { kind ->
            val created = creator.create(kind, "user-1", """{"v":1}""").successValue()
            val updated =
                editor
                    .update(kind, created.id, """{"v":2}""", schemaVersion = 2)
                    .successValue()
            assertThat(updated.schemaVersion).isEqualTo(2)
            assertThat(updated.data).isEqualTo("""{"v":2}""")
            assertThat(editor.getActive(kind, created.id).successValue()).isEqualTo(updated)

            val tombstone = deleter.delete(kind, created.id).successValue()
            assertThat(tombstone.id).isEqualTo(created.id)
            assertThat(tombstone.deletedAt).isEqualTo(deletedAt)
            assertThat(tombstone.updatedAt).isEqualTo(deletedAt)
            assertThat(tombstone.updatedBy).isEqualTo("device-3")
            assertThat(tombstone.syncState).isEqualTo(LocalSyncState.PENDING)
            assertThat(tombstone.data).isEqualTo("""{"v":2}""")
            assertThat(deleter.getActive(kind, created.id).successValue()).isNull()
            assertThat(deleter.observeActive(kind).first().successValue()).isEmpty()
            assertThat(storedDeletedAt(kind, created.id)).isEqualTo(deletedAt)
        }
    }

    @Test
    fun deleteIsIdempotentAndKeepsTheOriginalTombstoneVersion(): Unit = runBlocking {
        val createdAt = Instant.parse("2026-12-23T12:00:00.000Z")
        val firstDeleteAt = Instant.parse("2026-12-23T12:10:00.000Z")
        val secondDeleteAt = Instant.parse("2026-12-23T12:20:00.000Z")
        val created =
            repositoryAt(createdAt, "device-1")
                .create(AggregateKind.CUSTOM_EXERCISES, "user-1", """{"name":"Face Pull"}""")
                .successValue()

        val firstTombstone =
            repositoryAt(firstDeleteAt, "device-2")
                .delete(AggregateKind.CUSTOM_EXERCISES, created.id)
                .successValue()
        val repeatedTombstone =
            repositoryAt(secondDeleteAt, "device-3")
                .delete(AggregateKind.CUSTOM_EXERCISES, created.id)
                .successValue()

        assertThat(repeatedTombstone).isEqualTo(firstTombstone)
        assertThat(database.customExerciseDao().byIdIncludingDeleted(created.id)).isEqualTo(
            CustomExerciseEntity(
                id = created.id,
                userId = "user-1",
                data = """{"name":"Face Pull"}""",
                schemaVersion = 1,
                updatedAt = firstDeleteAt,
                updatedBy = "device-2",
                deletedAt = firstDeleteAt,
                syncState = LocalSyncState.PENDING,
            ),
        )
    }

    @Test
    fun updateOfTombstonedDocumentReturnsDeletedAndLeavesTombstoneUntouched(): Unit = runBlocking {
        val createdAt = Instant.parse("2026-12-23T12:00:00.000Z")
        val deletedAt = Instant.parse("2026-12-23T12:10:00.000Z")
        val updateAttemptAt = Instant.parse("2026-12-23T12:20:00.000Z")
        val created =
            repositoryAt(createdAt, "device-1")
                .create(AggregateKind.SESSIONS, "user-1", """{"status":"DONE"}""")
                .successValue()
        val tombstone =
            repositoryAt(deletedAt, "device-2")
                .delete(AggregateKind.SESSIONS, created.id)
                .successValue()

        val result =
            repositoryAt(updateAttemptAt, "device-3")
                .update(AggregateKind.SESSIONS, created.id, """{"status":"EDITED"}""")

        assertThat(result.failureError()).isEqualTo(AggregateError.Deleted(AggregateKind.SESSIONS, created.id))
        assertThat(database.sessionDao().byIdIncludingDeleted(created.id)?.deletedAt).isEqualTo(deletedAt)
        assertThat(database.sessionDao().byIdIncludingDeleted(created.id)?.updatedAt).isEqualTo(tombstone.updatedAt)
        assertThat(database.sessionDao().byIdIncludingDeleted(created.id)?.updatedBy).isEqualTo("device-2")
        assertThat(database.sessionDao().byIdIncludingDeleted(created.id)?.data).isEqualTo("""{"status":"DONE"}""")
    }

    @Test
    fun missingDocumentsReturnNotFoundWithoutWriting(): Unit = runBlocking {
        val repository = repositoryAt(Instant.parse("2026-12-23T12:00:00.000Z"), "device-1")

        AggregateKind.entries.forEach { kind ->
            val missingId = "missing-${kind.wireName}"
            val update = repository.update(kind, missingId, """{"v":1}""")
            assertThat(update.failureError()).isEqualTo(AggregateError.NotFound(kind, missingId))

            val delete = repository.delete(kind, missingId)
            assertThat(delete.failureError()).isEqualTo(AggregateError.NotFound(kind, missingId))

            assertThat(repository.getActive(kind, missingId).successValue()).isNull()
            database.assertNoStoredRows(kind)
            database.assertStoredState(kind, missingId, expected = null)
        }
    }

    @Test
    fun invalidInputsReturnInvalidInputWithoutWriting(): Unit = runBlocking {
        val repository = repositoryAt(Instant.parse("2026-12-23T12:00:00.000Z"), "device-1")

        assertThat(repository.create(AggregateKind.CUSTOM_EXERCISES, " ", "{}").failureError())
            .isEqualTo(AggregateError.InvalidInput("userId"))
        assertThat(repository.create(AggregateKind.CUSTOM_EXERCISES, "user-1", " ").failureError())
            .isEqualTo(AggregateError.InvalidInput("data"))
        assertThat(
            repository.create(AggregateKind.CUSTOM_EXERCISES, "user-1", "{}", schemaVersion = 0).failureError(),
        ).isEqualTo(AggregateError.InvalidInput("schemaVersion"))
        assertThat(repository.update(AggregateKind.CUSTOM_EXERCISES, " ", "{}").failureError())
            .isEqualTo(AggregateError.InvalidInput("id"))
        assertThat(repository.update(AggregateKind.CUSTOM_EXERCISES, "id-1", " ").failureError())
            .isEqualTo(AggregateError.InvalidInput("data"))
        assertThat(repository.update(AggregateKind.CUSTOM_EXERCISES, "id-1", "{}", schemaVersion = 0).failureError())
            .isEqualTo(AggregateError.InvalidInput("schemaVersion"))
        assertThat(repository.delete(AggregateKind.CUSTOM_EXERCISES, " ").failureError())
            .isEqualTo(AggregateError.InvalidInput("id"))
        assertThat(repository.getActive(AggregateKind.CUSTOM_EXERCISES, " ").failureError())
            .isEqualTo(AggregateError.InvalidInput("id"))

        assertThat(repository.observeActive(AggregateKind.CUSTOM_EXERCISES).first().successValue()).isEmpty()
        assertThat(database.syncStateDao().customExercisesInState(LocalSyncState.PENDING)).isEmpty()
    }

    @Test
    fun blankDeviceIdFailsWritesWithoutPersisting(): Unit = runBlocking {
        val now = Instant.parse("2026-12-23T12:00:00.000Z")
        val blankDeviceRepository = repositoryAt(now, "  ")

        assertThat(blankDeviceRepository.create(AggregateKind.CUSTOM_EXERCISES, "user-1", "{}").failureError())
            .isEqualTo(AggregateError.InvalidInput("deviceId"))
        database.assertNoStoredRows(AggregateKind.CUSTOM_EXERCISES)

        val existingId =
            repositoryAt(now, "device-1")
                .create(AggregateKind.CUSTOM_EXERCISES, "user-1", """{"name":"Face Pull"}""")
                .successValue()
                .id

        val storedBefore = database.customExerciseDao().byIdIncludingDeleted(existingId)
        assertThat(blankDeviceRepository.update(AggregateKind.CUSTOM_EXERCISES, existingId, "{}").failureError())
            .isEqualTo(AggregateError.InvalidInput("deviceId"))
        assertThat(blankDeviceRepository.delete(AggregateKind.CUSTOM_EXERCISES, existingId).failureError())
            .isEqualTo(AggregateError.InvalidInput("deviceId"))
        assertThat(database.customExerciseDao().byIdIncludingDeleted(existingId)).isEqualTo(storedBefore)
        database.assertStoredState(AggregateKind.CUSTOM_EXERCISES, existingId, LocalSyncState.PENDING)
        assertThat(database.customExerciseDao().byIdIncludingDeleted(existingId)?.deletedAt).isNull()
        assertThat(
            database.customExerciseDao().byIdIncludingDeleted(existingId)?.data,
        ).isEqualTo("""{"name":"Face Pull"}""")
    }

    @Test
    fun pendingWriteSurvivesProcessDeathByReopeningDatabaseFile(): Unit = runBlocking {
        val writtenAt = Instant.parse("2026-12-23T14:30:00.250Z")
        val payload = """{"exerciseId":"builtin:back-squat","weightKg":82.5}"""
        val firstRepository = repositoryAt(writtenAt, "device-1")
        val session = firstRepository.create(AggregateKind.SESSIONS, "user-1", payload).successValue()
        val routine =
            firstRepository
                .create(AggregateKind.ROUTINES, "user-1", """{"name":"Lower A"}""")
                .successValue()

        database.close()
        val reopened = openDatabase(databaseFile)
        val restartedRepository =
            repositoryAt(
                Instant.parse("2026-12-23T15:00:00.000Z"),
                "device-2",
                provider = providerFor(reopened),
            )

        val restoredSession = restartedRepository.getActive(AggregateKind.SESSIONS, session.id).successValue()
        assertThat(restoredSession).isEqualTo(session)
        assertThat(restoredSession?.syncState).isEqualTo(LocalSyncState.PENDING)
        assertThat(restoredSession?.data).isEqualTo(payload)
        assertThat(restartedRepository.observeActive(AggregateKind.SESSIONS).first().successValue())
            .containsExactly(session)
        assertThat(reopened.syncStateDao().sessionsInState(LocalSyncState.PENDING).map { it.id })
            .containsExactly(session.id)

        val restoredRoutine = restartedRepository.getActive(AggregateKind.ROUTINES, routine.id).successValue()
        assertThat(restoredRoutine).isEqualTo(routine)
        assertThat(restartedRepository.observeActive(AggregateKind.ROUTINES).first().successValue())
            .containsExactly(routine)
        assertThat(reopened.syncStateDao().routinesInState(LocalSyncState.PENDING).map { it.id })
            .containsExactly(routine.id)
    }

    @Test
    fun closedDatabaseReturnsStorageFailureInsteadOfThrowing() {
        val now = Instant.parse("2026-12-23T12:00:00.000Z")
        val closedDatabase = openDatabase(File(tempFolder.root, "closed.db"))
        val repository = repositoryAt(now, "device-1", provider = providerFor(closedDatabase))
        runBlocking {
            repository.create(AggregateKind.CUSTOM_EXERCISES, "user-1", """{"name":"Face Pull"}""").successValue()
        }

        closedDatabase.close()

        runBlocking {
            assertThat(repository.getActive(AggregateKind.CUSTOM_EXERCISES, "id").failureError())
                .isInstanceOf(AggregateError.StorageFailure::class.java)
            assertThat(repository.create(AggregateKind.CUSTOM_EXERCISES, "user-1", "{}").failureError())
                .isInstanceOf(AggregateError.StorageFailure::class.java)
            assertThat(repository.update(AggregateKind.CUSTOM_EXERCISES, "id", "{}").failureError())
                .isInstanceOf(AggregateError.StorageFailure::class.java)
            assertThat(repository.delete(AggregateKind.CUSTOM_EXERCISES, "id").failureError())
                .isInstanceOf(AggregateError.StorageFailure::class.java)
            assertThat(repository.observeActive(AggregateKind.CUSTOM_EXERCISES).first().failureError())
                .isInstanceOf(AggregateError.StorageFailure::class.java)
        }
    }

    private fun openDatabase(file: File): TopRepDatabase = Room
        .databaseBuilder(context, TopRepDatabase::class.java, file.absolutePath)
        .allowMainThreadQueries()
        .build()
        .also { openedDatabases += it }

    private fun providerFor(database: TopRepDatabase): TopRepDatabaseProvider = TopRepDatabaseProvider { database }

    private fun repositoryAt(
        instant: Instant,
        deviceId: String,
        provider: TopRepDatabaseProvider = databaseProvider,
    ): AggregateRepositoryImpl = AggregateRepositoryImpl(
        databaseProvider = provider,
        clock = Clock.fixed(instant, ZoneOffset.UTC),
        deviceIdProvider = { deviceId },
    )

    private suspend fun storedDeletedAt(
        kind: AggregateKind,
        id: String,
    ): Instant? = when (kind) {
        AggregateKind.CUSTOM_EXERCISES -> database.customExerciseDao().byIdIncludingDeleted(id)?.deletedAt
        AggregateKind.ROUTINES -> database.routineDao().byIdIncludingDeleted(id)?.deletedAt
        AggregateKind.SESSIONS -> database.sessionDao().byIdIncludingDeleted(id)?.deletedAt
    }

    private fun <T> AggregateResult<T>.successValue(): T = when (this) {
        is AggregateResult.Success -> value
        is AggregateResult.Failure -> error("Expected Success but was $this")
    }

    private fun <T> AggregateResult<T>.failureError(): AggregateError = when (this) {
        is AggregateResult.Success -> error("Expected Failure but was $this")
        is AggregateResult.Failure -> error
    }
}
