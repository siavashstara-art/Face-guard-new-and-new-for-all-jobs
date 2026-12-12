package com.afrina.core.platform

data class AfrinaCustomerIdentity(
    val customerId: String,
    val tenantNamespace: String,
    val email: String,
    val organizationName: String,
    val isActive: Boolean = true,
    val tier: String = "DEVELOPER",
    val createdAtEpochMs: Long = System.currentTimeMillis(),
)

data class AfrinaApiKeyRecord(
    val keyId: String,
    val customerId: String,
    val keyHash: String,
    val prefix: String,
    val isRevoked: Boolean = false,
    val expiresAtEpochMs: Long? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
)

data class UsageRecord(
    val usageId: String,
    val customerId: String,
    val serviceKind: String,
    val modelId: String,
    val unitsConsumed: Long,
    val costUsd: Double,
    val timestampEpochMs: Long = System.currentTimeMillis(),
)

data class QuotaAllocation(
    val customerId: String,
    val monthlyRequestLimit: Long,
    val currentRequestsUsed: Long,
    val monthlyComputeLimitSeconds: Long,
    val currentComputeUsedSeconds: Long,
    val isExceeded: Boolean = false,
)

data class BillingSubscription(
    val subscriptionId: String,
    val customerId: String,
    val planName: String,
    val monthlyFeeUsd: Double,
    val status: String = "ACTIVE",
    val renewalEpochMs: Long,
)

data class ModelDescriptor(
    val modelId: String,
    val modelName: String,
    val modality: String, // "IMAGE", "VIDEO", "AUDIO", "TEXT"
    val classification: String, // "AFRINA_SELF_HOSTED", "OPTIONAL_EXTERNAL_PROVIDER", "LOCAL_SANDBOX"
    val version: String,
    val minVramGb: Int,
    val supportedResolutions: List<String>,
    val isOperational: Boolean = false,
)

data class InferenceJob(
    val jobId: String,
    val customerId: String,
    val modelId: String,
    val prompt: String,
    val status: String, // "QUEUED", "RUNNING", "COMPLETED", "FAILED", "CANCELLED"
    val outputUri: String? = null,
    val errorMessage: String? = null,
    val workerId: String? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
)

interface AfrinaApiKeyManager {
    suspend fun issueApiKey(customerId: String): Result<Pair<AfrinaApiKeyRecord, String>> // Returns record and raw key once
    suspend fun revokeApiKey(keyId: String): Result<Boolean>
    suspend fun validateApiKey(rawKey: String): Result<AfrinaCustomerIdentity?>
}

interface AfrinaUsageMeter {
    suspend fun recordUsage(customerId: String, serviceKind: String, modelId: String, units: Long, cost: Double): Result<Unit>
    suspend fun getUsageForCustomer(customerId: String): List<UsageRecord>
}

interface AfrinaQuotaManager {
    suspend fun checkQuota(customerId: String): Result<QuotaAllocation>
    suspend fun consumeQuota(customerId: String, requestUnits: Long, computeSeconds: Long): Result<Boolean>
}

interface AfrinaBillingContract {
    suspend fun getSubscription(customerId: String): Result<BillingSubscription?>
    suspend fun updateSubscription(customerId: String, newPlan: String): Result<BillingSubscription>
}

interface AfrinaModelRegistry {
    suspend fun registerModel(descriptor: ModelDescriptor): Result<Unit>
    suspend fun getModel(modelId: String): ModelDescriptor?
    suspend fun listModels(): List<ModelDescriptor>
}

interface AfrinaInferenceJobManager {
    suspend fun submitJob(customerId: String, modelId: String, prompt: String): Result<InferenceJob>
    suspend fun getJobStatus(jobId: String): Result<InferenceJob?>
    suspend fun cancelJob(jobId: String): Result<Boolean>
}

interface AfrinaPublicApiGateway {
    suspend fun handlePublicRequest(apiKey: String, serviceKind: String, modelId: String, prompt: String): Result<InferenceJob>
}
