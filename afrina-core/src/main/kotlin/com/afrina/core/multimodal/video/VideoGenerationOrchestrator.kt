package com.afrina.core.multimodal.video

import com.afrina.core.security.CoreActorPrincipal
import com.afrina.core.security.CoreAuditRedactor
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class SandboxVideoProviderAdapter : VideoProviderAdapter {
    override val providerId: String = "sandbox-video-provider"
    override val capabilities: VideoProviderCapabilities = VideoProviderCapabilities(
        providerId = providerId,
        displayName = "AFRINA Video Sandbox Adapter",
        supportsTextToVideo = true,
        supportsImageToVideo = true,
        supportsFirstLastFrame = true,
        supportsExtension = true,
        requiresCredentials = false,
        isConfigured = true,
    )

    private val jobs = ConcurrentHashMap<String, VideoGenerationResult>()

    override suspend fun submitJob(request: VideoGenerationRequest): Result<VideoGenerationResult> {
        val jobId = "vjob-${UUID.randomUUID().toString().take(8)}"
        val assetId = "vasset-${UUID.randomUUID().toString().take(8)}"
        val videoAsset = VideoAsset(
            assetId = assetId,
            tenantNamespace = request.tenantNamespace,
            appId = request.appId,
            storageUri = "file:///simulated/video/${request.appId}/$jobId.mp4",
            durationMs = (request.durationSeconds * 1000).toLong(),
        )
        val result = VideoGenerationResult(
            jobId = jobId,
            status = VideoGenerationStatus.COMPLETED,
            videoAsset = videoAsset,
            progressPercent = 100,
            providerId = providerId,
            isSandbox = true,
        )
        jobs[jobId] = result
        return Result.success(result)
    }

    override suspend fun pollJobStatus(jobId: String): Result<VideoGenerationResult> {
        val job = jobs[jobId] ?: return Result.failure(IllegalArgumentException("Video job $jobId not found."))
        return Result.success(job)
    }

    override suspend fun cancelJob(jobId: String): Result<Boolean> {
        val job = jobs[jobId] ?: return Result.success(false)
        jobs[jobId] = job.copy(status = VideoGenerationStatus.CANCELLED)
        return Result.success(true)
    }
}

class DefaultVideoGenerationOrchestrator(
    private val adapters: List<VideoProviderAdapter> = listOf(SandboxVideoProviderAdapter()),
) : VideoGenerationOrchestrator, VideoGenerationJobManager {

    private val jobStore = ConcurrentHashMap<String, VideoGenerationResult>()

    private fun primaryAdapter(isSandbox: Boolean): VideoProviderAdapter {
        return if (isSandbox) {
            adapters.firstOrNull { it.providerId.contains("sandbox") } ?: adapters.first()
        } else {
            adapters.firstOrNull { it.capabilities.isConfigured } ?: adapters.first()
        }
    }

    override suspend fun generateVideo(actor: CoreActorPrincipal, request: VideoGenerationRequest): Result<VideoGenerationResult> {
        val sanitizedPrompt = CoreAuditRedactor.redactSecrets(request.prompt)
        val sanitizedReq = request.copy(prompt = sanitizedPrompt)
        val adapter = primaryAdapter(sanitizedReq.isSandbox)
        val res = adapter.submitJob(sanitizedReq)
        res.onSuccess {
            jobStore[it.jobId] = it
        }
        return res
    }

    override suspend fun getJobStatus(actor: CoreActorPrincipal, jobId: String): Result<VideoGenerationResult> {
        val cached = jobStore[jobId]
        if (cached != null) return Result.success(cached)
        for (adapter in adapters) {
            val res = adapter.pollJobStatus(jobId)
            if (res.isSuccess) {
                val found = res.getOrThrow()
                jobStore[jobId] = found
                return Result.success(found)
            }
        }
        return Result.failure(IllegalArgumentException("Video job $jobId not found across adapters."))
    }

    override suspend fun listProviderCapabilities(): List<VideoProviderCapabilities> {
        return adapters.map { it.capabilities }
    }

    override suspend fun submitGeneration(request: VideoGenerationRequest): VideoGenerationResult {
        val actor = CoreActorPrincipal(
            actorId = "internal-system-actor",
            edition = com.afrina.core.security.CoreEditionKind.CUSTOMER_STANDARD,
            tenantNamespace = request.tenantNamespace,
        )
        return generateVideo(actor, request).getOrElse {
            VideoGenerationResult(
                jobId = "vjob-failed",
                status = VideoGenerationStatus.FAILED,
                errorMessage = it.message ?: "Video generation failed",
            )
        }
    }

    override suspend fun checkStatus(jobId: String): VideoGenerationResult {
        val actor = CoreActorPrincipal(
            actorId = "internal-system-actor",
            edition = com.afrina.core.security.CoreEditionKind.CUSTOMER_STANDARD,
            tenantNamespace = "master",
        )
        return getJobStatus(actor, jobId).getOrElse {
            VideoGenerationResult(
                jobId = jobId,
                status = VideoGenerationStatus.FAILED,
                errorMessage = it.message ?: "Job status check failed",
            )
        }
    }

    override suspend fun cancelJob(jobId: String): Boolean {
        for (adapter in adapters) {
            val res = adapter.cancelJob(jobId)
            if (res.isSuccess && res.getOrThrow()) {
                jobStore[jobId]?.let { jobStore[jobId] = it.copy(status = VideoGenerationStatus.CANCELLED) }
                return true
            }
        }
        return false
    }
}
