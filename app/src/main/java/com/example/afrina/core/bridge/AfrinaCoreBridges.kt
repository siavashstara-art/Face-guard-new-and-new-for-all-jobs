package com.example.afrina.core.bridge

import com.afrina.core.agent.CoreAgentExecutor
import com.afrina.core.integration.CoreExternalAppGateway
import com.afrina.core.integration.ExternalAppActionPayload
import com.afrina.core.integration.ExternalAppActionRequest
import com.afrina.core.integration.ExternalAppActionResult
import com.afrina.core.integration.ExternalAppCapability
import com.afrina.core.integration.ExternalAppDescriptor
import com.afrina.core.memory.CoreMemoryEntry
import com.afrina.core.memory.CoreMemoryLayer
import com.afrina.core.memory.CoreMemoryProvenance
import com.afrina.core.memory.CoreMemoryReviewStatus
import com.afrina.core.memory.CoreMemorySourceKind
import com.afrina.core.memory.CoreMemoryStore
import com.afrina.core.persona.CoreAffectivePolicyConfig
import com.afrina.core.persona.CoreAffectiveRegulator
import com.afrina.core.persona.CoreAffectiveSignal
import com.afrina.core.persona.CoreAffectiveStateSnapshot
import com.afrina.core.persona.CoreGuardianDigitalTwinService
import com.afrina.core.persona.CorePersonaDelegationOutcome
import com.afrina.core.persona.CorePersonaDelegationRequest
import com.afrina.core.persona.CorePersonaIdentityService
import com.afrina.core.persona.CorePersonaInteractionRequest
import com.afrina.core.persona.CorePersonaOrchestrator
import com.afrina.core.provider.AdapterRuntimeMode
import com.afrina.core.provider.CoreAdapterCallResult
import com.afrina.core.provider.CoreAiProviderAdapter
import com.afrina.core.routing.CoreAiModality
import com.afrina.core.routing.CoreAiModelDescriptor
import com.afrina.core.routing.CoreAiModelRouter
import com.afrina.core.routing.CoreAiRouteOutcome
import com.afrina.core.routing.CoreDataClassification
import com.afrina.core.routing.CorePaidInferenceProposal
import com.afrina.core.routing.CorePersonaRole
import com.afrina.core.routing.CoreProviderQuotaStatus
import com.afrina.core.routing.CoreProviderRetentionPolicy
import com.afrina.core.routing.CoreProviderTier
import com.afrina.core.routing.CoreSpendingPolicy
import com.afrina.core.routing.CoreTaskComplexity
import com.afrina.core.routing.CoreTaskRoutingRequest
import com.afrina.core.routing.CoreUsageCostCategory
import com.afrina.core.security.CoreActorPrincipal
import com.afrina.core.security.CoreEditionKind
import com.afrina.core.security.CoreRuntimeSecretProvider
import com.afrina.core.workflow.CoreWorkflowStepRunner
import com.afrina.core.workflow.RemoteStepOutcome
import com.afrina.core.workflow.WorkflowDefinition
import com.afrina.core.workflow.WorkflowStepSpec
import com.example.afrina.core.ai.AdapterCallResult
import com.example.afrina.core.ai.AiProviderAdapter
import com.example.afrina.core.ai.CentralAiProviderRouter
import com.example.afrina.core.domain.PersonaArchitectureRepository
import com.example.afrina.core.domain.PersonaIdentityCustomizationRepository
import com.example.afrina.core.model.AfrinaPersona
import com.example.afrina.core.model.AiModality
import com.example.afrina.core.model.AiModelDescriptor
import com.example.afrina.core.model.AiRouteOutcome
import com.example.afrina.core.model.DataClassification
import com.example.afrina.core.model.ProviderQuotaStatus
import com.example.afrina.core.model.ProviderRetentionPolicy
import com.example.afrina.core.model.ProviderTier
import com.example.afrina.core.model.TaskComplexity
import com.example.afrina.core.model.TaskRoutingRequest
import com.example.afrina.core.model.UsageCostCategory
import com.example.afrina.core.persona.AffectiveControlPolicy
import com.example.afrina.core.persona.AffectiveRegulationEngine
import com.example.afrina.core.persona.AffectiveSignalEvent
import com.example.afrina.core.persona.AffectiveState
import com.example.afrina.core.persona.GuardianDigitalTwinGuard
import com.example.afrina.core.persona.MemoryLayer
import com.example.afrina.core.persona.MemoryReviewStatus
import com.example.afrina.core.persona.MemorySourceKind
import com.example.afrina.core.persona.PersonaDelegationRequest
import com.example.afrina.core.persona.SharedMemoryEntry
import com.example.afrina.core.persona.SharedMemoryManager
import com.example.afrina.core.persona.TenantScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI

