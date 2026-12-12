package com.afrina.core.sdk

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
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Versioned HTTP/JSON API contract for future server-hosted / VPS AFRINA AI CORE execution.
 * Independent Android clients do NOT require a VPS when running `:afrina-core` locally,
 * but can switch to this exact `/v1` HTTP endpoint contract seamlessly when a remote hub is provisioned.
 */
object AfrinaRemoteApiContract {
    const val HEADER_APP_ID = "X-Afrina-App-Id"
    const val HEADER_SDK_VERSION = "X-Afrina-Sdk-Version"
    const val HEADER_TENANT_NAMESPACE = "X-Afrina-Tenant-Namespace"

    const val ENDPOINT_HANDSHAKE = "/v1/sdk/handshake"
    const val ENDPOINT_AI_INFER = "/v1/ai/infer"
    const val ENDPOINT_MEMORY_SEARCH = "/v1/memory/search"
    const val ENDPOINT_WORKFLOW_EXECUTE = "/v1/workflows/execute"
}

@JsonClass(generateAdapter = true)
data class RemoteSdkHandshakeRequest(
    val appId: String,
    val packageName: String,
    val clientSdkVersion: String,
    val tenantNamespace: String,
)

@JsonClass(generateAdapter = true)
data class RemoteSdkHandshakeResponse(
    val accepted: Boolean,
    val serverCoreVersion: String,
    val grantedRoles: List<String> = emptyList(),
    val message: String = "",
)

@JsonClass(generateAdapter = true)
data class RemoteAiInferRequest(
    val appId: String,
    val tenantNamespace: String,
    val actorId: String,
    val persona: String,
    val taskTitle: String,
    val prompt: String,
    val complexity: String = "STANDARD",
    val dataClassification: String = "PROJECT_CODE",
    val preferredProviderIds: List<String> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class RemoteAiInferResponse(
    val requestId: String,
    val providerId: String,
    val modelId: String,
    val textEn: String,
    val textFa: String,
    val fallbackTriggered: Boolean = false,
    val estimatedCostUsd: Double = 0.0,
)

@JsonClass(generateAdapter = true)
data class RemoteMemorySearchRequest(
    val appId: String,
    val tenantNamespace: String,
    val userId: String,
    val queryText: String,
    val maxResults: Int = 15,
)

@JsonClass(generateAdapter = true)
data class RemoteMemorySearchItem(
    val id: String,
    val layer: String,
    val contentSummary: String,
    val relevanceScore: Double,
)

@JsonClass(generateAdapter = true)
data class RemoteMemorySearchResponse(
    val retrievalMode: String,
    val hits: List<RemoteMemorySearchItem>,
)

@JsonClass(generateAdapter = true)
data class RemoteApiErrorEnvelope(
    val code: String,
    val messageEn: String,
    val messageFa: String = "",
    val recoverable: Boolean = true,
)

data class AfrinaRemoteServerConfig(
    val baseUrlProvider: () -> String?,
    val credentialAlias: String = "afrina_remote_core_token",
    val allowLocalDevHostForTest: Boolean = false,
) {
    fun validatedBaseUri(): URI? = runCatching {
        val raw = baseUrlProvider()?.trim().orEmpty()
        if (raw.isBlank()) return null
        val uri = URI(raw)
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        if (host.isBlank()) return null
        if (!allowLocalDevHostForTest) {
            if (scheme != "https") return null
            if (host == "localhost" || host == "127.0.0.1" || host.endsWith(".local")) return null
        } else if (scheme != "https" && scheme != "http") {
            return null
        }
        uri
    }.getOrNull()
}

/**
 * Config-gated HTTP client implementing [AfrinaRemoteApiContract].
 * Fails closed cleanly whenever remote server HTTPS URL or bearer token is absent.
 */
class HttpAfrinaRemoteSdkClient(
    private val config: AfrinaRemoteServerConfig,
    private val secretProvider: CoreRuntimeSecretProvider,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build(),
    moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build(),
) {
    private val handshakeReqAdapter = moshi.adapter(RemoteSdkHandshakeRequest::class.java)
    private val handshakeRespAdapter = moshi.adapter(RemoteSdkHandshakeResponse::class.java)
    private val inferReqAdapter = moshi.adapter(RemoteAiInferRequest::class.java)
    private val inferRespAdapter = moshi.adapter(RemoteAiInferResponse::class.java)
    private val searchReqAdapter = moshi.adapter(RemoteMemorySearchRequest::class.java)
    private val searchRespAdapter = moshi.adapter(RemoteMemorySearchResponse::class.java)

    val isConfigured: Boolean
        get() = config.validatedBaseUri() != null &&
            !secretProvider.resolveRuntimeToken(config.credentialAlias).isNullOrBlank()

    suspend fun handshake(request: RemoteSdkHandshakeRequest): Result<RemoteSdkHandshakeResponse> =
        postJson(
            endpoint = AfrinaRemoteApiContract.ENDPOINT_HANDSHAKE,
            appId = request.appId,
            tenantNamespace = request.tenantNamespace,
            bodyJson = handshakeReqAdapter.toJson(request),
            parse = { handshakeRespAdapter.fromJson(it) },
        )

    suspend fun infer(request: RemoteAiInferRequest): Result<RemoteAiInferResponse> =
        postJson(
            endpoint = AfrinaRemoteApiContract.ENDPOINT_AI_INFER,
            appId = request.appId,
            tenantNamespace = request.tenantNamespace,
            bodyJson = inferReqAdapter.toJson(request),
            parse = { inferRespAdapter.fromJson(it) },
        )

    suspend fun searchMemories(request: RemoteMemorySearchRequest): Result<RemoteMemorySearchResponse> =
        postJson(
            endpoint = AfrinaRemoteApiContract.ENDPOINT_MEMORY_SEARCH,
            appId = request.appId,
            tenantNamespace = request.tenantNamespace,
            bodyJson = searchReqAdapter.toJson(request),
            parse = { searchRespAdapter.fromJson(it) },
        )

    private suspend fun <T> postJson(
        endpoint: String,
        appId: String,
        tenantNamespace: String,
        bodyJson: String,
        parse: (String) -> T?,
    ): Result<T> {
        val baseUri = config.validatedBaseUri()
            ?: return Result.failure(IllegalStateException("Remote AFRINA server HTTPS URL is unconfigured or invalid."))
        val token = secretProvider.resolveRuntimeToken(config.credentialAlias)?.trim()
        if (token.isNullOrBlank()) {
            return Result.failure(SecurityException("Remote AFRINA server runtime bearer token '${config.credentialAlias}' is missing."))
        }

        val url = "${baseUri.toString().trimEnd('/')}$endpoint"
        val req = Request.Builder()
            .url(url)
            .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Authorization", "Bearer $token")
            .header(AfrinaRemoteApiContract.HEADER_APP_ID, appId)
            .header(AfrinaRemoteApiContract.HEADER_SDK_VERSION, AfrinaSdkVersion.SDK_VERSION)
            .header(AfrinaRemoteApiContract.HEADER_TENANT_NAMESPACE, tenantNamespace)
            .build()

        return withContext(Dispatchers.IO) {
            runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        error("Remote AFRINA API returned HTTP ${resp.code} on $endpoint")
                    }
                    parse(raw) ?: error("Malformed JSON response from $endpoint")
                }
            }
        }
    }
}
