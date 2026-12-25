package app.toprep.data.remote

import app.toprep.domain.sync.AggregateKind
import app.toprep.domain.sync.RecordVersion
import app.toprep.domain.sync.SyncRecord
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.logging.LogLevel
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.serializer.KotlinXSerializer
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineCapability
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpProtocolVersion
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.content.OutgoingContent
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.InternalAPI
import io.ktor.utils.io.toByteArray
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Test
import java.io.IOException
import java.time.Instant
import kotlin.coroutines.CoroutineContext

class SupabaseSyncRemoteDataSourceTest {
    @Test
    fun pushCallsSyncApplyWithExactParametersAndDecodesCanonicalRow(): Unit = runBlocking {
        val (dataSource, engine) = dataSource { StubResponse(body = "[${rowJson()}]") }
        val record = syncRecord()

        val result = dataSource.push(record)

        assertThat(result).isEqualTo(RemoteResult.Success(record))
        val request = engine.requests.single()
        assertThat(request.method).isEqualTo(HttpMethod.Post)
        assertThat(request.url.encodedPath).isEqualTo("/rest/v1/rpc/sync_apply")
        assertThat(request.headers["apikey"]).isEqualTo(TEST_PUBLISHABLE_KEY)
        assertThat(request.contentType).contains("application/json")
        val body = Json.parseToJsonElement(request.body).jsonObject
        assertThat(body.keys)
            .isEqualTo(
                setOf(
                    "p_kind",
                    "p_id",
                    "p_data",
                    "p_schema_version",
                    "p_updated_at",
                    "p_deleted_at",
                    "p_updated_by",
                ),
            )
        assertThat(body.getValue("p_kind").jsonPrimitive.content).isEqualTo("routines")
        assertThat(body.getValue("p_id").jsonPrimitive.content).isEqualTo(RECORD_ID)
        assertThat(body.getValue("p_data")).isEqualTo(Json.parseToJsonElement(record.data))
        assertThat(body.getValue("p_schema_version").jsonPrimitive.int).isEqualTo(2)
        assertThat(body.getValue("p_updated_at").jsonPrimitive.content).isEqualTo("2026-12-23T10:00:00.123Z")
        assertThat(body.getValue("p_deleted_at")).isEqualTo(JsonNull)
        assertThat(body.getValue("p_updated_by").jsonPrimitive.content).isEqualTo("device-1")
    }

    @Test
    fun pushTruncatesSubMillisecondUpdatedAtToMillis(): Unit = runBlocking {
        val record =
            syncRecord(
                updatedAt = Instant.parse("2026-12-23T10:00:00.123456789Z"),
            )
        val (dataSource, engine) =
            dataSource {
                StubResponse(
                    body = "[${rowJson(updatedAt = "2026-12-23T10:00:00.123Z")}]",
                )
            }

        val result = dataSource.push(record)

        val body = Json.parseToJsonElement(engine.requests.single().body).jsonObject
        assertThat(body.getValue("p_updated_at").jsonPrimitive.content)
            .isEqualTo("2026-12-23T10:00:00.123Z")
        assertThat(result.successValue().version.updatedAt)
            .isEqualTo(Instant.parse("2026-12-23T10:00:00.123Z"))
    }

