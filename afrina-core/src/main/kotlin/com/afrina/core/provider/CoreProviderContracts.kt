package com.afrina.core.provider

import com.afrina.core.routing.CoreAiModelDescriptor
import com.afrina.core.routing.CoreProviderQuotaStatus
import com.afrina.core.routing.CoreProviderRetentionPolicy
import com.afrina.core.routing.CoreProviderTier
import com.afrina.core.routing.CoreTaskRoutingRequest
import com.afrina.core.security.CoreRuntimeSecretProvider
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.TimeUnit

enum class AdapterRuntimeMode {
    LIVE_CONFIGURED,
    SIMULATED_SANDBOX,
    UNCONFIGURED,
}

sealed interface CoreAdapterCallResult {
    data class Success(
        val outputEn: String,
        val outputFa: String,
        val inputTokens: Int,
        val outputTokens: Int,
        val isSimulatedExecution: Boolean,
    ) : CoreAdapterCallResult

    data class QuotaExhausted(val reason: String) : CoreAdapterCallResult
    data class Unavailable(val reason: String) : CoreAdapterCallResult
    data class Unconfigured(val reason: String) : CoreAdapterCallResult
}

/**
 * Stable Provider Adapter interface for AFRINA AI CORE.
 */
interface CoreAiProviderAdapter {
    val providerId: String
    val displayName: String
    val tier: CoreProviderTier
    val runtimeMode: AdapterRuntimeMode
    val retentionPolicy: CoreProviderRetentionPolicy
    val models: List<CoreAiModelDescriptor>

    fun quotaStatus(): CoreProviderQuotaStatus
    suspend fun invoke(model: CoreAiModelDescriptor, request: CoreTaskRoutingRequest): CoreAdapterCallResult
}

/**
 * Validated configuration for an external HTTP or self-hosted OpenAI-compatible AI proxy.
 * Never holds literal secret values—references only a vault credential alias.
 */
data class AiProviderEndpointConfig(
    val providerId: String,
    val displayName: String,
    val tier: CoreProviderTier,
    val endpointUrl: String?,
    val credentialAlias: String,
    val models: List<CoreAiModelDescriptor>,
    val retentionPolicy: CoreProviderRetentionPolicy,
    val requiresBearerToken: Boolean = true,
    val allowLocalDevHostForTest: Boolean = false,
    val endpointUrlProvider: (() -> String?)? = null,
) {
    fun effectiveEndpointUrl(): String? = endpointUrlProvider?.invoke() ?: endpointUrl

    fun validateEndpoint(): Result<URI> = runCatching {
        val raw = effectiveEndpointUrl()?.trim().orEmpty()
        require(raw.isNotBlank()) { "Endpoint URL is not configured for $providerId." }
        val uri = URI(raw)
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        require(host.isNotBlank()) { "Endpoint host is missing." }

        if (!allowLocalDevHostForTest) {
            require(scheme == "https") { "Production AI proxy endpoints must use HTTPS (got '$scheme')." }
            require(!isRestrictedOrPrivateHost(host)) {
                "Blocked loopback/private/link-local host '$host' for security policy compliance."
            }
        } else {
            require(scheme == "https" || scheme == "http") { "Invalid scheme '$scheme'." }
        }
        uri
    }

    private fun isRestrictedOrPrivateHost(host: String): Boolean {
        if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "169.254.169.254") {
            return true
        }
        if (host.endsWith(".local") || host.endsWith(".internal")) return true
        return runCatching {
            val addr = InetAddress.getByName(host)
            addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isSiteLocalAddress
        }.getOrDefault(false)
    }
}

@JsonClass(generateAdapter = true)
data class RemoteCompletionPayload(
    val model: String,
    val persona: String,
    val taskTitle: String,
    val prompt: String,
    val dataClassification: String,
)

@JsonClass(generateAdapter = true)
data class RemoteCompletionResponse(
    val outputEn: String = "",
    val outputFa: String = "",
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
)

/**
 * Config-gated HTTP AI provider adapter.
 * Fails closed cleanly as [CoreAdapterCallResult.Unconfigured] unless a valid endpoint AND
 * runtime bearer token (when required) are explicitly provided.
 * Marks [CoreAdapterCallResult.Success.isSimulatedExecution] = false ONLY on real HTTP 2xx execution.
 */
