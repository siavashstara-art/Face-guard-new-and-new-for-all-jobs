package com.afrina.core.multimodal

import com.afrina.core.provider.AdapterRuntimeMode
import com.afrina.core.provider.ProviderErrorKind
import com.afrina.core.security.CoreActorPrincipal
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

enum class MultimodalCapabilityKind {
    TEXT_TO_IMAGE,
    IMAGE_TO_IMAGE,
    IMAGE_UNDERSTANDING,
    IMAGE_EDITING,
    TEXT_TO_VIDEO,
    IMAGE_TO_VIDEO,
    VIDEO_EDITING,
    AUDIO_VIDEO_SYNC,
    SCENARIO_SCREENPLAY,
    STORYBOARD,
}

enum class MediaCapabilityState {
    REAL_IMPLEMENTED,
    CONFIGURATION_REQUIRED,
    SIMULATED_SANDBOX,
    NOT_IMPLEMENTED,
}

enum class MediaJobStatus {
    QUEUED,
    PROCESSING,
    AWAITING_APPROVAL,
    COMPLETED,
    FAILED,
    CANCELLED,
}

enum class MediaAssetKind {
    IMAGE_GENERATED,
    IMAGE_EDITED,
    VIDEO_GENERATED,
    VIDEO_EDITED,
    STORYBOARD_JSON,
    SCREENPLAY_TEXT,
    AUDIO_VIDEO_SYNTHESIZED,
}

data class MediaProviderCapabilities(
    val providerId: String,
    val displayName: String,
    val supportedCapabilities: Set<MultimodalCapabilityKind>,
    val state: MediaCapabilityState,
    val maxResolution: String = "1080p",
    val supportsAsyncJobs: Boolean = true,
    val requiresApiKeyOrToken: Boolean = true,
    val credentialAlias: String = "multimodal_provider_token",
    val noteEn: String,
    val noteFa: String,
)

data class MediaAsset(
    val assetId: String = "asset-${UUID.randomUUID().toString().take(8)}",
    val tenantNamespace: String,
    val appId: String,
    val kind: MediaAssetKind,
    val storageUri: String,
    val mimeType: String,
    val width: Int? = null,
    val height: Int? = null,
    val durationMs: Long? = null,
    val promptUsed: String,
    val providerId: String,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
)

data class MediaGenerationJob(
    val jobId: String = "job-${UUID.randomUUID().toString().take(8)}",
    val tenantNamespace: String,
    val appId: String,
    val capability: MultimodalCapabilityKind,
    val status: MediaJobStatus,
    val progressPercent: Int = 0,
    val assetId: String? = null,
    val errorReason: String? = null,
    val isSimulated: Boolean = false,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = createdAtEpochMs,
)

data class MultimodalGenerationRequest(
    val requestId: String = "mmreq-${UUID.randomUUID().toString().take(8)}",
    val tenantNamespace: String,
    val appId: String,
    val actor: CoreActorPrincipal,
    val capability: MultimodalCapabilityKind,
    val prompt: String,
    val inputAssetUris: List<String> = emptyList(),
    val aspectRatio: String = "16:9",
    val durationSeconds: Int = 5,
    val preferredProviderId: String? = null,
    val explicitSensitiveDataAuthorized: Boolean = false,
)

data class MultimodalGenerationResult(
    val requestId: String,
    val jobId: String? = null,
    val asset: MediaAsset? = null,
    val status: MediaJobStatus,
    val providerId: String,
    val errorReason: String? = null,
    val isSimulated: Boolean = false,
    val latencyMs: Long = 0L,
)

/**
 * Unified Image Generation Provider interface (Text-to-Image, Image-to-Image, Image Editing).
 */
interface ImageGenerationProvider {
    val providerId: String
    val capabilities: MediaProviderCapabilities

    suspend fun generateImage(request: MultimodalGenerationRequest): MultimodalGenerationResult
    suspend fun editImage(request: MultimodalGenerationRequest): MultimodalGenerationResult
}

/**
 * Unified Video Generation Provider interface (Text-to-Video, Image-to-Video, Video Editing & Composition).
 */
interface VideoGenerationProvider {
    val providerId: String
    val capabilities: MediaProviderCapabilities

    suspend fun generateVideo(request: MultimodalGenerationRequest): MultimodalGenerationResult
    suspend fun editVideo(request: MultimodalGenerationRequest): MultimodalGenerationResult
}

/**
 * Unified Image Understanding Provider interface (Multimodal Vision Q&A, Storyboard & Scenario Analysis).
 */
interface ImageUnderstandingProvider {
    val providerId: String
    val capabilities: MediaProviderCapabilities

    suspend fun understandImage(request: MultimodalGenerationRequest): MultimodalGenerationResult
}

/**
 * Unified Video Processing Provider interface (Audio-Video Synchronization & Advanced Editing).
 */
interface VideoProcessingProvider {
    val providerId: String
    val capabilities: MediaProviderCapabilities

    suspend fun synchronizeAudioVideo(request: MultimodalGenerationRequest): MultimodalGenerationResult
}

/**
 * Unified Multimodal Orchestration Engine interface integrated with the core router and job store.
 */
interface CoreMultimodalOrchestrator {
    fun observeJobs(): StateFlow<List<MediaGenerationJob>>
    fun observeAssets(): StateFlow<List<MediaAsset>>

    suspend fun submitJob(request: MultimodalGenerationRequest): MultimodalGenerationResult
    suspend fun cancelJob(jobId: String): Boolean
    suspend fun retryJob(jobId: String): MultimodalGenerationResult
    fun registeredProviders(): List<MediaProviderCapabilities>
}
