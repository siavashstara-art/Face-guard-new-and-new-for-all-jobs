package com.afrina.core.provider

import com.afrina.core.routing.CoreAiModelDescriptor
import com.afrina.core.routing.CoreProviderQuotaStatus
import com.afrina.core.routing.CoreProviderRetentionPolicy
import com.afrina.core.routing.CoreProviderTier
import com.afrina.core.routing.CoreTaskRoutingRequest
import com.afrina.core.security.CoreRuntimeSecretProvider
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.TimeUnit

enum class AdapterRuntimeMode {
    LIVE_CONFIGURED,
    SIMULATED_SANDBOX,
    UNCONFIGURED,
}

enum class ProviderErrorKind {
    NONE,
    TIMEOUT,
    CANCELLED,
    RATE_LIMITED_QUOTA,
    UNAUTHENTICATED_OR_UNCONFIGURED,
    NETWORK_TRANSIENT,
    SERVER_ERROR,
    INVALID_RESPONSE,
    POLICY_BLOCKED,
}

enum class ProviderLifecycleState {
    REGISTERED,
    INITIALIZED,
    ACTIVE,
    PAUSED,
    SHUTDOWN,
}

enum class ProviderHealthState {
    HEALTHY,
    DEGRADED,
    UNHEALTHY,
    UNCONFIGURED,
    SHUTDOWN,
}

enum class RemoteApiWireProtocol {
    AFRINA_PROXY_JSON,
    OPENAI_CHAT_COMPLETIONS,
}

data class ProviderHealthReport(
    val providerId: String,
    val displayName: String,
    val runtimeMode: AdapterRuntimeMode,
    val lifecycleState: ProviderLifecycleState,
    val healthState: ProviderHealthState,
    val supportsStreaming: Boolean,
    val consecutiveFailures: Int = 0,
    val totalSuccesses: Long = 0L,
    val totalFailures: Long = 0L,
    val lastLatencyMs: Long? = null,
    val lastErrorKind: ProviderErrorKind? = null,
    val lastErrorMessage: String? = null,
    val lastCheckedEpochMs: Long = System.currentTimeMillis(),
    val circuitOpenUntilEpochMs: Long? = null,
)

sealed interface CoreAdapterCallResult {
    data class Success(
        val outputEn: String,
        val outputFa: String,
        val inputTokens: Int,
        val outputTokens: Int,
        val isSimulatedExecution: Boolean,
        val latencyMs: Long = 0L,
    ) : CoreAdapterCallResult

    data class QuotaExhausted(
        val reason: String,
        val httpStatusCode: Int? = 429,
        val latencyMs: Long = 0L,
    ) : CoreAdapterCallResult

    data class Unavailable(
        val reason: String,
        val errorKind: ProviderErrorKind = ProviderErrorKind.SERVER_ERROR,
        val isRetryable: Boolean = true,
        val httpStatusCode: Int? = null,
        val latencyMs: Long = 0L,
    ) : CoreAdapterCallResult

    data class Unconfigured(
        val reason: String,
        val errorKind: ProviderErrorKind = ProviderErrorKind.UNAUTHENTICATED_OR_UNCONFIGURED,
        val httpStatusCode: Int? = null,
    ) : CoreAdapterCallResult
}

sealed interface CoreAdapterStreamEvent {
    data class Delta(
        val textDeltaEn: String,
        val textDeltaFa: String = "",
        val chunkIndex: Int,
    ) : CoreAdapterStreamEvent

    data class Finished(
        val result: CoreAdapterCallResult,
    ) : CoreAdapterStreamEvent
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
    val supportsStreaming: Boolean
        get() = false

    fun quotaStatus(): CoreProviderQuotaStatus
    suspend fun initialize() {}
    suspend fun shutdown() {}
    suspend fun invoke(model: CoreAiModelDescriptor, request: CoreTaskRoutingRequest): CoreAdapterCallResult

