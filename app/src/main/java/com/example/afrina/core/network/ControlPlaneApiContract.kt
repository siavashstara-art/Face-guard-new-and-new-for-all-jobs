package com.example.afrina.core.network

import com.squareup.moshi.JsonClass
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import java.net.URI
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class ControlPlaneHealthDto(
    val status: String,
    val apiVersion: String,
    val vpsProfile: String,
    val activeSandboxes: Int,
)

@JsonClass(generateAdapter = true)
data class RemoteCommandProposalDto(
    val proposalId: String,
    val projectId: String,
    val agentRole: String,
    val command: String,
    val requiresHumanApproval: Boolean,
)

@JsonClass(generateAdapter = true)
data class ApprovalDecisionDto(
    val approved: Boolean,
    val reason: String? = null,
)

/**
 * Provider-independent HTTP contract for the future self-hosted Linux VPS Control Plane.
 * Defines the typed API contract without requiring a live VPS connection.
 */
interface ControlPlaneApiContract {
    @GET("v1/system/health")
    suspend fun getSystemHealth(): ControlPlaneHealthDto

    @POST("v1/projects/{projectId}/builds")
    suspend fun triggerBuild(
        @Path("projectId") projectId: String,
        @Body payload: Map<String, String>,
    ): RemoteCommandProposalDto

    @POST("v1/approvals/{proposalId}")
    suspend fun submitApproval(
        @Path("proposalId") proposalId: String,
        @Body decision: ApprovalDecisionDto,
    )
}

object SecureHttpClientFactory {
    fun requireHttpsUri(rawUrl: String): URI {
        val uri = URI(rawUrl.trim())
        val scheme = uri.scheme?.lowercase().orEmpty()
        require(scheme == "https") {
            "Cleartext '$scheme' network transport rejected; HTTPS is mandatory."
        }
        val host = uri.host?.lowercase().orEmpty()
        require(host.isNotBlank()) { "HTTPS URL must define a valid host." }
        return uri
    }

    fun createClient(
        enableBodyLogs: Boolean = false,
        enforceHttpsOnly: Boolean = true,
    ): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = if (enableBodyLogs) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
            redactHeader("Authorization")
            redactHeader("X-Afrina-Signature")
            redactHeader("X-Api-Key")
            redactHeader("Cookie")
        }
        val builder = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(logging)
        if (enforceHttpsOnly) {
            builder.connectionSpecs(listOf(ConnectionSpec.MODERN_TLS, ConnectionSpec.COMPATIBLE_TLS))
            builder.addInterceptor { chain ->
                val req = chain.request()
                if (!req.isHttps) {
                    throw SecurityException("Blocked cleartext HTTP request to '${req.url.host}'; HTTPS required.")
                }
                chain.proceed(req)
            }
        }
        return builder.build()
    }
}
