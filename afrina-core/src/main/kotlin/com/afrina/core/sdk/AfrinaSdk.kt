package com.afrina.core.sdk

import com.afrina.core.AfrinaCoreKernel
import com.afrina.core.CoreCapabilityAuditItem
import com.afrina.core.agent.CoreAgentExecutionRecord
import com.afrina.core.agent.CoreAgentExecutionStatus
import com.afrina.core.agent.CoreAgentHandoffRecord
import com.afrina.core.agent.CoreAgentHandoffRequest
import com.afrina.core.agent.CoreAgentPlan
import com.afrina.core.agent.CoreAgentRole
import com.afrina.core.agent.CoreAgentTaskRequest
import com.afrina.core.integration.ExternalAppCapability
import com.afrina.core.integration.ExternalAppDescriptor
import com.afrina.core.memory.CoreContextWindowRequest
import com.afrina.core.memory.CoreContextWindowResult
import com.afrina.core.memory.CoreMemoryAccessContext
import com.afrina.core.memory.CoreMemoryEntry
import com.afrina.core.memory.CoreMemoryExportBundle
import com.afrina.core.memory.CoreMemoryImportMergeStrategy
import com.afrina.core.memory.CoreMemoryLayer
import com.afrina.core.memory.CoreMemorySearchQuery
import com.afrina.core.memory.CoreMemorySearchResult
import com.afrina.core.persona.CoreApplicationAffectivePolicy
import com.afrina.core.persona.CoreConversationalToneGuidance
import com.afrina.core.persona.CorePersonaApplicationPolicy
import com.afrina.core.persona.CorePersonaDelegationOutcome
import com.afrina.core.persona.CorePersonaDelegationRequest
import com.afrina.core.persona.CorePersonaInteractionRequest
import com.afrina.core.provider.ProviderHealthReport
import com.afrina.core.routing.CoreAiModality
import com.afrina.core.routing.CoreAiRouteOutcome
import com.afrina.core.routing.CoreDataClassification
import com.afrina.core.routing.CoreExecutionPolicy
import com.afrina.core.routing.CorePersonaRole
import com.afrina.core.routing.CoreProviderQuotaStatus
import com.afrina.core.routing.CoreRouterStreamEvent
import com.afrina.core.routing.CoreTaskComplexity
import com.afrina.core.routing.CoreTaskRoutingRequest
import com.afrina.core.runtime.AfrinaCoreContext
import com.afrina.core.runtime.AfrinaCoreError
import com.afrina.core.runtime.AfrinaCoreRequest
import com.afrina.core.runtime.AfrinaCoreResponse
import com.afrina.core.runtime.AfrinaCoreResultPayload
import com.afrina.core.security.CoreActorPrincipal
import com.afrina.core.security.CoreAppAuthDecision
import com.afrina.core.security.CoreAppIdentityDescriptor
import com.afrina.core.security.CoreAuditRedactor
import com.afrina.core.security.CoreEditionKind
import com.afrina.core.security.CoreRolePermission
import com.afrina.core.security.CoreSecurityDecision
import com.afrina.core.workflow.CoreWorkflowScheduleRequest
import com.afrina.core.workflow.WorkflowDefinition
import com.afrina.core.workflow.WorkflowRunRecord
import com.afrina.core.workflow.WorkflowScheduleKind
import com.afrina.core.workflow.WorkflowScheduleRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

/**
 * Semantic versioning & compatibility gate for AFRINA AI CORE SDK 1.0.
 */
object AfrinaSdkVersion {
    const val SDK_VERSION = "1.0.0"
    const val API_MAJOR = 1
    const val API_MINOR = 0
    const val MIN_SUPPORTED_CLIENT_VERSION = "1.0.0"
    const val LEGACY_COMPAT_VERSION_PREFIX = "0."

    fun parseMajorMinor(version: String): Pair<Int, Int>? {
        val clean = version.trim().removePrefix("v").substringBefore("-")
        val parts = clean.split(".")
        val major = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
        return major to minor
    }

    fun checkCompatibility(clientSdkVersion: String): SdkCompatibilityReport {
        val parsed = parseMajorMinor(clientSdkVersion)
            ?: return SdkCompatibilityReport(
                clientVersion = clientSdkVersion,
                coreVersion = SDK_VERSION,
                compatible = false,
                usesLegacyCompatibilityBridge = false,
                reason = "Malformed semantic version '$clientSdkVersion'. Expected MAJOR.MINOR.PATCH.",
            )
        val (major, minor) = parsed
        return when {
            major == API_MAJOR && minor <= API_MINOR -> SdkCompatibilityReport(
                clientVersion = clientSdkVersion,
                coreVersion = SDK_VERSION,
                compatible = true,
                usesLegacyCompatibilityBridge = false,
                reason = "Client SDK $clientSdkVersion is natively compatible with AFRINA CORE $SDK_VERSION.",
            )
            major == 0 && minor >= 9 -> SdkCompatibilityReport(
                clientVersion = clientSdkVersion,
                coreVersion = SDK_VERSION,
                compatible = true,
                usesLegacyCompatibilityBridge = true,
                reason = "Client SDK $clientSdkVersion supported via 0.9.x -> 1.0.0 compatibility adapter.",
            )
            else -> SdkCompatibilityReport(
                clientVersion = clientSdkVersion,
                coreVersion = SDK_VERSION,
                compatible = false,
                usesLegacyCompatibilityBridge = false,
                reason = "Incompatible client SDK version '$clientSdkVersion' for AFRINA CORE $SDK_VERSION (supported: 1.0.x and 0.9.x legacy bridge).",
            )
        }
    }
}

data class SdkCompatibilityReport(
    val clientVersion: String,
    val coreVersion: String,
    val compatible: Boolean,
    val usesLegacyCompatibilityBridge: Boolean,
    val reason: String,
)

data class AfrinaSdkAppConfig(
    val appId: String,
    val displayName: String,
    val packageName: String,
    val verticalDomain: String,
    val tenantNamespace: String,
    val requestedClientSdkVersion: String = AfrinaSdkVersion.SDK_VERSION,
    val signingCertificateSha256: String? = null,
    val personaPolicy: CorePersonaApplicationPolicy = CorePersonaApplicationPolicy(appId = appId),
    val affectivePolicy: CoreApplicationAffectivePolicy = CoreApplicationAffectivePolicy(appId = appId),
    val maxEdition: CoreEditionKind = CoreEditionKind.CUSTOMER_STANDARD,
    val grantedRoles: Set<CoreRolePermission> = setOf(
        CoreRolePermission.WORKSPACE_QUERY,
        CoreRolePermission.MEMORY_READ,
        CoreRolePermission.MEMORY_WRITE,
    ),
    val externalCapabilities: Set<ExternalAppCapability> = setOf(
        ExternalAppCapability.AI_ASSISTANT_QUERY,
        ExternalAppCapability.TENANT_MEMORY_READ_WRITE,
    ),
    val preferredProviderIds: List<String> = emptyList(),
)

sealed interface SdkResult<out T> {
    val requestId: String
    val sdkVersion: String

    data class Success<T>(
        override val requestId: String,
        val value: T,
        val isSimulated: Boolean = false,
        val durationMs: Long = 0L,
        override val sdkVersion: String = AfrinaSdkVersion.SDK_VERSION,
    ) : SdkResult<T>

    data class AwaitingApproval<T>(
        override val requestId: String,
        val approvalReferenceId: String,
        val reasonEn: String,
        val reasonFa: String,
        val partialValue: T? = null,
        override val sdkVersion: String = AfrinaSdkVersion.SDK_VERSION,
    ) : SdkResult<T>

