package com.afrina.core.multimodal.image

import com.afrina.core.multimodal.MediaAsset
import com.afrina.core.multimodal.MediaJobStatus
import com.afrina.core.multimodal.MultimodalCapabilityKind
import com.afrina.core.security.CoreActorPrincipal
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

enum class ImageOutputFormat {
    PNG,
    JPEG,
    WEBP,
}

enum class ImageQualityMode {
    STANDARD,
    HD,
    ULTRA,
}

enum class ImageStylePreset {
    NONE,
    PHOTOREALISTIC,
    CINEMATIC,
    ANIME,
    ARCHITECTURAL_MINIMAL,
    TERRACOTTA_ATELIER,
    WARM_EDITORIAL,
}

data class ImageGenerationRequest(
    val requestId: String = "imgreq-${UUID.randomUUID().toString().take(8)}",
    val tenantNamespace: String,
    val appId: String,
    val prompt: String,
    val negativePrompt: String? = null,
    val aspectRatio: String = "16:9",
    val resolution: String = "1024x1024",
    val quality: ImageQualityMode = ImageQualityMode.STANDARD,
    val stylePreset: ImageStylePreset = ImageStylePreset.NONE,
    val outputFormat: ImageOutputFormat = ImageOutputFormat.PNG,
    val sampleCount: Int = 1,
    val preferredProviderId: String? = null,
    val explicitSensitiveDataAuthorized: Boolean = false,
)

data class ImageEditingRequest(
    val requestId: String = "imgedit-${UUID.randomUUID().toString().take(8)}",
    val tenantNamespace: String,
    val appId: String,
    val sourceImageUri: String,
    val maskImageUri: String? = null,
    val prompt: String,
    val transformStrength: Double = 0.75,
    val aspectRatio: String = "16:9",
    val preferredProviderId: String? = null,
)

data class ImageUnderstandingRequest(
    val requestId: String = "imgund-${UUID.randomUUID().toString().take(8)}",
    val tenantNamespace: String,
    val appId: String,
    val imageUri: String,
    val prompt: String = "Describe and analyze this image in detail.",
    val preferredProviderId: String? = null,
)

data class ImageGenerationResult(
    val requestId: String,
    val jobId: String? = null,
    val assets: List<MediaAsset> = emptyList(),
    val analysisText: String? = null,
    val status: MediaJobStatus,
    val providerId: String,
    val isSimulated: Boolean = false,
    val errorReason: String? = null,
    val latencyMs: Long = 0L,
)

interface ImageAssetRepository {
    suspend fun saveAsset(asset: MediaAsset)
    suspend fun getAsset(assetId: String): MediaAsset?
    suspend fun listAssets(tenantNamespace: String, appId: String): List<MediaAsset>
    suspend fun deleteAsset(assetId: String): Boolean
}

interface ImageGenerationJobManager {
    fun observeJobs(): StateFlow<List<com.afrina.core.multimodal.MediaGenerationJob>>
    suspend fun submitGeneration(request: ImageGenerationRequest): ImageGenerationResult
    suspend fun submitEditing(request: ImageEditingRequest): ImageGenerationResult
    suspend fun submitUnderstanding(request: ImageUnderstandingRequest): ImageGenerationResult
    suspend fun cancelJob(jobId: String): Boolean
}
