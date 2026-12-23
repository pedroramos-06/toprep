package app.toprep.domain.sync

import java.time.Instant

enum class LocalSyncState {
    PENDING,
    SYNCED,
}

data class LocalRecord(
    val record: SyncRecord,
    val state: LocalSyncState,
)

data class SyncWatermarks(
    private val byKind: Map<AggregateKind, Instant> = emptyMap(),
) {
    fun since(kind: AggregateKind): Instant? = byKind[kind]

    fun withAdvanced(
        kind: AggregateKind,
        candidate: Instant,
    ): SyncWatermarks {
        val current = byKind[kind]
        return if (current == null || candidate > current) {
            SyncWatermarks(byKind + (kind to candidate))
        } else {
            this
        }
    }
}

sealed interface PushResult {
    val canonical: SyncRecord

    data class Accepted(
        override val canonical: SyncRecord,
    ) : PushResult

    data class Rejected(
        override val canonical: SyncRecord,
    ) : PushResult
}

sealed interface SyncEffect {
    data class Push(
        val record: SyncRecord,
    ) : SyncEffect

    data class Pull(
        val kind: AggregateKind,
        val since: Instant?,
    ) : SyncEffect

    data class MarkSynced(
        val kind: AggregateKind,
        val id: String,
    ) : SyncEffect

    data class OverwriteLocal(
        val record: SyncRecord,
        val markSynced: Boolean,
    ) : SyncEffect

    data class InsertLocal(
        val record: SyncRecord,
    ) : SyncEffect

    data class AdvanceWatermark(
        val kind: AggregateKind,
        val watermark: Instant,
    ) : SyncEffect
}

data class SyncTransition(
    val localState: LocalSyncState,
    val effects: List<SyncEffect>,
)

data class PullTransition(
    val watermark: Instant?,
    val effects: List<SyncEffect>,
)
