package app.toprep.domain.sync

import java.time.Instant

fun planPush(rows: List<LocalRecord>): List<SyncEffect> = rows
    .asSequence()
    .filter { it.state == LocalSyncState.PENDING }
    .sortedWith(compareBy({ it.record.kind.ordinal }, { it.record.id }))
    .map { SyncEffect.Push(it.record) }
    .toList()

fun planPull(
    watermarks: SyncWatermarks,
    kinds: List<AggregateKind> = AggregateKind.entries,
): List<SyncEffect> = kinds.sortedBy { it.ordinal }.map { kind ->
    SyncEffect.Pull(kind = kind, since = watermarks.since(kind))
}

fun applyPushResult(
    local: LocalRecord,
    result: PushResult,
): SyncTransition {
    if (local.state == LocalSyncState.SYNCED) {
        return SyncTransition(localState = LocalSyncState.SYNCED, effects = emptyList())
    }
    return when (val merge = resolveMerge(local.record, result.canonical)) {
        MergeOutcome.NoOp -> {
            SyncTransition(
                localState = LocalSyncState.SYNCED,
                effects = listOf(SyncEffect.MarkSynced(kind = local.record.kind, id = local.record.id)),
            )
        }

        is MergeOutcome.TakeRemote -> {
            SyncTransition(
                localState = LocalSyncState.SYNCED,
                effects = listOf(SyncEffect.OverwriteLocal(merge.remote, markSynced = true)),
            )
        }

        MergeOutcome.KeepLocal -> {
            SyncTransition(
                localState = LocalSyncState.PENDING,
                effects = listOf(SyncEffect.Push(local.record)),
            )
        }
    }
}

fun applyPullPage(
    kind: AggregateKind,
    currentWatermark: Instant?,
    localById: Map<String, LocalRecord>,
    remoteRecords: List<SyncRecord>,
): PullTransition {
    val effects = mutableListOf<SyncEffect>()
    remoteRecords.sortedBy { it.id }.forEach { remote ->
        planPullRecord(localById[remote.id], remote)?.let(effects::add)
    }
    val currentWatermarks =
        if (currentWatermark == null) {
            SyncWatermarks()
        } else {
            SyncWatermarks(mapOf(kind to currentWatermark))
        }
    val maxRemote = remoteRecords.maxOfOrNull { it.version.updatedAt }
    val watermarks = maxRemote?.let { currentWatermarks.withAdvanced(kind, it) } ?: currentWatermarks
    val watermark = watermarks.since(kind)
    if (watermark != null && watermark != currentWatermark) {
        effects += SyncEffect.AdvanceWatermark(kind = kind, watermark = watermark)
    }
    return PullTransition(watermark = watermark, effects = effects)
}

/**
 * Plans the local effect for a single remote row during pull. Returns `null` when no local write
 * is needed: the local row is already in sync with the remote row, or its version is newer
 * (including a pending local edit).
 */
fun planPullRecord(
    local: LocalRecord?,
    remote: SyncRecord,
): SyncEffect? {
    if (local == null) return SyncEffect.InsertLocal(remote)
    return when (resolveMerge(local.record, remote)) {
        MergeOutcome.KeepLocal -> {
            null
        }

        is MergeOutcome.TakeRemote -> {
            SyncEffect.OverwriteLocal(remote, markSynced = true)
        }

        MergeOutcome.NoOp -> {
            if (local.state == LocalSyncState.PENDING) {
                SyncEffect.MarkSynced(kind = local.record.kind, id = local.record.id)
            } else {
                null
            }
        }
    }
}
