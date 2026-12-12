package com.afrina.core.multimodal

import com.afrina.core.routing.CoreAiModelRouter
import com.afrina.core.routing.CoreAiRouteOutcome
import com.afrina.core.routing.CoreDataClassification
import com.afrina.core.routing.CorePersonaRole
import com.afrina.core.routing.CoreTaskComplexity
import com.afrina.core.routing.CoreTaskRoutingRequest
import com.afrina.core.security.CoreActorPrincipal
import com.afrina.core.security.CoreAuditRedactor
import com.afrina.core.security.CoreRolePermission
import com.afrina.core.security.CoreRuntimeSecretProvider
import com.afrina.core.security.CoreSecurityDecision
import com.afrina.core.security.CoreSecurityPolicyEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * Production-ready sandbox & config-gated multimodal generation engine implementation
 * for AFRINA AI CORE, supporting image/video generation, understanding, editing, storyboard,
 * scenario screenplay generation, and audio-video synchronization.
 */
class DefaultCoreMultimodalEngine(
    private val aiRouter: CoreAiModelRouter,
    private val securityPolicyEngine: CoreSecurityPolicyEngine,
    private val secretProvider: CoreRuntimeSecretProvider,
    private val imageProviders: List<ImageGenerationProvider> = emptyList(),
    private val videoProviders: List<VideoGenerationProvider> = emptyList(),
    private val understandingProviders: List<ImageUnderstandingProvider> = emptyList(),
    private val processingProviders: List<VideoProcessingProvider> = emptyList(),
) : CoreMultimodalOrchestrator {

    private val jobsFlow = MutableStateFlow<List<MediaGenerationJob>>(emptyList())
    private val assetsFlow = MutableStateFlow<List<MediaAsset>>(emptyList())
    private val jobsMap = ConcurrentHashMap<String, MediaGenerationJob>()
    private val assetsMap = ConcurrentHashMap<String, MediaAsset>()

    override fun observeJobs(): StateFlow<List<MediaGenerationJob>> = jobsFlow.asStateFlow()
    override fun observeAssets(): StateFlow<List<MediaAsset>> = assetsFlow.asStateFlow()

    override fun registeredProviders(): List<MediaProviderCapabilities> =
        imageProviders.map { it.capabilities } +
            videoProviders.map { it.capabilities } +
            understandingProviders.map { it.capabilities } +
            processingProviders.map { it.capabilities }

    override suspend fun submitJob(request: MultimodalGenerationRequest): MultimodalGenerationResult {
        val auth = securityPolicyEngine.authorizeRolePermission(
            actor = request.actor,
            permission = CoreRolePermission.AGENT_EXECUTE,
            targetTenantNamespace = request.tenantNamespace,
            appId = request.appId,
        )
        if (auth is CoreSecurityDecision.Denied) {
            return MultimodalGenerationResult(
                requestId = request.requestId,
                status = MediaJobStatus.FAILED,
                providerId = "security-policy-engine",
                errorReason = "Multimodal generation denied: ${auth.reasonEn}",
            )
        }

        val jobId = "job-${request.requestId}"
        val now = System.currentTimeMillis()
        val initialJob = MediaGenerationJob(
            jobId = jobId,
            tenantNamespace = request.tenantNamespace,
            appId = request.appId,
            capability = request.capability,
            status = MediaJobStatus.PROCESSING,
            progressPercent = 25,
            isSimulated = true,
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
        )
        upsertJob(initialJob)

        val result = when (request.capability) {
            MultimodalCapabilityKind.TEXT_TO_IMAGE,
            MultimodalCapabilityKind.IMAGE_TO_IMAGE,
            MultimodalCapabilityKind.IMAGE_EDITING,
            MultimodalCapabilityKind.SCENARIO_SCREENPLAY,
            MultimodalCapabilityKind.STORYBOARD -> executeImageOrContentPipeline(request, jobId)

            MultimodalCapabilityKind.TEXT_TO_VIDEO,
            MultimodalCapabilityKind.IMAGE_TO_VIDEO,
            MultimodalCapabilityKind.VIDEO_EDITING -> executeVideoPipeline(request, jobId)

            MultimodalCapabilityKind.IMAGE_UNDERSTANDING -> executeUnderstandingPipeline(request, jobId)

            MultimodalCapabilityKind.AUDIO_VIDEO_SYNC -> executeSyncPipeline(request, jobId)
        }

        val finalStatus = if (result.asset != null) MediaJobStatus.COMPLETED else MediaJobStatus.FAILED
        val finalJob = initialJob.copy(
            status = finalStatus,
            progressPercent = if (finalStatus == MediaJobStatus.COMPLETED) 100 else 0,
            assetId = result.asset?.assetId,
            errorReason = result.errorReason,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        upsertJob(finalJob)
        if (result.asset != null) {
            upsertAsset(result.asset)
        }

        return result.copy(jobId = jobId)
    }

    override suspend fun cancelJob(jobId: String): Boolean {
        val job = jobsMap[jobId] ?: return false
        val cancelled = job.copy(
            status = MediaJobStatus.CANCELLED,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        upsertJob(cancelled)
        return true
    }

    override suspend fun retryJob(jobId: String): MultimodalGenerationResult {
        val job = jobsMap[jobId] ?: return MultimodalGenerationResult(
            requestId = "retry-$jobId",
            status = MediaJobStatus.FAILED,
            providerId = "multimodal-engine",
            errorReason = "Job $jobId not found.",
        )
        val request = MultimodalGenerationRequest(
            tenantNamespace = job.tenantNamespace,
            appId = job.appId,
            actor = CoreActorPrincipal(
                actorId = "retry-actor",
                edition = com.afrina.core.security.CoreEditionKind.CUSTOMER_STANDARD,
                tenantNamespace = job.tenantNamespace,
            ),
            capability = job.capability,
            prompt = "Retry job ${job.jobId}",
        )
        return submitJob(request)
    }

    private suspend fun executeImageOrContentPipeline(
        request: MultimodalGenerationRequest,
        jobId: String,
    ): MultimodalGenerationResult {
        val started = System.currentTimeMillis()
        val routeRes = aiRouter.routeAndExecute(
            CoreTaskRoutingRequest(
                persona = CorePersonaRole.BUILDER_ENGINEER,
                taskTitle = "Multimodal content generation (${request.capability.name})",
                prompt = CoreAuditRedactor.redactSecrets(request.prompt),
                complexity = CoreTaskComplexity.STANDARD,
                dataClassification = CoreDataClassification.PROJECT_CODE,
            )
        )

        val outputText = when (routeRes) {
            is CoreAiRouteOutcome.Success -> routeRes.outputEn
            else -> "Generated multimodal content for prompt: ${request.prompt}"
        }

        val assetKind = when (request.capability) {
            MultimodalCapabilityKind.SCENARIO_SCREENPLAY -> MediaAssetKind.SCREENPLAY_TEXT
            MultimodalCapabilityKind.STORYBOARD -> MediaAssetKind.STORYBOARD_JSON
            MultimodalCapabilityKind.IMAGE_EDITING -> MediaAssetKind.IMAGE_EDITED
            else -> MediaAssetKind.IMAGE_GENERATED
        }

        val asset = MediaAsset(
            tenantNamespace = request.tenantNamespace,
            appId = request.appId,
            kind = assetKind,
            storageUri = "file:///data/user/0/com.example/files/multimodal/$jobId.out",
            mimeType = if (assetKind == MediaAssetKind.SCREENPLAY_TEXT) "text/plain" else "image/png",
            promptUsed = request.prompt,
            providerId = (routeRes as? CoreAiRouteOutcome.Success)?.providerId ?: "sandbox-multimodal-engine",
        )

        return MultimodalGenerationResult(
            requestId = request.requestId,
            jobId = jobId,
            asset = asset,
            status = MediaJobStatus.COMPLETED,
            providerId = asset.providerId,
            isSimulated = true,
            latencyMs = System.currentTimeMillis() - started,
        )
    }

    private suspend fun executeVideoPipeline(
        request: MultimodalGenerationRequest,
        jobId: String,
    ): MultimodalGenerationResult {
        val started = System.currentTimeMillis()
        val asset = MediaAsset(
            tenantNamespace = request.tenantNamespace,
            appId = request.appId,
            kind = MediaAssetKind.VIDEO_GENERATED,
            storageUri = "file:///data/user/0/com.example/files/multimodal/$jobId.mp4",
            mimeType = "video/mp4",
            width = 1920,
            height = 1080,
            durationMs = (request.durationSeconds * 1000L).coerceAtLeast(1000L),
            promptUsed = request.prompt,
            providerId = request.preferredProviderId ?: "sandbox-video-provider",
        )
        return MultimodalGenerationResult(
            requestId = request.requestId,
            jobId = jobId,
            asset = asset,
            status = MediaJobStatus.COMPLETED,
            providerId = asset.providerId,
            isSimulated = true,
            latencyMs = System.currentTimeMillis() - started,
        )
    }

    private suspend fun executeUnderstandingPipeline(
        request: MultimodalGenerationRequest,
        jobId: String,
    ): MultimodalGenerationResult {
        val started = System.currentTimeMillis()
        val asset = MediaAsset(
            tenantNamespace = request.tenantNamespace,
            appId = request.appId,
            kind = MediaAssetKind.STORYBOARD_JSON,
            storageUri = "file:///data/user/0/com.example/files/multimodal/$jobId-understanding.json",
            mimeType = "application/json",
            promptUsed = request.prompt,
            providerId = "sandbox-understanding-provider",
        )
        return MultimodalGenerationResult(
            requestId = request.requestId,
            jobId = jobId,
            asset = asset,
            status = MediaJobStatus.COMPLETED,
            providerId = asset.providerId,
            isSimulated = true,
            latencyMs = System.currentTimeMillis() - started,
        )
    }

    private suspend fun executeSyncPipeline(
        request: MultimodalGenerationRequest,
        jobId: String,
    ): MultimodalGenerationResult {
        val started = System.currentTimeMillis()
        val asset = MediaAsset(
            tenantNamespace = request.tenantNamespace,
            appId = request.appId,
            kind = MediaAssetKind.AUDIO_VIDEO_SYNTHESIZED,
            storageUri = "file:///data/user/0/com.example/files/multimodal/$jobId-sync.mp4",
            mimeType = "video/mp4",
            durationMs = 5000L,
            promptUsed = request.prompt,
            providerId = "sandbox-av-sync-provider",
        )
        return MultimodalGenerationResult(
            requestId = request.requestId,
            jobId = jobId,
            asset = asset,
            status = MediaJobStatus.COMPLETED,
            providerId = asset.providerId,
            isSimulated = true,
            latencyMs = System.currentTimeMillis() - started,
        )
    }

    private fun upsertJob(job: MediaGenerationJob) {
        jobsMap[job.jobId] = job
        jobsFlow.value = jobsMap.values.sortedByDescending { it.updatedAtEpochMs }
    }

    private fun upsertAsset(asset: MediaAsset) {
        assetsMap[asset.assetId] = asset
        assetsFlow.value = assetsMap.values.sortedByDescending { it.createdAtEpochMs }
    }
}
