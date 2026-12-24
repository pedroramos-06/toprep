package app.toprep.data.sync

import app.toprep.data.settings.SettingsRepository
import app.toprep.domain.sync.LocalSyncState
import app.toprep.domain.sync.SyncEffect

/**
 * Persists the local side of the pure sync state machine's effects.
 *
 * Network effects ([SyncEffect.Push] and [SyncEffect.Pull]) are executed by [SyncEngine] so the
 * remote response can be fed back through the state machine; this applier only writes decided local
 * state and watermarks.
 */
class SyncEffectApplier(
    private val localStore: SyncLocalStore,
    private val settingsRepository: SettingsRepository,
    private val userIdProvider: suspend () -> String,
) {
    suspend fun applyMarkSynced(effect: SyncEffect.MarkSynced) {
        localStore.markSynced(effect.kind, effect.id)
    }

    suspend fun applyOverwriteLocal(effect: SyncEffect.OverwriteLocal) {
        localStore.save(
            record = effect.record,
            userId = userIdProvider(),
            state = if (effect.markSynced) LocalSyncState.SYNCED else LocalSyncState.PENDING,
        )
    }

    suspend fun applyInsertLocal(effect: SyncEffect.InsertLocal) {
        localStore.save(
            record = effect.record,
            userId = userIdProvider(),
            state = LocalSyncState.SYNCED,
        )
    }

    suspend fun applyAdvanceWatermark(effect: SyncEffect.AdvanceWatermark) {
        settingsRepository.setWatermark(effect.kind, effect.watermark)
    }
}
