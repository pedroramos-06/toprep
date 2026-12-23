package app.toprep.domain.sync

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant

class MergeTest {
    private val baseTime: Instant = Instant.parse("2026-01-01T00:00:00Z")

    private fun record(
        deviceId: String = "device-a",
        updatedAt: Instant = baseTime,
        deletedAt: Instant? = null,
        data: String = """{"name":"Squat"}""",
    ): SyncRecord = SyncRecord(
        id = "00000000-0000-4000-8000-000000000001",
        kind = AggregateKind.ROUTINES,
        data = data,
        schemaVersion = 1,
        version = RecordVersion(updatedAt, deviceId),
        deletedAt = deletedAt,
    )

    @Test
    fun recordVersionNewerTimestampSortsAfterOlder() {
        val older = RecordVersion(baseTime, "device-a")
        val newer = RecordVersion(baseTime.plusSeconds(1), "device-a")

        assertThat(newer.compareTo(older)).isEqualTo(1)
        assertThat(older.compareTo(newer)).isEqualTo(-1)
    }

    @Test
    fun recordVersionCompareToOrdersMultiDayTimestampGap() {
        val older = RecordVersion(baseTime, "device-a")
        val muchNewer = RecordVersion(baseTime.plusSeconds(86_400 * 10), "device-a")

        assertThat(muchNewer.compareTo(older)).isEqualTo(1)
        assertThat(older.compareTo(muchNewer)).isEqualTo(-1)
    }

    @Test
    fun recordVersionCompareToNormalizesSameSecondSubsecondDifference() {
        val older = RecordVersion(baseTime.plusMillis(100), "device-a")
        val newer = RecordVersion(baseTime.plusMillis(500), "device-a")

        assertThat(newer.compareTo(older)).isEqualTo(1)
        assertThat(older.compareTo(newer)).isEqualTo(-1)
    }

    @Test
    fun resolveMergeTakesRemoteWithNewerSameSecondSubsecondTimestamp() {
        val local = record(updatedAt = baseTime.plusMillis(100), data = """{"name":"Squat"}""")
        val remote = record(updatedAt = baseTime.plusMillis(500), data = """{"name":"Bench"}""")

        assertThat(resolveMerge(local, remote)).isEqualTo(MergeOutcome.TakeRemote(remote))
        assertThat(resolveMerge(remote, local)).isEqualTo(MergeOutcome.KeepLocal)
    }

    @Test
    fun recordVersionEqualTimestampAndDeviceIsZero() {
        val left = RecordVersion(baseTime, "device-a")
        val right = RecordVersion(baseTime, "device-a")

        assertThat(left.compareTo(right)).isEqualTo(0)
    }

    @Test
    fun recordVersionEqualTimestampTieBrokenByLargerDeviceId() {
        val lower = RecordVersion(baseTime, "device-a")
        val higher = RecordVersion(baseTime, "device-b")

        assertThat(higher.compareTo(lower)).isEqualTo(1)
        assertThat(lower.compareTo(higher)).isEqualTo(-1)
    }

    @Test
    fun resolveMergeKeepsLocalWhenLocalVersionIsNewer() {
        val local = record(updatedAt = baseTime.plusSeconds(1))
        val remote = record(updatedAt = baseTime)

        assertThat(resolveMerge(local, remote)).isEqualTo(MergeOutcome.KeepLocal)
    }

    @Test
    fun resolveMergeTakesRemoteWhenRemoteVersionIsNewer() {
        val local = record(updatedAt = baseTime)
        val remote = record(updatedAt = baseTime.plusSeconds(86_400))

        assertThat(resolveMerge(local, remote)).isEqualTo(MergeOutcome.TakeRemote(remote))
    }

    @Test
    fun resolveMergeIsNoOpWhenVersionsAreEqual() {
        val local = record(data = """{"name":"Squat"}""")
        val remote = record(data = """{"name":"Bench"}""")

        assertThat(resolveMerge(local, remote)).isEqualTo(MergeOutcome.NoOp)
    }