/**
 * Adapts a Core [CoreAiProviderAdapter] (including config-gated [RemoteHttpAiProviderAdapter])
 * into the existing `:app` [AiProviderAdapter] contract without modifying existing router callers.
 */
class CoreToAppProviderAdapterBridge(
    private val coreAdapter: CoreAiProviderAdapter,
) : AiProviderAdapter {
    override val providerId: String = coreAdapter.providerId
    override val displayName: String = coreAdapter.displayName
    override val tier: ProviderTier = coreAdapter.tier.toApp()
    override val retentionPolicy: ProviderRetentionPolicy = coreAdapter.retentionPolicy.toApp()
    override val models: List<AiModelDescriptor> = coreAdapter.models.map { it.toApp() }

    override fun quotaStatus(): ProviderQuotaStatus = coreAdapter.quotaStatus().toApp()

    override fun setSimulatedQuotaRemaining(remaining: Int) = Unit
    override fun setSimulatedHealthy(healthy: Boolean) = Unit

    override suspend fun invoke(model: AiModelDescriptor, request: TaskRoutingRequest): AdapterCallResult {
        val coreModel = coreAdapter.models.firstOrNull { it.modelId == model.modelId } ?: model.toCore()
        return when (val res = coreAdapter.invoke(coreModel, request.toCore())) {
            is CoreAdapterCallResult.Success -> AdapterCallResult.Success(
                outputEn = res.outputEn,
                outputFa = res.outputFa,
                inputTokens = res.inputTokens,
                outputTokens = res.outputTokens,
                isSimulatedExecution = res.isSimulatedExecution,
            )
            is CoreAdapterCallResult.QuotaExhausted -> AdapterCallResult.QuotaExhausted(res.reason)
            is CoreAdapterCallResult.Unavailable -> AdapterCallResult.Unavailable(res.reason)
            is CoreAdapterCallResult.Unconfigured -> AdapterCallResult.Unavailable(res.reason)
        }
    }
}

/**
 * Adapts an existing `:app` [AiProviderAdapter] into [CoreAiProviderAdapter] for [ProviderAdapterRegistry].
 */
class AppToCoreProviderAdapterBridge(
    private val appAdapter: AiProviderAdapter,
    override val runtimeMode: AdapterRuntimeMode = AdapterRuntimeMode.SIMULATED_SANDBOX,
) : CoreAiProviderAdapter {
    override val providerId: String = appAdapter.providerId
    override val displayName: String = appAdapter.displayName
    override val tier: CoreProviderTier = appAdapter.tier.toCore()
    override val retentionPolicy: CoreProviderRetentionPolicy = appAdapter.retentionPolicy.toCore()
    override val models: List<CoreAiModelDescriptor> = appAdapter.models.map { it.toCore() }

    override fun quotaStatus(): CoreProviderQuotaStatus = appAdapter.quotaStatus().toCore()

    override suspend fun invoke(
        model: CoreAiModelDescriptor,
        request: CoreTaskRoutingRequest,
    ): CoreAdapterCallResult {
        val appModel = appAdapter.models.firstOrNull { it.modelId == model.modelId } ?: model.toApp()
        return when (val res = appAdapter.invoke(appModel, request.toApp())) {
            is AdapterCallResult.Success -> CoreAdapterCallResult.Success(
                outputEn = res.outputEn,
                outputFa = res.outputFa,
                inputTokens = res.inputTokens,
                outputTokens = res.outputTokens,
                isSimulatedExecution = res.isSimulatedExecution,
            )
            is AdapterCallResult.QuotaExhausted -> CoreAdapterCallResult.QuotaExhausted(res.reason)
            is AdapterCallResult.Unavailable -> CoreAdapterCallResult.Unavailable(res.reason)
        }
    }
}

/**
 * Exposes the preserved [CentralAiProviderRouter] as [CoreAiModelRouter] for `:afrina-core`.
 */
class CoreAiRouterBridge(
    private val router: CentralAiProviderRouter,
) : CoreAiModelRouter {
    override fun spendingPolicy(): CoreSpendingPolicy = router.spendingPolicy().let {
        CoreSpendingPolicy(
            defaultAutoBudgetUsd = it.defaultAutoBudgetUsd,
            currentAutoSpendLimitUsd = it.currentAutoSpendLimitUsd,
            allowAutomaticPaidCalls = it.allowAutomaticPaidCalls,
            allowAutomaticCreditPurchase = it.allowAutomaticCreditPurchase,
            allowAutomaticBillingActivation = it.allowAutomaticBillingActivation,
        )
    }

    override fun providerStatuses(): List<CoreProviderQuotaStatus> =
        router.providerStatuses().map { it.toCore() }

    override suspend fun routeAndExecute(request: CoreTaskRoutingRequest): CoreAiRouteOutcome =
        router.routeAndExecute(request.toApp()).toCore()
}