    @Test
    fun pushSendsTombstoneDeletedAtTimestamp(): Unit = runBlocking {
        val deletedAt = Instant.parse("2026-12-23T11:00:00.456Z")
        val record = syncRecord(deletedAt = deletedAt)
        val (dataSource, engine) =
            dataSource {
                StubResponse(
                    body =
                        "[${
                            rowJson(
                                updatedAt = record.version.updatedAt.toString(),
                                deletedAt = deletedAt.toString(),
                            )
                        }]",
                )
            }

        val result = dataSource.push(record)

        assertThat(result).isEqualTo(RemoteResult.Success(record))
        val body = Json.parseToJsonElement(engine.requests.single().body).jsonObject
        assertThat(body.getValue("p_deleted_at").jsonPrimitive.content)
            .isEqualTo("2026-12-23T11:00:00.456Z")
    }

    @Test
    fun pushReturnsCanonicalServerWinner(): Unit = runBlocking {
        val record = syncRecord()
        val canonical =
            rowJson(
                data = """{"name":"Server","slots":[]}""",
                updatedAt = "2026-12-23T12:00:00.000Z",
                updatedBy = "device-2",
            )
        val (dataSource, _) = dataSource { StubResponse(body = "[$canonical]") }

        val result = dataSource.push(record).successValue()

        assertThat(result).isEqualTo(
            syncRecord(
                data = """{"name":"Server","slots":[]}""",
                updatedAt = Instant.parse("2026-12-23T12:00:00.000Z"),
                deviceId = "device-2",
            ),
        )
    }

    @Test
    fun pushRejectsUnexpectedRpcRowCount(): Unit = runBlocking {
        val (dataSource, _) = dataSource { StubResponse(body = "[]") }

        val result = dataSource.push(syncRecord())

        assertThat((result as RemoteResult.Failure).error)
            .isInstanceOf(RemoteError.MalformedResponse::class.java)
    }

    @Test
    fun pullSelectsPerKindSinceWatermarkAndDecodesRows(): Unit = runBlocking {
        val firstId = "11111111-1111-4111-8111-111111111111"
        val secondId = "22222222-2222-4222-8222-222222222222"
        val firstData = """{"exerciseId":"builtin:back-squat","sets":[]}"""
        val rows =
            "[${
                rowJson(
                    id = firstId,
                    data = firstData,
                    updatedAt = "2026-12-23T10:00:00.123+00:00",
                    updatedBy = "device-1",
                )
            },${
                rowJson(
                    id = secondId,
                    updatedAt = "2026-12-23T10:05:00.456Z",
                    deletedAt = "2026-12-23T10:05:00.456Z",
                    updatedBy = "device-2",
                )
            }]"
        val (dataSource, engine) =
            dataSource { request ->
                when (request.url.parameters["offset"]) {
                    "0" -> StubResponse(body = rows)
                    else -> StubResponse(body = "[]")
                }
            }
        val since = Instant.parse("2026-12-23T09:00:00.123Z")

        val result = dataSource.pull(AggregateKind.SESSIONS, since).successValue()

        val request = engine.requests.first()
        assertThat(request.method).isEqualTo(HttpMethod.Get)
        assertThat(request.url.encodedPath).isEqualTo("/rest/v1/sessions")
        assertThat(request.url.parameters["select"]).isEqualTo(COLUMNS)
        assertThat(request.url.parameters["updated_at"]).isEqualTo("gte.2026-12-23T09:00:00.123Z")
        assertThat(request.url.parameters["order"]).isEqualTo("updated_at.asc.nullslast,id.asc.nullslast")
        assertThat(request.url.parameters["offset"]).isEqualTo("0")
        assertThat(request.url.parameters["limit"]).isEqualTo("1000")
        assertThat(request.headers["apikey"]).isEqualTo(TEST_PUBLISHABLE_KEY)
        assertThat(result)
            .containsExactly(
                syncRecord(
                    id = firstId,
                    kind = AggregateKind.SESSIONS,
                    data = firstData,
                    updatedAt = Instant.parse("2026-12-23T10:00:00.123Z"),
                    deviceId = "device-1",
                ),
                syncRecord(
                    id = secondId,
                    kind = AggregateKind.SESSIONS,
                    data = """{"name":"Lower A","slots":[]}""",
                    updatedAt = Instant.parse("2026-12-23T10:05:00.456Z"),
                    deviceId = "device-2",
                    deletedAt = Instant.parse("2026-12-23T10:05:00.456Z"),
                ),
            ).inOrder()
    }

    @Test
    fun pullPagesThroughOrderedResultsUntilEmptyPage(): Unit = runBlocking {
        val firstId = "11111111-1111-4111-8111-111111111111"
        val secondId = "22222222-2222-4222-8222-222222222222"
        val thirdId = "33333333-3333-4333-8333-333333333333"
        val (dataSource, engine) =
            dataSource(pageSize = 2) { request ->
                when (request.url.parameters["offset"]) {
                    "0" -> {
                        StubResponse(
                            body =
                                "[${
                                    rowJson(
                                        id = firstId,
                                        updatedAt = "2026-12-23T10:00:00.000Z",
                                        updatedBy = "device-1",
                                    )
                                },${
                                    rowJson(
                                        id = secondId,
                                        updatedAt = "2026-12-23T10:01:00.000Z",
                                        updatedBy = "device-2",
                                    )
                                }]",
                        )
                    }

                    "2" -> {
                        StubResponse(
                            body =
                                "[${
                                    rowJson(
                                        id = thirdId,
                                        updatedAt = "2026-12-23T10:02:00.000Z",
                                        updatedBy = "device-3",
                                    )
                                }]",
                        )
                    }

                    "3" -> {
                        StubResponse(body = "[]")
                    }

                    else -> {
                        error("unexpected offset ${request.url.parameters["offset"]}")
                    }
                }
            }

        val result = dataSource.pull(AggregateKind.ROUTINES, Instant.parse("2026-12-23T09:00:00Z")).successValue()

        assertThat(engine.requests).hasSize(3)
        assertThat(engine.requests[0].url.parameters["order"]).isEqualTo("updated_at.asc.nullslast,id.asc.nullslast")
        assertThat(engine.requests[0].url.parameters["offset"]).isEqualTo("0")
        assertThat(engine.requests[0].url.parameters["limit"]).isEqualTo("2")
        assertThat(engine.requests[1].url.parameters["order"]).isEqualTo("updated_at.asc.nullslast,id.asc.nullslast")
        assertThat(engine.requests[1].url.parameters["offset"]).isEqualTo("2")
        assertThat(engine.requests[1].url.parameters["limit"]).isEqualTo("2")
        assertThat(engine.requests[2].url.parameters["offset"]).isEqualTo("3")
        assertThat(engine.requests[2].url.parameters["limit"]).isEqualTo("2")
        assertThat(result)
            .containsExactly(
                syncRecord(
                    id = firstId,
                    updatedAt = Instant.parse("2026-12-23T10:00:00.000Z"),
                    deviceId = "device-1",
                ),
                syncRecord(
                    id = secondId,
                    updatedAt = Instant.parse("2026-12-23T10:01:00.000Z"),
                    deviceId = "device-2",
                ),
                syncRecord(
                    id = thirdId,
                    updatedAt = Instant.parse("2026-12-23T10:02:00.000Z"),
                    deviceId = "device-3",
                ),
            ).inOrder()
    }

    @Test
    fun pullKeepsPagingWhenServerRowCapIsBelowRequestedPageSize(): Unit = runBlocking {
        val firstId = "11111111-1111-4111-8111-111111111111"
        val secondId = "22222222-2222-4222-8222-222222222222"
        val thirdId = "33333333-3333-4333-8333-333333333333"
        val (dataSource, engine) =
            dataSource(pageSize = 1000) { request ->
                when (request.url.parameters["offset"]) {
                    "0" -> {
                        StubResponse(
                            body =
                                "[${
                                    rowJson(
                                        id = firstId,
                                        updatedAt = "2026-12-23T10:00:00.000Z",
                                        updatedBy = "device-1",
                                    )
                                },${
                                    rowJson(
                                        id = secondId,
                                        updatedAt = "2026-12-23T10:01:00.000Z",
                                        updatedBy = "device-2",
                                    )
                                }]",
                        )
                    }

                    "2" -> {
                        StubResponse(
                            body =
                                "[${
                                    rowJson(
                                        id = thirdId,
                                        updatedAt = "2026-12-23T10:02:00.000Z",
                                        updatedBy = "device-3",
                                    )
                                }]",
                        )
                    }

                    "3" -> {
                        StubResponse(body = "[]")
                    }

                    else -> {
                        error("unexpected offset ${request.url.parameters["offset"]}")
                    }
                }
            }

        val result = dataSource.pull(AggregateKind.ROUTINES, since = null).successValue()

        assertThat(engine.requests.map { request -> request.url.parameters["offset"] })
            .containsExactly("0", "2", "3")
            .inOrder()
        assertThat(result.map { record -> record.id }).containsExactly(firstId, secondId, thirdId).inOrder()
    }

    @Test
    fun rejectsNonPositivePageSize() {
        val provider =
            SupabaseClientProvider(
                SupabaseConfig(url = "https://example.supabase.co", publishableKey = TEST_PUBLISHABLE_KEY),
            )

        listOf(0, -1).forEach { size ->
            val thrown = runCatching { SupabaseSyncRemoteDataSource(provider, pageSize = size) }.exceptionOrNull()

            assertThat(thrown).isInstanceOf(IllegalArgumentException::class.java)
        }
    }

    @Test
    fun pullWithoutWatermarkOmitsUpdatedAtFilter(): Unit = runBlocking {
        val (dataSource, engine) = dataSource { StubResponse(body = "[]") }

        val result = dataSource.pull(AggregateKind.CUSTOM_EXERCISES, since = null).successValue()

        assertThat(result).isEmpty()
        val request = engine.requests.first()
        assertThat(request.method).isEqualTo(HttpMethod.Get)
        assertThat(request.url.encodedPath).isEqualTo("/rest/v1/custom_exercises")
        assertThat(request.url.parameters["select"]).isEqualTo(COLUMNS)
        assertThat(request.url.parameters["updated_at"]).isNull()
        assertThat(request.url.parameters["order"]).isEqualTo("updated_at.asc.nullslast,id.asc.nullslast")
        assertThat(request.url.parameters["offset"]).isEqualTo("0")
        assertThat(request.url.parameters["limit"]).isEqualTo("1000")
    }

    @Test
    fun notConfiguredReturnsFailureWithoutCreatingEngine(): Unit = runBlocking {
        var engineCreated = false
        val provider =
            SupabaseClientProvider(
                config = SupabaseConfig(url = "", publishableKey = ""),
                httpEngineFactory = {
                    engineCreated = true
                    FakeHttpEngine { StubResponse() }
                },
            )
        val dataSource = SupabaseSyncRemoteDataSource(provider)
        val expected =
            RemoteResult.Failure(
                RemoteError.NotConfigured(
                    listOf(RemoteConfigError.MissingUrl, RemoteConfigError.MissingPublishableKey),
                ),
            )

        assertThat(dataSource.push(syncRecord())).isEqualTo(expected)
        assertThat(dataSource.pull(AggregateKind.ROUTINES)).isEqualTo(expected)
        assertThat(engineCreated).isFalse()
    }

    @Test
    fun pushWithInvalidJsonPayloadFailsBeforeNetworkCall(): Unit = runBlocking {
        val (dataSource, engine) = dataSource { error("network should not be called") }

        val result = dataSource.push(syncRecord(data = "{not-json"))

        assertThat(result).isEqualTo(RemoteResult.Failure(RemoteError.InvalidPayload))
        assertThat(engine.requests).isEmpty()
    }

    @Test
    fun pushRejectsBlankFieldsBeforeNetworkCall(): Unit = runBlocking {
        val (dataSource, engine) = dataSource { error("network should not be called") }

        val result = dataSource.push(syncRecord(id = ""))

        assertThat(result).isEqualTo(RemoteResult.Failure(RemoteError.InvalidPayload))
        assertThat(engine.requests).isEmpty()
    }

    @Test
    fun pushRejectsBlankDeviceIdAndNonPositiveSchemaVersionBeforeNetworkCall(): Unit = runBlocking {
        val invalidRecords =
            listOf(
                "blank deviceId" to syncRecord(deviceId = " "),
                "zero schemaVersion" to syncRecord(schemaVersion = 0),
                "negative schemaVersion" to syncRecord(schemaVersion = -1),
            )

        invalidRecords.forEach { (label, record) ->
            val (dataSource, engine) = dataSource { error("network should not be called") }

            val result = dataSource.push(record)

            assertWithMessage(label).that(result).isEqualTo(RemoteResult.Failure(RemoteError.InvalidPayload))
            assertWithMessage(label).that(engine.requests).isEmpty()
        }
    }

    @Test
    fun forbiddenResponseReturnsUnauthorized(): Unit = runBlocking {
        val (dataSource, _) =
            dataSource {
                StubResponse(statusCode = 403, body = """{"message":"forbidden"}""")
            }

        val result = dataSource.push(syncRecord())

        assertThat(result).isEqualTo(RemoteResult.Failure(RemoteError.Unauthorized(403)))
    }

    @Test
    fun pullRejectsRemoteRowsWithBlankRequiredFields(): Unit = runBlocking {
        val malformedRows =
            listOf(
                "blank id" to rowJson(id = ""),
                "blank user_id" to rowJson(userId = " "),
                "blank updated_by" to rowJson(updatedBy = ""),
            )

        malformedRows.forEach { (label, row) ->
            val (dataSource, _) = dataSource { StubResponse(body = "[$row]") }

            val result = dataSource.pull(AggregateKind.ROUTINES)

            assertWithMessage(label)
                .that((result as RemoteResult.Failure).error)
                .isInstanceOf(RemoteError.MalformedResponse::class.java)
        }
    }

    @Test
    fun unauthorizedResponseReturnsFailureWithoutLeakingResponseBody(): Unit = runBlocking {
        val token = "secret-session-token"
        val (dataSource, _) =
            dataSource {
                StubResponse(
                    statusCode = 401,
                    body = """{"message":"invalid JWT $token"}""",
                )
            }

        val result = dataSource.push(syncRecord())

        assertThat(result).isEqualTo(RemoteResult.Failure(RemoteError.Unauthorized(401)))
        assertThat(result.toString()).doesNotContain(token)
    }

    @Test
    fun serverErrorReturnsHttpFailureWithStatusCode(): Unit = runBlocking {
        val (dataSource, _) =
            dataSource {
                StubResponse(statusCode = 500, body = """{"message":"boom"}""")
            }

        val result = dataSource.push(syncRecord())

        assertThat(result).isEqualTo(RemoteResult.Failure(RemoteError.HttpFailure(500)))
    }

    @Test
    fun networkFailureReturnsFailure(): Unit = runBlocking {
        val token = "secret-session-token"
        val (dataSource, _) = dataSource { throw IOException("offline with $token") }

        val result = dataSource.pull(AggregateKind.ROUTINES)

        val error = (result as RemoteResult.Failure).error
        assertThat(error).isInstanceOf(RemoteError.NetworkFailure::class.java)
        assertThat(error.toString()).doesNotContain(token)
    }

    @Test
    fun malformedResponseReturnsFailure(): Unit = runBlocking {
        val (dataSource, _) = dataSource { StubResponse(body = "not-json") }

        val result = dataSource.pull(AggregateKind.ROUTINES)

        assertThat((result as RemoteResult.Failure).error)
            .isInstanceOf(RemoteError.MalformedResponse::class.java)
    }

    @Test
    fun failureToStringRedactsCauseContainingToken() {
        val token = "secret-session-token"
        val network = RemoteError.NetworkFailure(IOException("connect failed with $token"))
        val malformed = RemoteError.MalformedResponse(IllegalArgumentException("bad body $token"))

        assertThat(network.toString()).isEqualTo("NetworkFailure(cause=<redacted>)")
        assertThat(network.toString()).doesNotContain(token)
        assertThat(malformed.toString()).isEqualTo("MalformedResponse(cause=<redacted>)")
        assertThat(malformed.toString()).doesNotContain(token)
    }

    @Test
    fun malformedRemoteTimestampReturnsFailure(): Unit = runBlocking {
        val (dataSource, _) =
            dataSource {
                StubResponse(body = "[${rowJson(updatedAt = "not-a-timestamp")}]")
            }

        val result = dataSource.pull(AggregateKind.ROUTINES)

        assertThat((result as RemoteResult.Failure).error)
            .isInstanceOf(RemoteError.MalformedResponse::class.java)
    }

    @Test
    fun cancellationPropagates(): Unit = runBlocking {
        val (dataSource, _) = dataSource { throw CancellationException("cancelled") }

        val thrown = runCatching { dataSource.push(syncRecord()) }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(CancellationException::class.java)
    }

    private fun dataSource(
        config: SupabaseConfig =
            SupabaseConfig(url = "https://example.supabase.co", publishableKey = TEST_PUBLISHABLE_KEY),
        pageSize: Int = 1000,
        respond: (RecordedRequest) -> StubResponse,
    ): Pair<SupabaseSyncRemoteDataSource, FakeHttpEngine> {
        val engine = FakeHttpEngine(respond)
        val provider =
            SupabaseClientProvider(
                config = config,
                httpEngineFactory = { engine },
                clientFactory = { _, _, _ -> testClient(engine) },
            )
        return SupabaseSyncRemoteDataSource(provider, pageSize = pageSize) to engine
    }

    private fun testClient(engine: HttpClientEngine): SupabaseClient = createSupabaseClient(
        supabaseUrl = "https://example.supabase.co",
        supabaseKey = TEST_PUBLISHABLE_KEY,
    ) {
        defaultLogLevel = LogLevel.NONE
        defaultSerializer = KotlinXSerializer(Json { ignoreUnknownKeys = true })
        httpEngine = engine
        install(Postgrest)
    }

    private fun syncRecord(
        id: String = RECORD_ID,
        kind: AggregateKind = AggregateKind.ROUTINES,
        data: String = """{"name":"Lower A","slots":[]}""",
        schemaVersion: Int = 2,
        updatedAt: Instant = Instant.parse("2026-12-23T10:00:00.123Z"),
        deviceId: String = "device-1",
        deletedAt: Instant? = null,
    ): SyncRecord = SyncRecord(
        id = id,
        kind = kind,
        data = data,
        schemaVersion = schemaVersion,
        version = RecordVersion(updatedAt = updatedAt, deviceId = deviceId),
        deletedAt = deletedAt,
    )

    private fun rowJson(
        id: String = RECORD_ID,
        userId: String = USER_ID,
        data: String = """{"name":"Lower A","slots":[]}""",
        schemaVersion: Int = 2,
        updatedAt: String = "2026-12-23T10:00:00.123Z",
        deletedAt: String? = null,
        updatedBy: String = "device-1",
    ): String = buildJsonObject {
        put("id", id)
        put("user_id", userId)
        put("data", Json.parseToJsonElement(data))
        put("schema_version", schemaVersion)
        put("updated_at", updatedAt)
        put("deleted_at", deletedAt?.let(::JsonPrimitive) ?: JsonNull)
        put("updated_by", updatedBy)
    }.toString()

    private fun <T> RemoteResult<T>.successValue(): T = when (this) {
        is RemoteResult.Success -> value
        is RemoteResult.Failure -> error("expected success but was $error")
    }

    private companion object {
        const val TEST_PUBLISHABLE_KEY = "test-publishable-key"
        const val USER_ID = "99999999-9999-4999-8999-999999999999"
        const val RECORD_ID = "11111111-1111-4111-8111-111111111111"
        const val COLUMNS = "id,user_id,data,schema_version,updated_at,deleted_at,updated_by"
    }
}

