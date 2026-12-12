package com.afrina.core.platform

enum class ProviderClassification {
    AFRINA_SELF_HOSTED,
    OPTIONAL_EXTERNAL_PROVIDER,
    LOCAL_SANDBOX,
    NOT_CONFIGURED
}

data class ModelDeploymentDescriptor(
    val modelId: String,
    val license: String,
    val minVramGb: Int,
    val requiredRamGb: Int,
    val requiredStorageGb: Int,
    val downloadSizeBytes: Long,
    val supportedResolutions: List<String>,
    val maxDurationSeconds: Int,
    val supportsImageToVideo: Boolean,
    val supportsTextToVideo: Boolean,
    val deploymentComplexity: String,
)

data class InferenceResourceStatus(
    val workerId: String,
    val availableVramGb: Int,
    val totalVramGb: Int,
    val cpuLoadPercent: Int,
    val activeJobsCount: Int,
)

interface SelfHostedModelAdapter {
    val modelId: String
    val classification: ProviderClassification
    suspend fun loadModel(): Result<Boolean>
    suspend fun unloadModel(): Result<Boolean>
    suspend fun executeInference(prompt: String, params: Map<String, Any>): Result<String>
}

interface ModelRuntimeManager {
    suspend fun deployModel(modelId: String): Result<Boolean>
    suspend fun retireModel(modelId: String): Result<Boolean>
    suspend fun activeRuntimeCount(): Int
}

interface InferenceResourceMonitor {
    suspend fun queryResourceStatus(): Result<InferenceResourceStatus>
}

interface ModelHealthMonitor {
    suspend fun checkHealth(modelId: String): Result<Boolean>
}