class CoreMemoryStoreBridge(
    private val manager: SharedMemoryManager,
) : CoreMemoryStore {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mappedFlow = MutableStateFlow<List<CoreMemoryEntry>>(
        manager.observeMemories().value.map { it.toCore() }
    )

    init {
        scope.launchSafeCollection()
    }

    private fun CoroutineScope.launchSafeCollection() {
        val state = manager.observeMemories()
        mappedFlow.value = state.value.map { it.toCore() }
    }

    override fun observeMemories(): StateFlow<List<CoreMemoryEntry>> {
        mappedFlow.value = manager.observeMemories().value.map { it.toCore() }
        return mappedFlow
    }

    override fun recordMemory(
        tenantNamespace: String,
        layer: CoreMemoryLayer,
        contentSummary: String,
        sourcePersona: CorePersonaRole,
        sourceKind: CoreMemorySourceKind,
        sourceReferenceId: String,
        dataClassification: CoreDataClassification,
        initialConfidence: Double,
        projectId: String?,
        preferenceKey: String?,
        ownerDirect: Boolean,
    ): CoreMemoryEntry {
        val created = manager.recordMemory(
            layer = layer.toApp(),
            contentSummary = contentSummary,
            sourcePersona = sourcePersona.toApp(),
            sourceKind = sourceKind.toApp(),
            sourceReferenceId = sourceReferenceId,
            dataClassification = dataClassification.toApp(),
            initialConfidence = initialConfidence,
            projectId = projectId,
            preferenceKey = preferenceKey,
            ownerDirect = ownerDirect,
        )
        val core = created.toCore(tenantNamespace)
        mappedFlow.value = manager.observeMemories().value.map { it.toCore(tenantNamespace) }
        return core
    }

    override fun queryMemories(
        tenantNamespace: String,
        layer: CoreMemoryLayer?,
        projectId: String?,
        includeSensitiveOwnerData: Boolean,
    ): List<CoreMemoryEntry> = manager.queryMemories(
        layer = layer?.toApp(),
        projectId = projectId,
        includeSensitiveOwnerData = includeSensitiveOwnerData,
    ).map { it.toCore(tenantNamespace) }

    override fun verifyMemory(memoryId: String, confidenceBoost: Double): CoreMemoryEntry? =
        manager.verifyMemoryByOwner(memoryId, confidenceBoost)?.toCore()

    override fun correctMemory(
        memoryId: String,
        correctedSummary: String,
        correctionNote: String?,
        newConfidence: Double,
    ): CoreMemoryEntry? =
        manager.correctMemoryByOwner(memoryId, correctedSummary, correctionNote, newConfidence)?.toCore()

    override fun disputeMemory(memoryId: String, reasonNote: String?): CoreMemoryEntry? =
        manager.disputeMemoryByOwner(memoryId, reasonNote)?.toCore()

    override fun deleteMemory(memoryId: String): Boolean =
        manager.deleteMemoryByOwner(memoryId)

    override fun consolidateVerifiedExperience(
        memoryId: String,
        preferenceKey: String,
        minVerifiedExperiencesForPromotion: Int,
    ): CoreMemoryEntry? =
        manager.recordVerifiedExperienceAndConsolidate(
            memoryId = memoryId,
            preferenceKey = preferenceKey,
            minVerifiedExperiencesForPromotion = minVerifiedExperiencesForPromotion,
        )?.toCore()
}

class CoreAffectiveRegulatorBridge(
    private val engine: AffectiveRegulationEngine,
) : CoreAffectiveRegulator {
    override fun currentSnapshot(): CoreAffectiveStateSnapshot = engine.currentState().toCore()

    override fun applySignal(signal: CoreAffectiveSignal, reason: String): CoreAffectiveStateSnapshot =
        engine.applyEvent(signal.toApp(), reason).toCore()

    override fun regulateHomeostasis(): CoreAffectiveStateSnapshot =
        engine.regulateHomeostasis().toCore()

    override fun updatePolicy(config: CoreAffectivePolicyConfig): CoreAffectivePolicyConfig {
        val current = engine.currentPolicy()
        val updated = engine.updateOwnerPolicy(
            AffectiveControlPolicy(
                allowAdaptiveLearning = config.allowAdaptiveLearning,
                allowSelfRegulation = config.allowSelfRegulation,
                maxStepDelta = config.maxStepDelta,
                baselineDopamine = current.baselineDopamine,
                baselineSerotonin = current.baselineSerotonin,
                baselineEndorphin = current.baselineEndorphin,
                baselineCortisol = current.baselineCortisol,
                ownerLockFrozen = config.ownerLockFrozen,
            )
        )
        return CoreAffectivePolicyConfig(
            allowAdaptiveLearning = updated.allowAdaptiveLearning,
            allowSelfRegulation = updated.allowSelfRegulation,
            maxStepDelta = updated.maxStepDelta,
            ownerLockFrozen = updated.ownerLockFrozen,
        )
    }

    override fun reset(): CoreAffectiveStateSnapshot = engine.resetToOwnerBaselines().toCore()
}