    data class Failure(
        override val requestId: String,
        val error: AfrinaCoreError,
        override val sdkVersion: String = AfrinaSdkVersion.SDK_VERSION,
    ) : SdkResult<Nothing>
}

data class SdkAiReply(
    val providerId: String,
    val modelId: String,
    val persona: CorePersonaRole,
    val textEn: String,
    val textFa: String,
    val fallbackTriggered: Boolean,
    val fallbackFromProviderId: String? = null,
    val isSimulatedExecution: Boolean,
    val toneGuidance: CoreConversationalToneGuidance? = null,
)

/**
 * Legacy 0.9.x request contract preserved for backward compatibility with early client integrations.
 */
@Deprecated("Use CorePersonaInteractionRequest or AfrinaSdkClient.askAssistant instead.")
data class AfrinaLegacyPromptRequest(
    val tenantId: String,
    val personaName: String,
    val title: String,
    val message: String,
    val sensitiveOwnerData: Boolean = false,
)

/**
 * Stable public Android & JVM SDK client bound strictly to one authenticated external application.
 * Keeps UI and domain business logic completely outside AFRINA AI CORE.
 */
interface AfrinaSdkClient {
    val appId: String
    val tenantNamespace: String
    val sdkVersion: String
    val compatibilityReport: SdkCompatibilityReport
    val grantedRoles: Set<CoreRolePermission>

    fun inspectCapabilities(): List<CoreCapabilityAuditItem>
    fun providerStatuses(): List<CoreProviderQuotaStatus>
    suspend fun refreshProviderHealth(): SdkResult<List<ProviderHealthReport>>

    suspend fun selectPersona(persona: CorePersonaRole): SdkResult<CorePersonaRole>
    fun activePersona(): CorePersonaRole

    suspend fun askAssistant(
        actor: CoreActorPrincipal,
        title: String,
        prompt: String,
        persona: CorePersonaRole = activePersona(),
        projectId: String? = null,
        sessionId: String? = null,
        complexity: CoreTaskComplexity = CoreTaskComplexity.STANDARD,
        requiresCoding: Boolean = false,
        requiredModalities: Set<CoreAiModality> = setOf(CoreAiModality.TEXT),
        dataClassification: CoreDataClassification = CoreDataClassification.PROJECT_CODE,
        explicitSensitiveDataAuthorized: Boolean = false,
        preferredProviderIds: List<String> = emptyList(),
        preferredModelId: String? = null,
        executionPolicy: CoreExecutionPolicy = CoreExecutionPolicy(),
    ): SdkResult<SdkAiReply>

    fun streamAssistant(
        actor: CoreActorPrincipal,
        title: String,
        prompt: String,
        persona: CorePersonaRole = activePersona(),
        complexity: CoreTaskComplexity = CoreTaskComplexity.STANDARD,
        dataClassification: CoreDataClassification = CoreDataClassification.PROJECT_CODE,
        preferredProviderIds: List<String> = emptyList(),
    ): Flow<CoreRouterStreamEvent>

    suspend fun delegateBetweenPersonas(
        actor: CoreActorPrincipal,
        request: CorePersonaDelegationRequest,
    ): SdkResult<CorePersonaDelegationOutcome>

    suspend fun analyzeAffectiveTone(
        actor: CoreActorPrincipal,
        text: String,
        persona: CorePersonaRole = activePersona(),
    ): SdkResult<CoreConversationalToneGuidance>

    suspend fun recordMemory(
        actor: CoreActorPrincipal,
        summary: String,
        layer: CoreMemoryLayer = CoreMemoryLayer.MEDIUM_TERM_EPISODIC_PROJECT,
        sourcePersona: CorePersonaRole = activePersona(),
        projectId: String? = null,
        sessionId: String? = null,
        preferenceKey: String? = null,
        dataClassification: CoreDataClassification = CoreDataClassification.PROJECT_CODE,
        summaryTitle: String? = null,
    ): SdkResult<CoreMemoryEntry>

    suspend fun searchMemories(
        actor: CoreActorPrincipal,
        queryText: String,
        userId: String = actor.actorId,
        projectId: String? = null,
        sessionId: String? = null,
        layer: CoreMemoryLayer? = null,
        maxResults: Int = 15,
    ): SdkResult<CoreMemorySearchResult>

    suspend fun buildMemoryContextWindow(
        actor: CoreActorPrincipal,
        queryText: String = "",
        userId: String = actor.actorId,
        projectId: String? = null,
        sessionId: String? = null,
        maxTokenBudget: Int = 1024,
        compactOverflowShortTerm: Boolean = false,
    ): SdkResult<CoreContextWindowResult>

    suspend fun deleteMemory(
        actor: CoreActorPrincipal,
        memoryId: String,
        userId: String = actor.actorId,
    ): SdkResult<Boolean>

    suspend fun executeAgentTask(
        actor: CoreActorPrincipal,
        role: CoreAgentRole,
        title: String,
        prompt: String,
        projectId: String = appId,
        requestedTool: String? = null,
        humanApprovalToken: String? = null,
    ): SdkResult<CoreAgentExecutionRecord>

    suspend fun planAgentTask(
        actor: CoreActorPrincipal,
        primaryRole: CoreAgentRole,
        goalTitle: String,
        goalPrompt: String,
        projectId: String = appId,
    ): SdkResult<CoreAgentPlan>

    suspend fun handoffAgentTask(
        actor: CoreActorPrincipal,
        handoff: CoreAgentHandoffRequest,
    ): SdkResult<CoreAgentHandoffRecord>

    suspend fun executeWorkflow(
        actor: CoreActorPrincipal,
        workflow: WorkflowDefinition,
        approvedStepIds: Set<String> = emptySet(),
    ): SdkResult<WorkflowRunRecord>

    suspend fun scheduleWorkflow(
        actor: CoreActorPrincipal,
        workflow: WorkflowDefinition,
        kind: WorkflowScheduleKind,
        initialDelayMs: Long,
        intervalMs: Long? = null,
    ): SdkResult<WorkflowScheduleRecord>

    suspend fun cancelWorkflow(actor: CoreActorPrincipal, runId: String): SdkResult<WorkflowRunRecord>

    @Suppress("DEPRECATION")
    suspend fun executeLegacyPrompt(
        actor: CoreActorPrincipal,
        legacy: AfrinaLegacyPromptRequest,
    ): SdkResult<SdkAiReply>

    suspend fun generateImage(
        actor: CoreActorPrincipal,
        request: com.afrina.core.multimodal.image.ImageGenerationRequest,
    ): SdkResult<com.afrina.core.multimodal.image.ImageGenerationResult> = SdkResult.Failure(
        "sdk-err",
        AfrinaCoreError.InternalFailure(causeType = "NOT_IMPLEMENTED", messageEn = "Image generation not attached.", messageFa = "تولید تصویر متصل نشده است.")
    )

    suspend fun editImage(
        actor: CoreActorPrincipal,
        request: com.afrina.core.multimodal.image.ImageEditingRequest,
    ): SdkResult<com.afrina.core.multimodal.image.ImageGenerationResult> = SdkResult.Failure(
        "sdk-err",
        AfrinaCoreError.InternalFailure(causeType = "NOT_IMPLEMENTED", messageEn = "Image editing not attached.", messageFa = "ویرایش تصویر متصل نشده است.")
    )

