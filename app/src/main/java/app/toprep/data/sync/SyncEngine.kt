package app.toprep.data.sync

import app.toprep.data.remote.RemoteError
import app.toprep.data.remote.RemoteResult
import app.toprep.data.remote.SyncRemoteDataSource
import app.toprep.data.settings.SettingsRepository
import app.toprep.domain.sync.AggregateKind
import app.toprep.domain.sync.LocalRecord
import app.toprep.domain.sync.LocalSyncState
import app.toprep.domain.sync.PushResult
import app.toprep.domain.sync.SyncEffect
import app.toprep.domain.sync.SyncRecord
import app.toprep.domain.sync.SyncWatermarks
import app.toprep.domain.sync.applyPullPage
import app.toprep.domain.sync.applyPushResult
import app.toprep.domain.sync.planPull
import app.toprep.domain.sync.planPush
import kotlinx.coroutines.CancellationException

sealed interface SyncResult {
    data object Success : SyncResult

    data class Failure(
        val error: SyncError,
    ) : SyncResult
}

sealed interface SyncError {
    data class Remote(
        val error: RemoteError,
    ) : SyncError

    data class Local(
        val cause: Throwable,
    ) : SyncError

    data class PushNotConverged(
        val kind: AggregateKind,
        val id: String,
    ) : SyncError
}

/**
 * Thin adapter around the pure `:domain/sync` state machine.
 *
 * Push plans [planPush] from local Room rows and feeds each RPC response through
 * [applyPushResult]. Pull plans [planPull] from persisted watermarks and feeds each remote page
 * through [applyPullPage]. Every returned effect is executed here or by [SyncEffectApplier], so
 * merge, retry, and watermark decisions stay in `:domain/sync`.
 */
class SyncEngine(
    private val localStore: SyncLocalStore,
    private val remote: SyncRemoteDataSource,
    private val settingsRepository: SettingsRepository,
    userIdProvider: suspend () -> String,
) {
    private val effectApplier =
        SyncEffectApplier(
            localStore = localStore,
            settingsRepository = settingsRepository,
            userIdProvider = userIdProvider,
        )

    suspend fun sync(): SyncResult {
        val pushResult = pushPending()
        if (pushResult is SyncResult.Failure) return pushResult
        return pull()
    }

    suspend fun pushPending(): SyncResult {
        val localRecords =
            try {
                localStore.allLocalRecords()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                return SyncResult.Failure(SyncError.Local(failure))
            }
        return runEffects(planPush(localRecords))
    }

    suspend fun pull(): SyncResult {
        val watermarks =
            try {
                SyncWatermarks(settingsRepository.watermarks())
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                return SyncResult.Failure(SyncError.Local(failure))
            }
        return runEffects(planPull(watermarks))
    }

    private suspend fun runEffects(initialEffects: List<SyncEffect>): SyncResult {
        val pending = ArrayDeque<SyncEffect>()
        initialEffects.forEach { effect -> pending.addLast(effect) }
        val pushAttempts = mutableMapOf<Pair<AggregateKind, String>, Int>()
        while (pending.isNotEmpty()) {
            val effect = pending.removeFirst()
            val execution =
                when (effect) {
                    is SyncEffect.Push -> {
                        val key = effect.record.kind to effect.record.id
                        val attempt = (pushAttempts[key] ?: 0) + 1
                        if (attempt > MAX_PUSH_ATTEMPTS) {
                            EffectExecution.Failed(
                                SyncResult.Failure(
                                    SyncError.PushNotConverged(effect.record.kind, effect.record.id),
                                ),
                            )
                        } else {
                            pushAttempts[key] = attempt
                            executePush(effect.record)
                        }
                    }

                    is SyncEffect.Pull -> {
                        executePull(effect)
                    }

                    is SyncEffect.MarkSynced -> {
                        applyLocal { effectApplier.applyMarkSynced(effect) }
                    }

                    is SyncEffect.OverwriteLocal -> {
                        applyLocal { effectApplier.applyOverwriteLocal(effect) }
                    }

                    is SyncEffect.InsertLocal -> {
                        applyLocal { effectApplier.applyInsertLocal(effect) }
                    }

                    is SyncEffect.AdvanceWatermark -> {
                        applyLocal { effectApplier.applyAdvanceWatermark(effect) }
                    }
                }
            when (execution) {
                is EffectExecution.FollowUps -> {
                    execution.effects.asReversed().forEach { followUp -> pending.addFirst(followUp) }
                }

                is EffectExecution.Failed -> {
                    return execution.result
                }
            }
        }
        return SyncResult.Success
    }

    private suspend fun executePush(record: SyncRecord): EffectExecution {
        val canonical =
            when (val result = remote.push(record)) {
                is RemoteResult.Failure -> {
                    return EffectExecution.Failed(
                        SyncResult.Failure(SyncError.Remote(result.error)),
                    )
                }

                is RemoteResult.Success -> {
                    result.value
                }
            }
        if (canonical.id != record.id || canonical.kind != record.kind) {
            return EffectExecution.Failed(
                SyncResult.Failure(SyncError.Remote(RemoteError.MalformedResponse())),
            )
        }
        val pushResult =
            if (canonical.version == record.version) {
                PushResult.Accepted(canonical)
            } else {
                PushResult.Rejected(canonical)
            }
        // planPush only emits PENDING rows, and a retry keeps that state, so the snapshot matches.
        val transition = applyPushResult(LocalRecord(record, LocalSyncState.PENDING), pushResult)
        return EffectExecution.FollowUps(transition.effects)
    }

    private suspend fun executePull(effect: SyncEffect.Pull): EffectExecution {
        val remoteRecords =
            when (val result = remote.pull(effect.kind, effect.since)) {
                is RemoteResult.Failure -> {
                    return EffectExecution.Failed(
                        SyncResult.Failure(SyncError.Remote(result.error)),
                    )
                }

                is RemoteResult.Success -> {
                    result.value
                }
            }
        if (remoteRecords.any { record -> record.kind != effect.kind }) {
            return EffectExecution.Failed(
                SyncResult.Failure(SyncError.Remote(RemoteError.MalformedResponse())),
            )
        }
        val localById = mutableMapOf<String, LocalRecord>()
        try {
            remoteRecords.forEach { record ->
                localStore.localRecord(effect.kind, record.id)?.let { local -> localById[record.id] = local }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            return EffectExecution.Failed(SyncResult.Failure(SyncError.Local(failure)))
        }
        val transition =
            applyPullPage(
                kind = effect.kind,
                currentWatermark = effect.since,
                localById = localById,
                remoteRecords = remoteRecords,
            )
        return EffectExecution.FollowUps(transition.effects)
    }

    private suspend fun applyLocal(block: suspend () -> Unit): EffectExecution = try {
        block()
        EffectExecution.FollowUps(emptyList())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (failure: Exception) {
        EffectExecution.Failed(SyncResult.Failure(SyncError.Local(failure)))
    }

    private sealed interface EffectExecution {
        data class FollowUps(
            val effects: List<SyncEffect>,
        ) : EffectExecution

        data class Failed(
            val result: SyncResult.Failure,
        ) : EffectExecution
    }

    private companion object {
        const val MAX_PUSH_ATTEMPTS = 3
    }
}
