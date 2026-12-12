package com.example.afrina.core.bridge

import com.afrina.core.agent.CoreAgentRole
import com.afrina.core.integration.CoreExternalAppGateway
import com.afrina.core.integration.ExternalAppActionPayload
import com.afrina.core.integration.ExternalAppActionRequest
import com.afrina.core.integration.ExternalAppActionResult
import com.afrina.core.integration.ExternalAppCapability
import com.afrina.core.integration.ExternalAppDescriptor
import com.afrina.core.memory.CoreContextWindowRequest
import com.afrina.core.memory.CoreContextWindowResult
import com.afrina.core.memory.CoreMemoryAccessContext
import com.afrina.core.memory.CoreMemoryEntry
import com.afrina.core.memory.CoreMemoryImportMergeStrategy
import com.afrina.core.memory.CoreMemoryLayer
import com.afrina.core.memory.CoreMemoryProvenance
import com.afrina.core.memory.CoreMemoryReviewStatus
import com.afrina.core.memory.CoreMemorySearchQuery
import com.afrina.core.memory.CoreMemorySearchResult
import com.afrina.core.memory.CoreMemorySourceKind
import com.afrina.core.memory.CoreMemoryStore
import com.afrina.core.persona.CoreAffectivePolicyConfig
import com.afrina.core.persona.CoreAffectiveRegulator
import com.afrina.core.persona.CoreAffectiveSignal
import com.afrina.core.persona.CoreAffectiveStateSnapshot
import com.afrina.core.persona.CoreApplicationAffectivePolicy
import com.afrina.core.persona.CoreConversationalToneGuidance
import com.afrina.core.persona.CoreGuardianDigitalTwinService
import com.afrina.core.persona.CorePersonaApplicationPolicy
import com.afrina.core.persona.CorePersonaDelegationOutcome
import com.afrina.core.persona.CorePersonaDelegationRequest
import com.afrina.core.persona.CorePersonaIdentityService
import com.afrina.core.persona.CorePersonaInteractionRequest
import com.afrina.core.persona.CorePersonaOrchestrator
import com.afrina.core.provider.AdapterRuntimeMode
import com.afrina.core.provider.CoreAdapterCallResult
import com.afrina.core.provider.CoreAdapterStreamEvent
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
import com.afrina.core.routing.CoreRouterStreamEvent
import com.afrina.core.routing.CoreSpendingPolicy
import com.afrina.core.routing.CoreTaskComplexity
import com.afrina.core.routing.CoreTaskRoutingRequest
import com.afrina.core.routing.CoreUsageCostCategory
import com.afrina.core.sdk.AfrinaSdkAppConfig
import com.afrina.core.sdk.AfrinaSdkClient
import com.afrina.core.sdk.AfrinaSdkFactory
import com.afrina.core.security.CoreActorPrincipal
import com.afrina.core.security.CoreEditionKind
import com.afrina.core.security.CoreRolePermission
import com.afrina.core.security.CoreRuntimeSecretProvider
import com.afrina.core.workflow.CoreWorkflowStepRunner
import com.afrina.core.workflow.RemoteStepOutcome
import com.afrina.core.workflow.WorkflowDefinition
import com.afrina.core.workflow.WorkflowExecutionMode
import com.afrina.core.workflow.WorkflowRunRecord
import com.afrina.core.workflow.WorkflowRunStatus
import com.afrina.core.workflow.WorkflowRunStore
import com.afrina.core.workflow.WorkflowScheduleKind
import com.afrina.core.workflow.WorkflowScheduleRecord
import com.afrina.core.workflow.WorkflowScheduleStatus
import com.afrina.core.workflow.WorkflowStepCondition
import com.afrina.core.workflow.WorkflowStepKind
import com.afrina.core.workflow.WorkflowStepRecord
import com.afrina.core.workflow.WorkflowStepSpec
import com.afrina.core.workflow.WorkflowStepStatus
import com.example.afrina.core.ai.AdapterCallResult
import com.example.afrina.core.ai.AiProviderAdapter
import com.example.afrina.core.ai.CentralAiProviderRouter
import com.example.afrina.core.data.local.WorkflowDao
import com.example.afrina.core.data.local.WorkflowRunEntity
import com.example.afrina.core.data.local.WorkflowScheduleEntity
import com.example.afrina.core.domain.PersonaArchitectureRepository
import com.example.afrina.core.domain.PersonaIdentityCustomizationRepository
import com.example.afrina.core.model.AfrinaPersona
import com.example.afrina.core.model.AiModality
import com.example.afrina.core.model.AiModelDescriptor
import com.example.afrina.core.model.AiRouteOutcome
import com.example.afrina.core.model.AiStreamEvent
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
import com.example.afrina.core.persona.CentralPersonaOrchestrator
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
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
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
    override val runtimeMode: AdapterRuntimeMode
        get() = coreAdapter.runtimeMode
    override val supportsStreaming: Boolean
        get() = coreAdapter.supportsStreaming

    override fun quotaStatus(): ProviderQuotaStatus = coreAdapter.quotaStatus().toApp()

    override fun setSimulatedQuotaRemaining(remaining: Int) = Unit
    override fun setSimulatedHealthy(healthy: Boolean) = Unit

    override suspend fun initialize() = coreAdapter.initialize()
    override suspend fun shutdown() = coreAdapter.shutdown()

    override suspend fun invoke(model: AiModelDescriptor, request: TaskRoutingRequest): AdapterCallResult {
        val coreModel = coreAdapter.models.firstOrNull { it.modelId == model.modelId } ?: model.toCore()
        return when (val res = coreAdapter.invoke(coreModel, request.toCore())) {
            is CoreAdapterCallResult.Success -> AdapterCallResult.Success(
                outputEn = res.outputEn,
                outputFa = res.outputFa,
                inputTokens = res.inputTokens,
                outputTokens = res.outputTokens,
                isSimulatedExecution = res.isSimulatedExecution,
                latencyMs = res.latencyMs,
            )
            is CoreAdapterCallResult.QuotaExhausted -> AdapterCallResult.QuotaExhausted(res.reason)
            is CoreAdapterCallResult.Unavailable -> AdapterCallResult.Unavailable(
                reason = res.reason,
                errorKind = res.errorKind,
                isRetryable = res.isRetryable,
                httpStatusCode = res.httpStatusCode,
            )
            is CoreAdapterCallResult.Unconfigured -> AdapterCallResult.Unconfigured(
                reason = res.reason,
                errorKind = res.errorKind,
            )
        }
    }

    override fun invokeStream(
        model: AiModelDescriptor,
        request: TaskRoutingRequest,
    ): Flow<CoreAdapterStreamEvent> {
        val coreModel = coreAdapter.models.firstOrNull { it.modelId == model.modelId } ?: model.toCore()
        return coreAdapter.invokeStream(coreModel, request.toCore())
    }
}