private data class RecordedRequest(
    val method: HttpMethod,
    val url: Url,
    val headers: Headers,
    val contentType: String?,
    val body: String,
)

private data class StubResponse(
    val statusCode: Int = 200,
    val body: String = "[]",
    val headers: List<Pair<String, String>> = emptyList(),
)

@OptIn(InternalAPI::class)
private class FakeHttpEngine(
    private val respond: (RecordedRequest) -> StubResponse,
) : HttpClientEngineBase("fake") {
    override val config: HttpClientEngineConfig = HttpClientEngineConfig()

    override val supportedCapabilities: Set<HttpClientEngineCapability<*>> =
        setOf(HttpTimeoutCapability)

    val requests: MutableList<RecordedRequest> = mutableListOf()

    override suspend fun execute(data: HttpRequestData): HttpResponseData {
        val request =
            RecordedRequest(
                method = data.method,
                url = data.url,
                headers = data.headers,
                contentType = data.body.contentType?.toString(),
                body = data.body.readText(),
            )
        requests += request
        val stub = respond(request)
        val callContext = callContextFrom(currentCoroutineContext())
        return HttpResponseData(
            statusCode = HttpStatusCode.fromValue(stub.statusCode),
            requestTime = GMTDate(),
            headers =
                Headers.build {
                    append(HttpHeaders.ContentType, "application/json")
                    stub.headers.forEach { (name, value) -> append(name, value) }
                },
            version = HttpProtocolVersion.HTTP_1_1,
            body = ByteReadChannel(stub.body, Charsets.UTF_8),
            callContext = callContext,
        )
    }
}

private suspend fun OutgoingContent.readText(): String = when (this) {
    is OutgoingContent.ByteArrayContent -> bytes().decodeToString()
    is OutgoingContent.ReadChannelContent -> readFrom().toByteArray().decodeToString()
    else -> ""
}

// Reflection is pinned to Ktor 3.6.3: KtorCallContextElement and getCallContext are internal to
// the Ktor engine API, so the call context is copied by name for the fake engine's responses.
private fun callContextFrom(context: CoroutineContext): CoroutineContext {
    var callContext: CoroutineContext? = null
    context.fold(Unit) { _, element ->
        if (element.javaClass.name == "io.ktor.client.engine.KtorCallContextElement") {
            callContext =
                element.javaClass.getMethod("getCallContext").invoke(element) as CoroutineContext
        }
    }
    return callContext ?: context
}
