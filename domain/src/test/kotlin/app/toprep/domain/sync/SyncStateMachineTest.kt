package app.toprep.domain.sync

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant

class SyncStateMachineTest {
    private val baseTime: Instant = Instant.parse("2026-01-01T00:00:00Z")

    private fun record(
        id: String = "00000000-0000-4000-8000-000000000001",
        kind: AggregateKind = AggregateKind.ROUTINES,
        deviceId: String = "device-a",
        updatedAt: Instant = baseTime,
        deletedAt: Instant? = null,
        data: String = """{"name":"Squat"}""",
    ): SyncRecord = SyncRecord(
        id = id,
        kind = kind,
        data = data,
        schemaVersion = 1,
        version = RecordVersion(updatedAt, deviceId),
        deletedAt = deletedAt,
    )

    private fun pending(record: SyncRecord): LocalRecord = LocalRecord(record, LocalSyncState.PENDING)

    private fun synced(record: SyncRecord): LocalRecord = LocalRecord(record, LocalSyncState.SYNCED)

    @Test
    fun planPushEmitsPushForEveryPendingRowInDeterministicOrder() {
        val routinesB = pending(record(id = "id-b", kind = AggregateKind.ROUTINES))
        val routinesA = pending(record(id = "id-a", kind = AggregateKind.ROUTINES))
        val exercises = pending(record(id = "id-z", kind = AggregateKind.CUSTOM_EXERCISES))
        val alreadySynced = synced(record(id = "id-c", kind = AggregateKind.ROUTINES))

        val effects = planPush(listOf(routinesB, alreadySynced, exercises, routinesA))

        assertThat(effects)
            .containsExactly(
                SyncEffect.Push(exercises.record),
                SyncEffect.Push(routinesA.record),
                SyncEffect.Push(routinesB.record),
            ).inOrder()
    }

    @Test
    fun planPushReturnsNoEffectsWhenNothingIsPending() {
        assertThat(planPush(listOf(synced(record())))).isEmpty()
    }

    @Test
    fun planPushIncludesPendingTombstones() {
        val tombstone = record(updatedAt = baseTime.plusSeconds(5), deletedAt = baseTime.plusSeconds(5))

        assertThat(planPush(listOf(pending(tombstone)))).containsExactly(
            SyncEffect.Push(tombstone),
        )
    }

    @Test
    fun planPushForEmptyRowsIsEmpty() {
        assertThat(planPush(emptyList())).isEmpty()
    }

    @Test
    fun pushAcceptedWithEqualCanonicalMarksSynced() {
        val local = record()
        val transition = applyPushResult(pending(local), PushResult.Accepted(local))

        assertThat(transition.effects).containsExactly(
            SyncEffect.MarkSynced(kind = local.kind, id = local.id),
        )
        assertThat(transition.localState).isEqualTo(LocalSyncState.SYNCED)
    }

    @Test
    fun pushAcceptedWithNewerCanonicalOverwritesLocalAndMarksSynced() {
        val local = record()
        val canonical =
            record(updatedAt = baseTime.plusSeconds(10), deviceId = "device-b", data = """{"name":"Bench"}""")
        val transition = applyPushResult(pending(local), PushResult.Accepted(canonical))

        assertThat(transition.effects).containsExactly(
            SyncEffect.OverwriteLocal(canonical, markSynced = true),
        )
        assertThat(transition.localState).isEqualTo(LocalSyncState.SYNCED)
    }

    @Test
    fun pushAcceptedWithOlderCanonicalKeepsLocalPendingAndRetries() {
        val local = record(updatedAt = baseTime.plusSeconds(10))
        val canonical = record(updatedAt = baseTime)
        val transition = applyPushResult(pending(local), PushResult.Accepted(canonical))

        assertThat(transition.effects).containsExactly(SyncEffect.Push(local))
        assertThat(transition.localState).isEqualTo(LocalSyncState.PENDING)
    }

    @Test
    fun pushRejectedServerWinsOverwritesLocalWithCanonicalAndMarksSynced() {
        val local = record()
        val canonical =
            record(updatedAt = baseTime.plusSeconds(10), deviceId = "device-b", deletedAt = baseTime.plusSeconds(10))
        val transition = applyPushResult(pending(local), PushResult.Rejected(canonical))

        assertThat(transition.effects).containsExactly(
            SyncEffect.OverwriteLocal(canonical, markSynced = true),
        )
        assertThat(transition.localState).isEqualTo(LocalSyncState.SYNCED)
    }

