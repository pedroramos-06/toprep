package app.toprep.data.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import app.toprep.data.remote.RemoteResult
import app.toprep.data.remote.SyncRemoteDataSource
import app.toprep.domain.sync.AggregateKind
import app.toprep.domain.sync.LocalRecord
import app.toprep.domain.sync.LocalSyncState
import app.toprep.domain.sync.SyncRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant

internal class FakeSyncLocalStore : SyncLocalStore {
    val records: MutableMap<Pair<AggregateKind, String>, LocalRecord> = linkedMapOf()
    private val savedUserIds: MutableMap<Pair<AggregateKind, String>, String> = mutableMapOf()
    var saveCalls: Int = 0
    var markSyncedCalls: Int = 0
    var failNextSave: Throwable? = null
    var failNextMarkSynced: Throwable? = null
    var failAllLocalRecords: Throwable? = null
    var failLocalRecord: Throwable? = null

    fun seed(
        record: SyncRecord,
        state: LocalSyncState,
    ) {
        records[record.kind to record.id] = LocalRecord(record, state)
    }

    fun stored(
        kind: AggregateKind,
        id: String,
    ): LocalRecord? = records[kind to id]

    fun savedUserId(
        kind: AggregateKind,
        id: String,
    ): String? = savedUserIds[kind to id]

    override suspend fun allLocalRecords(): List<LocalRecord> {
        failAllLocalRecords?.let { failure -> throw failure }
        return records.values.toList()
    }

    override suspend fun localRecord(
        kind: AggregateKind,
        id: String,
    ): LocalRecord? {
        failLocalRecord?.let { failure -> throw failure }
        return records[kind to id]
    }

    override suspend fun save(
        record: SyncRecord,
        userId: String,
        state: LocalSyncState,
    ) {
        failNextSave?.let { failure ->
            failNextSave = null
            throw failure
        }
        saveCalls += 1
        val key = record.kind to record.id
        records[key] = LocalRecord(record, state)
        savedUserIds[key] = userId
    }

    override suspend fun markSynced(
        kind: AggregateKind,
        id: String,
    ) {
        failNextMarkSynced?.let { failure ->
            failNextMarkSynced = null
            throw failure
        }
        markSyncedCalls += 1
        val key = kind to id
        val existing = records[key] ?: return
        records[key] = existing.copy(state = LocalSyncState.SYNCED)
    }
}

internal class FakeSyncRemoteDataSource : SyncRemoteDataSource {
    val remoteRows: MutableMap<Pair<AggregateKind, String>, SyncRecord> = linkedMapOf()
    val pushCalls: MutableList<SyncRecord> = mutableListOf()
    val pullCalls: MutableList<Pair<AggregateKind, Instant?>> = mutableListOf()
    val events: MutableList<String> = mutableListOf()
    var pushOverride: ((SyncRecord) -> RemoteResult<SyncRecord>)? = null
    var pullOverride: ((AggregateKind, Instant?) -> RemoteResult<List<SyncRecord>>)? = null

    fun seedRemote(record: SyncRecord) {
        remoteRows[record.kind to record.id] = record
    }

    override suspend fun push(record: SyncRecord): RemoteResult<SyncRecord> {
        pushCalls += record
        events += "push:${record.kind.wireName}:${record.id}"
        pushOverride?.let { respond -> return respond(record) }
        val key = record.kind to record.id
        val existing = remoteRows[key]
        val canonical = if (existing == null || record.version > existing.version) record else existing
        remoteRows[key] = canonical
        return RemoteResult.Success(canonical)
    }

    override suspend fun pull(
        kind: AggregateKind,
        since: Instant?,
    ): RemoteResult<List<SyncRecord>> {
        pullCalls += kind to since
        events += "pull:${kind.wireName}"
        pullOverride?.let { respond -> return respond(kind, since) }
        val rows =
            remoteRows.values
                .filter { row -> row.kind == kind && (since == null || row.version.updatedAt >= since) }
                .sortedWith(compareBy({ it.version.updatedAt }, { it.id }))
        return RemoteResult.Success(rows)
    }
}

internal class FakePreferencesDataStore : DataStore<Preferences> {
    private val state = MutableStateFlow<Preferences>(emptyPreferences())
    private val mutex = Mutex()
    var readFailure: Throwable? = null

    override val data: Flow<Preferences> =
        flow {
            readFailure?.let { failure -> throw failure }
            emitAll(state)
        }

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = mutex.withLock {
        val updated = transform(state.value)
        state.value = updated
        updated
    }
}