    suspend fun understandImage(
        actor: CoreActorPrincipal,
        request: com.afrina.core.multimodal.image.ImageUnderstandingRequest,
    ): SdkResult<com.afrina.core.multimodal.image.ImageGenerationResult> = SdkResult.Failure(
        "sdk-err",
        AfrinaCoreError.InternalFailure(causeType = "NOT_IMPLEMENTED", messageEn = "Image understanding not attached.", messageFa = "درک تصویر متصل نشده است.")
    )

    suspend fun createCreativeProject(
        actor: CoreActorPrincipal,
        request: com.afrina.core.multimodal.screenplay.CreativeProjectCreationRequest,
    ): SdkResult<com.afrina.core.multimodal.screenplay.CreativeProject> = SdkResult.Failure(
        "sdk-err",
        AfrinaCoreError.InternalFailure(causeType = "NOT_IMPLEMENTED", messageEn = "Creative pre-production engine not attached.", messageFa = "موتور پیش‌تولید خلاق متصل نشده است.")
    )

    suspend fun generateVideo(
        actor: CoreActorPrincipal,
        request: com.afrina.core.multimodal.video.VideoGenerationRequest,
    ): SdkResult<com.afrina.core.multimodal.video.VideoGenerationResult> = SdkResult.Failure(
        "sdk-err",
        AfrinaCoreError.InternalFailure(causeType = "NOT_IMPLEMENTED", messageEn = "Video generation not attached.", messageFa = "تولید ویدیو متصل نشده است.")
    )

    suspend fun getVideoJobStatus(
        actor: CoreActorPrincipal,
        jobId: String,
    ): SdkResult<com.afrina.core.multimodal.video.VideoGenerationResult> = SdkResult.Failure(
        "sdk-err",
        AfrinaCoreError.InternalFailure(causeType = "NOT_IMPLEMENTED", messageEn = "Video job status not attached.", messageFa = "وضعیت کار ویدیو متصل نشده است.")
    )

    suspend fun listVideoProviderCapabilities(): List<com.afrina.core.multimodal.video.VideoProviderCapabilities> = emptyList()

    suspend fun createTimeline(
        actor: CoreActorPrincipal,
        projectId: String,
        clips: List<com.afrina.core.multimodal.composition.TimelineClip>,
    ): SdkResult<com.afrina.core.multimodal.composition.VideoTimeline> = SdkResult.Failure(
        "sdk-err",
        AfrinaCoreError.InternalFailure(causeType = "NOT_IMPLEMENTED", messageEn = "Media composition not attached.", messageFa = "ترکیب رسانه متصل نشده است.")
    )

    suspend fun addAudioTrack(
        actor: CoreActorPrincipal,
        timelineId: String,
        audioUri: String,
        startMs: Long,
        volume: Float,
    ): SdkResult<com.afrina.core.multimodal.composition.VideoTimeline> = SdkResult.Failure(
        "sdk-err",
        AfrinaCoreError.InternalFailure(causeType = "NOT_IMPLEMENTED", messageEn = "Media composition not attached.", messageFa = "ترکیب رسانه متصل نشده است.")
    )

    suspend fun exportComposition(
        actor: CoreActorPrincipal,
        timelineId: String,
        profile: com.afrina.core.multimodal.composition.MediaExportProfile,
    ): SdkResult<com.afrina.core.multimodal.composition.CompositionJob> = SdkResult.Failure(
        "sdk-err",
        AfrinaCoreError.InternalFailure(causeType = "NOT_IMPLEMENTED", messageEn = "Media export not attached.", messageFa = "خروجی رسانه متصل نشده است.")
    )

    suspend fun initializeProductionProject(
        actor: CoreActorPrincipal,
        creativeProjectId: String,
        creativeProjectTitle: String,
    ): SdkResult<com.afrina.core.multimodal.director.ProductionProject> = SdkResult.Failure(
        "sdk-err",
        AfrinaCoreError.InternalFailure(causeType = "NOT_IMPLEMENTED", messageEn = "Director orchestrator not attached.", messageFa = "موتور کارگردان متصل نشده است.")
    )

    suspend fun executeNextProductionStep(
        actor: CoreActorPrincipal,
        projectId: String,
    ): SdkResult<com.afrina.core.multimodal.director.ProductionProject> = SdkResult.Failure(
        "sdk-err",
        AfrinaCoreError.InternalFailure(causeType = "NOT_IMPLEMENTED", messageEn = "Director orchestrator not attached.", messageFa = "موتور کارگردان متصل نشده است.")
    )

    suspend fun submitFirstPartyInference(
        apiKey: String,
        serviceKind: String,
        modelId: String,
        prompt: String,
    ): SdkResult<com.afrina.core.platform.InferenceJob> = SdkResult.Failure(
        "sdk-err",
        AfrinaCoreError.InternalFailure(causeType = "NOT_IMPLEMENTED", messageEn = "Platform gateway not attached.", messageFa = "درگاه پلتفرم متصل نشده است.")
    )

    suspend fun generateTalkingAvatar(
        actor: CoreActorPrincipal,
        request: com.afrina.core.multimodal.avatar.TalkingAvatarRequest,
    ): SdkResult<com.afrina.core.multimodal.avatar.TalkingAvatarResult> = SdkResult.Failure(
        "sdk-err",
        AfrinaCoreError.InternalFailure(causeType = "NOT_IMPLEMENTED", messageEn = "Avatar lip-sync engine not attached.", messageFa = "موتور آواتار متصل نشده است.")
    )

    suspend fun registerWebhook(
        customerId: String,
        targetUrl: String,
        secretKey: String,
        events: Set<com.afrina.core.platform.webhook.WebhookEventType>,
    ): SdkResult<com.afrina.core.platform.webhook.WebhookSubscription> = SdkResult.Failure(
        "sdk-err",
        AfrinaCoreError.InternalFailure(causeType = "NOT_IMPLEMENTED", messageEn = "Webhook manager not attached.", messageFa = "مدیر وب‌هوک متصل نشده است.")
    )

    fun buildIndustryPresetPrompt(
        presetType: com.afrina.core.multimodal.brand.IndustryPresetType,
        userIdea: String,
        brandName: String? = null,
    ): String = userIdea
}