    suspend fun healthCheck(): ProviderHealthReport {
        val quota = quotaStatus()
        val state = when {
            runtimeMode == AdapterRuntimeMode.UNCONFIGURED -> ProviderHealthState.UNCONFIGURED
            quota.isAvailable -> ProviderHealthState.HEALTHY
            else -> ProviderHealthState.UNHEALTHY
        }
        return ProviderHealthReport(
            providerId = providerId,
            displayName = displayName,
            runtimeMode = runtimeMode,
            lifecycleState = ProviderLifecycleState.ACTIVE,
            healthState = state,
            supportsStreaming = supportsStreaming,
            lastErrorMessage = if (quota.isAvailable) null else quota.noteEn,
        )
    }

    fun invokeStream(model: CoreAiModelDescriptor, request: CoreTaskRoutingRequest): Flow<CoreAdapterStreamEvent> = flow {
        val result = invoke(model, request)
        if (result is CoreAdapterCallResult.Success) {
            emit(CoreAdapterStreamEvent.Delta(result.outputEn, result.outputFa, 0))
        }
        emit(CoreAdapterStreamEvent.Finished(result))
    }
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
    val allowPrivateSelfHostedHost: Boolean = false,
    val wireProtocol: RemoteApiWireProtocol = RemoteApiWireProtocol.AFRINA_PROXY_JSON,
    val requestTimeoutMs: Long = 20_000L,
    val extraHeaders: Map<String, String> = emptyMap(),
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

