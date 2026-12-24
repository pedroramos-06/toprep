package app.toprep.data.sync

import app.toprep.data.settings.SettingsRepository
import app.toprep.domain.sync.LocalRecord
import app.toprep.domain.sync.LocalSyncState
import app.toprep.domain.sync.PushResult
import app.toprep.domain.sync.SyncEffect
import app.toprep.domain.sync.SyncRecord
import app.toprep.domain.sync.applyPushResult
import app.toprep.domain.sync.planPullRecord

/**
 * Turns pure state-machine decisions into [LocalMutation]s for [SyncLocalStore.mutate], and
 * persists watermarks.
 *
 * Decisions take the current local row and the already-resolved `userId` and re-run
 * [applyPushResult] / [planPullRecord] inside the store transaction, so a local write racing with
 * remote I/O is re-merged instead of being clobbered by a stale snapshot. The user id is passed in
 * non-suspendingly so no auth lookup runs while a Room transaction is open.
 */
class SyncEffectApplier(
    private val settingsRepository: SettingsRepository,
) {
    fun decidePush(
        current: LocalRecord?,
        result: PushResult,
        userId: String,
    ): LocalMutation {
        if (current == null) return LocalMutation.None
        val transition = applyPushResult(current, result)
        return when (val effect = transition.effects.singleOrNull()) {
            null -> LocalMutation.None
            is SyncEffect.MarkSynced -> LocalMutation.MarkSynced
            is SyncEffect.OverwriteLocal -> overwriteMutation(effect, userId)
            is SyncEffect.Push -> LocalMutation.PushAgain(effect.record)
            else -> error("Unexpected push effect: $effect")
        }
    }

    fun decidePullRecord(
        current: LocalRecord?,
        remote: SyncRecord,
        userId: String,
    ): LocalMutation = when (val effect = planPullRecord(current, remote)) {
        null -> {
            LocalMutation.None
        }

        is SyncEffect.MarkSynced -> {
            LocalMutation.MarkSynced
        }

        is SyncEffect.OverwriteLocal -> {
            overwriteMutation(effect, userId)
        }

        is SyncEffect.InsertLocal -> {
            LocalMutation.Save(
                record = effect.record,
                userId = userId,
                state = LocalSyncState.SYNCED,
            )
        }

        else -> {
            error("Unexpected pull effect: $effect")
        }
    }

    suspend fun applyAdvanceWatermark(effect: SyncEffect.AdvanceWatermark) {
        settingsRepository.setWatermark(effect.kind, effect.watermark)
    }

    private fun overwriteMutation(
        effect: SyncEffect.OverwriteLocal,
        userId: String,
    ): LocalMutation.Save = LocalMutation.Save(
        record = effect.record,
        userId = userId,
        state = if (effect.markSynced) LocalSyncState.SYNCED else LocalSyncState.PENDING,
    )
}