class ScopedAfrinaSdkClient internal constructor(
    private val kernel: AfrinaCoreKernel,
    private val config: AfrinaSdkAppConfig,
    override val compatibilityReport: SdkCompatibilityReport,
    override val grantedRoles: Set<CoreRolePermission>,
) : AfrinaSdkClient {
    override val appId: String = config.appId
    override val tenantNamespace: String = config.tenantNamespace
    override val sdkVersion: String = AfrinaSdkVersion.SDK_VERSION

    override fun inspectCapabilities(): List<CoreCapabilityAuditItem> = kernel.inspectReadiness()

    override fun providerStatuses(): List<CoreProviderQuotaStatus> = kernel.aiRouter.providerStatuses()

    override suspend fun refreshProviderHealth(): SdkResult<List<ProviderHealthReport>> {
        val reqId = nextRequestId()
        return SdkResult.Success(reqId, kernel.providerRegistry.refreshHealthChecks(), isSimulated = false)
    }

    override suspend fun selectPersona(persona: CorePersonaRole): SdkResult<CorePersonaRole> {
        val reqId = nextRequestId()
        if (persona !in config.personaPolicy.allowedPersonas) {
            return SdkResult.Failure(
                reqId,
                AfrinaCoreError.SecurityDenied(
                    messageEn = "Persona '${persona.name}' is blocked by policy for app '$appId'.",
                    messageFa = "شخصیت '${persona.name}' توسط سیاست اپلیکیشن '$appId' مسدود شده است.",
                ),
            )
        }
        return kernel.personaOrchestrator.selectPersona(tenantNamespace, appId, persona).fold(
            onSuccess = { SdkResult.Success(reqId, it) },
            onFailure = {
                SdkResult.Failure(
                    reqId,
                    AfrinaCoreError.SecurityDenied(
                        messageEn = it.message ?: "Persona selection denied.",
                        messageFa = it.message ?: "انتخاب شخصیت رد شد.",
                    ),
                )
            },
        )
    }

    override fun activePersona(): CorePersonaRole =
        kernel.personaOrchestrator.activePersona(tenantNamespace, appId)

    override suspend fun askAssistant(
        actor: CoreActorPrincipal,
        title: String,
        prompt: String,
        persona: CorePersonaRole,
        projectId: String?,
        sessionId: String?,
        complexity: CoreTaskComplexity,
        requiresCoding: Boolean,
        requiredModalities: Set<CoreAiModality>,
        dataClassification: CoreDataClassification,
        explicitSensitiveDataAuthorized: Boolean,
        preferredProviderIds: List<String>,
        preferredModelId: String?,
        executionPolicy: CoreExecutionPolicy,
    ): SdkResult<SdkAiReply> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.WORKSPACE_QUERY)?.let {
            return SdkResult.Failure(reqId, it)
        }
        if (title.isBlank() || prompt.isBlank()) {
            return SdkResult.Failure(
                reqId,
                AfrinaCoreError.ValidationFailed(
                    fieldName = "prompt",
                    messageEn = "Title and prompt cannot be blank.",
                    messageFa = "عنوان و متن درخواست نمی‌تواند خالی باشد.",
                ),
            )
        }
        if (dataClassification.isSensitiveOwnerData &&
            !config.personaPolicy.maxDataClassification.isSensitiveOwnerData &&
            !actor.isFounderOwner
        ) {
            return SdkResult.Failure(
                reqId,
                AfrinaCoreError.SecurityDenied(
                    messageEn = "App '$appId' policy prohibits sensitive classification '${dataClassification.name}'.",
                    messageFa = "سیاست اپلیکیشن '$appId' دسترسی به سطح داده حساس را مسدود می‌کند.",
                ),
            )
        }
        if (!kernel.personaOrchestrator.isPersonaAvailableForApp(appId, persona)) {
            return SdkResult.Failure(
                reqId,
                AfrinaCoreError.SecurityDenied(
                    messageEn = "Persona '${persona.name}' is not allowed for app '$appId'.",
                    messageFa = "شخصیت '${persona.name}' برای اپلیکیشن '$appId' مجاز نیست.",
                ),
            )
        }

        val toneGuidance = kernel.affectiveRegulator.analyzeTextAndBuildGuidance(
            text = prompt,
            appId = appId,
            persona = persona,
            tenantNamespace = tenantNamespace,
        )

        val effectiveProviders = preferredProviderIds.ifEmpty { config.preferredProviderIds }
        val response = kernel.execute(
            AfrinaCoreRequest.PersonaInteract(
                context = buildContext(actor, reqId, projectId),
                interaction = CorePersonaInteractionRequest(
                    tenantNamespace = tenantNamespace,
                    persona = persona,
                    taskTitle = title,
                    prompt = prompt,
                    projectId = projectId,
                    complexity = complexity,
                    requiresCoding = requiresCoding,
                    requiredModalities = requiredModalities,
                    dataClassification = dataClassification,
                    explicitSensitiveDataAuthorized = explicitSensitiveDataAuthorized,
                    allowLocalOpenWeight = true,
                    useGuardianDigitalTwinIdentity = false,
                    appId = appId,
                    sessionId = sessionId,
                    preferredProviderIds = effectiveProviders,
                ),
            )
        )

        return mapOutcomeResponse(reqId, response) { payload ->
            val outcome = (payload as AfrinaCoreResultPayload.AiRouteResult).outcome as CoreAiRouteOutcome.Success
            SdkAiReply(
                providerId = outcome.providerId,
                modelId = outcome.modelId,
                persona = outcome.persona,
                textEn = outcome.outputEn,
                textFa = outcome.outputFa,
                fallbackTriggered = outcome.fallbackTriggered,
                fallbackFromProviderId = outcome.fallbackFromProviderId,
                isSimulatedExecution = outcome.isSimulatedExecution,
                toneGuidance = toneGuidance,
            )
        }
    }

    override fun streamAssistant(
        actor: CoreActorPrincipal,
        title: String,
        prompt: String,
        persona: CorePersonaRole,
        complexity: CoreTaskComplexity,
        dataClassification: CoreDataClassification,
        preferredProviderIds: List<String>,
    ): Flow<CoreRouterStreamEvent> {
        val blocked = verifyPermission(actor, CoreRolePermission.WORKSPACE_QUERY)
            ?: if (!kernel.personaOrchestrator.isPersonaAvailableForApp(appId, persona)) {
                AfrinaCoreError.SecurityDenied(
                    messageEn = "Persona '${persona.name}' unavailable for '$appId'.",
                    messageFa = "شخصیت '${persona.name}' برای '$appId' در دسترس نیست.",
                )
            } else null
        if (blocked != null) {
            return kotlinx.coroutines.flow.flowOf(
                CoreRouterStreamEvent.Completed(
                    CoreAiRouteOutcome.PausedQuotaOrProviderUnavailable(
                        messageEn = blocked.messageEn,
                        messageFa = blocked.messageFa,
                        attemptedProviders = emptyList(),
                    )
                )
            )
        }
        return kernel.aiRouter.streamAndExecute(
            CoreTaskRoutingRequest(
                persona = persona,
                taskTitle = "[$appId] $title",
                prompt = prompt,
                complexity = complexity,
                dataClassification = dataClassification,
                preferredProviderIds = preferredProviderIds.ifEmpty { config.preferredProviderIds },
            )
        )
    }

    override suspend fun delegateBetweenPersonas(
        actor: CoreActorPrincipal,
        request: CorePersonaDelegationRequest,
    ): SdkResult<CorePersonaDelegationOutcome> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.WORKSPACE_QUERY)?.let { return SdkResult.Failure(reqId, it) }
        if (!kernel.personaOrchestrator.isPersonaAvailableForApp(appId, request.toPersona)) {
            return SdkResult.Failure(
                reqId,
                AfrinaCoreError.SecurityDenied(
                    messageEn = "Target persona '${request.toPersona.name}' is restricted for app '$appId'.",
                    messageFa = "شخصیت مقصد '${request.toPersona.name}' برای '$appId' مجاز نیست.",
                ),
            )
        }
        val res = kernel.execute(AfrinaCoreRequest.PersonaDelegate(buildContext(actor, reqId, request.targetProjectId), request))
        return mapOutcomeResponse(reqId, res) { (it as AfrinaCoreResultPayload.DelegationResult).outcome }
    }

    override suspend fun analyzeAffectiveTone(
        actor: CoreActorPrincipal,
        text: String,
        persona: CorePersonaRole,
    ): SdkResult<CoreConversationalToneGuidance> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.WORKSPACE_QUERY)?.let { return SdkResult.Failure(reqId, it) }
        val res = kernel.execute(
            AfrinaCoreRequest.AnalyzeAffectiveContext(
                context = buildContext(actor, reqId, null),
                text = text,
                appId = appId,
                persona = persona,
            )
        )
        return mapOutcomeResponse(reqId, res) { (it as AfrinaCoreResultPayload.AffectiveGuidanceResult).guidance }
    }

    override suspend fun recordMemory(
        actor: CoreActorPrincipal,
        summary: String,
        layer: CoreMemoryLayer,
        sourcePersona: CorePersonaRole,
        projectId: String?,
        sessionId: String?,
        preferenceKey: String?,
        dataClassification: CoreDataClassification,
        summaryTitle: String?,
    ): SdkResult<CoreMemoryEntry> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.MEMORY_WRITE)?.let { return SdkResult.Failure(reqId, it) }
        if (summary.isBlank()) {
            return SdkResult.Failure(
                reqId,
                AfrinaCoreError.ValidationFailed(
                    fieldName = "summary",
                    messageEn = "Memory summary cannot be blank.",
                    messageFa = "متن حافظه نمی‌تواند خالی باشد.",
                ),
            )
        }
        if (dataClassification.isSensitiveOwnerData && !actor.isFounderOwner) {
            return SdkResult.Failure(
                reqId,
                AfrinaCoreError.SecurityDenied(
                    messageEn = "External app '$appId' cannot store OWNER_PRIVATE/DIGITAL_TWIN_SENSITIVE entries.",
                    messageFa = "اپلیکیشن خارجی '$appId' مجاز به ذخیره داده‌های حساس مالک نیست.",
                ),
            )
        }
        val entry = kernel.memoryStore.recordMemory(
            tenantNamespace = tenantNamespace,
            layer = layer,
            contentSummary = CoreAuditRedactor.redactSecrets(summary),
            sourcePersona = sourcePersona,
            sourceKind = com.afrina.core.memory.CoreMemorySourceKind.INTERACTION,
            sourceReferenceId = reqId,
            dataClassification = dataClassification,
            projectId = projectId ?: appId,
            preferenceKey = preferenceKey,
            ownerDirect = actor.isFounderOwner,
            appId = appId,
            userId = actor.actorId,
            sessionId = sessionId,
            summaryTitle = summaryTitle,
        )
        return SdkResult.Success(reqId, entry)
    }

    override suspend fun searchMemories(
        actor: CoreActorPrincipal,
        queryText: String,
        userId: String,
        projectId: String?,
        sessionId: String?,
        layer: CoreMemoryLayer?,
        maxResults: Int,
    ): SdkResult<CoreMemorySearchResult> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.MEMORY_READ)?.let { return SdkResult.Failure(reqId, it) }
        val res = kernel.execute(
            AfrinaCoreRequest.SearchMemory(
                context = buildContext(actor, reqId, projectId),
                query = CoreMemorySearchQuery(
                    accessContext = CoreMemoryAccessContext(actor = actor, appId = appId, userId = userId, allowSensitiveOwnerData = actor.isFounderOwner),
                    queryText = queryText,
                    layer = layer,
                    projectId = projectId,
                    sessionId = sessionId,
                    maxResults = maxResults,
                    targetTenantNamespace = tenantNamespace,
                    targetAppId = appId,
                    targetUserId = userId,
                ),
            )
        )
        return mapOutcomeResponse(reqId, res) { (it as AfrinaCoreResultPayload.MemorySearchPayload).result }
    }

    override suspend fun buildMemoryContextWindow(
        actor: CoreActorPrincipal,
        queryText: String,
        userId: String,
        projectId: String?,
        sessionId: String?,
        maxTokenBudget: Int,
        compactOverflowShortTerm: Boolean,
    ): SdkResult<CoreContextWindowResult> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.MEMORY_READ)?.let { return SdkResult.Failure(reqId, it) }
        val res = kernel.execute(
            AfrinaCoreRequest.BuildMemoryContextWindow(
                context = buildContext(actor, reqId, projectId),
                request = CoreContextWindowRequest(
                    accessContext = CoreMemoryAccessContext(actor = actor, appId = appId, userId = userId, allowSensitiveOwnerData = actor.isFounderOwner),
                    queryText = queryText,
                    projectId = projectId,
                    sessionId = sessionId,
                    maxTokenBudget = maxTokenBudget,
                    compactOverflowShortTerm = compactOverflowShortTerm,
                ),
            )
        )
        return mapOutcomeResponse(reqId, res) { (it as AfrinaCoreResultPayload.MemoryContextWindowPayload).result }
    }

    override suspend fun deleteMemory(
        actor: CoreActorPrincipal,
        memoryId: String,
        userId: String,
    ): SdkResult<Boolean> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.MEMORY_WRITE)?.let { return SdkResult.Failure(reqId, it) }
        val res = kernel.memoryStore.deleteMemoryScoped(
            CoreMemoryAccessContext(actor = actor, appId = appId, userId = userId, allowSensitiveOwnerData = actor.isFounderOwner),
            memoryId,
        )
        return res.fold(
            onSuccess = { SdkResult.Success(reqId, it) },
            onFailure = {
                SdkResult.Failure(
                    reqId,
                    AfrinaCoreError.SecurityDenied(
                        messageEn = it.message ?: "Delete denied.",
                        messageFa = it.message ?: "حذف حافظه مجاز نیست.",
                    ),
                )
            },
        )
    }

    override suspend fun executeAgentTask(
        actor: CoreActorPrincipal,
        role: CoreAgentRole,
        title: String,
        prompt: String,
        projectId: String,
        requestedTool: String?,
        humanApprovalToken: String?,
    ): SdkResult<CoreAgentExecutionRecord> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.AGENT_EXECUTE)?.let { return SdkResult.Failure(reqId, it) }
        val res = kernel.execute(
            AfrinaCoreRequest.ExecuteAgentTask(
                context = buildContext(actor, reqId, projectId),
                task = CoreAgentTaskRequest(
                    actor = actor,
                    projectId = projectId,
                    role = role,
                    taskTitle = title,
                    prompt = prompt,
                    requestedTool = requestedTool,
                    humanApprovalToken = humanApprovalToken,
                ),
            )
        )
        return mapOutcomeResponse(reqId, res) { (it as AfrinaCoreResultPayload.AgentExecutionResult).record }
    }

    override suspend fun planAgentTask(
        actor: CoreActorPrincipal,
        primaryRole: CoreAgentRole,
        goalTitle: String,
        goalPrompt: String,
        projectId: String,
    ): SdkResult<CoreAgentPlan> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.AGENT_EXECUTE)?.let { return SdkResult.Failure(reqId, it) }
        val res = kernel.execute(
            AfrinaCoreRequest.PlanAgentTask(
                context = buildContext(actor, reqId, projectId),
                projectId = projectId,
                primaryRole = primaryRole,
                goalTitle = goalTitle,
                goalPrompt = goalPrompt,
            )
        )
        return mapOutcomeResponse(reqId, res) { (it as AfrinaCoreResultPayload.AgentPlanResult).plan }
    }

    override suspend fun handoffAgentTask(
        actor: CoreActorPrincipal,
        handoff: CoreAgentHandoffRequest,
    ): SdkResult<CoreAgentHandoffRecord> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.AGENT_EXECUTE)?.let { return SdkResult.Failure(reqId, it) }
        val res = kernel.execute(
            AfrinaCoreRequest.HandoffAgentTask(
                context = buildContext(actor, reqId, handoff.projectId),
                handoff = handoff.copy(actor = actor),
            )
        )
        return mapOutcomeResponse(reqId, res) { (it as AfrinaCoreResultPayload.AgentHandoffResult).handoff }
    }

    override suspend fun executeWorkflow(
        actor: CoreActorPrincipal,
        workflow: WorkflowDefinition,
        approvedStepIds: Set<String>,
    ): SdkResult<WorkflowRunRecord> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.WORKFLOW_EXECUTE)?.let { return SdkResult.Failure(reqId, it) }
        val scopedWorkflow = workflow.copy(appId = appId)
        val res = kernel.execute(
            AfrinaCoreRequest.ExecuteWorkflow(
                context = buildContext(actor, reqId, scopedWorkflow.projectId),
                workflow = scopedWorkflow,
                approvedStepIds = approvedStepIds,
            )
        )
        return mapOutcomeResponse(reqId, res) { (it as AfrinaCoreResultPayload.WorkflowResult).run }
    }

    override suspend fun scheduleWorkflow(
        actor: CoreActorPrincipal,
        workflow: WorkflowDefinition,
        kind: WorkflowScheduleKind,
        initialDelayMs: Long,
        intervalMs: Long?,
    ): SdkResult<WorkflowScheduleRecord> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.WORKFLOW_SCHEDULE)?.let { return SdkResult.Failure(reqId, it) }
        val scopedWorkflow = workflow.copy(appId = appId)
        val res = kernel.execute(
            AfrinaCoreRequest.ScheduleWorkflow(
                context = buildContext(actor, reqId, scopedWorkflow.projectId),
                scheduleRequest = CoreWorkflowScheduleRequest(
                    appId = appId,
                    definition = scopedWorkflow,
                    actor = actor,
                    kind = kind,
                    initialDelayMs = initialDelayMs,
                    intervalMs = intervalMs,
                ),
            )
        )
        return mapOutcomeResponse(reqId, res) { (it as AfrinaCoreResultPayload.WorkflowScheduleResult).record }
    }

    override suspend fun cancelWorkflow(
        actor: CoreActorPrincipal,
        runId: String,
    ): SdkResult<WorkflowRunRecord> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.WORKFLOW_EXECUTE)?.let { return SdkResult.Failure(reqId, it) }
        val res = kernel.execute(AfrinaCoreRequest.CancelWorkflow(buildContext(actor, reqId, null), runId))
        return mapOutcomeResponse(reqId, res) { (it as AfrinaCoreResultPayload.WorkflowResult).run }
    }

    @Suppress("DEPRECATION")
    override suspend fun executeLegacyPrompt(
        actor: CoreActorPrincipal,
        legacy: AfrinaLegacyPromptRequest,
    ): SdkResult<SdkAiReply> {
        val persona = runCatching { CorePersonaRole.valueOf(legacy.personaName) }
            .getOrDefault(CorePersonaRole.COMPANION_EMPATHY)
        return askAssistant(
            actor = actor,
            title = legacy.title,
            prompt = legacy.message,
            persona = persona,
            projectId = legacy.tenantId,
            dataClassification = if (legacy.sensitiveOwnerData) {
                CoreDataClassification.OWNER_PRIVATE
            } else {
                CoreDataClassification.PROJECT_CODE
            },
            explicitSensitiveDataAuthorized = legacy.sensitiveOwnerData && actor.isFounderOwner,
        )
    }

    override suspend fun generateImage(
        actor: CoreActorPrincipal,
        request: com.afrina.core.multimodal.image.ImageGenerationRequest,
    ): SdkResult<com.afrina.core.multimodal.image.ImageGenerationResult> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.AGENT_EXECUTE)?.let { return SdkResult.Failure(reqId, it) }
        val engine = kernel.multimodalEngine ?: return SdkResult.Failure(
            reqId,
            AfrinaCoreError.InternalFailure(causeType = "MULTIMODAL_UNAVAILABLE", messageEn = "Multimodal engine not attached.", messageFa = "موتور چندرسانه‌ای متصل نشده است.")
        )
        val jobMgr = com.afrina.core.multimodal.image.DefaultImageGenerationJobManager(engine)
        val res = jobMgr.submitGeneration(request.copy(tenantNamespace = tenantNamespace, appId = appId))
        return SdkResult.Success(reqId, res)
    }

    override suspend fun editImage(
        actor: CoreActorPrincipal,
        request: com.afrina.core.multimodal.image.ImageEditingRequest,
    ): SdkResult<com.afrina.core.multimodal.image.ImageGenerationResult> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.AGENT_EXECUTE)?.let { return SdkResult.Failure(reqId, it) }
        val engine = kernel.multimodalEngine ?: return SdkResult.Failure(
            reqId,
            AfrinaCoreError.InternalFailure(causeType = "MULTIMODAL_UNAVAILABLE", messageEn = "Multimodal engine not attached.", messageFa = "موتور چندرسانه‌ای متصل نشده است.")
        )
        val jobMgr = com.afrina.core.multimodal.image.DefaultImageGenerationJobManager(engine)
        val res = jobMgr.submitEditing(request.copy(tenantNamespace = tenantNamespace, appId = appId))
        return SdkResult.Success(reqId, res)
    }

    override suspend fun understandImage(
        actor: CoreActorPrincipal,
        request: com.afrina.core.multimodal.image.ImageUnderstandingRequest,
    ): SdkResult<com.afrina.core.multimodal.image.ImageGenerationResult> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.WORKSPACE_QUERY)?.let { return SdkResult.Failure(reqId, it) }
        val engine = kernel.multimodalEngine ?: return SdkResult.Failure(
            reqId,
            AfrinaCoreError.InternalFailure(causeType = "MULTIMODAL_UNAVAILABLE", messageEn = "Multimodal engine not attached.", messageFa = "موتور چندرسانه‌ای متصل نشده است.")
        )
        val jobMgr = com.afrina.core.multimodal.image.DefaultImageGenerationJobManager(engine)
        val res = jobMgr.submitUnderstanding(request.copy(tenantNamespace = tenantNamespace, appId = appId))
        return SdkResult.Success(reqId, res)
    }

    override suspend fun createCreativeProject(
        actor: CoreActorPrincipal,
        request: com.afrina.core.multimodal.screenplay.CreativeProjectCreationRequest,
    ): SdkResult<com.afrina.core.multimodal.screenplay.CreativeProject> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.AGENT_EXECUTE)?.let { return SdkResult.Failure(reqId, it) }
        val preProd = kernel.creativePreProductionEngine ?: return SdkResult.Failure(
            reqId,
            AfrinaCoreError.InternalFailure(causeType = "PREPROD_UNAVAILABLE", messageEn = "Creative pre-production engine not attached.", messageFa = "موتور پیش‌تولید خلاق متصل نشده است.")
        )
        val res = preProd.createProjectFromIdea(request.copy(tenantNamespace = tenantNamespace, appId = appId))
        return res.fold(
            onSuccess = { SdkResult.Success(reqId, it) },
            onFailure = { SdkResult.Failure(reqId, AfrinaCoreError.InternalFailure(causeType = "PREPROD_ERROR", messageEn = it.message ?: "Failed", messageFa = "خطا در پیش‌تولید.")) }
        )
    }

    override suspend fun generateVideo(
        actor: CoreActorPrincipal,
        request: com.afrina.core.multimodal.video.VideoGenerationRequest,
    ): SdkResult<com.afrina.core.multimodal.video.VideoGenerationResult> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.AGENT_EXECUTE)?.let { return SdkResult.Failure(reqId, it) }
        val orch = kernel.videoGenerationOrchestrator ?: return SdkResult.Failure(
            reqId,
            AfrinaCoreError.InternalFailure(causeType = "VIDEO_UNAVAILABLE", messageEn = "Video generation orchestrator not attached.", messageFa = "موتور تولید ویدیو متصل نشده است.")
        )
        val res = orch.generateVideo(actor, request.copy(tenantNamespace = tenantNamespace, appId = appId))
        return res.fold(
            onSuccess = { SdkResult.Success(reqId, it) },
            onFailure = { SdkResult.Failure(reqId, AfrinaCoreError.InternalFailure(causeType = "VIDEO_ERROR", messageEn = it.message ?: "Failed", messageFa = "خطا در تولید ویدیو.")) }
        )
    }

    override suspend fun getVideoJobStatus(
        actor: CoreActorPrincipal,
        jobId: String,
    ): SdkResult<com.afrina.core.multimodal.video.VideoGenerationResult> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.WORKSPACE_QUERY)?.let { return SdkResult.Failure(reqId, it) }
        val orch = kernel.videoGenerationOrchestrator ?: return SdkResult.Failure(
            reqId,
            AfrinaCoreError.InternalFailure(causeType = "VIDEO_UNAVAILABLE", messageEn = "Video generation orchestrator not attached.", messageFa = "موتور تولید ویدیو متصل نشده است.")
        )
        val res = orch.getJobStatus(actor, jobId)
        return res.fold(
            onSuccess = { SdkResult.Success(reqId, it) },
            onFailure = { SdkResult.Failure(reqId, AfrinaCoreError.InternalFailure(causeType = "VIDEO_ERROR", messageEn = it.message ?: "Failed", messageFa = "خطا در بررسی وضعیت ویدیو.")) }
        )
    }

    override suspend fun listVideoProviderCapabilities(): List<com.afrina.core.multimodal.video.VideoProviderCapabilities> {
        return kernel.videoGenerationOrchestrator?.listProviderCapabilities() ?: emptyList()
    }

    override suspend fun createTimeline(
        actor: CoreActorPrincipal,
        projectId: String,
        clips: List<com.afrina.core.multimodal.composition.TimelineClip>,
    ): SdkResult<com.afrina.core.multimodal.composition.VideoTimeline> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.AGENT_EXECUTE)?.let { return SdkResult.Failure(reqId, it) }
        val comp = kernel.mediaCompositionEngine ?: return SdkResult.Failure(
            reqId,
            AfrinaCoreError.InternalFailure(causeType = "COMPOSITION_UNAVAILABLE", messageEn = "Media composition engine not attached.", messageFa = "موتور ترکیب رسانه متصل نشده است.")
        )
        val res = comp.createTimeline(actor, projectId, clips)
        return res.fold(
            onSuccess = { SdkResult.Success(reqId, it) },
            onFailure = { SdkResult.Failure(reqId, AfrinaCoreError.InternalFailure(causeType = "COMPOSITION_ERROR", messageEn = it.message ?: "Failed", messageFa = "خطا در ساخت جدول زمانی.")) }
        )
    }

    override suspend fun addAudioTrack(
        actor: CoreActorPrincipal,
        timelineId: String,
        audioUri: String,
        startMs: Long,
        volume: Float,
    ): SdkResult<com.afrina.core.multimodal.composition.VideoTimeline> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.AGENT_EXECUTE)?.let { return SdkResult.Failure(reqId, it) }
        val comp = kernel.mediaCompositionEngine ?: return SdkResult.Failure(
            reqId,
            AfrinaCoreError.InternalFailure(causeType = "COMPOSITION_UNAVAILABLE", messageEn = "Media composition engine not attached.", messageFa = "موتور ترکیب رسانه متصل نشده است.")
        )
        val res = comp.addAudioTrack(actor, timelineId, audioUri, startMs, volume)
        return res.fold(
            onSuccess = { SdkResult.Success(reqId, it) },
            onFailure = { SdkResult.Failure(reqId, AfrinaCoreError.InternalFailure(causeType = "COMPOSITION_ERROR", messageEn = it.message ?: "Failed", messageFa = "خطا در افزودن صوت.")) }
        )
    }

    override suspend fun exportComposition(
        actor: CoreActorPrincipal,
        timelineId: String,
        profile: com.afrina.core.multimodal.composition.MediaExportProfile,
    ): SdkResult<com.afrina.core.multimodal.composition.CompositionJob> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.AGENT_EXECUTE)?.let { return SdkResult.Failure(reqId, it) }
        val comp = kernel.mediaCompositionEngine ?: return SdkResult.Failure(
            reqId,
            AfrinaCoreError.InternalFailure(causeType = "COMPOSITION_UNAVAILABLE", messageEn = "Media composition engine not attached.", messageFa = "موتور ترکیب رسانه متصل نشده است.")
        )
        val res = comp.exportComposition(actor, timelineId, profile)
        return res.fold(
            onSuccess = { SdkResult.Success(reqId, it) },
            onFailure = { SdkResult.Failure(reqId, AfrinaCoreError.InternalFailure(causeType = "EXPORT_ERROR", messageEn = it.message ?: "Failed", messageFa = "خطا در خروجی رسانه.")) }
        )
    }

    override suspend fun initializeProductionProject(
        actor: CoreActorPrincipal,
        creativeProjectId: String,
        creativeProjectTitle: String,
    ): SdkResult<com.afrina.core.multimodal.director.ProductionProject> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.AGENT_EXECUTE)?.let { return SdkResult.Failure(reqId, it) }
        val director = kernel.aiDirectorOrchestrator ?: return SdkResult.Failure(
            reqId,
            AfrinaCoreError.InternalFailure(causeType = "DIRECTOR_UNAVAILABLE", messageEn = "Director orchestrator not attached.", messageFa = "موتور کارگردان متصل نشده است.")
        )
        val res = director.initializeProductionProject(actor, creativeProjectId, creativeProjectTitle)
        return res.fold(
            onSuccess = { SdkResult.Success(reqId, it) },
            onFailure = { SdkResult.Failure(reqId, AfrinaCoreError.InternalFailure(causeType = "DIRECTOR_ERROR", messageEn = it.message ?: "Failed", messageFa = "خطا در کارگردانی.")) }
        )
    }

    override suspend fun executeNextProductionStep(
        actor: CoreActorPrincipal,
        projectId: String,
    ): SdkResult<com.afrina.core.multimodal.director.ProductionProject> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.AGENT_EXECUTE)?.let { return SdkResult.Failure(reqId, it) }
        val director = kernel.aiDirectorOrchestrator ?: return SdkResult.Failure(
            reqId,
            AfrinaCoreError.InternalFailure(causeType = "DIRECTOR_UNAVAILABLE", messageEn = "Director orchestrator not attached.", messageFa = "موتور کارگردان متصل نشده است.")
        )
        val res = director.executeNextProductionStep(actor, projectId)
        return res.fold(
            onSuccess = { SdkResult.Success(reqId, it) },
            onFailure = { SdkResult.Failure(reqId, AfrinaCoreError.InternalFailure(causeType = "DIRECTOR_ERROR", messageEn = it.message ?: "Failed", messageFa = "خطا در اجرای مرحله کارگردانی.")) }
        )
    }

    override suspend fun submitFirstPartyInference(
        apiKey: String,
        serviceKind: String,
        modelId: String,
        prompt: String,
    ): SdkResult<com.afrina.core.platform.InferenceJob> {
        val reqId = nextRequestId()
        val gateway = kernel.platformGateway ?: return SdkResult.Failure(
            reqId,
            AfrinaCoreError.InternalFailure(causeType = "GATEWAY_UNAVAILABLE", messageEn = "Platform gateway not attached.", messageFa = "درگاه پلتفرم متصل نشده است.")
        )
        val res = gateway.handlePublicRequest(apiKey, serviceKind, modelId, prompt)
        return res.fold(
            onSuccess = { SdkResult.Success(reqId, it) },
            onFailure = { SdkResult.Failure(reqId, AfrinaCoreError.InternalFailure(causeType = "GATEWAY_ERROR", messageEn = it.message ?: "Failed", messageFa = "خطا در درگاه پلتفرم.")) }
        )
    }

    override suspend fun generateTalkingAvatar(
        actor: CoreActorPrincipal,
        request: com.afrina.core.multimodal.avatar.TalkingAvatarRequest,
    ): SdkResult<com.afrina.core.multimodal.avatar.TalkingAvatarResult> {
        val reqId = nextRequestId()
        verifyPermission(actor, CoreRolePermission.AGENT_EXECUTE)?.let { return SdkResult.Failure(reqId, it) }
        val avatar = kernel.avatarLipSyncEngine ?: return SdkResult.Failure(
            reqId,
            AfrinaCoreError.InternalFailure(causeType = "AVATAR_UNAVAILABLE", messageEn = "Avatar lip-sync engine not attached.", messageFa = "موتور آواتار متصل نشده است.")
        )
        val res = avatar.generateTalkingAvatar(actor, request.copy(tenantNamespace = tenantNamespace, appId = appId))
        return res.fold(
            onSuccess = { SdkResult.Success(reqId, it) },
            onFailure = { SdkResult.Failure(reqId, AfrinaCoreError.InternalFailure(causeType = "AVATAR_ERROR", messageEn = it.message ?: "Failed", messageFa = "خطا در تولید آواتار.")) }
        )
    }

    override suspend fun registerWebhook(
        customerId: String,
        targetUrl: String,
        secretKey: String,
        events: Set<com.afrina.core.platform.webhook.WebhookEventType>,
    ): SdkResult<com.afrina.core.platform.webhook.WebhookSubscription> {
        val reqId = nextRequestId()
        val wm = kernel.webhookManager ?: return SdkResult.Failure(
            reqId,
            AfrinaCoreError.InternalFailure(causeType = "WEBHOOK_UNAVAILABLE", messageEn = "Webhook manager not attached.", messageFa = "مدیر وب‌هوک متصل نشده است.")
        )
        val res = wm.registerWebhook(customerId, targetUrl, secretKey, events)
        return res.fold(
            onSuccess = { SdkResult.Success(reqId, it) },
            onFailure = { SdkResult.Failure(reqId, AfrinaCoreError.InternalFailure(causeType = "WEBHOOK_ERROR", messageEn = it.message ?: "Failed", messageFa = "خطا در ثبت وب‌هوک.")) }
        )
    }

    override fun buildIndustryPresetPrompt(
        presetType: com.afrina.core.multimodal.brand.IndustryPresetType,
        userIdea: String,
        brandName: String?,
    ): String {
        return kernel.industryPresetEngine?.buildStructuredPrompt(presetType, userIdea, brandName) ?: userIdea
    }

    private fun verifyPermission(
        actor: CoreActorPrincipal,
        permission: CoreRolePermission,
    ): AfrinaCoreError? {
        if (!actor.isFounderOwner && actor.tenantNamespace != tenantNamespace) {
            return AfrinaCoreError.SecurityDenied(
                messageEn = "SDK client '$appId' rejected cross-tenant actor '${actor.tenantNamespace}'.",
                messageFa = "کلاینت SDK «$appId» دسترسی بین‌مستاجری را رد کرد.",
            )
        }
        val decision = kernel.securityPolicyEngine.authorizeRolePermission(
            actor = actor,
            permission = permission,
            targetTenantNamespace = tenantNamespace,
            appId = appId,
        )
        return if (decision is CoreSecurityDecision.Denied) {
            AfrinaCoreError.SecurityDenied(messageEn = decision.reasonEn, messageFa = decision.reasonFa)
        } else null
    }

    private fun buildContext(actor: CoreActorPrincipal, reqId: String, projectId: String?) = AfrinaCoreContext(
        actor = actor,
        requestId = reqId,
        activeProjectId = projectId,
        externalAppId = appId,
        metadata = mapOf("sdkVersion" to sdkVersion),
    )

    private inline fun <T> mapOutcomeResponse(
        reqId: String,
        response: AfrinaCoreResponse,
        extract: (AfrinaCoreResultPayload) -> T,
    ): SdkResult<T> = when (response) {
        is AfrinaCoreResponse.Success -> SdkResult.Success(
            requestId = reqId,
            value = extract(response.payload),
            isSimulated = response.isSimulated,
            durationMs = response.durationMs,
        )
        is AfrinaCoreResponse.AwaitingApproval -> SdkResult.AwaitingApproval(
            requestId = reqId,
            approvalReferenceId = response.approvalReferenceId,
            reasonEn = response.reasonEn,
            reasonFa = response.reasonFa,
            partialValue = runCatching { extract(response.payload) }.getOrNull(),
        )
        is AfrinaCoreResponse.Failure -> SdkResult.Failure(reqId, response.error)
    }

    private fun nextRequestId(): String = "sdk-${UUID.randomUUID().toString().take(8)}"
}