class CoreGuardianTwinBridge(
    private val guard: GuardianDigitalTwinGuard,
) : CoreGuardianDigitalTwinService {
    override fun isOwnerIdentityAuthorized(): Boolean = guard.currentState().isOwnerAuthorized

    override fun authorizeIdentity(
        authorized: Boolean,
        approvedSummary: String?,
        approvedStyle: String?,
    ): Result<Unit> = guard.setIdentityAuthorization(authorized, approvedSummary, approvedStyle).map { }

    override fun revokeIdentity() {
        guard.setIdentityAuthorization(false, null, null)
    }
}

class CorePersonaIdentityBridge(
    private val identityRepository: PersonaIdentityCustomizationRepository,
) : CorePersonaIdentityService {
    override fun activeCustomName(tenantNamespace: String, persona: CorePersonaRole): String? = null

    override fun rollbackRevision(
        tenantNamespace: String,
        persona: CorePersonaRole,
        targetVersion: Int,
    ): Result<Unit> = Result.failure(
        UnsupportedOperationException("Use PersonaIdentityCustomizationRepository suspend API for revision rollback.")
    )
}

class CorePersonaOrchestratorBridge(
    private val architectureRepository: PersonaArchitectureRepository,
    private val affectiveEngine: AffectiveRegulationEngine,
) : CorePersonaOrchestrator {
    override fun observeAffectiveSnapshot(): Flow<CoreAffectiveStateSnapshot> =
        affectiveEngine.observeState().map { it.toCore() }

    override suspend fun interact(request: CorePersonaInteractionRequest): CoreAiRouteOutcome =
        architectureRepository.interactWithPersona(
            persona = request.persona.toApp(),
            taskTitle = request.taskTitle,
            prompt = request.prompt,
            projectId = request.projectId,
            complexity = request.complexity?.toApp(),
            requiresCoding = request.requiresCoding,
            requiredModalities = request.requiredModalities.map { it.toApp() }.toSet(),
            dataClassification = request.dataClassification?.toApp(),
            explicitSensitiveDataAuthorized = request.explicitSensitiveDataAuthorized,
            allowLocalOpenWeight = request.allowLocalOpenWeight,
            useGuardianDigitalTwinIdentity = request.useGuardianDigitalTwinIdentity,
        ).toCore()

    override suspend fun delegate(request: CorePersonaDelegationRequest): CorePersonaDelegationOutcome {
        val res = architectureRepository.delegateTask(
            PersonaDelegationRequest(
                id = request.id,
                fromPersona = request.fromPersona.toApp(),
                toPersona = request.toPersona.toApp(),
                taskTitle = request.taskTitle,
                taskPrompt = request.taskPrompt,
                targetProjectId = request.targetProjectId,
                complexity = request.complexity.toApp(),
                requiresCoding = request.requiresCoding,
                requiredModalities = request.requiredModalities.map { it.toApp() }.toSet(),
                dataClassification = request.dataClassification.toApp(),
                explicitSensitiveDataAuthorized = request.explicitSensitiveDataAuthorized,
            )
        )
        return CorePersonaDelegationOutcome(
            requestId = res.requestId,
            accepted = res.accepted,
            denialReason = res.denialReason,
            routeOutcome = res.routeOutcome?.toCore(),
            recordedTurnId = res.recordedTurnId,
        )
    }
}

/**
 * Config-gated remote CI/CD step runner executing real HTTP requests against the
 * owner's VPS Control Plane ONLY when a valid HTTPS URL and stored runtime token exist.
 */
