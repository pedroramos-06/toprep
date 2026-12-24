package app.toprep.testing

import app.toprep.data.local.TopRepDatabase
import app.toprep.domain.sync.AggregateKind
import app.toprep.domain.sync.LocalSyncState
import com.google.common.truth.Truth.assertWithMessage

internal suspend fun TopRepDatabase.rowsInState(
    kind: AggregateKind,
    state: LocalSyncState,
): List<String> = when (kind) {
    AggregateKind.CUSTOM_EXERCISES -> syncStateDao().customExercisesInState(state).map { it.id }
    AggregateKind.ROUTINES -> syncStateDao().routinesInState(state).map { it.id }
    AggregateKind.SESSIONS -> syncStateDao().sessionsInState(state).map { it.id }
}

internal suspend fun TopRepDatabase.assertNoStoredRows(kind: AggregateKind) {
    LocalSyncState.entries.forEach { state ->
        assertWithMessage("$kind rows in $state").that(rowsInState(kind, state)).isEmpty()
    }
}

internal suspend fun TopRepDatabase.assertStoredState(
    kind: AggregateKind,
    id: String,
    expected: LocalSyncState?,
) {
    val actual = LocalSyncState.entries.firstOrNull { state -> id in rowsInState(kind, state) }
    assertWithMessage("$kind/$id stored sync_state").that(actual).isEqualTo(expected)
}

internal suspend fun TopRepDatabase.assertStoredIds(
    kind: AggregateKind,
    state: LocalSyncState,
    vararg expectedIds: String,
) {
    assertWithMessage("$kind rows in $state").that(rowsInState(kind, state)).containsExactlyElementsIn(expectedIds)
}
