package com.afrina.core.multimodal.video

import com.afrina.core.security.CoreActorPrincipal

data class VideoGenerationRequest(
    val tenantNamespace: String,
    val appId: String,
    val prompt: String,
    val sourceImageUri: String? = null,
    val firstFrameUri: String? = null,
    val lastFrameUri: String? = null,
    val durationSeconds: Int = 5,
    val resolution: String = "1080p",
    val aspectRatio: String = "16:9",
    val frameRate: Int = 24,
    val quality: String = "standard",
    val isSandbox: Boolean = false,
)

data class VideoAsset(
    val assetId: String,
    val tenantNamespace: String,
    val appId: String,
    val storageUri: String,
    val mimeType: String = "video/mp4",
    val width: Int = 1920,
    val height: Int = 1080,
    val durationMs: Long = 5000L,
    val fileSize: Long = 1024000L,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
)

enum class VideoGenerationStatus {
    QUEUED,
    SUBMITTED,
    PROCESSING,
    COMPLETED,
    FAILED,
    CANCELLED,
    INTERRUPTED
}

data class VideoGenerationResult(
    val jobId: String,
    val status: VideoGenerationStatus,
    val videoAsset: VideoAsset? = null,
    val progressPercent: Int = 0,
    val errorMessage: String? = null,
    val providerId: String = "sandbox",
    val isSandbox: Boolean = true,
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
)

data class VideoProviderCapabilities(
    val providerId: String,
    val displayName: String,
    val supportsTextToVideo: Boolean = true,
    val supportsImageToVideo: Boolean = true,
    val supportsFirstLastFrame: Boolean = false,
    val supportsExtension: Boolean = false,
    val supportedResolutions: List<String> = listOf("720p", "1080p", "4K"),
    val supportedAspectRatios: List<String> = listOf("16:9", "9:16", "1:1"),
    val requiresCredentials: Boolean = true,
    val isConfigured: Boolean = false,
)

interface VideoProviderAdapter {
    val providerId: String
    val capabilities: VideoProviderCapabilities
    suspend fun submitJob(request: VideoGenerationRequest): Result<VideoGenerationResult>
    suspend fun pollJobStatus(jobId: String): Result<VideoGenerationResult>
    suspend fun cancelJob(jobId: String): Result<Boolean>
}

interface VideoAssetRepository {
    suspend fun saveAsset(asset: VideoAsset): Result<Unit>
    suspend fun getAsset(assetId: String): VideoAsset?
    suspend fun listAssetsForApp(appId: String): List<VideoAsset>
}

interface VideoGenerationJobManager {
    suspend fun submitGeneration(request: VideoGenerationRequest): VideoGenerationResult
    suspend fun checkStatus(jobId: String): VideoGenerationResult
    suspend fun cancelJob(jobId: String): Boolean
}

interface VideoGenerationOrchestrator {
    suspend fun generateVideo(actor: CoreActorPrincipal, request: VideoGenerationRequest): Result<VideoGenerationResult>
    suspend fun getJobStatus(actor: CoreActorPrincipal, jobId: String): Result<VideoGenerationResult>
    suspend fun listProviderCapabilities(): List<VideoProviderCapabilities>
}
