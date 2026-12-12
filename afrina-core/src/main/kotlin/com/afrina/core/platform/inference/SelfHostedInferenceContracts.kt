package com.afrina.core.platform.inference

enum class SelfHostedOperationalState {
    IMPLEMENTED_NOT_DEPLOYED,
    MODEL_WEIGHTS_REQUIRED,
    GPU_INFRASTRUCTURE_REQUIRED,
    CONFIGURATION_REQUIRED,
    SELF_HOSTED_READY,
    REAL_INFERENCE_TESTED,
    SIMULATED_SANDBOX,
    NOT_IMPLEMENTED
}

data class ImageInferenceRequest(
    val jobId: String,
    val modelId: String,
    val prompt: String,
    val negativePrompt: String? = null,
    val width: Int = 1024,
    val height: Int = 1024,
    val steps: Int = 30,
    val guidanceScale: Float = 7.5f,
    val seed: Long? = null,
    val sourceImageUri: String? = null,
    val strength: Float? = null,
)

data class ImageInferenceResult(
    val jobId: String,
    val modelId: String,
    val status: String, // "COMPLETED", "FAILED", "CANCELLED", "PROCESSING"
    val outputAssetUri: String? = null,
    val seedUsed: Long = 42L,
    val inferenceTimeMs: Long = 0L,
    val operationalState: SelfHostedOperationalState = SelfHostedOperationalState.SIMULATED_SANDBOX,
    val errorMessage: String? = null,
)

data class VideoInferenceRequest(
    val jobId: String,
    val modelId: String,
    val prompt: String,
    val sourceImageUri: String? = null,
    val width: Int = 1280,
    val height: Int = 720,
    val durationSeconds: Int = 5,
    val frameRate: Int = 24,
    val steps: Int = 50,
    val seed: Long? = null,
)

data class VideoInferenceResult(
    val jobId: String,
    val modelId: String,
    val status: String,
    val outputAssetUri: String? = null,
    val durationMs: Long = 5000L,
    val inferenceTimeMs: Long = 0L,
    val operationalState: SelfHostedOperationalState = SelfHostedOperationalState.SIMULATED_SANDBOX,
    val errorMessage: String? = null,
)

data class GpuWorkerInfo(
    val workerId: String,
    val gpuModel: String,
    val totalVramMb: Long,
    val availableVramMb: Long,
    val activeJobsCount: Int = 0,
    val isHealthy: Boolean = true,
)

interface AfrinaImageInferenceRuntime {
    suspend fun submitImageInference(request: ImageInferenceRequest): Result<ImageInferenceResult>
    suspend fun getJobStatus(jobId: String): Result<ImageInferenceResult?>
    suspend fun cancelJob(jobId: String): Result<Boolean>
}

interface AfrinaVideoInferenceRuntime {
    suspend fun submitVideoInference(request: VideoInferenceRequest): Result<VideoInferenceResult>
    suspend fun getJobStatus(jobId: String): Result<VideoInferenceResult?>
    suspend fun cancelJob(jobId: String): Result<Boolean>
}

interface AfrinaGpuWorkerManager {
    suspend fun registerWorker(worker: GpuWorkerInfo): Result<Unit>
    suspend fun unregisterWorker(workerId: String): Result<Unit>
    suspend fun listWorkers(): List<GpuWorkerInfo>
    suspend fun allocateWorkerForJob(requiredVramMb: Long): Result<GpuWorkerInfo?>
}
