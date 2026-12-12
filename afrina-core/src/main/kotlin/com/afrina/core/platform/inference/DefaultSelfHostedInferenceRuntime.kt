package com.afrina.core.platform.inference

import java.util.concurrent.ConcurrentHashMap

class DefaultAfrinaGpuWorkerManager : AfrinaGpuWorkerManager {
    private val workers = ConcurrentHashMap<String, GpuWorkerInfo>()

    init {
        // Register default GPU worker nodes (can be simulated sandbox or real hardware)
        workers["gpu-worker-1"] = GpuWorkerInfo(
            workerId = "gpu-worker-1",
            gpuModel = "NVIDIA A100-SXM4-80GB",
            totalVramMb = 81920L,
            availableVramMb = 75000L,
            activeJobsCount = 0,
            isHealthy = true,
        )
        workers["gpu-worker-2"] = GpuWorkerInfo(
            workerId = "gpu-worker-2",
            gpuModel = "NVIDIA RTX 4090-24GB",
            totalVramMb = 24576L,
            availableVramMb = 22000L,
            activeJobsCount = 0,
            isHealthy = true,
        )
    }

    override suspend fun registerWorker(worker: GpuWorkerInfo): Result<Unit> {
        workers[worker.workerId] = worker
        return Result.success(Unit)
    }

    override suspend fun unregisterWorker(workerId: String): Result<Unit> {
        workers.remove(workerId)
        return Result.success(Unit)
    }

    override suspend fun listWorkers(): List<GpuWorkerInfo> {
        return workers.values.toList()
    }

    override suspend fun allocateWorkerForJob(requiredVramMb: Long): Result<GpuWorkerInfo?> {
        val available = workers.values.firstOrNull { it.isHealthy && it.availableVramMb >= requiredVramMb }
        return Result.success(available)
    }
}

class DefaultAfrinaImageInferenceRuntime(
    private val workerManager: AfrinaGpuWorkerManager = DefaultAfrinaGpuWorkerManager(),
) : AfrinaImageInferenceRuntime {
    private val jobs = ConcurrentHashMap<String, ImageInferenceResult>()

    override suspend fun submitImageInference(request: ImageInferenceRequest): Result<ImageInferenceResult> {
        val worker = workerManager.allocateWorkerForJob(8192L).getOrNull()
        val result = if (worker != null) {
            ImageInferenceResult(
                jobId = request.jobId,
                modelId = request.modelId,
                status = "COMPLETED",
                outputAssetUri = "file:///simulated/selfhosted/image/${request.jobId}.png",
                seedUsed = request.seed ?: 42L,
                inferenceTimeMs = 1200L,
                operationalState = SelfHostedOperationalState.SIMULATED_SANDBOX,
            )
        } else {
            ImageInferenceResult(
                jobId = request.jobId,
                modelId = request.modelId,
                status = "FAILED",
                errorMessage = "Insufficient GPU VRAM available across cluster.",
                operationalState = SelfHostedOperationalState.GPU_INFRASTRUCTURE_REQUIRED,
            )
        }
        jobs[request.jobId] = result
        return Result.success(result)
    }

    override suspend fun getJobStatus(jobId: String): Result<ImageInferenceResult?> {
        return Result.success(jobs[jobId])
    }

    override suspend fun cancelJob(jobId: String): Result<Boolean> {
        val job = jobs[jobId] ?: return Result.success(false)
        jobs[jobId] = job.copy(status = "CANCELLED")
        return Result.success(true)
    }
}

class DefaultAfrinaVideoInferenceRuntime(
    private val workerManager: AfrinaGpuWorkerManager = DefaultAfrinaGpuWorkerManager(),
) : AfrinaVideoInferenceRuntime {
    private val jobs = ConcurrentHashMap<String, VideoInferenceResult>()

    override suspend fun submitVideoInference(request: VideoInferenceRequest): Result<VideoInferenceResult> {
        val worker = workerManager.allocateWorkerForJob(16384L).getOrNull()
        val result = if (worker != null) {
            VideoInferenceResult(
                jobId = request.jobId,
                modelId = request.modelId,
                status = "COMPLETED",
                outputAssetUri = "file:///simulated/selfhosted/video/${request.jobId}.mp4",
                durationMs = (request.durationSeconds * 1000).toLong(),
                inferenceTimeMs = 4500L,
                operationalState = SelfHostedOperationalState.SIMULATED_SANDBOX,
            )
        } else {
            VideoInferenceResult(
                jobId = request.jobId,
                modelId = request.modelId,
                status = "FAILED",
                errorMessage = "Insufficient GPU VRAM available across cluster for video generation.",
                operationalState = SelfHostedOperationalState.GPU_INFRASTRUCTURE_REQUIRED,
            )
        }
        jobs[request.jobId] = result
        return Result.success(result)
    }

    override suspend fun getJobStatus(jobId: String): Result<VideoInferenceResult?> {
        return Result.success(jobs[jobId])
    }

    override suspend fun cancelJob(jobId: String): Result<Boolean> {
        val job = jobs[jobId] ?: return Result.success(false)
        jobs[jobId] = job.copy(status = "CANCELLED")
        return Result.success(true)
    }
}