    @Test
    fun resolveMergeKeepsLocalOnTimestampTieWithLargerLocalDeviceId() {
        val local = record(deviceId = "device-b")
        val remote = record(deviceId = "device-a")

        assertThat(resolveMerge(local, remote)).isEqualTo(MergeOutcome.KeepLocal)
    }

    @Test
    fun resolveMergeTakesRemoteOnTimestampTieWithLargerRemoteDeviceId() {
        val local = record(deviceId = "device-a")
        val remote = record(deviceId = "device-b")

        assertThat(resolveMerge(local, remote)).isEqualTo(MergeOutcome.TakeRemote(remote))
    }

    @Test
    fun resolveMergeKeepsNewerLocalTombstoneOverOlderRemoteUpdate() {
        val local = record(updatedAt = baseTime.plusSeconds(5), deletedAt = baseTime.plusSeconds(5))
        val remote = record(updatedAt = baseTime)

        assertThat(local.isTombstone).isTrue()
        assertThat(resolveMerge(local, remote)).isEqualTo(MergeOutcome.KeepLocal)
    }

    @Test
    fun resolveMergeTakesNewerRemoteTombstoneOverOlderLocalUpdate() {
        val local = record(updatedAt = baseTime)
        val remote = record(updatedAt = baseTime.plusSeconds(5), deletedAt = baseTime.plusSeconds(5))

        val outcome = resolveMerge(local, remote)

        assertThat(remote.isTombstone).isTrue()
        assertThat(outcome).isEqualTo(MergeOutcome.TakeRemote(remote))
        assertThat((outcome as MergeOutcome.TakeRemote).remote.isTombstone).isTrue()
    }

    @Test
    fun resolveMergeTakesNewerRemoteUpdateOverOlderLocalTombstone() {
        val local = record(updatedAt = baseTime, deletedAt = baseTime)
        val remote = record(updatedAt = baseTime.plusSeconds(5))

        assertThat(local.isTombstone).isTrue()
        assertThat(resolveMerge(local, remote)).isEqualTo(MergeOutcome.TakeRemote(remote))
    }

    @Test
    fun resolveMergeKeepsNewerLocalUpdateOverOlderRemoteTombstone() {
        val local = record(updatedAt = baseTime.plusSeconds(5), data = """{"name":"Deadlift"}""")
        val remote = record(updatedAt = baseTime, deletedAt = baseTime)

        assertThat(remote.isTombstone).isTrue()
        assertThat(resolveMerge(local, remote)).isEqualTo(MergeOutcome.KeepLocal)
    }

    @Test
    fun resolveMergeBreaksTombstoneTimestampTieByDeviceId() {
        val local = record(deviceId = "device-a", updatedAt = baseTime, deletedAt = baseTime)
        val remote = record(deviceId = "device-b", updatedAt = baseTime, deletedAt = baseTime)

        assertThat(resolveMerge(local, remote)).isEqualTo(MergeOutcome.TakeRemote(remote))
    }

    @Test
    fun resolveMergeIsNoOpForEqualTombstoneVersions() {
        val local = record(deletedAt = baseTime)
        val remote = record(deletedAt = baseTime)

        assertThat(resolveMerge(local, remote)).isEqualTo(MergeOutcome.NoOp)
    }

    @Test
    fun syncRecordIsNotTombstoneWithoutDeletedAt() {
        assertThat(record().isTombstone).isFalse()
    }

    @Test
    fun aggregateKindAllowListMapsWireNames() {
        assertThat(AggregateKind.entries.map { it.wireName })
            .containsExactly("custom_exercises", "routines", "sessions")
        for (kind in AggregateKind.entries) {
            assertThat(AggregateKind.fromWireName(kind.wireName)).isEqualTo(kind)
            assertThat(AggregateKind.isAllowed(kind.wireName)).isTrue()
        }
    }

    @Test
    fun aggregateKindAllowListRejectsUnknownOrMalleableNames() {
        assertThat(AggregateKind.fromWireName("users")).isNull()
        assertThat(AggregateKind.fromWireName("ROUTINES")).isNull()
        assertThat(AggregateKind.isAllowed("profiles")).isFalse()
    }
}