class RemoteHttpAiProviderAdapter(
    private val config: AiProviderEndpointConfig,
    private val secretProvider: CoreRuntimeSecretProvider,
    private val httpClient: OkHttpClient = defaultClient(),
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build(),
) : CoreAiProviderAdapter {

    override val providerId: String = config.providerId
    override val displayName: String = config.displayName
    override val tier: CoreProviderTier = config.tier
    override val retentionPolicy: CoreProviderRetentionPolicy = config.retentionPolicy
    override val models: List<CoreAiModelDescriptor> = config.models

    private val payloadAdapter = moshi.adapter(RemoteCompletionPayload::class.java)
    private val responseAdapter = moshi.adapter(RemoteCompletionResponse::class.java)

    override val runtimeMode: AdapterRuntimeMode
        get() = if (isConfigured()) AdapterRuntimeMode.LIVE_CONFIGURED else AdapterRuntimeMode.UNCONFIGURED

    fun isConfigured(): Boolean {
        val validUrl = config.validateEndpoint().isSuccess
        if (!validUrl) return false
        if (!config.requiresBearerToken) return true
        return !secretProvider.resolveRuntimeToken(config.credentialAlias).isNullOrBlank()
    }

    override fun quotaStatus(): CoreProviderQuotaStatus {
        val configured = isConfigured()
        return CoreProviderQuotaStatus(
            providerId = providerId,
            displayName = displayName,
            tier = tier,
            isAvailable = configured,
            remainingFreeRequests = if (configured) 100 else 0,
            dailyFreeLimit = if (configured) 100 else 0,
            retentionPolicy = retentionPolicy,
            noteEn = if (configured) {
                "Configured live HTTPS proxy adapter ready (${config.effectiveEndpointUrl()})."
            } else {
                "Unconfigured: supply HTTPS endpoint & vault token ('${config.credentialAlias}') to enable real inference."
            },
            noteFa = if (configured) {
                "آداپتور پروکسی زنده HTTPS پیکربندی و آماده است."
            } else {
                "پیکربندی نشده: برای فعال‌سازی پردازش واقعی، نشانی HTTPS و توکن گاوصندوق را تنظیم کنید."
            },
            isSimulatedQuota = false,
        )
    }

    override suspend fun invoke(
        model: CoreAiModelDescriptor,
        request: CoreTaskRoutingRequest,
    ): CoreAdapterCallResult {
        val endpointUri = config.validateEndpoint().getOrElse { err ->
            return CoreAdapterCallResult.Unconfigured(err.message ?: "Endpoint not configured")
        }
        val token = secretProvider.resolveRuntimeToken(config.credentialAlias)?.trim()
        if (config.requiresBearerToken && token.isNullOrBlank()) {
            return CoreAdapterCallResult.Unconfigured(
                "Missing runtime credential for vault alias '${config.credentialAlias}'."
            )
        }

        val jsonBody = payloadAdapter.toJson(
            RemoteCompletionPayload(
                model = model.modelId,
                persona = request.persona.name,
                taskTitle = request.taskTitle,
                prompt = request.prompt,
                dataClassification = request.dataClassification.name,
            )
        )

        val httpRequestBuilder = Request.Builder()
            .url(endpointUri.toString())
            .post(jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) {
            httpRequestBuilder.header("Authorization", "Bearer $token")
        }

        return withContext(Dispatchers.IO) {
            runCatching {
                httpClient.newCall(httpRequestBuilder.build()).execute().use { response ->
                    val code = response.code
                    val rawBody = response.body?.string().orEmpty()
                    when {
                        code == 429 -> CoreAdapterCallResult.QuotaExhausted("Remote provider returned HTTP 429 quota limit.")
                        code !in 200..299 -> CoreAdapterCallResult.Unavailable("Remote HTTP $code from $providerId.")
                        rawBody.isBlank() -> CoreAdapterCallResult.Unavailable("Empty response body from $providerId.")
                        else -> {
                            val parsed = responseAdapter.fromJson(rawBody)
                                ?: return@use CoreAdapterCallResult.Unavailable("Malformed completion payload from $providerId.")
                            val textEn = parsed.outputEn.ifBlank { parsed.outputFa }
                            val textFa = parsed.outputFa.ifBlank { parsed.outputEn }
                            if (textEn.isBlank()) {
                                CoreAdapterCallResult.Unavailable("Remote provider returned empty output.")
                            } else {
                                CoreAdapterCallResult.Success(
                                    outputEn = textEn,
                                    outputFa = textFa,
                                    inputTokens = parsed.inputTokens.coerceAtLeast(0),
                                    outputTokens = parsed.outputTokens.coerceAtLeast(0),
                                    isSimulatedExecution = false,
                                )
                            }
                        }
                    }
                }
            }.getOrElse { ex ->
                CoreAdapterCallResult.Unavailable("Network error calling $providerId: ${ex.javaClass.simpleName}")
            }
        }
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}

class ProviderAdapterRegistry(
    adapters: List<CoreAiProviderAdapter>,
) {
    private val map = adapters.associateBy { it.providerId }.toMutableMap()

    @Synchronized
    fun register(adapter: CoreAiProviderAdapter) {
        map[adapter.providerId] = adapter
    }

    @Synchronized
    fun all(): List<CoreAiProviderAdapter> = map.values.toList()

    @Synchronized
    fun find(providerId: String): CoreAiProviderAdapter? = map[providerId]

    @Synchronized
    fun summaryModes(): Map<String, AdapterRuntimeMode> =
        map.mapValues { it.value.runtimeMode }
}
