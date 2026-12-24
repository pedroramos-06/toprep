package app.toprep.data.sync

import app.toprep.data.remote.RemoteError
import app.toprep.data.remote.RemoteResult
import app.toprep.data.settings.SettingsRepository
import app.toprep.domain.sync.AggregateKind
import app.toprep.domain.sync.LocalRecord
import app.toprep.domain.sync.LocalSyncState
import app.toprep.domain.sync.RecordVersion
import app.toprep.domain.sync.SyncRecord
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.time.Instant

class SyncEngineTest {
    private val baseTime: Instant = Instant.parse("2026-12-23T10:00:00.000Z")

    @Test
    fun pushMarksAcceptedPendingRowSyncedAndSendsExactRecord(): Unit = runBlocking {
        val fixture = Fixture()
        val routine = record()
        fixture.localStore.seed(routine, LocalSyncState.PENDING)

        val result = fixture.engine.pushPending(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.remote.pushCalls).containsExactly(routine)
        assertThat(fixture.remote.remoteRows).containsExactly(
            Pair(AggregateKind.ROUTINES, routine.id),
            routine,
        )
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, routine.id))
            .isEqualTo(LocalRecord(routine, LocalSyncState.SYNCED))
        assertThat(fixture.localStore.markSyncedCalls).isEqualTo(1)
        assertThat(fixture.remote.pullCalls).isEmpty()
    }

    @Test
    fun pushOverwritesLocalWhenCanonicalServerRowWins(): Unit = runBlocking {
        val fixture = Fixture()
        val local = record(data = """{"name":"Local"}""")
        val canonical =
            record(
                updatedAt = baseTime.plusSeconds(10),
                deviceId = "device-2",
                data = """{"name":"Server"}""",
                schemaVersion = 2,
            )
        fixture.localStore.seed(local, LocalSyncState.PENDING)
        fixture.remote.seedRemote(canonical)

        val result = fixture.engine.pushPending(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.remote.pushCalls).containsExactly(local)
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, local.id))
            .isEqualTo(LocalRecord(canonical, LocalSyncState.SYNCED))
        assertThat(fixture.localStore.savedUserId(AggregateKind.ROUTINES, local.id)).isEqualTo(USER_ID)
        assertThat(fixture.localStore.markSyncedCalls).isEqualTo(0)
    }

    @Test
    fun pushOverwritesLocalWithNewerCanonicalTombstone(): Unit = runBlocking {
        val fixture = Fixture()
        val local = record(data = """{"name":"Local"}""")
        val deletedAt = baseTime.plusSeconds(15)
        val canonical =
            record(
                updatedAt = deletedAt,
                deviceId = "device-2",
                deletedAt = deletedAt,
            )
        fixture.localStore.seed(local, LocalSyncState.PENDING)
        fixture.remote.seedRemote(canonical)

        val result = fixture.engine.pushPending(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, local.id))
            .isEqualTo(LocalRecord(canonical, LocalSyncState.SYNCED))
        assertThat(
            fixture.localStore
                .stored(AggregateKind.ROUTINES, local.id)
                ?.record
                ?.isTombstone,
        ).isTrue()
    }

    @Test
    fun pushRetriesWhenServerReturnsOlderCanonicalThenConverges(): Unit = runBlocking {
        val fixture = Fixture()
        val local = record(updatedAt = baseTime.plusSeconds(10))
        val staleCanonical = record(updatedAt = baseTime)
        var calls = 0
        fixture.remote.pushOverride = { pushed ->
            calls += 1
            if (calls == 1) RemoteResult.Success(staleCanonical) else RemoteResult.Success(pushed)
        }
        fixture.localStore.seed(local, LocalSyncState.PENDING)

        val result = fixture.engine.pushPending(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.remote.pushCalls).containsExactly(local, local).inOrder()
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, local.id))
            .isEqualTo(LocalRecord(local, LocalSyncState.SYNCED))
    }

    @Test
    fun pushFailsWhenCanonicalNeverConvergesAndLeavesLocalPending(): Unit = runBlocking {
        val fixture = Fixture()
        val local = record(updatedAt = baseTime.plusSeconds(10))
        val staleCanonical = record(updatedAt = baseTime)
        fixture.remote.pushOverride = { RemoteResult.Success(staleCanonical) }
        fixture.localStore.seed(local, LocalSyncState.PENDING)

        val result = fixture.engine.pushPending(USER_ID)

        assertThat(result)
            .isEqualTo(SyncResult.Failure(SyncError.PushNotConverged(AggregateKind.ROUTINES, local.id)))
        assertThat(fixture.remote.pushCalls).hasSize(3)
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, local.id))
            .isEqualTo(LocalRecord(local, LocalSyncState.PENDING))
    }

    @Test
    fun pushSkipsSyncedRowsAndPushesPendingTombstones(): Unit = runBlocking {
        val fixture = Fixture()
        val synced = record(id = EXERCISE_ID, kind = AggregateKind.CUSTOM_EXERCISES)
        val deletedAt = baseTime.plusSeconds(5)
        val tombstone =
            record(
                id = SESSION_ID,
                kind = AggregateKind.SESSIONS,
                updatedAt = deletedAt,
                deletedAt = deletedAt,
            )
        fixture.localStore.seed(synced, LocalSyncState.SYNCED)
        fixture.localStore.seed(tombstone, LocalSyncState.PENDING)

        val result = fixture.engine.pushPending(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.remote.pushCalls).containsExactly(tombstone)
        assertThat(fixture.localStore.stored(AggregateKind.CUSTOM_EXERCISES, synced.id))
            .isEqualTo(LocalRecord(synced, LocalSyncState.SYNCED))
    }

    @Test
    fun pushFailureLeavesRowPendingAndNextRunRetries(): Unit = runBlocking {
        val fixture = Fixture()
        val local = record()
        fixture.localStore.seed(local, LocalSyncState.PENDING)
        fixture.remote.pushOverride = { RemoteResult.Failure(RemoteError.HttpFailure(503)) }

        val first = fixture.engine.pushPending(USER_ID)

        assertThat(first).isEqualTo(SyncResult.Failure(SyncError.Remote(RemoteError.HttpFailure(503))))
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, local.id))
            .isEqualTo(LocalRecord(local, LocalSyncState.PENDING))

        fixture.remote.pushOverride = null
        val second = fixture.engine.pushPending(USER_ID)

        assertThat(second).isEqualTo(SyncResult.Success)
        assertThat(fixture.remote.pushCalls).hasSize(2)
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, local.id))
            .isEqualTo(LocalRecord(local, LocalSyncState.SYNCED))
    }

    @Test
    fun retryAfterRpcSuccessBeforeLocalAckConvergesWithoutDuplicatesOrRegressions(): Unit = runBlocking {
        val fixture = Fixture()
        val local = record(updatedAt = baseTime.plusSeconds(5))
        fixture.localStore.seed(local, LocalSyncState.PENDING)
        val ackFailure = IllegalStateException("local ack failed after RPC")
        fixture.localStore.failNextMutate = ackFailure

        val first = fixture.engine.pushPending(USER_ID)

        assertThat(first).isEqualTo(SyncResult.Failure(SyncError.Local(ackFailure)))
        assertThat(fixture.remote.pushCalls).containsExactly(local)
        assertThat(fixture.remote.remoteRows).hasSize(1)
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, local.id))
            .isEqualTo(LocalRecord(local, LocalSyncState.PENDING))

        val second = fixture.engine.pushPending(USER_ID)

        assertThat(second).isEqualTo(SyncResult.Success)
        assertThat(fixture.remote.pushCalls).containsExactly(local, local).inOrder()
        assertThat(fixture.remote.remoteRows).hasSize(1)
        assertThat(fixture.remote.remoteRows[Pair(AggregateKind.ROUTINES, local.id)]).isEqualTo(local)
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, local.id))
            .isEqualTo(LocalRecord(local, LocalSyncState.SYNCED))
    }

    @Test
    fun pushDoesNotMarkNewerLocalEditSyncedFromStaleAckAndPushesItInstead(): Unit = runBlocking {
        val fixture = Fixture()
        val v1 = record(updatedAt = baseTime)
        val v2 = record(updatedAt = baseTime.plusSeconds(5), data = """{"name":"Edited during push"}""")
        fixture.localStore.seed(v1, LocalSyncState.PENDING)
        var editedDuringPush = false
        fixture.remote.pushOverride = { pushed ->
            if (!editedDuringPush) {
                editedDuringPush = true
                fixture.localStore.seed(v2, LocalSyncState.PENDING)
            }
            RemoteResult.Success(pushed)
        }

        val result = fixture.engine.pushPending(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.remote.pushCalls).containsExactly(v1, v2).inOrder()
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, v1.id))
            .isEqualTo(LocalRecord(v2, LocalSyncState.SYNCED))
    }

    @Test
    fun pullDoesNotOverwriteNewerLocalEditWithOlderRemoteSnapshot(): Unit = runBlocking {
        val fixture = Fixture()
        val v1 = record(updatedAt = baseTime)
        val remoteV2 = record(updatedAt = baseTime.plusSeconds(5), deviceId = "device-2")
        val v3 = record(updatedAt = baseTime.plusSeconds(10), data = """{"name":"Edited during pull"}""")
        fixture.localStore.seed(v1, LocalSyncState.SYNCED)
        fixture.remote.seedRemote(remoteV2)
        var editedDuringRead = false
        fixture.localStore.afterLocalRecordRead = { kind, id, _ ->
            if (!editedDuringRead && kind == AggregateKind.ROUTINES && id == v1.id) {
                editedDuringRead = true
                fixture.localStore.seed(v3, LocalSyncState.PENDING)
            }
        }

        val result = fixture.engine.pull(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, v1.id))
            .isEqualTo(LocalRecord(v3, LocalSyncState.PENDING))
        assertThat(fixture.localStore.saveCalls).isEqualTo(0)
    }

    @Test
    fun pushDoesNotOverwriteNewerLocalEditWithCanonicalServerWinner(): Unit = runBlocking {
        val fixture = Fixture()
        val v1 = record(updatedAt = baseTime)
        val serverV2 =
            record(
                updatedAt = baseTime.plusSeconds(5),
                deviceId = "device-2",
                data = """{"name":"Server"}""",
            )
        val v3 = record(updatedAt = baseTime.plusSeconds(10), data = """{"name":"Edited during push"}""")
        fixture.localStore.seed(v1, LocalSyncState.PENDING)
        fixture.remote.seedRemote(serverV2)
        var editedDuringPush = false
        fixture.remote.pushOverride = { pushed ->
            if (!editedDuringPush) {
                editedDuringPush = true
                fixture.localStore.seed(v3, LocalSyncState.PENDING)
                RemoteResult.Success(serverV2)
            } else {
                RemoteResult.Success(pushed)
            }
        }

        val result = fixture.engine.pushPending(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.remote.pushCalls).containsExactly(v1, v3).inOrder()
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, v1.id))
            .isEqualTo(LocalRecord(v3, LocalSyncState.SYNCED))
    }

    @Test
    fun pullDoesNotMarkNewerLocalEditSyncedFromEqualVersionRemoteSnapshot(): Unit = runBlocking {
        val fixture = Fixture()
        val v1 = record(data = """{"name":"Local"}""")
        val remoteV1 = record(data = """{"name":"Server equal"}""")
        val v2 = record(updatedAt = baseTime.plusSeconds(5), data = """{"name":"Edited during pull"}""")
        fixture.localStore.seed(v1, LocalSyncState.PENDING)
        fixture.remote.seedRemote(remoteV1)
        var editedDuringRead = false
        fixture.localStore.afterLocalRecordRead = { kind, id, _ ->
            if (!editedDuringRead && kind == AggregateKind.ROUTINES && id == v1.id) {
                editedDuringRead = true
                fixture.localStore.seed(v2, LocalSyncState.PENDING)
            }
        }

        val result = fixture.engine.pull(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, v1.id))
            .isEqualTo(LocalRecord(v2, LocalSyncState.PENDING))
        assertThat(fixture.localStore.markSyncedCalls).isEqualTo(0)
        assertThat(fixture.localStore.saveCalls).isEqualTo(0)
        assertThat(fixture.settingsRepository.watermark(AggregateKind.ROUTINES))
            .isEqualTo(remoteV1.version.updatedAt)
    }

    @Test
    fun pullDoesNotClobberLocalRowThatAppearedAfterSnapshot(): Unit = runBlocking {
        val fixture = Fixture()
        val remoteV1 = record(updatedAt = baseTime, deviceId = "device-2")
        val localV2 = record(updatedAt = baseTime.plusSeconds(5), data = """{"name":"Local newer"}""")
        fixture.remote.seedRemote(remoteV1)
        var createdDuringRead = false
        fixture.localStore.afterLocalRecordRead = { kind, id, local ->
            if (!createdDuringRead && kind == AggregateKind.ROUTINES && id == remoteV1.id && local == null) {
                createdDuringRead = true
                fixture.localStore.seed(localV2, LocalSyncState.PENDING)
            }
        }

        val result = fixture.engine.pull(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, remoteV1.id))
            .isEqualTo(LocalRecord(localV2, LocalSyncState.PENDING))
        assertThat(fixture.localStore.saveCalls).isEqualTo(0)
        assertThat(fixture.settingsRepository.watermark(AggregateKind.ROUTINES))
            .isEqualTo(remoteV1.version.updatedAt)
    }

    @Test
    fun pushRejectsCanonicalRowForDifferentRecord(): Unit = runBlocking {
        val fixture = Fixture()
        val local = record()
        val mismatched = record(id = ROUTINE_B_ID)
        fixture.localStore.seed(local, LocalSyncState.PENDING)
        fixture.remote.pushOverride = { RemoteResult.Success(mismatched) }

        val result = fixture.engine.pushPending(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Failure(SyncError.Remote(RemoteError.MalformedResponse())))
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, local.id))
            .isEqualTo(LocalRecord(local, LocalSyncState.PENDING))
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, mismatched.id)).isNull()
    }

    @Test
    fun pushRejectsCanonicalRowWithDifferentKind(): Unit = runBlocking {
        val fixture = Fixture()
        val local = record(kind = AggregateKind.ROUTINES)
        val mismatched = record(id = local.id, kind = AggregateKind.SESSIONS)
        fixture.localStore.seed(local, LocalSyncState.PENDING)
        fixture.remote.pushOverride = { RemoteResult.Success(mismatched) }

        val result = fixture.engine.pushPending(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Failure(SyncError.Remote(RemoteError.MalformedResponse())))
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, local.id))
            .isEqualTo(LocalRecord(local, LocalSyncState.PENDING))
        assertThat(fixture.localStore.stored(AggregateKind.SESSIONS, local.id)).isNull()
    }

    @Test
    fun pullOverwriteFailureReturnsLocalErrorWithoutAdvancingWatermark(): Unit = runBlocking {
        val fixture = Fixture()
        val local = record(data = """{"name":"Local"}""")
        val remote = record(updatedAt = baseTime.plusSeconds(5), deviceId = "device-2")
        val failure = IllegalStateException("disk full")
        fixture.localStore.seed(local, LocalSyncState.PENDING)
        fixture.remote.seedRemote(remote)
        fixture.localStore.failNextMutate = failure

        val result = fixture.engine.pull(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Failure(SyncError.Local(failure)))
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, local.id))
            .isEqualTo(LocalRecord(local, LocalSyncState.PENDING))
        assertThat(fixture.settingsRepository.watermark(AggregateKind.ROUTINES)).isNull()
    }

    @Test
    fun pullAdvanceWatermarkFailureReturnsLocalErrorAndKeepsWatermarkUnset(): Unit = runBlocking {
        val fixture = Fixture()
        val local = record()
        val failure = IllegalStateException("settings write failed")
        fixture.localStore.seed(local, LocalSyncState.SYNCED)
        fixture.remote.seedRemote(local)
        fixture.dataStore.writeFailure = failure

        val result = fixture.engine.pull(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Failure(SyncError.Local(failure)))
        assertThat(fixture.localStore.saveCalls).isEqualTo(0)
        assertThat(fixture.settingsRepository.watermark(AggregateKind.ROUTINES)).isNull()
    }

    @Test
    fun pushSendsPendingRowsInStateMachineOrder(): Unit = runBlocking {
        val fixture = Fixture()
        val routineB = record(id = "routine-b", kind = AggregateKind.ROUTINES)
        val routineA = record(id = "routine-a", kind = AggregateKind.ROUTINES)
        val session = record(id = SESSION_ID, kind = AggregateKind.SESSIONS)
        val exercise = record(id = EXERCISE_ID, kind = AggregateKind.CUSTOM_EXERCISES)
        listOf(routineB, routineA, session, exercise).forEach { row ->
            fixture.localStore.seed(row, LocalSyncState.PENDING)
        }

        val result = fixture.engine.pushPending(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.remote.pushCalls).containsExactly(exercise, routineA, routineB, session).inOrder()
    }

    @Test
    fun pushLocalReadFailureReturnsLocalErrorWithoutRemoteCalls(): Unit = runBlocking {
        val fixture = Fixture()
        val failure = IllegalStateException("database closed")
        fixture.localStore.failAllLocalRecords = failure

        val result = fixture.engine.pushPending(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Failure(SyncError.Local(failure)))
        assertThat(fixture.remote.pushCalls).isEmpty()
    }

    @Test
    fun syncPushesThenPullsUsingCurrentWatermarks(): Unit = runBlocking {
        val fixture = Fixture()
        val pending =
            record(
                id = EXERCISE_ID,
                kind = AggregateKind.CUSTOM_EXERCISES,
                updatedAt = baseTime,
            )
        val remoteRoutine =
            record(
                id = ROUTINE_ID,
                kind = AggregateKind.ROUTINES,
                updatedAt = baseTime.plusSeconds(30),
                deviceId = "device-2",
            )
        fixture.localStore.seed(pending, LocalSyncState.PENDING)
        fixture.remote.seedRemote(remoteRoutine)

        val result = fixture.engine.sync(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.remote.events.first())
            .isEqualTo("push:${AggregateKind.CUSTOM_EXERCISES.wireName}:$EXERCISE_ID")
        assertThat(fixture.remote.pullCalls.map { it.first })
            .containsExactly(
                AggregateKind.CUSTOM_EXERCISES,
                AggregateKind.ROUTINES,
                AggregateKind.SESSIONS,
            ).inOrder()
        assertThat(fixture.remote.pullCalls.all { it.second == null }).isTrue()
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, ROUTINE_ID))
            .isEqualTo(LocalRecord(remoteRoutine, LocalSyncState.SYNCED))
        assertThat(fixture.settingsRepository.watermark(AggregateKind.ROUTINES))
            .isEqualTo(remoteRoutine.version.updatedAt)
    }

    @Test
    fun syncStopsBeforePullWhenPushFails(): Unit = runBlocking {
        val fixture = Fixture()
        fixture.localStore.seed(
            record(id = EXERCISE_ID, kind = AggregateKind.CUSTOM_EXERCISES),
            LocalSyncState.PENDING,
        )
        fixture.remote.pushOverride = { RemoteResult.Failure(RemoteError.Unauthorized(401)) }

        val result = fixture.engine.sync(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Failure(SyncError.Remote(RemoteError.Unauthorized(401))))
        assertThat(fixture.remote.pullCalls).isEmpty()
    }

    @Test
    fun pullInsertsUnknownRemoteRowsIncludingTombstoneAndAdvancesWatermarkToMax(): Unit = runBlocking {
        val fixture = Fixture()
        val active =
            record(
                id = ROUTINE_A_ID,
                updatedAt = baseTime.plusSeconds(10),
                data = """{"name":"Lower A"}""",
            )
        val deletedAt = baseTime.plusSeconds(20)
        val tombstone =
            record(
                id = ROUTINE_B_ID,
                updatedAt = deletedAt,
                deviceId = "device-2",
                deletedAt = deletedAt,
            )
        fixture.remote.pullOverride = { kind, _ ->
            if (kind == AggregateKind.ROUTINES) {
                RemoteResult.Success(listOf(tombstone, active))
            } else {
                RemoteResult.Success(emptyList())
            }
        }

        val result = fixture.engine.pull(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.remote.pullCalls.map { it.first })
            .containsExactly(
                AggregateKind.CUSTOM_EXERCISES,
                AggregateKind.ROUTINES,
                AggregateKind.SESSIONS,
            ).inOrder()
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, ROUTINE_A_ID))
            .isEqualTo(LocalRecord(active, LocalSyncState.SYNCED))
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, ROUTINE_B_ID))
            .isEqualTo(LocalRecord(tombstone, LocalSyncState.SYNCED))
        assertThat(fixture.localStore.savedUserId(AggregateKind.ROUTINES, ROUTINE_A_ID)).isEqualTo(USER_ID)
        assertThat(fixture.localStore.savedUserId(AggregateKind.ROUTINES, ROUTINE_B_ID)).isEqualTo(USER_ID)
        assertThat(fixture.settingsRepository.watermark(AggregateKind.ROUTINES))
            .isEqualTo(tombstone.version.updatedAt)
        assertThat(fixture.localStore.saveCalls).isEqualTo(2)
        assertThat(fixture.localStore.localRecordsCalls).isEqualTo(1)
        assertThat(fixture.localStore.localRecordsKinds).containsExactly(AggregateKind.ROUTINES)
        assertThat(fixture.localStore.localRecordCalls).isEqualTo(0)
    }

    @Test
    fun pullOverwritesOlderPendingLocalWithNewerRemoteRecordAndMarksSynced(): Unit = runBlocking {
        val fixture = Fixture()
        val local = record(data = """{"name":"Local"}""")
        val remote =
            record(
                updatedAt = baseTime.plusSeconds(5),
                deviceId = "device-2",
                data = """{"name":"Server"}""",
            )
        fixture.localStore.seed(local, LocalSyncState.PENDING)
        fixture.remote.seedRemote(remote)

        val result = fixture.engine.pull(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, local.id))
            .isEqualTo(LocalRecord(remote, LocalSyncState.SYNCED))
        assertThat(fixture.localStore.markSyncedCalls).isEqualTo(0)
        assertThat(fixture.settingsRepository.watermark(AggregateKind.ROUTINES))
            .isEqualTo(remote.version.updatedAt)
    }

    @Test
    fun pullKeepsNewerPendingLocalAndAdvancesWatermark(): Unit = runBlocking {
        val fixture = Fixture()
        val local =
            record(
                updatedAt = baseTime.plusSeconds(20),
                data = """{"name":"Local newer"}""",
            )
        val remote = record(updatedAt = baseTime.plusSeconds(5), deviceId = "device-2")
        fixture.localStore.seed(local, LocalSyncState.PENDING)
        fixture.remote.seedRemote(remote)

        val result = fixture.engine.pull(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, local.id))
            .isEqualTo(LocalRecord(local, LocalSyncState.PENDING))
        assertThat(fixture.localStore.saveCalls).isEqualTo(0)
        assertThat(fixture.localStore.markSyncedCalls).isEqualTo(0)
        assertThat(fixture.settingsRepository.watermark(AggregateKind.ROUTINES))
            .isEqualTo(remote.version.updatedAt)
    }

    @Test
    fun pullMarksEqualVersionPendingLocalSyncedWithoutOverwritingData(): Unit = runBlocking {
        val fixture = Fixture()
        val local = record(data = """{"name":"Local"}""")
        val remote = record(data = """{"name":"Server equal version"}""")
        fixture.localStore.seed(local, LocalSyncState.PENDING)
        fixture.remote.seedRemote(remote)

        val result = fixture.engine.pull(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, local.id))
            .isEqualTo(LocalRecord(local, LocalSyncState.SYNCED))
        assertThat(fixture.localStore.markSyncedCalls).isEqualTo(1)
        assertThat(fixture.localStore.saveCalls).isEqualTo(0)
        assertThat(fixture.settingsRepository.watermark(AggregateKind.ROUTINES))
            .isEqualTo(remote.version.updatedAt)
    }

    @Test
    fun pullEqualVersionOnSyncedLocalIsNoOpExceptWatermark(): Unit = runBlocking {
        val fixture = Fixture()
        val local = record()
        fixture.localStore.seed(local, LocalSyncState.SYNCED)
        fixture.remote.seedRemote(local)

        val result = fixture.engine.pull(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.localStore.markSyncedCalls).isEqualTo(0)
        assertThat(fixture.localStore.saveCalls).isEqualTo(0)
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, local.id))
            .isEqualTo(LocalRecord(local, LocalSyncState.SYNCED))
        assertThat(fixture.settingsRepository.watermark(AggregateKind.ROUTINES))
            .isEqualTo(local.version.updatedAt)
    }

    @Test
    fun pullRemoteTombstoneOverridesOlderLocalUpdate(): Unit = runBlocking {
        val fixture = Fixture()
        val local = record(data = """{"name":"Local"}""")
        val deletedAt = baseTime.plusSeconds(5)
        val tombstone =
            record(
                updatedAt = deletedAt,
                deviceId = "device-2",
                deletedAt = deletedAt,
            )
        fixture.localStore.seed(local, LocalSyncState.SYNCED)
        fixture.remote.seedRemote(tombstone)

        val result = fixture.engine.pull(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, local.id))
            .isEqualTo(LocalRecord(tombstone, LocalSyncState.SYNCED))
        assertThat(
            fixture.localStore
                .stored(AggregateKind.ROUTINES, local.id)
                ?.record
                ?.isTombstone,
        ).isTrue()
    }

    @Test
    fun pullKeepsNewerLocalTombstoneOverOlderRemoteUpdate(): Unit = runBlocking {
        val fixture = Fixture()
        val deletedAt = baseTime.plusSeconds(20)
        val localTombstone =
            record(
                updatedAt = deletedAt,
                deletedAt = deletedAt,
            )
        val remote = record(updatedAt = baseTime, deviceId = "device-2")
        fixture.localStore.seed(localTombstone, LocalSyncState.PENDING)
        fixture.remote.seedRemote(remote)

        val result = fixture.engine.pull(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, localTombstone.id))
            .isEqualTo(LocalRecord(localTombstone, LocalSyncState.PENDING))
        assertThat(fixture.localStore.saveCalls).isEqualTo(0)
        assertThat(fixture.settingsRepository.watermark(AggregateKind.ROUTINES))
            .isEqualTo(remote.version.updatedAt)
    }

    @Test
    fun pullUsesPerKindWatermarksAndDoesNotMoveWatermarkBackwardsOnOverlap(): Unit = runBlocking {
        val fixture = Fixture()
        val watermark = baseTime.plusSeconds(60)
        fixture.settingsRepository.setWatermark(AggregateKind.ROUTINES, watermark)
        val overlapping = record(updatedAt = watermark)
        fixture.localStore.seed(overlapping, LocalSyncState.SYNCED)
        fixture.remote.seedRemote(overlapping)

        val result = fixture.engine.pull(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.remote.pullCalls)
            .containsExactly(
                AggregateKind.CUSTOM_EXERCISES to null,
                AggregateKind.ROUTINES to watermark,
                AggregateKind.SESSIONS to null,
            ).inOrder()
        assertThat(fixture.settingsRepository.watermark(AggregateKind.ROUTINES)).isEqualTo(watermark)
        assertThat(fixture.localStore.markSyncedCalls).isEqualTo(0)
        assertThat(fixture.localStore.saveCalls).isEqualTo(0)
    }

    @Test
    fun pullAdvancesWatermarkPastExistingValue(): Unit = runBlocking {
        val fixture = Fixture()
        fixture.settingsRepository.setWatermark(AggregateKind.ROUTINES, baseTime.plusSeconds(60))
        val newer = record(updatedAt = baseTime.plusSeconds(120), deviceId = "device-2")
        fixture.localStore.seed(newer, LocalSyncState.SYNCED)
        fixture.remote.seedRemote(newer)

        val result = fixture.engine.pull(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.settingsRepository.watermark(AggregateKind.ROUTINES))
            .isEqualTo(newer.version.updatedAt)
    }

    @Test
    fun pullEmptyPageKeepsExistingWatermarkAndLeavesMissingWatermarksUnset(): Unit = runBlocking {
        val fixture = Fixture()
        val watermark = baseTime.plusSeconds(30)
        fixture.settingsRepository.setWatermark(AggregateKind.SESSIONS, watermark)

        val result = fixture.engine.pull(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Success)
        assertThat(fixture.settingsRepository.watermark(AggregateKind.SESSIONS)).isEqualTo(watermark)
        assertThat(fixture.settingsRepository.watermark(AggregateKind.ROUTINES)).isNull()
        assertThat(fixture.settingsRepository.watermark(AggregateKind.CUSTOM_EXERCISES)).isNull()
        assertThat(fixture.localStore.saveCalls).isEqualTo(0)
        assertThat(fixture.localStore.localRecordsCalls).isEqualTo(0)
        assertThat(fixture.localStore.localRecordCalls).isEqualTo(0)
    }

    @Test
    fun pullRetryAfterApplyingTransitionConvergesWithoutDuplicates(): Unit = runBlocking {
        val fixture = Fixture()
        val remote = record(updatedAt = baseTime.plusSeconds(5), deviceId = "device-2")
        fixture.remote.seedRemote(remote)

        val first = fixture.engine.pull(USER_ID)
        val second = fixture.engine.pull(USER_ID)

        assertThat(first).isEqualTo(SyncResult.Success)
        assertThat(second).isEqualTo(SyncResult.Success)
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, remote.id))
            .isEqualTo(LocalRecord(remote, LocalSyncState.SYNCED))
        assertThat(fixture.localStore.saveCalls).isEqualTo(1)
        assertThat(fixture.localStore.records).hasSize(1)
        assertThat(fixture.remote.pullCalls.filter { it.first == AggregateKind.ROUTINES })
            .containsExactly(
                AggregateKind.ROUTINES to null,
                AggregateKind.ROUTINES to remote.version.updatedAt,
            ).inOrder()
        assertThat(fixture.settingsRepository.watermark(AggregateKind.ROUTINES))
            .isEqualTo(remote.version.updatedAt)
    }

    @Test
    fun pullRemoteFailureLeavesLocalAndWatermarksUntouched(): Unit = runBlocking {
        val fixture = Fixture()
        val local = record()
        fixture.localStore.seed(local, LocalSyncState.PENDING)
        fixture.remote.pullOverride = { _, _ -> RemoteResult.Failure(RemoteError.Unauthorized(401)) }

        val result = fixture.engine.pull(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Failure(SyncError.Remote(RemoteError.Unauthorized(401))))
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, local.id))
            .isEqualTo(LocalRecord(local, LocalSyncState.PENDING))
        assertThat(fixture.settingsRepository.watermarks()).isEmpty()
        assertThat(fixture.remote.pullCalls).containsExactly(AggregateKind.CUSTOM_EXERCISES to null)
    }

    @Test
    fun pullRejectsRemoteRowWithWrongKind(): Unit = runBlocking {
        val fixture = Fixture()
        val wrongKind =
            record(
                id = SESSION_ID,
                kind = AggregateKind.SESSIONS,
                updatedAt = baseTime,
            )
        fixture.remote.pullOverride = { kind, _ ->
            if (kind == AggregateKind.CUSTOM_EXERCISES) {
                RemoteResult.Success(listOf(wrongKind))
            } else {
                RemoteResult.Success(emptyList())
            }
        }

        val result = fixture.engine.pull(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Failure(SyncError.Remote(RemoteError.MalformedResponse())))
        assertThat(fixture.localStore.saveCalls).isEqualTo(0)
        assertThat(fixture.settingsRepository.watermarks()).isEmpty()
    }

    @Test
    fun pullLocalSaveFailureReturnsLocalErrorWithoutAdvancingWatermark(): Unit = runBlocking {
        val fixture = Fixture()
        val remote = record()
        val failure = IllegalStateException("disk full")
        fixture.remote.seedRemote(remote)
        fixture.localStore.failNextMutate = failure

        val result = fixture.engine.pull(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Failure(SyncError.Local(failure)))
        assertThat(fixture.localStore.stored(AggregateKind.ROUTINES, remote.id)).isNull()
        assertThat(fixture.settingsRepository.watermark(AggregateKind.ROUTINES)).isNull()
    }

    @Test
    fun pullLocalReadFailureReturnsLocalErrorWithoutWritesOrWatermark(): Unit = runBlocking {
        val fixture = Fixture()
        val remote = record()
        val failure = IllegalStateException("database closed")
        fixture.remote.seedRemote(remote)
        fixture.localStore.failLocalRecord = failure

        val result = fixture.engine.pull(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Failure(SyncError.Local(failure)))
        assertThat(fixture.localStore.saveCalls).isEqualTo(0)
        assertThat(fixture.settingsRepository.watermarks()).isEmpty()
    }

    @Test
    fun pullWatermarkReadFailureReturnsLocalErrorWithoutRemoteCalls(): Unit = runBlocking {
        val fixture = Fixture()
        val failure = IllegalStateException("settings unreadable")
        fixture.dataStore.readFailure = failure

        val result = fixture.engine.pull(USER_ID)

        assertThat(result).isEqualTo(SyncResult.Failure(SyncError.Local(failure)))
        assertThat(fixture.remote.pullCalls).isEmpty()
    }

    private fun record(
        id: String = ROUTINE_ID,
        kind: AggregateKind = AggregateKind.ROUTINES,
        updatedAt: Instant = baseTime,
        deviceId: String = "device-1",
        data: String = """{"name":"Lower A"}""",
        schemaVersion: Int = 1,
        deletedAt: Instant? = null,
    ): SyncRecord = SyncRecord(
        id = id,
        kind = kind,
        data = data,
        schemaVersion = schemaVersion,
        version = RecordVersion(updatedAt = updatedAt, deviceId = deviceId),
        deletedAt = deletedAt,
    )

    private class Fixture {
        val localStore = FakeSyncLocalStore()
        val remote = FakeSyncRemoteDataSource()
        val dataStore = FakePreferencesDataStore()
        val settingsRepository = SettingsRepository(dataStore)
        val engine =
            SyncEngine(
                localStore = localStore,
                remote = remote,
                settingsRepository = settingsRepository,
            )
    }

    private companion object {
        const val USER_ID = "user-1"
        const val EXERCISE_ID = "33333333-3333-4333-8333-333333333333"
        const val ROUTINE_A_ID = "11111111-1111-4111-8111-111111111111"
        const val ROUTINE_B_ID = "22222222-2222-4222-8222-222222222222"
        const val ROUTINE_ID = "44444444-4444-4444-8444-444444444444"
        const val SESSION_ID = "55555555-5555-4555-8555-555555555555"
    }
}
