package app.toprep.data.sync

import app.toprep.data.settings.SettingsRepository
import app.toprep.domain.sync.AggregateKind
import app.toprep.domain.sync.LocalRecord
import app.toprep.domain.sync.LocalSyncState
import app.toprep.domain.sync.RecordVersion
import app.toprep.domain.sync.SyncEffect
import app.toprep.domain.sync.SyncRecord
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.time.Instant

class SyncEffectApplierTest {
    private val baseTime: Instant = Instant.parse("2026-12-23T10:00:00.000Z")

    @Test
    fun applyInsertLocalPersistsRemoteRecordAsSyncedWithCurrentUser(): Unit = runBlocking {
        val localStore = FakeSyncLocalStore()
        val applier = applier(localStore)
        val remote = record(deletedAt = baseTime.plusSeconds(5))

        applier.applyInsertLocal(SyncEffect.InsertLocal(remote))

        assertThat(localStore.stored(AggregateKind.ROUTINES, remote.id))
            .isEqualTo(LocalRecord(remote, LocalSyncState.SYNCED))
        assertThat(localStore.savedUserId(AggregateKind.ROUTINES, remote.id)).isEqualTo(USER_ID)
    }

    @Test
    fun applyOverwriteLocalHonorsMarkSyncedFlag(): Unit = runBlocking {
        val localStore = FakeSyncLocalStore()
        val applier = applier(localStore)
        val syncedRecord = record(id = "routine-a")
        val pendingRecord = record(id = "routine-b", updatedAt = baseTime.plusSeconds(5))

        applier.applyOverwriteLocal(SyncEffect.OverwriteLocal(syncedRecord, markSynced = true))
        applier.applyOverwriteLocal(SyncEffect.OverwriteLocal(pendingRecord, markSynced = false))

        assertThat(localStore.stored(AggregateKind.ROUTINES, syncedRecord.id))
            .isEqualTo(LocalRecord(syncedRecord, LocalSyncState.SYNCED))
        assertThat(localStore.stored(AggregateKind.ROUTINES, pendingRecord.id))
            .isEqualTo(LocalRecord(pendingRecord, LocalSyncState.PENDING))
        assertThat(localStore.savedUserId(AggregateKind.ROUTINES, syncedRecord.id)).isEqualTo(USER_ID)
        assertThat(localStore.savedUserId(AggregateKind.ROUTINES, pendingRecord.id)).isEqualTo(USER_ID)
    }

    @Test
    fun applyMarkSyncedUpdatesExistingRecordState(): Unit = runBlocking {
        val localStore = FakeSyncLocalStore()
        val record = record()
        localStore.seed(record, LocalSyncState.PENDING)
        val applier = applier(localStore)

        applier.applyMarkSynced(SyncEffect.MarkSynced(AggregateKind.ROUTINES, record.id))

        assertThat(localStore.stored(AggregateKind.ROUTINES, record.id))
            .isEqualTo(LocalRecord(record, LocalSyncState.SYNCED))
        assertThat(localStore.markSyncedCalls).isEqualTo(1)
    }

    @Test
    fun applyAdvanceWatermarkPersistsWatermarkForKind(): Unit = runBlocking {
        val settingsRepository = SettingsRepository(FakePreferencesDataStore())
        val applier =
            SyncEffectApplier(
                localStore = FakeSyncLocalStore(),
                settingsRepository = settingsRepository,
                userIdProvider = { USER_ID },
            )
        val watermark = baseTime.plusSeconds(30)

        applier.applyAdvanceWatermark(SyncEffect.AdvanceWatermark(AggregateKind.SESSIONS, watermark))

        assertThat(settingsRepository.watermark(AggregateKind.SESSIONS)).isEqualTo(watermark)
        assertThat(settingsRepository.watermark(AggregateKind.ROUTINES)).isNull()
    }

    private fun applier(localStore: FakeSyncLocalStore): SyncEffectApplier = SyncEffectApplier(
        localStore = localStore,
        settingsRepository = SettingsRepository(FakePreferencesDataStore()),
        userIdProvider = { USER_ID },
    )

    private fun record(
        id: String = "11111111-1111-4111-8111-111111111111",
        kind: AggregateKind = AggregateKind.ROUTINES,
        updatedAt: Instant = baseTime,
        deviceId: String = "device-1",
        deletedAt: Instant? = null,
    ): SyncRecord = SyncRecord(
        id = id,
        kind = kind,
        data = """{"name":"Lower A"}""",
        schemaVersion = 1,
        version = RecordVersion(updatedAt = updatedAt, deviceId = deviceId),
        deletedAt = deletedAt,
    )

    private companion object {
        const val USER_ID = "user-1"
    }
}
