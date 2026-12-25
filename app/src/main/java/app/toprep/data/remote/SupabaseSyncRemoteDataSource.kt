package app.toprep.data.remote

import app.toprep.domain.sync.AggregateKind
import app.toprep.domain.sync.RecordVersion
import app.toprep.domain.sync.SyncRecord
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

/**
 * Supabase-backed [SyncRemoteDataSource].
 *
 * Pushes call `public.sync_apply`; pulls select the owner-scoped aggregate table since the
 * watermark in ordered pages so a PostgREST row cap cannot skip rows and advance the watermark
 * past missing data. Direct table writes are never issued. Every failure is returned as a
 * [RemoteResult] failure without exposing response bodies or tokens.
 */
class SupabaseSyncRemoteDataSource(
    private val clientProvider: SupabaseClientProvider,
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val pageSize: Int = DEFAULT_PAGE_SIZE,
) : SyncRemoteDataSource {
    init {
        require(pageSize > 0) { "pageSize must be positive" }
    }

    override suspend fun push(record: SyncRecord): RemoteResult<SyncRecord> {
        val client =
            when (val resolved = resolveClient()) {
                is RemoteResult.Failure -> return resolved
                is RemoteResult.Success -> resolved.value
            }
        if (record.id.isBlank() || record.version.deviceId.isBlank() || record.schemaVersion <= 0) {
            return RemoteResult.Failure(RemoteError.InvalidPayload)
        }
        val payload =
            runCatching { json.parseToJsonElement(record.data) }.getOrElse {
                return RemoteResult.Failure(RemoteError.InvalidPayload)
            }
        return runRemote {
            val parameters =
                buildJsonObject {
                    put("p_kind", record.kind.wireName)
                    put("p_id", record.id)
                    put("p_data", payload)
                    put("p_schema_version", record.schemaVersion)
                    put(
                        "p_updated_at",
                        record.version.updatedAt
                            .truncateToMillis()
                            .toString(),
                    )
                    put(
                        "p_deleted_at",
                        record.deletedAt?.let { JsonPrimitive(it.truncateToMillis().toString()) } ?: JsonNull,
                    )
                    put("p_updated_by", record.version.deviceId)
                }
            // sync_apply is the only write path; it enforces ownership and LWW server-side.
            val rows = client.postgrest.rpc("sync_apply", parameters).decodeList<RemoteRow>()
            if (rows.size != 1) {
                throw MalformedResponseException()
            }
            rows.single().toSyncRecord(record.kind)
        }
    }

    override suspend fun pull(
        kind: AggregateKind,
        since: Instant?,
    ): RemoteResult<List<SyncRecord>> {
        val client =
            when (val resolved = resolveClient()) {
                is RemoteResult.Failure -> return resolved
                is RemoteResult.Success -> resolved.value
            }
        return runRemote {
            val records = mutableListOf<SyncRecord>()
            var offset = 0L
            while (true) {
                // RLS restricts this select to the authenticated user's own rows. Ordering by
                // updated_at then id keeps pages deterministic across the row cap.
                val page =
                    client.postgrest
                        .from(kind.wireName)
                        .select(Columns.raw(COLUMNS)) {
                            filter {
                                if (since != null) {
                                    gte("updated_at", since.toString())
                                }
                            }
                            order("updated_at", Order.ASCENDING)
                            order("id", Order.ASCENDING)
                            range(offset, offset + pageSize - 1L)
                        }.decodeList<RemoteRow>()
                        .map { row -> row.toSyncRecord(kind) }
                if (page.isEmpty()) {
                    break
                }
                records += page
                offset += page.size.toLong()
            }
            records
        }
    }

    private fun resolveClient(): RemoteResult<SupabaseClient> = when (val state = clientProvider.client()) {
        is SupabaseClientState.Ready -> {
            RemoteResult.Success(state.client)
        }

        is SupabaseClientState.NotConfigured -> {
            RemoteResult.Failure(
                RemoteError.NotConfigured(state.errors.map { it.toRemoteConfigError() }),
            )
        }
    }

    private suspend fun <T> runRemote(block: suspend () -> T): RemoteResult<T> = try {
        RemoteResult.Success(block())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (failure: RestException) {
        RemoteResult.Failure(
            if (failure.statusCode == 401 || failure.statusCode == 403) {
                RemoteError.Unauthorized(failure.statusCode)
            } else {
                RemoteError.HttpFailure(failure.statusCode)
            },
        )
    } catch (failure: MalformedResponseException) {
        RemoteResult.Failure(RemoteError.MalformedResponse())
    } catch (failure: SerializationException) {
        RemoteResult.Failure(RemoteError.MalformedResponse(failure))
    } catch (failure: DateTimeParseException) {
        RemoteResult.Failure(RemoteError.MalformedResponse(failure))
    } catch (failure: Exception) {
        RemoteResult.Failure(RemoteError.NetworkFailure(failure))
    }

    private fun RemoteRow.toSyncRecord(kind: AggregateKind): SyncRecord {
        if (id.isBlank() || userId.isBlank() || updatedBy.isBlank()) {
            throw MalformedResponseException()
        }
        return SyncRecord(
            id = id,
            kind = kind,
            data = data.toString(),
            schemaVersion = schemaVersion,
            version =
                RecordVersion(
                    updatedAt = parseInstant(updatedAt),
                    deviceId = updatedBy,
                ),
            deletedAt = deletedAt?.let(::parseInstant),
        )
    }

    private fun Instant.truncateToMillis(): Instant = Instant.ofEpochMilli(toEpochMilli())

    private fun parseInstant(value: String): Instant {
        val parsed = OffsetDateTime.parse(value).toInstant()
        return Instant.ofEpochMilli(parsed.toEpochMilli())
    }

    private fun SupabaseConfigError.toRemoteConfigError(): RemoteConfigError = when (this) {
        SupabaseConfigError.MissingUrl -> RemoteConfigError.MissingUrl
        SupabaseConfigError.MissingPublishableKey -> RemoteConfigError.MissingPublishableKey
        SupabaseConfigError.InvalidUrl -> RemoteConfigError.InvalidUrl
        SupabaseConfigError.ServiceRoleKeyNotAllowed -> RemoteConfigError.ServiceRoleKeyNotAllowed
    }

    private class MalformedResponseException : Exception()

    @Serializable
    private data class RemoteRow(
        val id: String,
        @SerialName("user_id") val userId: String,
        val data: JsonElement,
        @SerialName("schema_version") val schemaVersion: Int,
        @SerialName("updated_at") val updatedAt: String,
        @SerialName("deleted_at") val deletedAt: String? = null,
        @SerialName("updated_by") val updatedBy: String,
    )

    private companion object {
        const val COLUMNS = "id,user_id,data,schema_version,updated_at,deleted_at,updated_by"
        const val DEFAULT_PAGE_SIZE = 1000
    }
}