class RemoteControlPlaneStepRunner(
    private val endpointUrlProvider: () -> String?,
    private val secretProvider: CoreRuntimeSecretProvider,
    private val credentialAlias: String = "vps_control_plane_token",
    private val httpClient: OkHttpClient,
    private val allowLocalDevHostForTest: Boolean = false,
) : CoreWorkflowStepRunner {

    override val isRemoteConfigured: Boolean
        get() = validatedBaseUri() != null &&
            !secretProvider.resolveRuntimeToken(credentialAlias).isNullOrBlank()

    private fun validatedBaseUri(): URI? = runCatching {
        val raw = endpointUrlProvider()?.trim().orEmpty()
        if (raw.isBlank()) return null
        val uri = URI(raw)
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        if (host.isBlank()) return null
        if (!allowLocalDevHostForTest) {
            if (scheme != "https") return null
            if (host == "localhost" || host == "127.0.0.1" || host.endsWith(".local")) return null
        } else if (scheme != "https" && scheme != "http") {
            return null
        }
        uri
    }.getOrNull()

    override suspend fun executeRemoteStep(
        definition: WorkflowDefinition,
        step: WorkflowStepSpec,
        actor: CoreActorPrincipal,
    ): RemoteStepOutcome {
        val baseUri = validatedBaseUri()
            ?: return RemoteStepOutcome(false, "Control Plane HTTPS URL is unconfigured.", false)
        val token = secretProvider.resolveRuntimeToken(credentialAlias)?.trim()
        if (token.isNullOrBlank()) {
            return RemoteStepOutcome(false, "Control Plane runtime token missing in vault.", false)
        }

        val targetUrl = "${baseUri.toString().trimEnd('/')}/v1/projects/${definition.projectId}/builds"
        val jsonPayload = """{"stepId":"${step.stepId}","workflowId":"${definition.workflowId}","actor":"${actor.actorId}"}"""
        val req = Request.Builder()
            .url(targetUrl)
            .post(jsonPayload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Authorization", "Bearer $token")
            .build()

        return withContext(Dispatchers.IO) {
            runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        RemoteStepOutcome(
                            succeeded = true,
                            summary = "Remote Control Plane accepted step '${step.stepId}' (HTTP ${resp.code}).",
                            isSimulated = false,
                        )
                    } else {
                        RemoteStepOutcome(
                            succeeded = false,
                            summary = "Remote Control Plane returned HTTP ${resp.code} for '${step.stepId}'.",
                            isSimulated = false,
                        )
                    }
                }
            }.getOrElse { ex ->
                RemoteStepOutcome(
                    succeeded = false,
                    summary = "Remote Control Plane network failure: ${ex.javaClass.simpleName}",
                    isSimulated = false,
                )
            }
        }
    }
}

/**
 * Registers FaceCard as an external application connected cleanly to AFRINA AI CORE.
 */
class FaceCardCoreBridge(
    private val externalAppGateway: CoreExternalAppGateway,
) {
    companion object {
        const val APP_ID = "facecard"
        const val FACECARD_CUSTOMER_NAMESPACE = "tenant:customer:facecard"
    }

    init {
        externalAppGateway.registerApp(
            ExternalAppDescriptor(
                appId = APP_ID,
                displayName = "FaceCard",
                verticalDomain = "Beauty Salons & Appointment Businesses (ABLE CITY / AFRINA)",
                maxEdition = CoreEditionKind.CUSTOMER_STANDARD,
                tenantNamespace = FACECARD_CUSTOMER_NAMESPACE,
                grantedCapabilities = setOf(
                    ExternalAppCapability.AI_ASSISTANT_QUERY,
                    ExternalAppCapability.TENANT_MEMORY_READ_WRITE,
                    ExternalAppCapability.AGENT_OPERATIONAL_REVIEW,
                ),
            )
        )
    }

    suspend fun askSalonAssistant(
        actor: CoreActorPrincipal = defaultCustomerActor(),
        title: String,
        prompt: String,
    ): ExternalAppActionResult = externalAppGateway.dispatchAction(
        ExternalAppActionRequest(
            appId = APP_ID,
            actor = actor,
            payload = ExternalAppActionPayload.AiAssistantQuery(
                persona = CorePersonaRole.COMPANION_EMPATHY,
                title = title,
                prompt = prompt,
            ),
        )
    )

    suspend fun recordBusinessMemory(
        actor: CoreActorPrincipal = defaultCustomerActor(),
        summary: String,
        businessId: String,
    ): ExternalAppActionResult = externalAppGateway.dispatchAction(
        ExternalAppActionRequest(
            appId = APP_ID,
            actor = actor,
            payload = ExternalAppActionPayload.RecordScopedMemory(
                layer = CoreMemoryLayer.MEDIUM_TERM_EPISODIC_PROJECT,
                summary = summary,
                projectId = businessId,
            ),
        )
    )

    fun defaultCustomerActor(): CoreActorPrincipal = CoreActorPrincipal(
        actorId = "facecard-salon-workspace",
        edition = CoreEditionKind.CUSTOMER_STANDARD,
        tenantNamespace = FACECARD_CUSTOMER_NAMESPACE,
    )
}