    @Test
    fun pushRejectedWithOlderCanonicalDoesNotOverwriteNewerLocalPendingWrite() {
        val local = record(updatedAt = baseTime.plusSeconds(10))
        val canonical = record(updatedAt = baseTime)
        val transition = applyPushResult(pending(local), PushResult.Rejected(canonical))

        assertThat(transition.effects).containsExactly(SyncEffect.Push(local))
        assertThat(transition.localState).isEqualTo(LocalSyncState.PENDING)
    }

    @Test
    fun pushResultOnAlreadySyncedRowIsNoOpIdempotent() {
        val local = record()
        val transition = applyPushResult(synced(local), PushResult.Accepted(local))

        assertThat(transition.effects).isEmpty()
        assertThat(transition.localState).isEqualTo(LocalSyncState.SYNCED)
    }

    @Test
    fun applyPushResultRetryAfterTransitionConvergesWithNoDuplicateEffects() {
        val local = record()
        val canonical = record(updatedAt = baseTime.plusSeconds(10), deviceId = "device-b")
        val result = PushResult.Accepted(canonical)

        val first = applyPushResult(pending(local), result)
        val retryState = LocalRecord(canonical, first.localState)
        val second = applyPushResult(retryState, result)

        assertThat(first.effects).containsExactly(SyncEffect.OverwriteLocal(canonical, markSynced = true))
        assertThat(first.localState).isEqualTo(LocalSyncState.SYNCED)
        assertThat(second.effects).isEmpty()
        assertThat(second.localState).isEqualTo(LocalSyncState.SYNCED)
    }

    @Test
    fun crashBetweenRpcAndAckRetriesToSameSyncedDecision() {
        val local = record(updatedAt = baseTime.plusSeconds(5))
        // Server accepted the write, but the app crashed before ack persisted.
        val serverCanonical = local
        val retryPlan = planPush(listOf(pending(local)))
        assertThat(retryPlan).containsExactly(SyncEffect.Push(local))

        val transition = applyPushResult(pending(local), PushResult.Accepted(serverCanonical))

        assertThat(transition).isEqualTo(
            SyncTransition(
                localState = LocalSyncState.SYNCED,
                effects = listOf(SyncEffect.MarkSynced(kind = local.kind, id = local.id)),
            ),
        )
        // Re-applying the ack after it already took effect is a no-op.
        val again =
            applyPushResult(LocalRecord(serverCanonical, LocalSyncState.SYNCED), PushResult.Accepted(serverCanonical))
        assertThat(again.effects).isEmpty()
    }

    @Test
    fun pullInsertsUnknownRemoteRowsAsSyncedInDeterministicOrder() {
        val remoteB = record(id = "id-b", updatedAt = baseTime.plusSeconds(2))
        val remoteA = record(id = "id-a", updatedAt = baseTime.plusSeconds(1))

        val transition =
            applyPullPage(
                kind = AggregateKind.ROUTINES,
                currentWatermark = null,
                localById = emptyMap(),
                remoteRecords = listOf(remoteB, remoteA),
            )

        assertThat(transition.effects)
            .containsExactly(
                SyncEffect.InsertLocal(remoteA),
                SyncEffect.InsertLocal(remoteB),
                SyncEffect.AdvanceWatermark(kind = AggregateKind.ROUTINES, watermark = baseTime.plusSeconds(2)),
            ).inOrder()
        assertThat(transition.watermark).isEqualTo(baseTime.plusSeconds(2))
    }

    @Test
    fun pullTakesNewerRemoteAndOverwritesLocalAsSynced() {
        val local = record(updatedAt = baseTime)
        val remote = record(updatedAt = baseTime.plusSeconds(10), deviceId = "device-b")

        val transition =
            applyPullPage(
                kind = AggregateKind.ROUTINES,
                currentWatermark = null,
                localById = mapOf(local.id to pending(local)),
                remoteRecords = listOf(remote),
            )

        assertThat(transition.effects)
            .containsExactly(
                SyncEffect.OverwriteLocal(remote, markSynced = true),
                SyncEffect.AdvanceWatermark(kind = AggregateKind.ROUTINES, watermark = remote.version.updatedAt),
            ).inOrder()
    }

    @Test
    fun pullKeepsNewerPendingLocalForLaterPush() {
        val local = record(updatedAt = baseTime.plusSeconds(10))
        val remote = record(updatedAt = baseTime)

        val transition =
            applyPullPage(
                kind = AggregateKind.ROUTINES,
                currentWatermark = null,
                localById = mapOf(local.id to pending(local)),
                remoteRecords = listOf(remote),
            )

        assertThat(transition.effects).containsExactly(
            SyncEffect.AdvanceWatermark(kind = AggregateKind.ROUTINES, watermark = remote.version.updatedAt),
        )
    }