/**
 * Adapts an existing `:app` [AiProviderAdapter] into [CoreAiProviderAdapter] for [ProviderAdapterRegistry].
 */
class AppToCoreProviderAdapterBridge(
    private val appAdapter: AiProviderAdapter,
    private val forcedRuntimeMode: AdapterRuntimeMode? = null,
) : CoreAiProviderAdapter {
    override val providerId: String = appAdapter.providerId
    override val displayName: String = appAdapter.displayName
    override val tier: CoreProviderTier = appAdapter.tier.toCore()
    override val runtimeMode: AdapterRuntimeMode
        get() = forcedRuntimeMode ?: appAdapter.runtimeMode
    override val retentionPolicy: CoreProviderRetentionPolicy = appAdapter.retentionPolicy.toCore()
    override val models: List<CoreAiModelDescriptor> = appAdapter.models.map { it.toCore() }
    override val supportsStreaming: Boolean
        get() = appAdapter.supportsStreaming

    override fun quotaStatus(): CoreProviderQuotaStatus = appAdapter.quotaStatus().toCore()
    override suspend fun initialize() = appAdapter.initialize()
    override suspend fun shutdown() = appAdapter.shutdown()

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
                latencyMs = res.latencyMs,
            )
            is AdapterCallResult.QuotaExhausted -> CoreAdapterCallResult.QuotaExhausted(res.reason)
            is AdapterCallResult.Unavailable -> CoreAdapterCallResult.Unavailable(
                reason = res.reason,
                errorKind = res.errorKind,
                isRetryable = res.isRetryable,
                httpStatusCode = res.httpStatusCode,
            )
            is AdapterCallResult.Unconfigured -> CoreAdapterCallResult.Unconfigured(
                reason = res.reason,
                errorKind = res.errorKind,
            )
        }
    }

    override fun invokeStream(
        model: CoreAiModelDescriptor,
        request: CoreTaskRoutingRequest,
    ): Flow<CoreAdapterStreamEvent> {
        val appModel = appAdapter.models.firstOrNull { it.modelId == model.modelId } ?: model.toApp()
        return appAdapter.invokeStream(appModel, request.toApp())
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

    override fun streamAndExecute(request: CoreTaskRoutingRequest): Flow<CoreRouterStreamEvent> = flow {
        var chunkIndex = 0
        var selectedSent = false
        router.routeAndStream(request.toApp()).collect { event ->
            when (event) {
                is AiStreamEvent.Delta -> {
                    if (!selectedSent) {
                        emit(CoreRouterStreamEvent.ProviderSelected(event.providerId, event.modelId, false))
                        selectedSent = true
                    }
                    emit(
                        CoreRouterStreamEvent.TextDelta(
                            providerId = event.providerId,
                            modelId = event.modelId,
                            deltaEn = event.textDelta,
                            deltaFa = "",
                            chunkIndex = chunkIndex++,
                        )
                    )
                }
                is AiStreamEvent.Completed -> {
                    val coreOutcome = event.outcome.toCore()
                    if (!selectedSent && coreOutcome is CoreAiRouteOutcome.Success) {
                        emit(
                            CoreRouterStreamEvent.ProviderSelected(
                                coreOutcome.providerId,
                                coreOutcome.modelId,
                                coreOutcome.fallbackTriggered,
                            )
                        )
                    }
                    emit(CoreRouterStreamEvent.Completed(coreOutcome))
                }
            }
        }
    }
}

