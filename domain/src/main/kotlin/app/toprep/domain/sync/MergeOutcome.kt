package app.toprep.domain.sync

sealed interface MergeOutcome {
    data object KeepLocal : MergeOutcome

    data class TakeRemote(
        val remote: SyncRecord,
    ) : MergeOutcome

    data object NoOp : MergeOutcome
}

fun resolveMerge(
    local: SyncRecord,
    remote: SyncRecord,
): MergeOutcome = when (local.version.compareTo(remote.version)) {
    1 -> MergeOutcome.KeepLocal
    -1 -> MergeOutcome.TakeRemote(remote)
    else -> MergeOutcome.NoOp
}