// --- Pure mapping helpers between `:app` models and `:afrina-core` contracts ---

fun CorePersonaRole.toApp(): AfrinaPersona = when (this) {
    CorePersonaRole.ARCHITECT_STRATEGIST -> AfrinaPersona.ARCHITECT_STRATEGIST
    CorePersonaRole.BUILDER_ENGINEER -> AfrinaPersona.BUILDER_ENGINEER
    CorePersonaRole.COMPANION_EMPATHY -> AfrinaPersona.COMPANION_EMPATHY
    CorePersonaRole.GUARDIAN_SENTINEL -> AfrinaPersona.GUARDIAN_SENTINEL
}

fun AfrinaPersona.toCore(): CorePersonaRole = when (this) {
    AfrinaPersona.ARCHITECT_STRATEGIST -> CorePersonaRole.ARCHITECT_STRATEGIST
    AfrinaPersona.BUILDER_ENGINEER -> CorePersonaRole.BUILDER_ENGINEER
    AfrinaPersona.COMPANION_EMPATHY -> CorePersonaRole.COMPANION_EMPATHY
    AfrinaPersona.GUARDIAN_SENTINEL -> CorePersonaRole.GUARDIAN_SENTINEL
}

fun CoreProviderTier.toApp(): ProviderTier = when (this) {
    CoreProviderTier.FREE_CLOUD -> ProviderTier.FREE_CLOUD
    CoreProviderTier.LOCAL_OPEN_WEIGHT -> ProviderTier.LOCAL_OPEN_WEIGHT
    CoreProviderTier.PAID_CLOUD -> ProviderTier.PAID_CLOUD
}

fun ProviderTier.toCore(): CoreProviderTier = when (this) {
    ProviderTier.FREE_CLOUD -> CoreProviderTier.FREE_CLOUD
    ProviderTier.LOCAL_OPEN_WEIGHT -> CoreProviderTier.LOCAL_OPEN_WEIGHT
    ProviderTier.PAID_CLOUD -> CoreProviderTier.PAID_CLOUD
}

fun CoreAiModality.toApp(): AiModality = AiModality.valueOf(name)
fun AiModality.toCore(): CoreAiModality = CoreAiModality.valueOf(name)

fun CoreTaskComplexity.toApp(): TaskComplexity = TaskComplexity.valueOf(name)
fun TaskComplexity.toCore(): CoreTaskComplexity = CoreTaskComplexity.valueOf(name)

fun CoreDataClassification.toApp(): DataClassification = DataClassification.valueOf(name)
fun DataClassification.toCore(): CoreDataClassification = CoreDataClassification.valueOf(name)

fun CoreUsageCostCategory.toApp(): UsageCostCategory = UsageCostCategory.valueOf(name)
fun UsageCostCategory.toCore(): CoreUsageCostCategory = CoreUsageCostCategory.valueOf(name)

fun CoreProviderRetentionPolicy.toApp() = ProviderRetentionPolicy(summaryEn, summaryFa, trainsOnInput, allowsSensitiveDataByDefault)
fun ProviderRetentionPolicy.toCore() = CoreProviderRetentionPolicy(summaryEn, summaryFa, trainsOnInput, allowsSensitiveDataByDefault)

fun CoreAiModelDescriptor.toApp() = AiModelDescriptor(
    modelId = modelId,
    providerId = providerId,
    displayName = displayName,
    tier = tier.toApp(),
    maxComplexity = maxComplexity.toApp(),
    supportsCoding = supportsCoding,
    supportsMultilingualFaEn = supportsMultilingualFaEn,
    supportedModalities = supportedModalities.map { it.toApp() }.toSet(),
    avgLatencyMs = avgLatencyMs,
    costPer1kInputUsd = costPer1kInputUsd,
    costPer1kOutputUsd = costPer1kOutputUsd,
    estimatedInfraCostPerCallUsd = estimatedInfraCostPerCallUsd,
    requiresGpuWorker = requiresGpuWorker,
)

fun AiModelDescriptor.toCore() = CoreAiModelDescriptor(
    modelId = modelId,
    providerId = providerId,
    displayName = displayName,
    tier = tier.toCore(),
    maxComplexity = maxComplexity.toCore(),
    supportsCoding = supportsCoding,
    supportsMultilingualFaEn = supportsMultilingualFaEn,
    supportedModalities = supportedModalities.map { it.toCore() }.toSet(),
    avgLatencyMs = avgLatencyMs,
    costPer1kInputUsd = costPer1kInputUsd,
    costPer1kOutputUsd = costPer1kOutputUsd,
    estimatedInfraCostPerCallUsd = estimatedInfraCostPerCallUsd,
    requiresGpuWorker = requiresGpuWorker,
)

