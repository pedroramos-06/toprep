package app.toprep.data.remote

import app.toprep.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.SupabaseSerializer
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.logging.LogLevel
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.serializer.KotlinXSerializer
import io.github.jan.supabase.storage.Storage
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.util.Base64

data class SupabaseConfig(
    val url: String,
    val publishableKey: String,
) {
    fun normalized(): SupabaseConfig = SupabaseConfig(
        url = url.trim().trimEnd('/'),
        publishableKey = publishableKey.trim(),
    )

    fun validationErrors(): List<SupabaseConfigError> {
        val normalized = normalized()
        val errors = mutableListOf<SupabaseConfigError>()
        if (normalized.url.isBlank()) {
            errors += SupabaseConfigError.MissingUrl
        } else if (!isValidUrl(normalized.url)) {
            errors += SupabaseConfigError.InvalidUrl
        }
        if (normalized.publishableKey.isBlank()) {
            errors += SupabaseConfigError.MissingPublishableKey
        } else if (isServiceRoleKey(normalized.publishableKey)) {
            errors += SupabaseConfigError.ServiceRoleKeyNotAllowed
        }
        return errors
    }

    private fun isValidUrl(value: String): Boolean {
        val uri = runCatching { URI(value) }.getOrNull() ?: return false
        return uri.scheme == "https" && !uri.host.isNullOrBlank()
    }

    private fun isServiceRoleKey(key: String): Boolean {
        if (key.startsWith("sb_secret_")) return true
        val parts = key.split('.')
        if (parts.size != 3) return false
        val payload =
            runCatching {
                Base64.getUrlDecoder().decode(parts[1]).toString(Charsets.UTF_8)
            }.getOrNull() ?: return false
        val role =
            runCatching {
                Json
                    .parseToJsonElement(payload)
                    .jsonObject["role"]
                    ?.jsonPrimitive
                    ?.contentOrNull
            }.getOrNull()
        return role == "service_role"
    }

    override fun toString(): String = "SupabaseConfig(url=$url, publishableKey=<redacted>)"

    companion object {
        fun fromBuildConfig(): SupabaseConfig = SupabaseConfig(
            url = BuildConfig.SUPABASE_URL,
            publishableKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY,
        )
    }
}

sealed interface SupabaseConfigError {
    data object MissingUrl : SupabaseConfigError

    data object MissingPublishableKey : SupabaseConfigError

    data object InvalidUrl : SupabaseConfigError

    data object ServiceRoleKeyNotAllowed : SupabaseConfigError
}

sealed interface SupabaseClientState {
    data class Ready(
        val client: SupabaseClient,
    ) : SupabaseClientState {
        override fun toString(): String = "Ready(client=<redacted>)"
    }

    data class NotConfigured(
        val errors: List<SupabaseConfigError>,
    ) : SupabaseClientState
}

/**
 * Creates the single Supabase client from local build config.
 *
 * The URL and publishable key come from `BuildConfig`, populated from the gitignored local `.env`
 * (or environment) at build time. A service-role/secret key is rejected; logging is disabled so
 * session and ID tokens are never written to logs. Auth persists and auto-refreshes sessions, with
 * `autoLoadFromStorage`, `autoSaveToStorage`, and `alwaysAutoRefresh` enabled. Feature/UI code must
 * use a data source, not this client.
 */
class SupabaseClientProvider(
    private val config: SupabaseConfig = SupabaseConfig.fromBuildConfig(),
    private val httpEngineFactory: () -> HttpClientEngine = { OkHttp.create() },
    private val serializer: SupabaseSerializer = KotlinXSerializer(Json { ignoreUnknownKeys = true }),
    private val clientFactory: (SupabaseConfig, HttpClientEngine, SupabaseSerializer) -> SupabaseClient =
        ::createDefaultClient,
) {
    private val state: SupabaseClientState by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        val errors = config.validationErrors()
        if (errors.isEmpty()) {
            SupabaseClientState.Ready(clientFactory(config.normalized(), httpEngineFactory(), serializer))
        } else {
            SupabaseClientState.NotConfigured(errors)
        }
    }

    fun client(): SupabaseClientState = state
}

private fun createDefaultClient(
    config: SupabaseConfig,
    engine: HttpClientEngine,
    serializer: SupabaseSerializer,
): SupabaseClient = createSupabaseClient(
    supabaseUrl = config.url,
    supabaseKey = config.publishableKey,
) {
    defaultLogLevel = LogLevel.NONE
    defaultSerializer = serializer
    httpEngine = engine
    install(Auth) {
        autoLoadFromStorage = true
        autoSaveToStorage = true
        alwaysAutoRefresh = true
    }
    install(Functions) {
        requireValidSession = true
    }
    install(Postgrest)
    install(Storage)
}
