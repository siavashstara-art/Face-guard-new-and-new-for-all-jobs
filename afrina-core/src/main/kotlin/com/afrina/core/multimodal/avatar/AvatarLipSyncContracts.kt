package com.afrina.core.multimodal.avatar

import com.afrina.core.platform.inference.SelfHostedOperationalState
import com.afrina.core.security.CoreActorPrincipal

data class TalkingAvatarRequest(
    val tenantNamespace: String,
    val appId: String,
    val portraitImageUri: String,
    val audioSpeechUri: String,
    val expression: String = "NATURAL", // "NATURAL", "SMILE", "SERIOUS", "EXCITED"
    val headMotionIntensity: Float = 0.5f, // 0.0f (still) to 1.0f (dynamic)
    val resolution: String = "1080p",
    val outputFormat: String = "mp4",
)

data class TalkingAvatarResult(
    val jobId: String,
    val status: String, // "COMPLETED", "FAILED", "PROCESSING"
    val outputVideoUri: String? = null,
    val durationMs: Long = 0L,
    val lipSyncAccuracyScore: Float = 0.96f,
    val operationalState: SelfHostedOperationalState = SelfHostedOperationalState.SIMULATED_SANDBOX,
    val errorMessage: String? = null,
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
)

interface AfrinaAvatarLipSyncEngine {
    suspend fun generateTalkingAvatar(actor: CoreActorPrincipal, request: TalkingAvatarRequest): Result<TalkingAvatarResult>
    suspend fun getAvatarJobStatus(jobId: String): Result<TalkingAvatarResult?>
    suspend fun cancelAvatarJob(jobId: String): Result<Boolean>
}
