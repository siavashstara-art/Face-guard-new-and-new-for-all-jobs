package com.afrina.core.multimodal.avatar

import com.afrina.core.platform.inference.SelfHostedOperationalState
import com.afrina.core.security.CoreActorPrincipal
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class DefaultAvatarLipSyncEngine : AfrinaAvatarLipSyncEngine {
    private val jobs = ConcurrentHashMap<String, TalkingAvatarResult>()

    override suspend fun generateTalkingAvatar(actor: CoreActorPrincipal, request: TalkingAvatarRequest): Result<TalkingAvatarResult> {
        val jobId = "avatar-${UUID.randomUUID().toString().take(8)}"
        val outputUri = "file:///simulated/avatar/${request.appId}/$jobId.${request.outputFormat}"
        val result = TalkingAvatarResult(
            jobId = jobId,
            status = "COMPLETED",
            outputVideoUri = outputUri,
            durationMs = 6000L,
            lipSyncAccuracyScore = 0.96f,
            operationalState = SelfHostedOperationalState.SIMULATED_SANDBOX,
        )
        jobs[jobId] = result
        return Result.success(result)
    }

    override suspend fun getAvatarJobStatus(jobId: String): Result<TalkingAvatarResult?> {
        return Result.success(jobs[jobId])
    }

    override suspend fun cancelAvatarJob(jobId: String): Result<Boolean> {
        val job = jobs[jobId] ?: return Result.success(false)
        jobs[jobId] = job.copy(status = "CANCELLED")
        return Result.success(true)
    }
}