    @Test
    fun pullEqualVersionMarksPendingLocalSynced() {
        val local = record()
        val remote = record(data = """{"name":"Different but equal version"}""")

        val transition =
            applyPullPage(
                kind = AggregateKind.ROUTINES,
                currentWatermark = null,
                localById = mapOf(local.id to pending(local)),
                remoteRecords = listOf(remote),
            )

        assertThat(transition.effects)
            .containsExactly(
                SyncEffect.MarkSynced(kind = local.kind, id = local.id),
                SyncEffect.AdvanceWatermark(kind = AggregateKind.ROUTINES, watermark = baseTime),
            ).inOrder()
    }

    @Test
    fun pullEqualVersionOnSyncedLocalIsNoOpExceptWatermark() {
        val local = record()

        val transition =
            applyPullPage(
                kind = AggregateKind.ROUTINES,
                currentWatermark = null,
                localById = mapOf(local.id to synced(local)),
                remoteRecords = listOf(local),
            )

        assertThat(transition.effects).containsExactly(
            SyncEffect.AdvanceWatermark(kind = AggregateKind.ROUTINES, watermark = baseTime),
        )
    }

    @Test
    fun pullMergesRemoteTombstoneOverOlderLocalUpdate() {
        val local = record(updatedAt = baseTime)
        val tombstone = record(updatedAt = baseTime.plusSeconds(5), deletedAt = baseTime.plusSeconds(5))

        val transition =
            applyPullPage(
                kind = AggregateKind.ROUTINES,
                currentWatermark = null,
                localById = mapOf(local.id to synced(local)),
                remoteRecords = listOf(tombstone),
            )

        assertThat(transition.effects)
            .containsExactly(
                SyncEffect.OverwriteLocal(tombstone, markSynced = true),
                SyncEffect.AdvanceWatermark(kind = AggregateKind.ROUTINES, watermark = tombstone.version.updatedAt),
            ).inOrder()
    }

    @Test
    fun pullKeepsNewerLocalTombstoneOverOlderRemoteUpdate() {
        val tombstone = record(updatedAt = baseTime.plusSeconds(5), deletedAt = baseTime.plusSeconds(5))
        val remote = record(updatedAt = baseTime)

        val transition =
            applyPullPage(
                kind = AggregateKind.ROUTINES,
                currentWatermark = null,
                localById = mapOf(tombstone.id to pending(tombstone)),
                remoteRecords = listOf(remote),
            )

        assertThat(transition.effects).containsExactly(
            SyncEffect.AdvanceWatermark(kind = AggregateKind.ROUTINES, watermark = remote.version.updatedAt),
        )
    }

    @Test
    fun pullDoesNotMoveWatermarkBackwardsOnOverlap() {
        val remote = record(updatedAt = baseTime)
        val current = baseTime.plusSeconds(60)

        val transition =
            applyPullPage(
                kind = AggregateKind.ROUTINES,
                currentWatermark = current,
                localById = mapOf(remote.id to synced(remote)),
                remoteRecords = listOf(remote),
            )

        assertThat(transition.watermark).isEqualTo(current)
        assertThat(transition.effects).isEmpty()
    }

    @Test
    fun pullEmptyPageKeepsWatermarkUnchanged() {
        val transition =
            applyPullPage(
                kind = AggregateKind.SESSIONS,
                currentWatermark = baseTime,
                localById = emptyMap(),
                remoteRecords = emptyList(),
            )

        assertThat(transition.watermark).isEqualTo(baseTime)
        assertThat(transition.effects).isEmpty()
    }

    @Test
    fun pullRetryAfterApplyingTransitionConvergesWithNoDuplicateEffects() {
        val local = record()
        val remote = record(updatedAt = baseTime.plusSeconds(5), deviceId = "device-b")
        val locals = mapOf(local.id to pending(local))

        val first = applyPullPage(AggregateKind.ROUTINES, null, locals, listOf(remote))
        val retryLocals = mapOf(remote.id to LocalRecord(remote, LocalSyncState.SYNCED))
        val second =
            applyPullPage(
                kind = AggregateKind.ROUTINES,
                currentWatermark = first.watermark,
                localById = retryLocals,
                remoteRecords = listOf(remote),
            )

        assertThat(first.effects)
            .containsExactly(
                SyncEffect.OverwriteLocal(remote, markSynced = true),
                SyncEffect.AdvanceWatermark(kind = AggregateKind.ROUTINES, watermark = remote.version.updatedAt),
            ).inOrder()
        assertThat(second.effects).isEmpty()
        assertThat(second.watermark).isEqualTo(first.watermark)
    }

