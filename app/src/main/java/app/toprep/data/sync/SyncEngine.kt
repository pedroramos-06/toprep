package app.toprep.data.sync

import app.toprep.data.remote.RemoteError
import app.toprep.data.remote.RemoteResult
import app.toprep.data.remote.SyncRemoteDataSource
import app.toprep.data.settings.SettingsRepository
import app.toprep.domain.sync.AggregateKind
import app.toprep.domain.sync.LocalRecord
import app.toprep.domain.sync.PushResult
import app.toprep.domain.sync.SyncEffect
import app.toprep.domain.sync.SyncRecord
import app.toprep.domain.sync.SyncWatermarks
import app.toprep.domain.sync.applyPullPage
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
 * Push plans [planPush] from local Room rows and feeds each RPC response through `applyPushResult`
 * against the current row inside a local transaction. Pull plans [planPull] from persisted
 * watermarks, loads local rows in one batched query per kind, and re-runs [applyPullPage] against
 * the current row before each local write. Merge, retry, and watermark decisions stay in
 * `:domain/sync`; persistence and remote I/O happen here.
 *
 * The caller resolves the signed-in `userId` once before invoking a sync operation; every local
 * mutation receives it as a plain parameter so no auth lookup runs inside a Room transaction.
 */
class SyncEngine(
    private val localStore: SyncLocalStore,
    private val remote: SyncRemoteDataSource,
    private val settingsRepository: SettingsRepository,
) {
    private val effectApplier = SyncEffectApplier(settingsRepository = settingsRepository)

    suspend fun sync(userId: String): SyncResult {
        val pushResult = pushPending(userId)
        if (pushResult is SyncResult.Failure) return pushResult
        return pull(userId)
    }

    suspend fun pushPending(userId: String): SyncResult {
        val localRecords =
            try {
                localStore.allLocalRecords()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                return SyncResult.Failure(SyncError.Local(failure))
            }
        return runEffects(planPush(localRecords), userId)
    }

    suspend fun pull(userId: String): SyncResult {
        val watermarks =
            try {
                SyncWatermarks(settingsRepository.watermarks())
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                return SyncResult.Failure(SyncError.Local(failure))
            }
        return runEffects(planPull(watermarks), userId)
    }

    private suspend fun runEffects(
        initialEffects: List<SyncEffect>,
        userId: String,
    ): SyncResult {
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
                            executePush(effect.record, userId)
                        }
                    }

                    is SyncEffect.Pull -> {
                        executePull(effect, userId)
                    }

                    is SyncEffect.MarkSynced,
                    is SyncEffect.OverwriteLocal,
                    is SyncEffect.InsertLocal,
                    is SyncEffect.AdvanceWatermark,
                    -> {
                        EffectExecution.Failed(
                            SyncResult.Failure(
                                SyncError.Local(IllegalStateException("Unexpected plan effect: $effect")),
                            ),
                        )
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

    private suspend fun executePush(
        record: SyncRecord,
        userId: String,
    ): EffectExecution {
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
        // The pure state machine compares canonical and local versions itself; the adapter does
        // not decide accepted vs rejected.
        val pushResult = PushResult.Accepted(canonical)
        val mutation =
            try {
                localStore.mutate(record.kind, record.id) { current ->
                    effectApplier.decidePush(current, pushResult, userId)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                return EffectExecution.Failed(SyncResult.Failure(SyncError.Local(failure)))
            }
        return when (mutation) {
            is LocalMutation.PushAgain -> {
                EffectExecution.FollowUps(listOf(SyncEffect.Push(mutation.record)))
            }

            LocalMutation.MarkSynced, LocalMutation.None, is LocalMutation.Save -> {
                EffectExecution.FollowUps(emptyList())
            }
        }
    }

    private suspend fun executePull(
        effect: SyncEffect.Pull,
        userId: String,
    ): EffectExecution {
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
        val localById =
            if (remoteRecords.isEmpty()) {
                emptyMap()
            } else {
                try {
                    localStore.localRecords(effect.kind, remoteRecords.map { record -> record.id }.toSet())
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (failure: Exception) {
                    return EffectExecution.Failed(SyncResult.Failure(SyncError.Local(failure)))
                }
            }
        val transition =
            applyPullPage(
                kind = effect.kind,
                currentWatermark = effect.since,
                localById = localById,
                remoteRecords = remoteRecords,
            )
        val remoteById = remoteRecords.associateBy { record -> record.id }
        val followUps = mutableListOf<SyncEffect>()
        for (transitionEffect in transition.effects) {
            val failure =
                when (transitionEffect) {
                    is SyncEffect.MarkSynced -> {
                        writePullRecord(effect.kind, transitionEffect.id, remoteById, userId)
                    }

                    is SyncEffect.OverwriteLocal -> {
                        writePullRecord(effect.kind, transitionEffect.record.id, remoteById, userId)
                    }

                    is SyncEffect.InsertLocal -> {
                        writePullRecord(effect.kind, transitionEffect.record.id, remoteById, userId)
                    }

                    is SyncEffect.AdvanceWatermark -> {
                        applyWatermark(transitionEffect)
                    }

                    is SyncEffect.Push, is SyncEffect.Pull -> {
                        followUps += transitionEffect
                        null
                    }
                }
            if (failure != null) return EffectExecution.Failed(failure)
        }
        return EffectExecution.FollowUps(followUps)
    }

    private suspend fun writePullRecord(
        kind: AggregateKind,
        id: String,
        remoteById: Map<String, SyncRecord>,
        userId: String,
    ): SyncResult.Failure? {
        val remote = remoteById.getValue(id)
        return try {
            localStore.mutate(kind, id) { current ->
                effectApplier.decidePullRecord(current, remote, userId)
            }
            null
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            SyncResult.Failure(SyncError.Local(failure))
        }
    }

    private suspend fun applyWatermark(effect: SyncEffect.AdvanceWatermark): SyncResult.Failure? = try {
        effectApplier.applyAdvanceWatermark(effect)
        null
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (failure: Exception) {
        SyncResult.Failure(SyncError.Local(failure))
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