fun CoreProviderQuotaStatus.toApp() = ProviderQuotaStatus(
    providerId = providerId,
    displayName = displayName,
    tier = tier.toApp(),
    isAvailable = isAvailable,
    remainingFreeRequests = remainingFreeRequests,
    dailyFreeLimit = dailyFreeLimit,
    retentionPolicy = retentionPolicy.toApp(),
    noteEn = noteEn,
    noteFa = noteFa,
    isSimulatedQuota = isSimulatedQuota,
)

fun ProviderQuotaStatus.toCore() = CoreProviderQuotaStatus(
    providerId = providerId,
    displayName = displayName,
    tier = tier.toCore(),
    isAvailable = isAvailable,
    remainingFreeRequests = remainingFreeRequests,
    dailyFreeLimit = dailyFreeLimit,
    retentionPolicy = retentionPolicy.toCore(),
    noteEn = noteEn,
    noteFa = noteFa,
    isSimulatedQuota = isSimulatedQuota,
)

fun CoreTaskRoutingRequest.toApp() = TaskRoutingRequest(
    persona = persona.toApp(),
    taskTitle = taskTitle,
    prompt = prompt,
    complexity = complexity.toApp(),
    requiresCoding = requiresCoding,
    requiresMultilingualFaEn = requiresMultilingualFaEn,
    requiredModalities = requiredModalities.map { it.toApp() }.toSet(),
    dataClassification = dataClassification.toApp(),
    explicitSensitiveDataAuthorized = explicitSensitiveDataAuthorized,
    explicitPaidApprovalId = explicitPaidApprovalId,
    allowLocalOpenWeight = allowLocalOpenWeight,
)

fun TaskRoutingRequest.toCore() = CoreTaskRoutingRequest(
    persona = persona.toCore(),
    taskTitle = taskTitle,
    prompt = prompt,
    complexity = complexity.toCore(),
    requiresCoding = requiresCoding,
    requiresMultilingualFaEn = requiresMultilingualFaEn,
    requiredModalities = requiredModalities.map { it.toCore() }.toSet(),
    dataClassification = dataClassification.toCore(),
    explicitSensitiveDataAuthorized = explicitSensitiveDataAuthorized,
    explicitPaidApprovalId = explicitPaidApprovalId,
    allowLocalOpenWeight = allowLocalOpenWeight,
)

fun AiRouteOutcome.toCore(): CoreAiRouteOutcome = when (this) {
    is AiRouteOutcome.Success -> CoreAiRouteOutcome.Success(
        persona = persona.toCore(),
        providerId = providerId,
        modelId = modelId,
        tier = tier.toCore(),
        usageCategory = usageCategory.toCore(),
        dataClassification = dataClassification.toCore(),
        outputEn = outputEn,
        outputFa = outputFa,
        inputTokens = inputTokens,
        outputTokens = outputTokens,
        estimatedApiCostUsd = estimatedApiCostUsd,
        estimatedInfraCostUsd = estimatedInfraCostUsd,
        fallbackTriggered = fallbackTriggered,
        fallbackFromProviderId = fallbackFromProviderId,
        fallbackReason = fallbackReason,
        isSimulatedExecution = isSimulatedExecution,
    )
    is AiRouteOutcome.PaidApprovalRequired -> CoreAiRouteOutcome.PaidApprovalRequired(
        CorePaidInferenceProposal(
            id = proposal.id,
            persona = proposal.persona.toCore(),
            taskTitle = proposal.taskTitle,
            complexity = proposal.complexity.toCore(),
            requiresCoding = proposal.requiresCoding,
            requiredModalities = proposal.requiredModalities.map { it.toCore() }.toSet(),
            dataClassification = proposal.dataClassification.toCore(),
            explicitSensitiveDataAuthorized = proposal.explicitSensitiveDataAuthorized,
            targetProviderId = proposal.targetProviderId,
            targetModelId = proposal.targetModelId,
            estimatedCostUsd = proposal.estimatedCostUsd,
            reasonEn = proposal.reasonEn,
            reasonFa = proposal.reasonFa,
            isSimulated = proposal.isSimulated,
            createdAtEpochMs = proposal.createdAtEpochMs,
        )
    )
    is AiRouteOutcome.PrivacyAuthorizationRequired -> CoreAiRouteOutcome.PrivacyAuthorizationRequired(
        dataClassification = dataClassification.toCore(),
        blockedProviders = blockedProviders,
        messageEn = messageEn,
        messageFa = messageFa,
    )
    is AiRouteOutcome.PausedQuotaOrProviderUnavailable -> CoreAiRouteOutcome.PausedQuotaOrProviderUnavailable(
        messageEn = messageEn,
        messageFa = messageFa,
        attemptedProviders = attemptedProviders,
    )
}

