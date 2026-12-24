package app.toprep.data.sync

import app.toprep.data.settings.SettingsRepository
import app.toprep.domain.sync.AggregateKind
import app.toprep.domain.sync.LocalRecord
import app.toprep.domain.sync.LocalSyncState
import app.toprep.domain.sync.PushResult
import app.toprep.domain.sync.SyncEffect
import app.toprep.domain.sync.SyncRecord
import app.toprep.domain.sync.applyPullPage
import app.toprep.domain.sync.applyPushResult

/**
 * Turns pure state-machine decisions into [LocalMutation]s for [SyncLocalStore.mutate], and
 * persists watermarks.
 *
 * Decisions take the current local row and re-run [applyPushResult] / [applyPullPage] inside the
 * store transaction, so a local write racing with remote I/O is re-merged instead of being
 * clobbered by a stale snapshot.
 */
class SyncEffectApplier(
    private val settingsRepository: SettingsRepository,
    private val userIdProvider: suspend () -> String,
) {
    suspend fun decidePush(
        current: LocalRecord?,
        result: PushResult,
    ): LocalMutation {
        if (current == null) return LocalMutation.None
        val transition = applyPushResult(current, result)
        return when (val effect = transition.effects.singleOrNull()) {
            null -> LocalMutation.None
            is SyncEffect.MarkSynced -> LocalMutation.MarkSynced
            is SyncEffect.OverwriteLocal -> overwriteMutation(effect)
            is SyncEffect.Push -> LocalMutation.PushAgain(effect.record)
            else -> error("Unexpected push effect: $effect")
        }
    }

    suspend fun decidePullRecord(
        kind: AggregateKind,
        current: LocalRecord?,
        remote: SyncRecord,
    ): LocalMutation {
        val transition =
            applyPullPage(
                kind = kind,
                currentWatermark = null,
                localById = current?.let { local -> mapOf(remote.id to local) } ?: emptyMap(),
                remoteRecords = listOf(remote),
            )
        val effect = transition.effects.firstOrNull { candidate -> candidate !is SyncEffect.AdvanceWatermark }
        return when (effect) {
            null -> {
                LocalMutation.None
            }

            is SyncEffect.MarkSynced -> {
                LocalMutation.MarkSynced
            }

            is SyncEffect.OverwriteLocal -> {
                overwriteMutation(effect)
            }

            is SyncEffect.InsertLocal -> {
                LocalMutation.Save(
                    record = effect.record,
                    userId = userIdProvider(),
                    state = LocalSyncState.SYNCED,
                )
            }

            else -> {
                error("Unexpected pull effect: $effect")
            }
        }
    }

    suspend fun applyAdvanceWatermark(effect: SyncEffect.AdvanceWatermark) {
        settingsRepository.setWatermark(effect.kind, effect.watermark)
    }

    private suspend fun overwriteMutation(effect: SyncEffect.OverwriteLocal): LocalMutation.Save = LocalMutation.Save(
        record = effect.record,
        userId = userIdProvider(),
        state = if (effect.markSynced) LocalSyncState.SYNCED else LocalSyncState.PENDING,
    )
}