    @Test
    fun pullEmptyPageWithNullWatermarkKeepsNull() {
        val transition =
            applyPullPage(
                kind = AggregateKind.SESSIONS,
                currentWatermark = null,
                localById = emptyMap(),
                remoteRecords = emptyList(),
            )

        assertThat(transition.watermark).isNull()
        assertThat(transition.effects).isEmpty()
    }

    @Test
    fun pullAdvancesWatermarkPastExistingWatermark() {
        val remote = record(updatedAt = baseTime.plusSeconds(120))
        val current = baseTime.plusSeconds(60)

        val transition =
            applyPullPage(
                kind = AggregateKind.ROUTINES,
                currentWatermark = current,
                localById = mapOf(remote.id to synced(remote)),
                remoteRecords = listOf(remote),
            )

        assertThat(transition.watermark).isEqualTo(remote.version.updatedAt)
        assertThat(transition.effects).containsExactly(
            SyncEffect.AdvanceWatermark(kind = AggregateKind.ROUTINES, watermark = remote.version.updatedAt),
        )
    }

    @Test
    fun planPullRecordInsertsUnknownRemoteRow() {
        val remote = record(updatedAt = baseTime.plusSeconds(5))

        assertThat(planPullRecord(null, remote)).isEqualTo(SyncEffect.InsertLocal(remote))
    }

    @Test
    fun planPullRecordKeepsNewerLocalWithoutEffect() {
        val local = pending(record(updatedAt = baseTime.plusSeconds(10)))
        val remote = record(updatedAt = baseTime)

        assertThat(planPullRecord(local, remote)).isNull()
    }

    @Test
    fun planPullRecordOverwritesOlderLocalWithRemote() {
        val local = pending(record(updatedAt = baseTime))
        val remote = record(updatedAt = baseTime.plusSeconds(10), deviceId = "device-b")

        assertThat(planPullRecord(local, remote))
            .isEqualTo(SyncEffect.OverwriteLocal(remote, markSynced = true))
    }

    @Test
    fun planPullRecordMarksEqualVersionPendingLocalSynced() {
        val local = pending(record())

        assertThat(planPullRecord(local, record()))
            .isEqualTo(SyncEffect.MarkSynced(kind = local.record.kind, id = local.record.id))
    }

    @Test
    fun planPullRecordLeavesEqualVersionSyncedLocalUnchanged() {
        assertThat(planPullRecord(synced(record()), record())).isNull()
    }

    @Test
    fun planPullEmitsPullForEachKindWithItsWatermark() {
        val watermarks = SyncWatermarks(mapOf(AggregateKind.ROUTINES to baseTime))

        assertThat(planPull(watermarks))
            .containsExactly(
                SyncEffect.Pull(kind = AggregateKind.CUSTOM_EXERCISES, since = null),
                SyncEffect.Pull(kind = AggregateKind.ROUTINES, since = baseTime),
                SyncEffect.Pull(kind = AggregateKind.SESSIONS, since = null),
            ).inOrder()
        assertThat(planPull(watermarks, listOf(AggregateKind.SESSIONS))).containsExactly(
            SyncEffect.Pull(kind = AggregateKind.SESSIONS, since = null),
        )
    }

    @Test
    fun watermarksExposeSincePerKind() {
        val watermarks = SyncWatermarks(mapOf(AggregateKind.ROUTINES to baseTime))

        assertThat(SyncWatermarks().since(AggregateKind.ROUTINES)).isNull()
        assertThat(watermarks.since(AggregateKind.ROUTINES)).isEqualTo(baseTime)
        assertThat(watermarks.since(AggregateKind.SESSIONS)).isNull()
        assertThat(watermarks.withAdvanced(AggregateKind.ROUTINES, baseTime.plusSeconds(1)))
            .isEqualTo(SyncWatermarks(mapOf(AggregateKind.ROUTINES to baseTime.plusSeconds(1))))
        assertThat(watermarks.withAdvanced(AggregateKind.ROUTINES, baseTime.minusSeconds(1)))
            .isEqualTo(watermarks)
        assertThat(watermarks.withAdvanced(AggregateKind.SESSIONS, baseTime))
            .isEqualTo(
                SyncWatermarks(
                    mapOf(
                        AggregateKind.ROUTINES to baseTime,
                        AggregateKind.SESSIONS to baseTime,
                    ),
                ),
            )
    }
}