/**
 * Primary SDK entry point for independent Android and JVM applications embedding `:afrina-core`.
 */
class AfrinaSdkFactory(
    private val kernel: AfrinaCoreKernel,
) {
    fun initializeAppSession(
        config: AfrinaSdkAppConfig,
        registerIfMissing: Boolean = false,
        identityExpirationEpochMs: Long? = null,
    ): Result<AfrinaSdkClient> {
        val compat = AfrinaSdkVersion.checkCompatibility(config.requestedClientSdkVersion)
        if (!compat.compatible) {
            return Result.failure(IllegalArgumentException(compat.reason))
        }

        if (registerIfMissing) {
            kernel.securityPolicyEngine.registerAppIdentity(
                CoreAppIdentityDescriptor(
                    appId = config.appId,
                    packageName = config.packageName,
                    maxEdition = config.maxEdition,
                    allowedTenantNamespaces = setOf(config.tenantNamespace),
                    grantedRoles = config.grantedRoles,
                    expectedSignatureSha256 = config.signingCertificateSha256,
                    active = true,
                    expiresAtEpochMs = identityExpirationEpochMs,
                )
            )
            kernel.externalAppGateway.registerApp(
                ExternalAppDescriptor(
                    appId = config.appId,
                    displayName = config.displayName,
                    verticalDomain = config.verticalDomain,
                    maxEdition = config.maxEdition,
                    tenantNamespace = config.tenantNamespace,
                    grantedCapabilities = config.externalCapabilities,
                )
            )
        }

        return when (
            val auth = kernel.securityPolicyEngine.authenticateExternalApp(
                appId = config.appId,
                packageName = config.packageName,
                signatureSha256 = config.signingCertificateSha256,
                requestedTenantNamespace = config.tenantNamespace,
            )
        ) {
            is CoreAppAuthDecision.Rejected -> Result.failure(SecurityException(auth.reasonEn))
            is CoreAppAuthDecision.Authenticated -> {
                kernel.personaOrchestrator.configureApplicationPolicy(config.personaPolicy)
                kernel.affectiveRegulator.configureApplicationPolicy(config.affectivePolicy)
                Result.success(
                    ScopedAfrinaSdkClient(
                        kernel = kernel,
                        config = config,
                        compatibilityReport = compat,
                        grantedRoles = auth.grantedRoles,
                    )
                )
            }
        }
    }
}
