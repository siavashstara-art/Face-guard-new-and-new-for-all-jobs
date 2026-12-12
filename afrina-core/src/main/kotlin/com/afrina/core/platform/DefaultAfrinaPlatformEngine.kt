package com.afrina.core.platform

import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class DefaultAfrinaApiKeyManager : AfrinaApiKeyManager {
    private val customers = ConcurrentHashMap<String, AfrinaCustomerIdentity>()
    private val apiKeys = ConcurrentHashMap<String, AfrinaApiKeyRecord>()
    private val rawKeyToId = ConcurrentHashMap<String, String>()

    init {
        // Register default founder customer and API key for testing
        val defaultCustId = "cust-founder"
        customers[defaultCustId] = AfrinaCustomerIdentity(
            customerId = defaultCustId,
            tenantNamespace = "master",
            email = "founder@afrina.ai",
            organizationName = "AFRINA AI Platform Founder",
            tier = "ENTERPRISE",
        )
        val defaultRawKey = "afrina_live_founder_secret_12345"
        val keyId = "key-default"
        val hash = sha256(defaultRawKey)
        apiKeys[keyId] = AfrinaApiKeyRecord(
            keyId = keyId,
            customerId = defaultCustId,
            keyHash = hash,
            prefix = "afrina_live_",
        )
        rawKeyToId[defaultRawKey] = keyId
    }

    override suspend fun issueApiKey(customerId: String): Result<Pair<AfrinaApiKeyRecord, String>> {
        val cust = customers[customerId] ?: return Result.failure(IllegalArgumentException("Customer $customerId not found."))
        val keyId = "key-${UUID.randomUUID().toString().take(8)}"
        val rawKey = "afrina_live_${UUID.randomUUID().toString().replace("-", "")}"
        val hash = sha256(rawKey)
        val record = AfrinaApiKeyRecord(
            keyId = keyId,
            customerId = customerId,
            keyHash = hash,
            prefix = "afrina_live_",
        )
        apiKeys[keyId] = record
        rawKeyToId[rawKey] = keyId
        return Result.success(Pair(record, rawKey))
    }

    override suspend fun revokeApiKey(keyId: String): Result<Boolean> {
        val record = apiKeys[keyId] ?: return Result.success(false)
        apiKeys[keyId] = record.copy(isRevoked = true)
        return Result.success(true)
    }

    override suspend fun validateApiKey(rawKey: String): Result<AfrinaCustomerIdentity?> {
        val keyId = rawKeyToId[rawKey] ?: return Result.success(null)
        val record = apiKeys[keyId] ?: return Result.success(null)
        if (record.isRevoked) return Result.success(null)
        val cust = customers[record.customerId] ?: return Result.success(null)
        return Result.success(cust)
    }

    fun registerCustomer(identity: AfrinaCustomerIdentity) {
        customers[identity.customerId] = identity
    }

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

class DefaultAfrinaUsageMeter : AfrinaUsageMeter {
    private val usageRecords = mutableListOf<UsageRecord>()

    override suspend fun recordUsage(customerId: String, serviceKind: String, modelId: String, units: Long, cost: Double): Result<Unit> {
        val record = UsageRecord(
            usageId = "use-${UUID.randomUUID().toString().take(8)}",
            customerId = customerId,
            serviceKind = serviceKind,
            modelId = modelId,
            unitsConsumed = units,
            costUsd = cost,
        )
        synchronized(usageRecords) {
            usageRecords.add(record)
        }
        return Result.success(Unit)
    }

    override suspend fun getUsageForCustomer(customerId: String): List<UsageRecord> {
        synchronized(usageRecords) {
            return usageRecords.filter { it.customerId == customerId }
        }
    }
}

class DefaultAfrinaQuotaManager : AfrinaQuotaManager {
    private val quotas = ConcurrentHashMap<String, QuotaAllocation>()

    override suspend fun checkQuota(customerId: String): Result<QuotaAllocation> {
        val allocation = quotas.getOrPut(customerId) {
            QuotaAllocation(
                customerId = customerId,
                monthlyRequestLimit = 10000L,
                currentRequestsUsed = 0L,
                monthlyComputeLimitSeconds = 3600L,
                currentComputeUsedSeconds = 0L,
            )
        }
        return Result.success(allocation)
    }

    override suspend fun consumeQuota(customerId: String, requestUnits: Long, computeSeconds: Long): Result<Boolean> {
        val current = quotas.getOrPut(customerId) {
            QuotaAllocation(
                customerId = customerId,
                monthlyRequestLimit = 10000L,
                currentRequestsUsed = 0L,
                monthlyComputeLimitSeconds = 3600L,
                currentComputeUsedSeconds = 0L,
            )
        }
        val newRequests = current.currentRequestsUsed + requestUnits
        val newCompute = current.currentComputeUsedSeconds + computeSeconds
        val exceeded = newRequests > current.monthlyRequestLimit || newCompute > current.monthlyComputeLimitSeconds
        quotas[customerId] = current.copy(
            currentRequestsUsed = newRequests,
            currentComputeUsedSeconds = newCompute,
            isExceeded = exceeded,
        )
        return Result.success(!exceeded)
    }
}

class DefaultAfrinaModelRegistry : AfrinaModelRegistry {
    private val models = ConcurrentHashMap<String, ModelDescriptor>()

    init {
        models["afrina-video-v1"] = ModelDescriptor(
            modelId = "afrina-video-v1",
            modelName = "Afrina Video Diffusion V1",
            modality = "VIDEO",
            classification = "AFRINA_SELF_HOSTED",
            version = "1.0.0",
            minVramGb = 24,
            supportedResolutions = listOf("720p", "1080p"),
            isOperational = true,
        )
        models["afrina-image-v1"] = ModelDescriptor(
            modelId = "afrina-image-v1",
            modelName = "Afrina Image Gen V1",
            modality = "IMAGE",
            classification = "AFRINA_SELF_HOSTED",
            version = "1.0.0",
            minVramGb = 16,
            supportedResolutions = listOf("1024x1024", "1920x1080"),
            isOperational = true,
        )
    }

    override suspend fun registerModel(descriptor: ModelDescriptor): Result<Unit> {
        models[descriptor.modelId] = descriptor
        return Result.success(Unit)
    }

    override suspend fun getModel(modelId: String): ModelDescriptor? {
        return models[modelId]
    }

    override suspend fun listModels(): List<ModelDescriptor> {
        return models.values.toList()
    }
}

class DefaultAfrinaInferenceJobManager : AfrinaInferenceJobManager {
    private val jobs = ConcurrentHashMap<String, InferenceJob>()

    override suspend fun submitJob(customerId: String, modelId: String, prompt: String): Result<InferenceJob> {
        val jobId = "job-${UUID.randomUUID().toString().take(8)}"
        val job = InferenceJob(
            jobId = jobId,
            customerId = customerId,
            modelId = modelId,
            prompt = prompt,
            status = "COMPLETED",
            outputUri = "file:///simulated/platform/$modelId/$jobId.output",
            workerId = "worker-gpu-1",
        )
        jobs[jobId] = job
        return Result.success(job)
    }

    override suspend fun getJobStatus(jobId: String): Result<InferenceJob?> {
        return Result.success(jobs[jobId])
    }

    override suspend fun cancelJob(jobId: String): Result<Boolean> {
        val job = jobs[jobId] ?: return Result.success(false)
        jobs[jobId] = job.copy(status = "CANCELLED")
        return Result.success(true)
    }
}

class DefaultAfrinaPublicApiGateway(
    private val apiKeyManager: AfrinaApiKeyManager,
    private val quotaManager: AfrinaQuotaManager,
    private val usageMeter: AfrinaUsageMeter,
    private val modelRegistry: AfrinaModelRegistry,
    private val jobManager: AfrinaInferenceJobManager,
) : AfrinaPublicApiGateway {

    override suspend fun handlePublicRequest(apiKey: String, serviceKind: String, modelId: String, prompt: String): Result<InferenceJob> {
        val customer = apiKeyManager.validateApiKey(apiKey).getOrNull()
            ?: return Result.failure(SecurityException("Invalid or revoked API key."))

        val quota = quotaManager.checkQuota(customer.customerId).getOrNull()
            ?: return Result.failure(IllegalStateException("Quota check failed."))

        if (quota.isExceeded) {
            return Result.failure(IllegalStateException("Customer quota exceeded."))
        }

        val model = modelRegistry.getModel(modelId)
            ?: return Result.failure(IllegalArgumentException("Model $modelId not found."))

        val jobRes = jobManager.submitJob(customer.customerId, modelId, prompt)
        if (jobRes.isSuccess) {
            quotaManager.consumeQuota(customer.customerId, 1L, 10L)
            usageMeter.recordUsage(customer.customerId, serviceKind, modelId, 1L, 0.01)
        }
        return jobRes
    }
}
