package com.afrina.core.multimodal.image

import com.afrina.core.multimodal.CoreMultimodalOrchestrator
import com.afrina.core.multimodal.MediaAsset
import com.afrina.core.multimodal.MediaAssetKind
import com.afrina.core.multimodal.MediaGenerationJob
import com.afrina.core.multimodal.MediaJobStatus
import com.afrina.core.multimodal.MultimodalCapabilityKind
import com.afrina.core.multimodal.MultimodalGenerationRequest
import com.afrina.core.security.CoreAuditRedactor
import com.afrina.core.security.CoreActorPrincipal
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentHashMap

class InMemoryImageAssetRepository : ImageAssetRepository {
    private val assets = ConcurrentHashMap<String, MediaAsset>()

    override suspend fun saveAsset(asset: MediaAsset) {
        assets[asset.assetId] = asset
    }

    override suspend fun getAsset(assetId: String): MediaAsset? = assets[assetId]

    override suspend fun listAssets(tenantNamespace: String, appId: String): List<MediaAsset> =
        assets.values.filter { it.tenantNamespace == tenantNamespace && it.appId == appId }
            .sortedByDescending { it.createdAtEpochMs }

    override suspend fun deleteAsset(assetId: String): Boolean =
        assets.remove(assetId) != null
}

class DefaultImageGenerationJobManager(
    private val multimodalOrchestrator: CoreMultimodalOrchestrator,
    private val assetRepository: ImageAssetRepository = InMemoryImageAssetRepository(),
) : ImageGenerationJobManager {

    override fun observeJobs(): StateFlow<List<MediaGenerationJob>> =
        multimodalOrchestrator.observeJobs()

    override suspend fun submitGeneration(request: ImageGenerationRequest): ImageGenerationResult {
        val startTime = System.currentTimeMillis()
        val mmReq = MultimodalGenerationRequest(
            requestId = request.requestId,
            tenantNamespace = request.tenantNamespace,
            appId = request.appId,
            actor = CoreActorPrincipal(
                actorId = "image-gen-actor",
                edition = com.afrina.core.security.CoreEditionKind.CUSTOMER_STANDARD,
                tenantNamespace = request.tenantNamespace,
            ),
            capability = MultimodalCapabilityKind.TEXT_TO_IMAGE,
            prompt = CoreAuditRedactor.redactSecrets(request.prompt),
            aspectRatio = request.aspectRatio,
            preferredProviderId = request.preferredProviderId,
            explicitSensitiveDataAuthorized = request.explicitSensitiveDataAuthorized,
        )

        val res = multimodalOrchestrator.submitJob(mmReq)
        val assetsList = mutableListOf<MediaAsset>()
        if (res.asset != null) {
            assetRepository.saveAsset(res.asset)
            assetsList += res.asset
        }

        return ImageGenerationResult(
            requestId = request.requestId,
            jobId = res.jobId,
            assets = assetsList,
            status = res.status,
            providerId = res.providerId,
            isSimulated = res.isSimulated,
            errorReason = res.errorReason,
            latencyMs = System.currentTimeMillis() - startTime,
        )
    }

    override suspend fun submitEditing(request: ImageEditingRequest): ImageGenerationResult {
        val startTime = System.currentTimeMillis()
        val mmReq = MultimodalGenerationRequest(
            requestId = request.requestId,
            tenantNamespace = request.tenantNamespace,
            appId = request.appId,
            actor = CoreActorPrincipal(
                actorId = "image-edit-actor",
                edition = com.afrina.core.security.CoreEditionKind.CUSTOMER_STANDARD,
                tenantNamespace = request.tenantNamespace,
            ),
            capability = MultimodalCapabilityKind.IMAGE_EDITING,
            prompt = CoreAuditRedactor.redactSecrets(request.prompt),
            inputAssetUris = listOfNotNull(request.sourceImageUri, request.maskImageUri),
            aspectRatio = request.aspectRatio,
            preferredProviderId = request.preferredProviderId,
        )

        val res = multimodalOrchestrator.submitJob(mmReq)
        val assetsList = mutableListOf<MediaAsset>()
        if (res.asset != null) {
            val editedAsset = res.asset.copy(kind = MediaAssetKind.IMAGE_EDITED)
            assetRepository.saveAsset(editedAsset)
            assetsList += editedAsset
        }

        return ImageGenerationResult(
            requestId = request.requestId,
            jobId = res.jobId,
            assets = assetsList,
            status = res.status,
            providerId = res.providerId,
            isSimulated = res.isSimulated,
            errorReason = res.errorReason,
            latencyMs = System.currentTimeMillis() - startTime,
        )
    }

    override suspend fun submitUnderstanding(request: ImageUnderstandingRequest): ImageGenerationResult {
        val startTime = System.currentTimeMillis()
        val mmReq = MultimodalGenerationRequest(
            requestId = request.requestId,
            tenantNamespace = request.tenantNamespace,
            appId = request.appId,
            actor = CoreActorPrincipal(
                actorId = "image-und-actor",
                edition = com.afrina.core.security.CoreEditionKind.CUSTOMER_STANDARD,
                tenantNamespace = request.tenantNamespace,
            ),
            capability = MultimodalCapabilityKind.IMAGE_UNDERSTANDING,
            prompt = CoreAuditRedactor.redactSecrets(request.prompt),
            inputAssetUris = listOf(request.imageUri),
            preferredProviderId = request.preferredProviderId,
        )

        val res = multimodalOrchestrator.submitJob(mmReq)
        return ImageGenerationResult(
            requestId = request.requestId,
            jobId = res.jobId,
            analysisText = "Visual analysis summary for: ${request.prompt}",
            status = res.status,
            providerId = res.providerId,
            isSimulated = res.isSimulated,
            errorReason = res.errorReason,
            latencyMs = System.currentTimeMillis() - startTime,
        )
    }

    override suspend fun cancelJob(jobId: String): Boolean =
        multimodalOrchestrator.cancelJob(jobId)
}