        if (allowLocalDevHostForTest) {
            require(scheme == "https" || scheme == "http") { "Invalid scheme '$scheme'." }
        } else if (allowPrivateSelfHostedHost && tier == CoreProviderTier.LOCAL_OPEN_WEIGHT) {
            // Self-hosted LAN/VPS open-weight servers must still avoid cloud metadata IPs
            require(scheme == "https" || scheme == "http") { "Invalid scheme '$scheme'." }
            require(host != "169.254.169.254") { "Blocked link-local metadata host." }
        } else {
            require(scheme == "https") { "Production AI endpoints must use HTTPS (got '$scheme')." }
            require(!isRestrictedOrPrivateHost(host)) {
                "Blocked loopback/private/link-local host '$host' for security policy compliance."
            }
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
    val stream: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class RemoteCompletionResponse(
    val outputEn: String = "",
    val outputFa: String = "",
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
)

@JsonClass(generateAdapter = true)
data class OpenAiChatMessage(
    val role: String,
    val content: String,
)

@JsonClass(generateAdapter = true)
data class OpenAiChatRequest(
    val model: String,
    val messages: List<OpenAiChatMessage>,
    val stream: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class OpenAiUsage(
    @Json(name = "prompt_tokens") val promptTokens: Int = 0,
    @Json(name = "completion_tokens") val completionTokens: Int = 0,
)

@JsonClass(generateAdapter = true)
data class OpenAiChoiceMessage(
    val role: String? = null,
    val content: String? = null,
)

@JsonClass(generateAdapter = true)
data class OpenAiChoice(
    val index: Int = 0,
    val message: OpenAiChoiceMessage? = null,
    val delta: OpenAiChoiceMessage? = null,
)

@JsonClass(generateAdapter = true)
data class OpenAiChatResponse(
    val choices: List<OpenAiChoice> = emptyList(),
    val usage: OpenAiUsage? = null,
)

/**
 * Config-gated HTTP AI provider adapter supporting both AFRINA Proxy JSON and
 * OpenAI-compatible Cloud / Self-Hosted (vLLM, Ollama, LiteLLM) endpoints with streaming SSE.
 * Fails closed cleanly as [CoreAdapterCallResult.Unconfigured] unless a valid endpoint AND
 * runtime bearer token (when required) are explicitly provided via [CoreRuntimeSecretProvider].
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
    override val supportsStreaming: Boolean = true

    private val afrinaPayloadAdapter = moshi.adapter(RemoteCompletionPayload::class.java)
    private val afrinaResponseAdapter = moshi.adapter(RemoteCompletionResponse::class.java)
    private val openAiReqAdapter = moshi.adapter(OpenAiChatRequest::class.java)
    private val openAiRespAdapter = moshi.adapter(OpenAiChatResponse::class.java)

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
                "Configured live HTTP adapter ready (${config.effectiveEndpointUrl()}, protocol=${config.wireProtocol.name})."
            } else {
                "Unconfigured: supply endpoint & vault token ('${config.credentialAlias}') to enable real inference."
            },
            noteFa = if (configured) {
                "آداپتور زنده HTTP پیکربندی و آماده است."
            } else {
                "پیکربندی نشده: برای فعال‌سازی پردازش واقعی، نشانی و توکن گاوصندوق را تنظیم کنید."
            },
            isSimulatedQuota = false,
        )
    }

    override suspend fun invoke(
        model: CoreAiModelDescriptor,
        request: CoreTaskRoutingRequest,
    ): CoreAdapterCallResult {
        val startedMs = System.currentTimeMillis()
        val req = buildHttpRequest(model, request, stream = false)
            .getOrElse { return CoreAdapterCallResult.Unconfigured(it.message ?: "Endpoint not configured") }

        return try {
            withTimeout(config.requestTimeoutMs.coerceAtLeast(1_000L)) {
                withContext(Dispatchers.IO) {
                    executeNonStreaming(req, startedMs)
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
            CoreAdapterCallResult.Unavailable(
                reason = "Timed out waiting for $providerId after ${config.requestTimeoutMs}ms.",
                errorKind = ProviderErrorKind.TIMEOUT,
                isRetryable = true,
                latencyMs = System.currentTimeMillis() - startedMs,
            )
        }
    }

    override fun invokeStream(
        model: CoreAiModelDescriptor,
        request: CoreTaskRoutingRequest,
    ): Flow<CoreAdapterStreamEvent> = flow {
        val startedMs = System.currentTimeMillis()
        val req = buildHttpRequest(model, request, stream = true).getOrElse { err ->
            emit(CoreAdapterStreamEvent.Finished(CoreAdapterCallResult.Unconfigured(err.message ?: "Unconfigured")))
            return@flow
        }

        val events = withContext(Dispatchers.IO) {
            runCatching {
                httpClient.newCall(req).execute().use { response ->
                    val code = response.code
                    val contentType = response.header("Content-Type").orEmpty().lowercase()
                    if (code == 401 || code == 403) {
                        return@use listOf(
                            CoreAdapterStreamEvent.Finished(
                                CoreAdapterCallResult.Unconfigured(
                                    reason = "Remote auth rejected (HTTP $code) for $providerId.",
                                    httpStatusCode = code,
                                )
                            )
                        )
                    }
                    if (code == 429) {
                        return@use listOf(
                            CoreAdapterStreamEvent.Finished(
                                CoreAdapterCallResult.QuotaExhausted("Remote provider returned HTTP 429 quota limit.", code)
                            )
                        )
                    }
                    if (code !in 200..299) {
                        return@use listOf(
                            CoreAdapterStreamEvent.Finished(
                                CoreAdapterCallResult.Unavailable(
                                    reason = "Remote HTTP $code from $providerId.",
                                    errorKind = if (code >= 500) ProviderErrorKind.SERVER_ERROR else ProviderErrorKind.INVALID_RESPONSE,
                                    isRetryable = code >= 500,
                                    httpStatusCode = code,
                                    latencyMs = System.currentTimeMillis() - startedMs,
                                )
                            )
                        )
                    }

                    val body = response.body
                        ?: return@use listOf(
                            CoreAdapterStreamEvent.Finished(
                                CoreAdapterCallResult.Unavailable("Empty streaming body from $providerId.", ProviderErrorKind.INVALID_RESPONSE, false)
                            )
                        )

                    if ("text/event-stream" in contentType) {
                        parseSseEvents(body.charStream().buffered().readLines(), startedMs)
                    } else {
                        val raw = body.string()
                        val parsedResult = parseSingleBody(raw, startedMs)
                        if (parsedResult is CoreAdapterCallResult.Success) {
                            listOf(
                                CoreAdapterStreamEvent.Delta(parsedResult.outputEn, parsedResult.outputFa, 0),
                                CoreAdapterStreamEvent.Finished(parsedResult),
                            )
                        } else {
                            listOf(CoreAdapterStreamEvent.Finished(parsedResult))
                        }
                    }
                }
            }.getOrElse { ex ->
                if (ex is CancellationException) throw ex
                val kind = if (ex is SocketTimeoutException) ProviderErrorKind.TIMEOUT else ProviderErrorKind.NETWORK_TRANSIENT
                listOf(
                    CoreAdapterStreamEvent.Finished(
                        CoreAdapterCallResult.Unavailable(
                            reason = "Streaming network error calling $providerId: ${ex.javaClass.simpleName}",
                            errorKind = kind,
                            isRetryable = true,
                            latencyMs = System.currentTimeMillis() - startedMs,
                        )
                    )
                )
            }
        }
        events.forEach { emit(it) }
    }

    private fun parseSseEvents(lines: List<String>, startedMs: Long): List<CoreAdapterStreamEvent> {
        val collected = mutableListOf<CoreAdapterStreamEvent>()
        val fullEn = StringBuilder()
        val fullFa = StringBuilder()
        var chunkIdx = 0

        for (line in lines) {
            if (!line.startsWith("data:")) continue
            val payload = line.removePrefix("data:").trim()
            if (payload.isBlank() || payload == "[DONE]") continue

            when (config.wireProtocol) {
                RemoteApiWireProtocol.OPENAI_CHAT_COMPLETIONS -> {
                    val parsed = runCatching { openAiRespAdapter.fromJson(payload) }.getOrNull()
                    val deltaText = parsed?.choices?.firstOrNull()?.delta?.content
                        ?: parsed?.choices?.firstOrNull()?.message?.content
                    if (!deltaText.isNullOrEmpty()) {
                        fullEn.append(deltaText)
                        collected += CoreAdapterStreamEvent.Delta(deltaText, "", chunkIdx++)
                    }
                }

                RemoteApiWireProtocol.AFRINA_PROXY_JSON -> {
                    val parsed = runCatching { afrinaResponseAdapter.fromJson(payload) }.getOrNull()
                    if (parsed != null && (parsed.outputEn.isNotEmpty() || parsed.outputFa.isNotEmpty())) {
                        fullEn.append(parsed.outputEn)
                        fullFa.append(parsed.outputFa)
                        collected += CoreAdapterStreamEvent.Delta(parsed.outputEn, parsed.outputFa, chunkIdx++)
                    }
                }
            }
        }

        val finalEn = fullEn.toString().ifBlank { fullFa.toString() }
        val finalFa = fullFa.toString().ifBlank { finalEn }
        if (finalEn.isBlank()) {
            collected += CoreAdapterStreamEvent.Finished(
                CoreAdapterCallResult.Unavailable(
                    reason = "Stream from $providerId ended without output.",
                    errorKind = ProviderErrorKind.INVALID_RESPONSE,
                    isRetryable = false,
                    latencyMs = System.currentTimeMillis() - startedMs,
                )
            )
        } else {
            collected += CoreAdapterStreamEvent.Finished(
                CoreAdapterCallResult.Success(
                    outputEn = finalEn,
                    outputFa = finalFa,
                    inputTokens = 0,
                    outputTokens = (finalEn.length / 4).coerceAtLeast(1),
                    isSimulatedExecution = false,
                    latencyMs = System.currentTimeMillis() - startedMs,
                )
            )
        }
        return collected
    }

    private fun buildHttpRequest(
        model: CoreAiModelDescriptor,
        request: CoreTaskRoutingRequest,
        stream: Boolean,
    ): Result<Request> {
        val endpointUri = config.validateEndpoint().getOrElse { return Result.failure(it) }
        val token = secretProvider.resolveRuntimeToken(config.credentialAlias)?.trim()
        if (config.requiresBearerToken && token.isNullOrBlank()) {
            return Result.failure(
                IllegalStateException("Missing runtime credential for vault alias '${config.credentialAlias}'.")
            )
        }

        val jsonBody = when (config.wireProtocol) {
            RemoteApiWireProtocol.AFRINA_PROXY_JSON -> afrinaPayloadAdapter.toJson(
                RemoteCompletionPayload(
                    model = model.modelId,
                    persona = request.persona.name,
                    taskTitle = request.taskTitle,
                    prompt = request.prompt,
                    dataClassification = request.dataClassification.name,
                    stream = stream,
                )
            )

            RemoteApiWireProtocol.OPENAI_CHAT_COMPLETIONS -> openAiReqAdapter.toJson(
                OpenAiChatRequest(
                    model = model.modelId,
                    messages = listOf(
                        OpenAiChatMessage(
                            role = "system",
                            content = "AFRINA Persona=${request.persona.name}; Classification=${request.dataClassification.name}; Task=${request.taskTitle}",
                        ),
                        OpenAiChatMessage(
                            role = "user",
                            content = request.prompt,
                        ),
                    ),
                    stream = stream,
                )
            )
        }

        val builder = Request.Builder()
            .url(endpointUri.toString())
            .post(jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Accept", if (stream) "text/event-stream, application/json" else "application/json")
        if (!token.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $token")
        }
        config.extraHeaders.forEach { (k, v) ->
            if (k.isNotBlank() && !k.equals("Authorization", ignoreCase = true)) {
                builder.header(k, v)
            }
        }
        return Result.success(builder.build())
    }

    private fun executeNonStreaming(httpRequest: Request, startedMs: Long): CoreAdapterCallResult {
        return try {
            httpClient.newCall(httpRequest).execute().use { response ->
                val code = response.code
                val rawBody = response.body?.string().orEmpty()
                val latency = System.currentTimeMillis() - startedMs
                when {
                    code == 401 || code == 403 -> CoreAdapterCallResult.Unconfigured(
                        reason = "Remote authentication failed (HTTP $code) for $providerId.",
                        errorKind = ProviderErrorKind.UNAUTHENTICATED_OR_UNCONFIGURED,
                        httpStatusCode = code,
                    )
                    code == 429 -> CoreAdapterCallResult.QuotaExhausted(
                        reason = "Remote provider returned HTTP 429 quota limit.",
                        httpStatusCode = code,
                        latencyMs = latency,
                    )
                    code in 500..599 -> CoreAdapterCallResult.Unavailable(
                        reason = "Remote server error HTTP $code from $providerId.",
                        errorKind = ProviderErrorKind.SERVER_ERROR,
                        isRetryable = true,
                        httpStatusCode = code,
                        latencyMs = latency,
                    )
                    code !in 200..299 -> CoreAdapterCallResult.Unavailable(
                        reason = "Remote HTTP $code from $providerId.",
                        errorKind = ProviderErrorKind.INVALID_RESPONSE,
                        isRetryable = false,
                        httpStatusCode = code,
                        latencyMs = latency,
                    )
                    rawBody.isBlank() -> CoreAdapterCallResult.Unavailable(
                        reason = "Empty response body from $providerId.",
                        errorKind = ProviderErrorKind.INVALID_RESPONSE,
                        isRetryable = false,
                        httpStatusCode = code,
                        latencyMs = latency,
                    )
                    else -> parseSingleBody(rawBody, startedMs)
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: SocketTimeoutException) {
            CoreAdapterCallResult.Unavailable(
                reason = "Socket timeout calling $providerId.",
                errorKind = ProviderErrorKind.TIMEOUT,
                isRetryable = true,
                latencyMs = System.currentTimeMillis() - startedMs,
            )
        } catch (io: IOException) {
            CoreAdapterCallResult.Unavailable(
                reason = "Network error calling $providerId: ${io.javaClass.simpleName}",
                errorKind = ProviderErrorKind.NETWORK_TRANSIENT,
                isRetryable = true,
                latencyMs = System.currentTimeMillis() - startedMs,
            )
        }
    }

    private fun parseSingleBody(rawBody: String, startedMs: Long): CoreAdapterCallResult {
        val latency = System.currentTimeMillis() - startedMs
        return when (config.wireProtocol) {
            RemoteApiWireProtocol.AFRINA_PROXY_JSON -> {
                val parsed = runCatching { afrinaResponseAdapter.fromJson(rawBody) }.getOrNull()
                    ?: return CoreAdapterCallResult.Unavailable(
                        reason = "Malformed completion payload from $providerId.",
                        errorKind = ProviderErrorKind.INVALID_RESPONSE,
                        isRetryable = false,
                        latencyMs = latency,
                    )
                val textEn = parsed.outputEn.ifBlank { parsed.outputFa }
                val textFa = parsed.outputFa.ifBlank { parsed.outputEn }
                if (textEn.isBlank()) {
                    CoreAdapterCallResult.Unavailable(
                        reason = "Remote provider returned empty output.",
                        errorKind = ProviderErrorKind.INVALID_RESPONSE,
                        isRetryable = false,
                        latencyMs = latency,
                    )
                } else {
                    CoreAdapterCallResult.Success(
                        outputEn = textEn,
                        outputFa = textFa,
                        inputTokens = parsed.inputTokens.coerceAtLeast(0),
                        outputTokens = parsed.outputTokens.coerceAtLeast(0),
                        isSimulatedExecution = false,
                        latencyMs = latency,
                    )
                }
            }

            RemoteApiWireProtocol.OPENAI_CHAT_COMPLETIONS -> {
                val parsed = runCatching { openAiRespAdapter.fromJson(rawBody) }.getOrNull()
                    ?: return CoreAdapterCallResult.Unavailable(
                        reason = "Malformed OpenAI chat payload from $providerId.",
                        errorKind = ProviderErrorKind.INVALID_RESPONSE,
                        isRetryable = false,
                        latencyMs = latency,
                    )
                val content = parsed.choices.firstOrNull()?.message?.content.orEmpty().trim()
                if (content.isBlank()) {
                    CoreAdapterCallResult.Unavailable(
                        reason = "Empty OpenAI completion content from $providerId.",
                        errorKind = ProviderErrorKind.INVALID_RESPONSE,
                        isRetryable = false,
                        latencyMs = latency,
                    )
                } else {
                    CoreAdapterCallResult.Success(
                        outputEn = content,
                        outputFa = content,
                        inputTokens = (parsed.usage?.promptTokens ?: 0).coerceAtLeast(0),
                        outputTokens = (parsed.usage?.completionTokens ?: 0).coerceAtLeast(0),
                        isSimulatedExecution = false,
                        latencyMs = latency,
                    )
                }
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

/**
 * Thread-safe Provider Registry managing registration, lifecycle transitions,
 * and health telemetry across Core AI provider adapters.
 */
class ProviderAdapterRegistry(
    adapters: List<CoreAiProviderAdapter>,
) {
    private data class Entry(
        val adapter: CoreAiProviderAdapter,
        var lifecycleState: ProviderLifecycleState = ProviderLifecycleState.REGISTERED,
        var healthReport: ProviderHealthReport,
    )

    private val entries = linkedMapOf<String, Entry>()
    private val healthFlow = MutableStateFlow<List<ProviderHealthReport>>(emptyList())

    init {
        adapters.forEach { register(it) }
    }

    fun observeHealthReports(): StateFlow<List<ProviderHealthReport>> = healthFlow.asStateFlow()

    @Synchronized
    fun register(adapter: CoreAiProviderAdapter) {
        val initialHealth = ProviderHealthReport(
            providerId = adapter.providerId,
            displayName = adapter.displayName,
            runtimeMode = adapter.runtimeMode,
            lifecycleState = ProviderLifecycleState.ACTIVE,
            healthState = when (adapter.runtimeMode) {
                AdapterRuntimeMode.UNCONFIGURED -> ProviderHealthState.UNCONFIGURED
                else -> if (adapter.quotaStatus().isAvailable) ProviderHealthState.HEALTHY else ProviderHealthState.UNHEALTHY
            },
            supportsStreaming = adapter.supportsStreaming,
        )
        entries[adapter.providerId] = Entry(
            adapter = adapter,
            lifecycleState = ProviderLifecycleState.ACTIVE,
            healthReport = initialHealth,
        )
        publishHealthLocked()
    }

    @Synchronized
    fun unregister(providerId: String): Boolean {
        val removed = entries.remove(providerId) ?: return false
        removed.lifecycleState = ProviderLifecycleState.SHUTDOWN
        publishHealthLocked()
        return true
    }

    @Synchronized
    fun pause(providerId: String): Boolean {
        val entry = entries[providerId] ?: return false
        entry.lifecycleState = ProviderLifecycleState.PAUSED
        entry.healthReport = entry.healthReport.copy(
            lifecycleState = ProviderLifecycleState.PAUSED,
            healthState = ProviderHealthState.DEGRADED,
            lastCheckedEpochMs = System.currentTimeMillis(),
        )
        publishHealthLocked()
        return true
    }

    @Synchronized
    fun resume(providerId: String): Boolean {
        val entry = entries[providerId] ?: return false
        entry.lifecycleState = ProviderLifecycleState.ACTIVE
        entry.healthReport = entry.healthReport.copy(
            lifecycleState = ProviderLifecycleState.ACTIVE,
            healthState = if (entry.adapter.runtimeMode == AdapterRuntimeMode.UNCONFIGURED) {
                ProviderHealthState.UNCONFIGURED
            } else {
                ProviderHealthState.HEALTHY
            },
            consecutiveFailures = 0,
            circuitOpenUntilEpochMs = null,
            lastCheckedEpochMs = System.currentTimeMillis(),
        )
        publishHealthLocked()
        return true
    }

    @Synchronized
    fun isAcceptingTraffic(providerId: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val entry = entries[providerId] ?: return false
        if (entry.lifecycleState != ProviderLifecycleState.ACTIVE &&
            entry.lifecycleState != ProviderLifecycleState.INITIALIZED
        ) {
            return false
        }
        val circuitUntil = entry.healthReport.circuitOpenUntilEpochMs
        return circuitUntil == null || nowMs >= circuitUntil
    }

    suspend fun initializeAll() {
        val list = all()
        list.forEach { adapter ->
            adapter.initialize()
            synchronized(this) {
                entries[adapter.providerId]?.let { entry ->
                    if (entry.lifecycleState == ProviderLifecycleState.REGISTERED) {
                        entry.lifecycleState = ProviderLifecycleState.INITIALIZED
                    }
                    entry.healthReport = entry.healthReport.copy(lifecycleState = entry.lifecycleState)
                }
            }
        }
        synchronized(this) { publishHealthLocked() }
    }

    suspend fun shutdownAll() {
        val list = all()
        list.forEach { adapter ->
            runCatching { adapter.shutdown() }
            synchronized(this) {
                entries[adapter.providerId]?.let { entry ->
                    entry.lifecycleState = ProviderLifecycleState.SHUTDOWN
                    entry.healthReport = entry.healthReport.copy(
                        lifecycleState = ProviderLifecycleState.SHUTDOWN,
                        healthState = ProviderHealthState.SHUTDOWN,
                        lastCheckedEpochMs = System.currentTimeMillis(),
                    )
                }
            }
        }
        synchronized(this) { publishHealthLocked() }
    }

    suspend fun refreshHealthChecks(): List<ProviderHealthReport> {
        val list = synchronized(this) { entries.values.map { it.adapter to it.lifecycleState } }
        val updated = list.map { (adapter, lifecycle) ->
            val checked = adapter.healthCheck()
            synchronized(this) {
                val entry = entries[adapter.providerId]
                val merged = if (entry != null) {
                    entry.healthReport.copy(
                        runtimeMode = checked.runtimeMode,
                        lifecycleState = lifecycle,
                        healthState = if (lifecycle == ProviderLifecycleState.SHUTDOWN) {
                            ProviderHealthState.SHUTDOWN
                        } else {
                            checked.healthState
                        },
                        lastCheckedEpochMs = System.currentTimeMillis(),
                    ).also { entry.healthReport = it }
                } else {
                    checked
                }
                merged
            }
        }
        synchronized(this) { publishHealthLocked() }
        return updated
    }

    @Synchronized
    fun recordInvocationOutcome(
        providerId: String,
        result: CoreAdapterCallResult,
        circuitBreakerThreshold: Int = 3,
        circuitBreakerCooldownMs: Long = 30_000L,
    ) {
        val entry = entries[providerId] ?: return
        val now = System.currentTimeMillis()
        val prev = entry.healthReport
        entry.healthReport = when (result) {
            is CoreAdapterCallResult.Success -> prev.copy(
                runtimeMode = entry.adapter.runtimeMode,
                healthState = ProviderHealthState.HEALTHY,
                consecutiveFailures = 0,
                totalSuccesses = prev.totalSuccesses + 1,
                lastLatencyMs = result.latencyMs,
                lastErrorKind = ProviderErrorKind.NONE,
                lastErrorMessage = null,
                circuitOpenUntilEpochMs = null,
                lastCheckedEpochMs = now,
            )

            is CoreAdapterCallResult.Unconfigured -> prev.copy(
                runtimeMode = AdapterRuntimeMode.UNCONFIGURED,
                healthState = ProviderHealthState.UNCONFIGURED,
                lastErrorKind = result.errorKind,
                lastErrorMessage = result.reason,
                lastCheckedEpochMs = now,
            )

            is CoreAdapterCallResult.QuotaExhausted -> prev.copy(
                runtimeMode = entry.adapter.runtimeMode,
                healthState = ProviderHealthState.DEGRADED,
                totalFailures = prev.totalFailures + 1,
                lastLatencyMs = result.latencyMs,
                lastErrorKind = ProviderErrorKind.RATE_LIMITED_QUOTA,
                lastErrorMessage = result.reason,
                lastCheckedEpochMs = now,
            )

            is CoreAdapterCallResult.Unavailable -> {
                val consecutive = prev.consecutiveFailures + 1
                val openUntil = if (consecutive >= circuitBreakerThreshold) now + circuitBreakerCooldownMs else null
                prev.copy(
                    runtimeMode = entry.adapter.runtimeMode,
                    healthState = if (consecutive >= circuitBreakerThreshold) ProviderHealthState.UNHEALTHY else ProviderHealthState.DEGRADED,
                    consecutiveFailures = consecutive,
                    totalFailures = prev.totalFailures + 1,
                    lastLatencyMs = result.latencyMs,
                    lastErrorKind = result.errorKind,
                    lastErrorMessage = result.reason,
                    circuitOpenUntilEpochMs = openUntil,
                    lastCheckedEpochMs = now,
                )
            }
        }
        publishHealthLocked()
    }

    @Synchronized
    fun all(): List<CoreAiProviderAdapter> = entries.values.map { it.adapter }

    @Synchronized
    fun find(providerId: String): CoreAiProviderAdapter? = entries[providerId]?.adapter

    @Synchronized
    fun healthReports(): List<ProviderHealthReport> = entries.values.map { it.healthReport }

    @Synchronized
    fun summaryModes(): Map<String, AdapterRuntimeMode> =
        entries.mapValues { it.value.adapter.runtimeMode }

    private fun publishHealthLocked() {
        healthFlow.value = entries.values.map { it.healthReport }
    }
}
