package app.toprep.testing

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
import kotlinx.coroutines.currentCoroutineContext
import kotlin.coroutines.CoroutineContext

data class RecordedRequest(
    val method: HttpMethod,
    val url: Url,
    val headers: Headers,
    val contentType: String?,
    val body: String,
)

data class StubResponse(
    val statusCode: Int = 200,
    val body: String = "[]",
    val headers: List<Pair<String, String>> = emptyList(),
)

@OptIn(InternalAPI::class)
class FakeHttpEngine(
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