fun CoreAiRouteOutcome.toApp(): AiRouteOutcome = when (this) {
    is CoreAiRouteOutcome.Success -> AiRouteOutcome.Success(
        persona = persona.toApp(),
        providerId = providerId,
        modelId = modelId,
        tier = tier.toApp(),
        usageCategory = usageCategory.toApp(),
        dataClassification = dataClassification.toApp(),
        outputEn = outputEn,
        outputFa = outputFa,
        inputTokens = inputTokens,
        outputTokens = outputTokens,
        estimatedApiCostUsd = estimatedApiCostUsd,
        estimatedInfraCostUsd = estimatedInfraCostUsd,
        fallbackTriggered = fallbackTriggered,
        fallbackFromProviderId = fallbackFromProviderId,
        fallbackReason = fallbackReason,
        isSimulatedExecution = isSimulatedExecution,
    )
    is CoreAiRouteOutcome.PaidApprovalRequired -> AiRouteOutcome.PaidApprovalRequired(
        com.example.afrina.core.model.PaidInferenceProposal(
            id = proposal.id,
            persona = proposal.persona.toApp(),
            taskTitle = proposal.taskTitle,
            complexity = proposal.complexity.toApp(),
            requiresCoding = proposal.requiresCoding,
            requiredModalities = proposal.requiredModalities.map { it.toApp() }.toSet(),
            dataClassification = proposal.dataClassification.toApp(),
            explicitSensitiveDataAuthorized = proposal.explicitSensitiveDataAuthorized,
            targetProviderId = proposal.targetProviderId,
            targetModelId = proposal.targetModelId,
            estimatedCostUsd = proposal.estimatedCostUsd,
            reasonEn = proposal.reasonEn,
            reasonFa = proposal.reasonFa,
            isSimulated = proposal.isSimulated,
            createdAtEpochMs = proposal.createdAtEpochMs,
        )
    )
    is CoreAiRouteOutcome.PrivacyAuthorizationRequired -> AiRouteOutcome.PrivacyAuthorizationRequired(
        dataClassification = dataClassification.toApp(),
        blockedProviders = blockedProviders,
        messageEn = messageEn,
        messageFa = messageFa,
    )
    is CoreAiRouteOutcome.PausedQuotaOrProviderUnavailable -> AiRouteOutcome.PausedQuotaOrProviderUnavailable(
        messageEn = messageEn,
        messageFa = messageFa,
        attemptedProviders = attemptedProviders,
    )
}

fun CoreMemoryLayer.toApp(): MemoryLayer = MemoryLayer.valueOf(name)
fun MemoryLayer.toCore(): CoreMemoryLayer = CoreMemoryLayer.valueOf(name)

fun CoreMemorySourceKind.toApp(): MemorySourceKind = MemorySourceKind.valueOf(name)
fun MemorySourceKind.toCore(): CoreMemorySourceKind = CoreMemorySourceKind.valueOf(name)

fun MemoryReviewStatus.toCore(): CoreMemoryReviewStatus = CoreMemoryReviewStatus.valueOf(name)

fun SharedMemoryEntry.toCore(tenantNamespace: String = TenantScope.MasterOwner.key) = CoreMemoryEntry(
    id = id,
    tenantNamespace = tenantNamespace,
    layer = layer.toCore(),
    contentSummary = contentSummary,
    dataClassification = dataClassification.toCore(),
    provenance = CoreMemoryProvenance(
        sourcePersona = provenance.sourcePersona.toCore(),
        sourceKind = provenance.sourceKind.toCore(),
        sourceReferenceId = provenance.sourceReferenceId,
        lastReviewedByOwner = provenance.lastReviewedByOwner,
        recordedAtEpochMs = provenance.recordedAtEpochMs,
    ),
    confidence = confidence,
    reviewStatus = reviewStatus.toCore(),
    ownerCorrectionNote = ownerCorrectionNote,
    projectId = projectId,
    preferenceKey = preferenceKey,
    verifiedExperienceCount = verifiedExperienceCount,
    updatedAtEpochMs = updatedAtEpochMs,
)

fun AffectiveState.toCore() = CoreAffectiveStateSnapshot(
    dopamineLike = dopamineLike,
    serotoninLike = serotoninLike,
    endorphinLike = endorphinLike,
    cortisolLike = cortisolLike,
    isFrozenByOwner = isFrozenByOwner,
    lastRegulationReason = lastRegulationReason,
)

fun CoreAffectiveSignal.toApp(): AffectiveSignalEvent = AffectiveSignalEvent.valueOf(name)