class CoreMemoryStoreBridge(
    private val manager: SharedMemoryManager,
) : CoreMemoryStore {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mappedFlow = MutableStateFlow(
        manager.observeMemories().value.map { it.toCore() }
    )

    init {
        scope.launch {
            manager.observeMemories().collect { entries ->
                mappedFlow.value = entries.map { it.toCore() }
            }
        }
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
        appId: String,
        userId: String,
        sessionId: String?,
        summaryTitle: String?,
        expiresAtEpochMs: Long?,
    ): CoreMemoryEntry {
        val ttlMillis = expiresAtEpochMs?.let { (it - System.currentTimeMillis()).coerceAtLeast(1L) }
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
            tenantKey = tenantNamespace,
            appId = appId,
            userId = userId,
            sessionId = sessionId,
            summaryTitle = summaryTitle,
            ttlMillis = ttlMillis,
        )
        val core = created.toCore(tenantNamespace)
        mappedFlow.value = manager.observeMemories().value.map { it.toCore() }
        return core
    }

    override fun queryMemories(
        tenantNamespace: String,
        layer: CoreMemoryLayer?,
        projectId: String?,
        includeSensitiveOwnerData: Boolean,
        appId: String?,
        userId: String?,
        sessionId: String?,
    ): List<CoreMemoryEntry> = manager.queryMemories(
        layer = layer?.toApp(),
        projectId = projectId,
        includeSensitiveOwnerData = includeSensitiveOwnerData,
        tenantKey = tenantNamespace,
        appId = appId,
        userId = userId,
        sessionId = sessionId,
    ).map { it.toCore(tenantNamespace) }

    override suspend fun searchMemories(query: CoreMemorySearchQuery): Result<CoreMemorySearchResult> =
        manager.searchMemories(query)

    override suspend fun buildContextWindow(request: CoreContextWindowRequest): Result<CoreContextWindowResult> =
        manager.buildContextWindow(request)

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

    override fun deleteMemoryScoped(accessContext: CoreMemoryAccessContext, memoryId: String): Result<Boolean> =
        manager.deleteMemoryScoped(accessContext, memoryId)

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

    override suspend fun exportBundleJson(accessContext: CoreMemoryAccessContext): Result<String> =
        manager.exportBundleJson(accessContext)

    override suspend fun importBundleJson(
        accessContext: CoreMemoryAccessContext,
        bundleJson: String,
        mergeStrategy: CoreMemoryImportMergeStrategy,
    ): Result<Int> = manager.importBundleJson(accessContext, bundleJson, mergeStrategy)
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

    override fun configureApplicationPolicy(policy: CoreApplicationAffectivePolicy): CoreApplicationAffectivePolicy =
        engine.configureApplicationPolicy(policy)

    override fun analyzeTextAndBuildGuidance(
        text: String,
        appId: String,
        persona: CorePersonaRole,
        tenantNamespace: String,
    ): CoreConversationalToneGuidance = engine.analyzeTextAndBuildGuidance(
        text = text,
        appId = appId,
        persona = persona,
        tenantNamespace = tenantNamespace,
    )

    override fun clearConversationContext(appId: String, tenantNamespace: String) {
        engine.clearConversationContext(appId = appId, tenantNamespace = tenantNamespace)
    }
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

