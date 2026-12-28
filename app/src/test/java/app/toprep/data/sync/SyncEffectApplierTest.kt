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
import app.toprep.domain.sync.PushResult as DomainPushResult

private object PushResult {
    operator fun invoke(canonical: SyncRecord): DomainPushResult = DomainPushResult(canonical)

    object Accepted {
        operator fun invoke(canonical: SyncRecord): DomainPushResult = DomainPushResult(canonical)
    }
}

class SyncEffectApplierTest {
    private val baseTime: Instant = Instant.parse("2026-12-23T10:00:00.000Z")

    @Test
    fun decidePushMapsAcceptedEqualVersionToMarkSynced(): Unit = runBlocking {
        val applier = applier()
        val record = record()

        val mutation =
            applier.decidePush(LocalRecord(record, LocalSyncState.PENDING), PushResult(record), USER_ID)

        assertThat(mutation).isEqualTo(LocalMutation.MarkSynced)
    }

    @Test
    fun decidePushMapsCanonicalServerWinnerToSaveAsSynced(): Unit = runBlocking {
        val applier = applier()
        val local = record(data = """{"name":"Local"}""")
        val canonical =
            record(
                updatedAt = baseTime.plusSeconds(10),
                deviceId = "device-2",
                data = """{"name":"Server"}""",
            )

        val mutation =
            applier.decidePush(LocalRecord(local, LocalSyncState.PENDING), PushResult(canonical), USER_ID)

        assertThat(mutation).isEqualTo(
            LocalMutation.Save(
                record = canonical,
                userId = USER_ID,
                state = LocalSyncState.SYNCED,
            ),
        )
    }

    @Test
    fun decidePushMapsNewerLocalEditToPushAgain(): Unit = runBlocking {
        val applier = applier()
        val staleCanonical = record(updatedAt = baseTime)
        val newerLocal = record(updatedAt = baseTime.plusSeconds(5), data = """{"name":"Edited"}""")

        val mutation =
            applier.decidePush(
                LocalRecord(newerLocal, LocalSyncState.PENDING),
                PushResult(staleCanonical),
                USER_ID,
            )

        assertThat(mutation).isEqualTo(LocalMutation.PushAgain(newerLocal))
    }

    @Test
    fun decidePushIgnoresMissingOrAlreadySyncedCurrentRow(): Unit = runBlocking {
        val applier = applier()
        val record = record()

        assertThat(applier.decidePush(null, PushResult.Accepted(record), USER_ID)).isEqualTo(LocalMutation.None)
        assertThat(
            applier.decidePush(LocalRecord(record, LocalSyncState.SYNCED), PushResult(record), USER_ID),
        ).isEqualTo(LocalMutation.None)
    }

    @Test
    fun decidePullRecordMapsInsertOverwriteKeepAndMarkSynced(): Unit = runBlocking {
        val applier = applier()
        val remote = record(updatedAt = baseTime.plusSeconds(5), deviceId = "device-2")
        val olderLocal = record(updatedAt = baseTime)
        val newerLocal = record(updatedAt = baseTime.plusSeconds(10), data = """{"name":"Local newer"}""")

        assertThat(applier.decidePullRecord(null, remote, USER_ID))
            .isEqualTo(LocalMutation.Save(remote, USER_ID, LocalSyncState.SYNCED))
        assertThat(
            applier.decidePullRecord(
                LocalRecord(olderLocal, LocalSyncState.PENDING),
                remote,
                USER_ID,
            ),
        ).isEqualTo(LocalMutation.Save(remote, USER_ID, LocalSyncState.SYNCED))
        assertThat(
            applier.decidePullRecord(
                LocalRecord(newerLocal, LocalSyncState.PENDING),
                remote,
                USER_ID,
            ),
        ).isEqualTo(LocalMutation.None)
        assertThat(
            applier.decidePullRecord(
                LocalRecord(olderLocal, LocalSyncState.PENDING),
                olderLocal,
                USER_ID,
            ),
        ).isEqualTo(LocalMutation.MarkSynced)
        assertThat(
            applier.decidePullRecord(
                LocalRecord(olderLocal, LocalSyncState.SYNCED),
                olderLocal,
                USER_ID,
            ),
        ).isEqualTo(LocalMutation.None)
    }

    @Test
    fun decidePullRecordPreservesRemoteTombstone(): Unit = runBlocking {
        val applier = applier()
        val deletedAt = baseTime.plusSeconds(20)
        val tombstone =
            record(
                updatedAt = deletedAt,
                deviceId = "device-2",
                deletedAt = deletedAt,
            )
        val local = record(updatedAt = baseTime)

        assertThat(
            applier.decidePullRecord(
                LocalRecord(local, LocalSyncState.SYNCED),
                tombstone,
                USER_ID,
            ),
        ).isEqualTo(LocalMutation.Save(tombstone, USER_ID, LocalSyncState.SYNCED))
    }

    @Test
    fun applyAdvanceWatermarkPersistsWatermarkForKind(): Unit = runBlocking {
        val settingsRepository = SettingsRepository(FakePreferencesDataStore())
        val applier = SyncEffectApplier(settingsRepository)
        val watermark = baseTime.plusSeconds(30)

        applier.applyAdvanceWatermark(SyncEffect.AdvanceWatermark(AggregateKind.SESSIONS, watermark))

        assertThat(settingsRepository.watermark(AggregateKind.SESSIONS)).isEqualTo(watermark)
        assertThat(settingsRepository.watermark(AggregateKind.ROUTINES)).isNull()
    }

    private fun applier(): SyncEffectApplier = SyncEffectApplier(
        settingsRepository = SettingsRepository(FakePreferencesDataStore()),
    )

    private fun record(
        id: String = "11111111-1111-4111-8111-111111111111",
        kind: AggregateKind = AggregateKind.ROUTINES,
        updatedAt: Instant = baseTime,
        deviceId: String = "device-1",
        data: String = """{"name":"Lower A"}""",
        deletedAt: Instant? = null,
    ): SyncRecord = SyncRecord(
        id = id,
        kind = kind,
        data = data,
        schemaVersion = 1,
        version = RecordVersion(updatedAt = updatedAt, deviceId = deviceId),
        deletedAt = deletedAt,
    )

    private companion object {
        const val USER_ID = "user-1"
    }
}