private fun tenantScopeFromKey(tenantNamespace: String): TenantScope =
    if (tenantNamespace == TenantScope.MasterOwner.key) {
        TenantScope.MasterOwner
    } else {
        TenantScope.Customer(
            tenantNamespace.removePrefix("tenant:customer:").ifBlank { "default" }
        )
    }

class CorePersonaIdentityBridge(
    private val identityRepository: PersonaIdentityCustomizationRepository,
) : CorePersonaIdentityService {
    override suspend fun activeCustomName(tenantNamespace: String, persona: CorePersonaRole): String? =
        identityRepository.getPersonaConfiguration(tenantScopeFromKey(tenantNamespace), persona.toApp())?.customName

    override suspend fun rollbackRevision(
        tenantNamespace: String,
        persona: CorePersonaRole,
        targetVersion: Int,
    ): Result<Unit> = identityRepository.rollbackPersonaConfiguration(
        tenantScope = tenantScopeFromKey(tenantNamespace),
        persona = persona.toApp(),
        targetVersion = targetVersion,
    ).map { }
}

class CorePersonaOrchestratorBridge(
    private val architectureRepository: PersonaArchitectureRepository,
    private val affectiveEngine: AffectiveRegulationEngine,
    private val centralOrchestrator: CentralPersonaOrchestrator? = architectureRepository as? CentralPersonaOrchestrator,
) : CorePersonaOrchestrator {
    override fun observeAffectiveSnapshot(): Flow<CoreAffectiveStateSnapshot> =
        affectiveEngine.observeState().map { it.toCore() }

    override suspend fun selectPersona(
        tenantNamespace: String,
        appId: String,
        persona: CorePersonaRole,
    ): Result<CorePersonaRole> {
        val orch = centralOrchestrator ?: return Result.success(persona)
        return orch.selectPersona(tenantNamespace, appId, persona.toApp()).map { it.toCore() }
    }

    override fun activePersona(tenantNamespace: String, appId: String): CorePersonaRole =
        centralOrchestrator?.activePersona(tenantNamespace, appId)?.toCore()
            ?: CorePersonaRole.COMPANION_EMPATHY

    override fun configureApplicationPolicy(policy: CorePersonaApplicationPolicy) {
        centralOrchestrator?.configureApplicationPolicy(policy)
    }

    override fun isPersonaAvailableForApp(appId: String, persona: CorePersonaRole): Boolean =
        centralOrchestrator?.isPersonaAvailableForApp(appId, persona.toApp()) ?: true

    override suspend fun interact(request: CorePersonaInteractionRequest): CoreAiRouteOutcome {
        val orch = centralOrchestrator
        return if (orch != null) {
            orch.interactWithPersonaScoped(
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
                tenantScope = tenantScopeFromKey(request.tenantNamespace),
                appId = request.appId,
                sessionId = request.sessionId,
                preferredProviderIds = request.preferredProviderIds,
            ).toCore()
        } else {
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
        }
    }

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
 * Room-backed persistence store for AFRINA workflows and schedules so interrupted
 * runs and step checkpoints survive process termination safely.
 */
class RoomWorkflowRunStore(
    private val workflowDao: WorkflowDao,
) : WorkflowRunStore {

    override suspend fun saveRun(record: WorkflowRunRecord, definition: WorkflowDefinition?) {
        val stepsArr = JSONArray().apply {
            record.stepRecords.forEach { step ->
                put(
                    JSONObject().apply {
                        put("stepId", step.stepId)
                        put("title", step.title)
                        put("status", step.status.name)
                        put("outputSummary", step.outputSummary)
                        put("isSimulated", step.isSimulated)
                        put("attempts", step.attempts)
                    }
                )
            }
        }
        val defJson = definition?.let { encodeDefinition(it) }
        val ctxJson = JSONObject().apply {
            record.contextVariables.forEach { (k, v) -> put(k, v) }
        }.toString()

        workflowDao.upsertRun(
            WorkflowRunEntity(
                runId = record.runId,
                workflowId = record.workflowId,
                projectId = record.projectId,
                appId = record.appId,
                startedByActorId = record.startedByActorId,
                templateId = record.templateId,
                mode = record.mode.name,
                status = record.status.name,
                rollbackTriggered = record.rollbackTriggered,
                isSimulated = record.isSimulated,
                definitionJson = defJson,
                stepRecordsJson = stepsArr.toString(),
                approvedStepIdsCsv = record.approvedStepIds.joinToString(","),
                contextVariablesJson = ctxJson,
                createdAtEpochMs = record.createdAtEpochMs,
                updatedAtEpochMs = record.updatedAtEpochMs,
            )
        )
    }

    override suspend fun loadAllRuns(): List<Pair<WorkflowRunRecord, WorkflowDefinition?>> =
        workflowDao.getAllRuns().map { entity ->
            val stepRecords = parseStepRecords(entity.stepRecordsJson)
            val contextVars = parseStringMap(entity.contextVariablesJson)
            val approvedIds = entity.approvedStepIdsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            val def = entity.definitionJson?.let { decodeDefinition(it) }
            val record = WorkflowRunRecord(
                runId = entity.runId,
                workflowId = entity.workflowId,
                projectId = entity.projectId,
                mode = runCatching { WorkflowExecutionMode.valueOf(entity.mode) }.getOrDefault(WorkflowExecutionMode.LOCAL_DRY_RUN_SANDBOX),
                status = runCatching { WorkflowRunStatus.valueOf(entity.status) }.getOrDefault(WorkflowRunStatus.INTERRUPTED_RECOVERABLE),
                stepRecords = stepRecords,
                rollbackTriggered = entity.rollbackTriggered,
                isSimulated = entity.isSimulated,
                updatedAtEpochMs = entity.updatedAtEpochMs,
                appId = entity.appId,
                startedByActorId = entity.startedByActorId,
                approvedStepIds = approvedIds,
                contextVariables = contextVars,
                templateId = entity.templateId,
                createdAtEpochMs = entity.createdAtEpochMs,
            )
            record to def
        }

    override suspend fun markActiveRunsInterruptedRecoverable(): Int =
        workflowDao.markRunningAsInterrupted(
            runningStatus = WorkflowRunStatus.RUNNING.name,
            interruptedStatus = WorkflowRunStatus.INTERRUPTED_RECOVERABLE.name,
        )

    override suspend fun saveSchedule(record: WorkflowScheduleRecord) {
        workflowDao.upsertSchedule(
            WorkflowScheduleEntity(
                scheduleId = record.scheduleId,
                workflowId = record.workflowId,
                appId = record.appId,
                kind = record.kind.name,
                status = record.status.name,
                nextRunAtEpochMs = record.nextRunAtEpochMs,
                intervalMs = record.intervalMs,
                lastRunId = record.lastRunId,
                updatedAtEpochMs = record.updatedAtEpochMs,
            )
        )
    }

    override suspend fun loadSchedules(): List<WorkflowScheduleRecord> =
        workflowDao.getAllSchedules().map { entity ->
            WorkflowScheduleRecord(
                scheduleId = entity.scheduleId,
                workflowId = entity.workflowId,
                appId = entity.appId,
                kind = runCatching { WorkflowScheduleKind.valueOf(entity.kind) }.getOrDefault(WorkflowScheduleKind.ONE_SHOT_DELAYED),
                status = runCatching { WorkflowScheduleStatus.valueOf(entity.status) }.getOrDefault(WorkflowScheduleStatus.CANCELLED),
                nextRunAtEpochMs = entity.nextRunAtEpochMs,
                intervalMs = entity.intervalMs,
                lastRunId = entity.lastRunId,
                updatedAtEpochMs = entity.updatedAtEpochMs,
            )
        }

    private fun parseStepRecords(jsonStr: String): List<WorkflowStepRecord> = runCatching {
        val arr = JSONArray(jsonStr)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                add(
                    WorkflowStepRecord(
                        stepId = obj.getString("stepId"),
                        title = obj.getString("title"),
                        status = runCatching { WorkflowStepStatus.valueOf(obj.getString("status")) }
                            .getOrDefault(WorkflowStepStatus.PENDING),
                        outputSummary = obj.optString("outputSummary", ""),
                        isSimulated = obj.optBoolean("isSimulated", false),
                        attempts = obj.optInt("attempts", 1),
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun parseStringMap(jsonStr: String): Map<String, String> = runCatching {
        val obj = JSONObject(jsonStr)
        buildMap {
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                put(k, obj.optString(k, ""))
            }
        }
    }.getOrDefault(emptyMap())

    private fun encodeDefinition(def: WorkflowDefinition): String = JSONObject().apply {
        put("workflowId", def.workflowId)
        put("projectId", def.projectId)
        put("name", def.name)
        put("mode", def.mode.name)
        put("appId", def.appId)
        put("templateId", def.templateId ?: JSONObject.NULL)
        put("initialContext", JSONObject().apply { def.initialContext.forEach { (k, v) -> put(k, v) } })
        put(
            "steps",
            JSONArray().apply {
                def.steps.forEach { step ->
                    put(
                        JSONObject().apply {
                            put("stepId", step.stepId)
                            put("title", step.title)
                            put("kind", step.kind.name)
                            put("agentRole", step.agentRole.name)
                            put("toolName", step.toolName ?: JSONObject.NULL)
                            put("prompt", step.prompt)
                            put("requiresHumanApproval", step.requiresHumanApproval)
                            put("dependsOnStepIds", JSONArray(step.dependsOnStepIds))
                            put("maxRetries", step.maxRetries)
                            put("retryDelayMs", step.retryDelayMs)
                            put("requiredPermission", step.requiredPermission?.name ?: JSONObject.NULL)
                            put("contextKey", step.contextKey ?: JSONObject.NULL)
                            put("personaRole", step.personaRole.name)
                            put("conditionType", step.condition::class.simpleName ?: "Always")
                            when (val c = step.condition) {
                                is WorkflowStepCondition.OnStepSucceeded -> put("conditionStepId", c.stepId)
                                is WorkflowStepCondition.ContextEquals -> {
                                    put("conditionKey", c.key)
                                    put("conditionValue", c.expectedValue)
                                }
                                is WorkflowStepCondition.ContextKeyPresent -> put("conditionKey", c.key)
                                WorkflowStepCondition.Always -> Unit
                            }
                        }
                    )
                }
            }
        )
    }.toString()

    private fun decodeDefinition(jsonStr: String): WorkflowDefinition? = runCatching {
        val obj = JSONObject(jsonStr)
        val stepsArr = obj.getJSONArray("steps")
        val steps = buildList {
            for (i in 0 until stepsArr.length()) {
                val s = stepsArr.getJSONObject(i)
                val deps = buildList {
                    val dArr = s.optJSONArray("dependsOnStepIds")
                    if (dArr != null) {
                        for (j in 0 until dArr.length()) add(dArr.getString(j))
                    }
                }
                val cond = when (s.optString("conditionType", "Always")) {
                    "OnStepSucceeded" -> WorkflowStepCondition.OnStepSucceeded(s.optString("conditionStepId", ""))
                    "ContextEquals" -> WorkflowStepCondition.ContextEquals(
                        key = s.optString("conditionKey", ""),
                        expectedValue = s.optString("conditionValue", ""),
                    )
                    "ContextKeyPresent" -> WorkflowStepCondition.ContextKeyPresent(s.optString("conditionKey", ""))
                    else -> WorkflowStepCondition.Always
                }
                val reqPermName = s.optString("requiredPermission", "").takeIf { it.isNotBlank() && it != "null" }
                add(
                    WorkflowStepSpec(
                        stepId = s.getString("stepId"),
                        title = s.getString("title"),
                        kind = WorkflowStepKind.valueOf(s.getString("kind")),
                        agentRole = runCatching { CoreAgentRole.valueOf(s.getString("agentRole")) }.getOrDefault(CoreAgentRole.ARCHITECT),
                        toolName = s.optString("toolName", "").takeIf { it.isNotBlank() && it != "null" },
                        prompt = s.optString("prompt", ""),
                        requiresHumanApproval = s.optBoolean("requiresHumanApproval", false),
                        dependsOnStepIds = deps,
                        condition = cond,
                        maxRetries = s.optInt("maxRetries", 0),
                        retryDelayMs = s.optLong("retryDelayMs", 25L),
                        requiredPermission = reqPermName?.let { runCatching { CoreRolePermission.valueOf(it) }.getOrNull() },
                        contextKey = s.optString("contextKey", "").takeIf { it.isNotBlank() && it != "null" },
                        personaRole = runCatching { CorePersonaRole.valueOf(s.optString("personaRole", "ARCHITECT_STRATEGIST")) }
                            .getOrDefault(CorePersonaRole.ARCHITECT_STRATEGIST),
                    )
                )
            }
        }
        WorkflowDefinition(
            workflowId = obj.getString("workflowId"),
            projectId = obj.getString("projectId"),
            name = obj.getString("name"),
            mode = runCatching { WorkflowExecutionMode.valueOf(obj.getString("mode")) }.getOrDefault(WorkflowExecutionMode.LOCAL_DRY_RUN_SANDBOX),
            steps = steps,
            appId = obj.optString("appId", "afrina_core"),
            templateId = obj.optString("templateId", "").takeIf { it.isNotBlank() && it != "null" },
            initialContext = obj.optJSONObject("initialContext")?.let { parseStringMap(it.toString()) } ?: emptyMap(),
        )
    }.getOrNull()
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
 * Registers FaceCard as an external application connected cleanly to AFRINA AI CORE
 * via both [CoreExternalAppGateway] and the public [AfrinaSdkFactory] SDK boundary.
 */
class FaceCardCoreBridge(
    private val externalAppGateway: CoreExternalAppGateway,
    private val sdkFactory: AfrinaSdkFactory? = null,
) {
    companion object {
        const val APP_ID = "facecard"
        const val PACKAGE_NAME = "com.facecard.salon"
        const val FACECARD_CUSTOMER_NAMESPACE = "tenant:customer:facecard"
    }

    val sdkClient: AfrinaSdkClient?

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
        sdkClient = sdkFactory?.initializeAppSession(
            config = AfrinaSdkAppConfig(
                appId = APP_ID,
                displayName = "FaceCard",
                packageName = PACKAGE_NAME,
                verticalDomain = "Beauty Salons & Appointment Businesses (ABLE CITY / AFRINA)",
                tenantNamespace = FACECARD_CUSTOMER_NAMESPACE,
                personaPolicy = CorePersonaApplicationPolicy(
                    appId = APP_ID,
                    allowedPersonas = setOf(
                        CorePersonaRole.COMPANION_EMPATHY,
                        CorePersonaRole.ARCHITECT_STRATEGIST,
                        CorePersonaRole.BUILDER_ENGINEER,
                    ),
                    allowDigitalTwin = false,
                    allowIdentityCustomization = true,
                    maxDataClassification = CoreDataClassification.PROJECT_CODE,
                ),
                affectivePolicy = CoreApplicationAffectivePolicy(
                    appId = APP_ID,
                    enableEmotionSignalDetection = true,
                    allowToneAdaptation = true,
                    enableDistressDeEscalation = true,
                    persistEmotionalContextInMemory = false,
                    maxExpressiveness = 0.70,
                    defaultSupportiveWarmth = 0.80,
                ),
                maxEdition = CoreEditionKind.CUSTOMER_STANDARD,
                grantedRoles = setOf(
                    CoreRolePermission.WORKSPACE_QUERY,
                    CoreRolePermission.MEMORY_READ,
                    CoreRolePermission.MEMORY_WRITE,
                    CoreRolePermission.AGENT_EXECUTE,
                    CoreRolePermission.WORKFLOW_EXECUTE,
                ),
                externalCapabilities = setOf(
                    ExternalAppCapability.AI_ASSISTANT_QUERY,
                    ExternalAppCapability.TENANT_MEMORY_READ_WRITE,
                    ExternalAppCapability.AGENT_OPERATIONAL_REVIEW,
                ),
            ),
            registerIfMissing = true,
        )?.getOrNull()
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
    preferredProviderIds = preferredProviderIds,
    preferredModelId = preferredModelId,
    executionPolicy = executionPolicy,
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
    preferredProviderIds = preferredProviderIds,
    preferredModelId = preferredModelId,
    executionPolicy = executionPolicy,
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
        errorKind = errorKind,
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
        errorKind = errorKind,
    )
}

fun CoreMemoryLayer.toApp(): MemoryLayer = MemoryLayer.valueOf(name)
fun MemoryLayer.toCore(): CoreMemoryLayer = CoreMemoryLayer.valueOf(name)

fun CoreMemorySourceKind.toApp(): MemorySourceKind = MemorySourceKind.valueOf(name)
fun MemorySourceKind.toCore(): CoreMemorySourceKind = CoreMemorySourceKind.valueOf(name)

fun MemoryReviewStatus.toCore(): CoreMemoryReviewStatus = CoreMemoryReviewStatus.valueOf(name)

fun SharedMemoryEntry.toCore(tenantNamespace: String = TenantScope.MasterOwner.key) = CoreMemoryEntry(
    id = id,
    tenantNamespace = if (tenantKey.isNotBlank()) tenantKey else tenantNamespace,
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
    appId = appId,
    userId = userId,
    sessionId = sessionId,
    memoryScope = memoryScope,
    summaryTitle = summaryTitle,
    tokenCountEstimate = tokenCountEstimate,
    importanceScore = importanceScore,
    embeddingModelId = embeddingModelId,
    expiresAtEpochMs = expiresAtEpochMs,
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
