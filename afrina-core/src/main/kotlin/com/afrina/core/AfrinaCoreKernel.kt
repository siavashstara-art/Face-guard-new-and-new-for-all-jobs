package com.afrina.core

import com.afrina.core.agent.CoreAgentExecutionStatus
import com.afrina.core.agent.CoreAgentExecutor
import com.afrina.core.integration.CoreExternalAppGateway
import com.afrina.core.integration.ExternalAppActionResult
import com.afrina.core.memory.CoreMemoryEntry
import com.afrina.core.memory.CoreMemorySourceKind
import com.afrina.core.memory.CoreMemoryStore
import com.afrina.core.persona.CoreAffectiveRegulator
import com.afrina.core.persona.CoreGuardianDigitalTwinService
import com.afrina.core.persona.CorePersonaIdentityService
import com.afrina.core.persona.CorePersonaOrchestrator
import com.afrina.core.provider.AdapterRuntimeMode
import com.afrina.core.provider.ProviderAdapterRegistry
import com.afrina.core.routing.CoreAiModelRouter
import com.afrina.core.routing.CoreAiRouteOutcome
import com.afrina.core.runtime.AfrinaCoreContext
import com.afrina.core.runtime.AfrinaCoreError
import com.afrina.core.runtime.AfrinaCoreRequest
import com.afrina.core.runtime.AfrinaCoreResponse
import com.afrina.core.runtime.AfrinaCoreResultPayload
import com.afrina.core.runtime.AfrinaCoreRuntime
import com.afrina.core.security.CoreGovernanceAction
import com.afrina.core.security.CoreSecretVaultPort
import com.afrina.core.security.CoreSecurityDecision
import com.afrina.core.security.CoreSecurityPolicyEngine
import com.afrina.core.voice.CoreVoiceConversationEngine
import com.afrina.core.voice.VoiceEngineCapabilitySummary
import com.afrina.core.workflow.CoreWorkflowOrchestrator
import com.afrina.core.workflow.WorkflowRunStatus
import com.afrina.core.multimodal.CoreMultimodalOrchestrator
import com.afrina.core.multimodal.screenplay.CreativePreProductionEngine
import com.afrina.core.multimodal.director.AiDirectorOrchestrator

enum class CoreCapabilityState {
    IMPLEMENTED_REAL,
    CONFIG_GATED_PENDING_CREDENTIALS,
    SIMULATED_SANDBOX_FALLBACK,
}

data class CoreCapabilityAuditItem(
    val domain: String,
    val componentName: String,
    val state: CoreCapabilityState,
    val detail: String,
)

/**
 * Unified central runtime & facade for AFRINA AI CORE exposing all 9 core domains
 * and implementing the standardized [AfrinaCoreRuntime.execute] entry point.
 */
class AfrinaCoreKernel(
    val aiRouter: CoreAiModelRouter,
    val providerRegistry: ProviderAdapterRegistry,
    val personaOrchestrator: CorePersonaOrchestrator,
    val personaIdentityService: CorePersonaIdentityService,
    val affectiveRegulator: CoreAffectiveRegulator,
    val guardianTwinService: CoreGuardianDigitalTwinService,
    val memoryStore: CoreMemoryStore,
    val agentExecutor: CoreAgentExecutor,
    val workflowOrchestrator: CoreWorkflowOrchestrator,
    val voiceEngine: CoreVoiceConversationEngine,
    val securityPolicyEngine: CoreSecurityPolicyEngine,
    val secretVaultPort: CoreSecretVaultPort,
    val externalAppGateway: CoreExternalAppGateway,
    val multimodalEngine: CoreMultimodalOrchestrator? = null,
    val creativePreProductionEngine: CreativePreProductionEngine? = null,
    val videoGenerationOrchestrator: com.afrina.core.multimodal.video.VideoGenerationOrchestrator? = null,
    val mediaCompositionEngine: com.afrina.core.multimodal.composition.MediaCompositionEngine? = null,
    val aiDirectorOrchestrator: AiDirectorOrchestrator? = null,
    val modelLab: com.afrina.core.lab.AfrinaModelLab? = null,
    val platformGateway: com.afrina.core.platform.AfrinaPublicApiGateway? = null,
    val developerPortal: com.afrina.core.platform.portal.DeveloperPortalManager? = null,
    val gpuWorkerManager: com.afrina.core.platform.inference.AfrinaGpuWorkerManager? = null,
    val imageInferenceRuntime: com.afrina.core.platform.inference.AfrinaImageInferenceRuntime? = null,
    val videoInferenceRuntime: com.afrina.core.platform.inference.AfrinaVideoInferenceRuntime? = null,
    val avatarLipSyncEngine: com.afrina.core.multimodal.avatar.AfrinaAvatarLipSyncEngine? = null,
    val webhookManager: com.afrina.core.platform.webhook.AfrinaWebhookManager? = null,
    val industryPresetEngine: com.afrina.core.multimodal.brand.AfrinaIndustryPresetEngine? = null,
    val fairQueueEngine: com.afrina.core.platform.inference.AfrinaFairQueueAndCacheEngine? = null,
) : AfrinaCoreRuntime {

    override fun inspectReadiness(): List<CoreCapabilityAuditItem> = auditCoreReadiness()

    override suspend fun execute(request: AfrinaCoreRequest): AfrinaCoreResponse {
        val startedMs = System.currentTimeMillis()
        val ctx = request.context

        return when (request) {
            is AfrinaCoreRequest.InspectCapabilities -> AfrinaCoreResponse.Success(
                context = ctx,
                payload = AfrinaCoreResultPayload.CapabilitiesResult(auditCoreReadiness()),
                isSimulated = false,
                durationMs = elapsed(startedMs),
            )

            is AfrinaCoreRequest.RefreshProviderHealth -> {
                val reports = providerRegistry.refreshHealthChecks()
                AfrinaCoreResponse.Success(
                    context = ctx,
                    payload = AfrinaCoreResultPayload.ProviderHealthPayload(reports),
                    isSimulated = false,
                    durationMs = elapsed(startedMs),
                )
            }

            is AfrinaCoreRequest.RouteAiInference -> {
                if (request.task.taskTitle.isBlank() || request.task.prompt.isBlank()) {
                    return validationFailure(ctx, "task", "Task title and prompt must be non-blank.", "عنوان و متن درخواست نمی‌تواند خالی باشد.", startedMs)
                }
                mapRouteOutcome(ctx, aiRouter.routeAndExecute(request.task), startedMs)
            }

            is AfrinaCoreRequest.PersonaInteract -> {
                if (request.interaction.taskTitle.isBlank() || request.interaction.prompt.isBlank()) {
                    return validationFailure(ctx, "interaction", "Interaction title and prompt must be non-blank.", "عنوان و پیام تعامل با شخصیت نمی‌تواند خالی باشد.", startedMs)
                }
                val tenantCheck = securityPolicyEngine.evaluateGovernanceAction(
                    actor = ctx.actor,
                    action = CoreGovernanceAction.INVOKE_CUSTOMER_AI_WORKSPACE,
                    targetTenantNamespace = request.interaction.tenantNamespace,
                )
                if (tenantCheck is CoreSecurityDecision.Denied) {
                    return securityFailure(ctx, tenantCheck.reasonEn, tenantCheck.reasonFa, startedMs)
                }
                if (!personaOrchestrator.isPersonaAvailableForApp(request.interaction.appId, request.interaction.persona)) {
                    return securityFailure(
                        ctx,
                        "Persona '${request.interaction.persona.name}' is not enabled for application '${request.interaction.appId}'.",
                        "شخصیت «${request.interaction.persona.name}» برای اپلیکیشن «${request.interaction.appId}» مجاز نیست.",
                        startedMs,
                    )
                }
                mapRouteOutcome(ctx, personaOrchestrator.interact(request.interaction), startedMs)
            }

            is AfrinaCoreRequest.PersonaDelegate -> {
                val res = personaOrchestrator.delegate(request.delegation)
                if (res.accepted) {
                    AfrinaCoreResponse.Success(
                        context = ctx,
                        payload = AfrinaCoreResultPayload.DelegationResult(res),
                        isSimulated = (res.routeOutcome as? CoreAiRouteOutcome.Success)?.isSimulatedExecution ?: false,
                        durationMs = elapsed(startedMs),
                    )
                } else {
                    validationFailure(
                        ctx,
                        "delegation",
                        res.denialReason ?: "Delegation rejected.",
                        res.denialReason ?: "واگذاری بین شخصیت‌ها رد شد.",
                        startedMs,
                    )
                }
            }

            is AfrinaCoreRequest.SelectPersona -> {
                val res = personaOrchestrator.selectPersona(ctx.actor.tenantNamespace, request.appId, request.persona)
                res.fold(
                    onSuccess = { selected ->
                        AfrinaCoreResponse.Success(
                            context = ctx,
                            payload = AfrinaCoreResultPayload.PersonaSelectedResult(request.appId, selected),
                            isSimulated = false,
                            durationMs = elapsed(startedMs),
                        )
                    },
                    onFailure = { err ->
                        securityFailure(
                            ctx,
                            err.message ?: "Persona selection denied.",
                            err.message ?: "انتخاب شخصیت مجاز نیست.",
                            startedMs,
                        )
                    },
                )
            }

            is AfrinaCoreRequest.AnalyzeAffectiveContext -> {
                if (request.text.isBlank()) {
                    return validationFailure(ctx, "text", "Input text must be non-blank.", "متن ورودی نمی‌تواند خالی باشد.", startedMs)
                }
                val guidance = affectiveRegulator.analyzeTextAndBuildGuidance(
                    text = request.text,
                    appId = request.appId,
                    persona = request.persona,
                    tenantNamespace = ctx.actor.tenantNamespace,
                )
                AfrinaCoreResponse.Success(
                    context = ctx,
                    payload = AfrinaCoreResultPayload.AffectiveGuidanceResult(guidance),
                    isSimulated = false,
                    durationMs = elapsed(startedMs),
                )
            }

            is AfrinaCoreRequest.UpdateAffectiveAppPolicy -> {
                if (!ctx.actor.isFounderOwner) {
                    val decision = securityPolicyEngine.evaluateGovernanceAction(
                        actor = ctx.actor,
                        action = CoreGovernanceAction.MODIFY_INTERNAL_EXECUTION_POLICIES,
                    )
                    if (decision is CoreSecurityDecision.Denied) {
                        return securityFailure(ctx, decision.reasonEn, decision.reasonFa, startedMs)
                    }
                }
                val updated = affectiveRegulator.configureApplicationPolicy(request.policy)
                AfrinaCoreResponse.Success(
                    context = ctx,
                    payload = AfrinaCoreResultPayload.AffectivePolicyResult(updated),
                    isSimulated = false,
                    durationMs = elapsed(startedMs),
                )
            }

            is AfrinaCoreRequest.ExecuteAgentTask -> {
                val record = agentExecutor.executeAgentTask(request.task)
                val payload = AfrinaCoreResultPayload.AgentExecutionResult(record)
                when (record.status) {
                    CoreAgentExecutionStatus.COMPLETED,
                    CoreAgentExecutionStatus.PLANNED_ONLY -> AfrinaCoreResponse.Success(
                        context = ctx,
                        payload = payload,
                        isSimulated = record.isSimulated,
                        durationMs = elapsed(startedMs),
                    )
                    CoreAgentExecutionStatus.AWAITING_HUMAN_APPROVAL -> AfrinaCoreResponse.AwaitingApproval(
                        context = ctx,
                        approvalReferenceId = record.executionId,
                        reasonEn = record.outputEn,
                        reasonFa = record.outputFa,
                        payload = payload,
                        durationMs = elapsed(startedMs),
                    )
                    CoreAgentExecutionStatus.BLOCKED_SECURITY_POLICY -> securityFailure(ctx, record.outputEn, record.outputFa, startedMs)
                    CoreAgentExecutionStatus.PAUSED_QUOTA_OR_UNAVAILABLE -> AfrinaCoreResponse.Failure(
                        context = ctx,
                        error = AfrinaCoreError.QuotaExhausted(
                            attemptedProviders = listOfNotNull(record.providerId),
                            messageEn = record.outputEn,
                            messageFa = record.outputFa,
                        ),
                        durationMs = elapsed(startedMs),
                    )
                    CoreAgentExecutionStatus.FAILED -> AfrinaCoreResponse.Failure(
                        context = ctx,
                        error = AfrinaCoreError.UpstreamUnavailable(
                            targetService = record.toolEvaluated,
                            messageEn = record.outputEn,
                            messageFa = record.outputFa,
                        ),
                        durationMs = elapsed(startedMs),
                    )
                    CoreAgentExecutionStatus.CANCELLED -> AfrinaCoreResponse.Failure(
                        context = ctx,
                        error = AfrinaCoreError.UpstreamUnavailable(
                            code = "EXECUTION_CANCELLED",
                            targetService = record.toolEvaluated,
                            messageEn = record.outputEn,
                            messageFa = record.outputFa,
                        ),
                        durationMs = elapsed(startedMs),
                    )
                    CoreAgentExecutionStatus.REJECTED_BY_HUMAN -> AfrinaCoreResponse.Failure(
                        context = ctx,
                        error = AfrinaCoreError.SecurityDenied(
                            code = "HUMAN_REJECTED",
                            messageEn = record.outputEn,
                            messageFa = record.outputFa,
                        ),
                        durationMs = elapsed(startedMs),
                    )
                }
            }

            is AfrinaCoreRequest.PlanAgentTask -> {
                if (request.goalTitle.isBlank() || request.goalPrompt.isBlank()) {
                    return validationFailure(ctx, "goal", "Goal title and prompt must be non-blank.", "عنوان و شرح هدف نمی‌تواند خالی باشد.", startedMs)
                }
                val plan = agentExecutor.planTask(
                    actor = ctx.actor,
                    projectId = request.projectId,
                    primaryRole = request.primaryRole,
                    goalTitle = request.goalTitle,
                    goalPrompt = request.goalPrompt,
                )
                AfrinaCoreResponse.Success(
                    context = ctx,
                    payload = AfrinaCoreResultPayload.AgentPlanResult(plan),
                    isSimulated = false,
                    durationMs = elapsed(startedMs),
                )
            }

            is AfrinaCoreRequest.HandoffAgentTask -> {
                val handoff = agentExecutor.handoffTask(request.handoff)
                val payload = AfrinaCoreResultPayload.AgentHandoffResult(handoff)
                when (handoff.executionRecord.status) {
                    CoreAgentExecutionStatus.COMPLETED,
                    CoreAgentExecutionStatus.PLANNED_ONLY -> AfrinaCoreResponse.Success(
                        context = ctx,
                        payload = payload,
                        isSimulated = handoff.executionRecord.isSimulated,
                        durationMs = elapsed(startedMs),
                    )
                    CoreAgentExecutionStatus.AWAITING_HUMAN_APPROVAL -> AfrinaCoreResponse.AwaitingApproval(
                        context = ctx,
                        approvalReferenceId = handoff.executionRecord.executionId,
                        reasonEn = handoff.executionRecord.outputEn,
                        reasonFa = handoff.executionRecord.outputFa,
                        payload = payload,
                        durationMs = elapsed(startedMs),
                    )
                    else -> AfrinaCoreResponse.Failure(
                        context = ctx,
                        error = AfrinaCoreError.UpstreamUnavailable(
                            targetService = handoff.toRole.name,
                            messageEn = handoff.executionRecord.outputEn,
                            messageFa = handoff.executionRecord.outputFa,
                        ),
                        durationMs = elapsed(startedMs),
                    )
                }
            }

            is AfrinaCoreRequest.ExecuteWorkflow -> {
                if (request.workflow.steps.isEmpty()) {
                    return validationFailure(ctx, "workflow.steps", "Workflow definition must include at least one step.", "تعریف گردش‌کار باید حداقل یک مرحله داشته باشد.", startedMs)
                }
                val run = workflowOrchestrator.executeWorkflow(
                    definition = request.workflow,
                    actor = ctx.actor,
                    approvedStepIds = request.approvedStepIds,
                )
                val payload = AfrinaCoreResultPayload.WorkflowResult(run)
                when (run.status) {
                    WorkflowRunStatus.COMPLETED, WorkflowRunStatus.RUNNING -> AfrinaCoreResponse.Success(
                        context = ctx,
                        payload = payload,
                        isSimulated = run.isSimulated,
                        durationMs = elapsed(startedMs),
                    )
                    WorkflowRunStatus.PAUSED_FOR_APPROVAL -> AfrinaCoreResponse.AwaitingApproval(
                        context = ctx,
                        approvalReferenceId = run.runId,
                        reasonEn = run.stepRecords.lastOrNull()?.outputSummary ?: "Workflow paused for human approval.",
                        reasonFa = "گردش‌کار در انتظار تایید انسانی متوقف شد.",
                        payload = payload,
                        durationMs = elapsed(startedMs),
                    )
                    WorkflowRunStatus.INTERRUPTED_RECOVERABLE,
                    WorkflowRunStatus.FAILED_ROLLED_BACK,
                    WorkflowRunStatus.CANCELLED -> AfrinaCoreResponse.Failure(
                        context = ctx,
                        error = AfrinaCoreError.UpstreamUnavailable(
                            targetService = run.workflowId,
                            messageEn = run.stepRecords.lastOrNull()?.outputSummary ?: "Workflow stopped (${run.status.name}).",
                            messageFa = "گردش‌کار متوقف شد (${run.status.name}).",
                        ),
                        durationMs = elapsed(startedMs),
                    )
                }
            }

            is AfrinaCoreRequest.ResumeWorkflow -> {
                val run = workflowOrchestrator.resumeRun(request.runId, ctx.actor)
                    ?: return validationFailure(ctx, "runId", "Workflow run '${request.runId}' not found.", "اجرای گردش‌کار یافت نشد.", startedMs)
                AfrinaCoreResponse.Success(
                    context = ctx,
                    payload = AfrinaCoreResultPayload.WorkflowResult(run),
                    isSimulated = run.isSimulated,
                    durationMs = elapsed(startedMs),
                )
            }

            is AfrinaCoreRequest.CancelWorkflow -> {
                val cancelled = workflowOrchestrator.cancelRun(request.runId)
                    ?: return validationFailure(ctx, "runId", "Workflow run '${request.runId}' not found.", "اجرای گردش‌کار یافت نشد.", startedMs)
                AfrinaCoreResponse.Success(
                    context = ctx,
                    payload = AfrinaCoreResultPayload.WorkflowResult(cancelled),
                    isSimulated = cancelled.isSimulated,
                    durationMs = elapsed(startedMs),
                )
            }

            is AfrinaCoreRequest.ScheduleWorkflow -> {
                val res = workflowOrchestrator.scheduleWorkflow(request.scheduleRequest)
                res.fold(
                    onSuccess = { sched ->
                        AfrinaCoreResponse.Success(
                            context = ctx,
                            payload = AfrinaCoreResultPayload.WorkflowScheduleResult(sched),
                            isSimulated = false,
                            durationMs = elapsed(startedMs),
                        )
                    },
                    onFailure = { err ->
                        securityFailure(ctx, err.message ?: "Workflow schedule denied.", err.message ?: "زمان‌بندی گردش‌کار رد شد.", startedMs)
                    },
                )
            }

            is AfrinaCoreRequest.RecoverInterruptedWorkflows -> {
                val recovered = workflowOrchestrator.hydrateAndRecoverInterruptedRuns()
                AfrinaCoreResponse.Success(
                    context = ctx,
                    payload = AfrinaCoreResultPayload.WorkflowListResult(recovered),
                    isSimulated = false,
                    durationMs = elapsed(startedMs),
                )
            }

            is AfrinaCoreRequest.RecordMemory -> {
                if (request.contentSummary.isBlank()) {
                    return validationFailure(ctx, "contentSummary", "Memory content summary must be non-blank.", "متن حافظه نمی‌تواند خالی باشد.", startedMs)
                }
                val entry = memoryStore.recordMemory(
                    tenantNamespace = ctx.actor.tenantNamespace,
                    layer = request.layer,
                    contentSummary = request.contentSummary,
                    sourcePersona = request.sourcePersona,
                    sourceKind = if (request.ownerDirect) CoreMemorySourceKind.OWNER_DIRECT else CoreMemorySourceKind.INTERACTION,
                    sourceReferenceId = ctx.requestId,
                    dataClassification = request.dataClassification,
                    initialConfidence = if (request.ownerDirect) 0.90 else 0.65,
                    projectId = request.projectId ?: ctx.activeProjectId,
                    preferenceKey = request.preferenceKey,
                    ownerDirect = request.ownerDirect,
                    appId = ctx.externalAppId ?: CoreMemoryEntry.DEFAULT_APP_ID,
                    userId = ctx.actor.actorId,
                    sessionId = request.sessionId,
                )
                AfrinaCoreResponse.Success(
                    context = ctx,
                    payload = AfrinaCoreResultPayload.MemoryRecordedResult(entry),
                    isSimulated = false,
                    durationMs = elapsed(startedMs),
                )
            }

            is AfrinaCoreRequest.QueryMemory -> {
                if (request.includeSensitiveOwnerData && !ctx.actor.isFounderOwner) {
                    return securityFailure(
                        ctx,
                        "Sensitive owner memory access denied outside Founder principal.",
                        "دسترسی به حافظه حساس مالک فقط برای بنیان‌گذار مجاز است.",
                        startedMs,
                    )
                }
                val entries = memoryStore.queryMemories(
                    tenantNamespace = ctx.actor.tenantNamespace,
                    layer = request.layer,
                    projectId = request.projectId ?: ctx.activeProjectId,
                    includeSensitiveOwnerData = request.includeSensitiveOwnerData,
                    appId = ctx.externalAppId,
                    userId = ctx.actor.actorId.takeUnless { ctx.actor.isFounderOwner },
                    sessionId = request.sessionId,
                )
                AfrinaCoreResponse.Success(
                    context = ctx,
                    payload = AfrinaCoreResultPayload.MemoryQueryResult(entries),
                    isSimulated = false,
                    durationMs = elapsed(startedMs),
                )
            }

            is AfrinaCoreRequest.SearchMemory -> {
                val res = memoryStore.searchMemories(request.query)
                res.fold(
                    onSuccess = { hitResult ->
                        AfrinaCoreResponse.Success(
                            context = ctx,
                            payload = AfrinaCoreResultPayload.MemorySearchPayload(hitResult),
                            isSimulated = false,
                            durationMs = elapsed(startedMs),
                        )
                    },
                    onFailure = { err ->
                        securityFailure(ctx, err.message ?: "Memory search denied.", err.message ?: "جستجوی حافظه مسدود شد.", startedMs)
                    },
                )
            }

            is AfrinaCoreRequest.BuildMemoryContextWindow -> {
                val res = memoryStore.buildContextWindow(request.request)
                res.fold(
                    onSuccess = { window ->
                        AfrinaCoreResponse.Success(
                            context = ctx,
                            payload = AfrinaCoreResultPayload.MemoryContextWindowPayload(window),
                            isSimulated = false,
                            durationMs = elapsed(startedMs),
                        )
                    },
                    onFailure = { err ->
                        securityFailure(ctx, err.message ?: "Context window build denied.", err.message ?: "ساخت پنجره زمینه مسدود شد.", startedMs)
                    },
                )
            }

            is AfrinaCoreRequest.ExternalAppDispatch -> {
                val res = externalAppGateway.dispatchAction(request.actionRequest)
                val payload = AfrinaCoreResultPayload.ExternalAppResult(res)
                when (res) {
                    is ExternalAppActionResult.CompletedAi -> {
                        if (res.outcome is CoreAiRouteOutcome.Success) {
                            AfrinaCoreResponse.Success(
                                context = ctx,
                                payload = payload,
                                isSimulated = res.outcome.isSimulatedExecution,
                                durationMs = elapsed(startedMs),
                            )
                        } else {
                            mapRouteOutcome(ctx, res.outcome, startedMs)
                        }
                    }
                    is ExternalAppActionResult.MemoryRecorded -> AfrinaCoreResponse.Success(
                        context = ctx,
                        payload = payload,
                        isSimulated = false,
                        durationMs = elapsed(startedMs),
                    )
                    is ExternalAppActionResult.AgentExecuted -> AfrinaCoreResponse.Success(
                        context = ctx,
                        payload = payload,
                        isSimulated = res.record.isSimulated,
                        durationMs = elapsed(startedMs),
                    )
                    is ExternalAppActionResult.DeniedSecurity -> securityFailure(ctx, res.reasonEn, res.reasonFa, startedMs)
                    is ExternalAppActionResult.UnregisteredApp -> validationFailure(
                        ctx,
                        "appId",
                        "External app '${res.appId}' is not registered.",
                        "اپلیکیشن خارجی «${res.appId}» ثبت نشده است.",
                        startedMs,
                    )
                }
            }
        }
    }

    private fun validationFailure(
        ctx: AfrinaCoreContext,
        fieldName: String,
        messageEn: String,
        messageFa: String,
        startedMs: Long,
    ) = AfrinaCoreResponse.Failure(
        context = ctx,
        error = AfrinaCoreError.ValidationFailed(fieldName = fieldName, messageEn = messageEn, messageFa = messageFa),
        durationMs = elapsed(startedMs),
    )

    private fun securityFailure(
        ctx: AfrinaCoreContext,
        messageEn: String,
        messageFa: String,
        startedMs: Long,
    ) = AfrinaCoreResponse.Failure(
        context = ctx,
        error = AfrinaCoreError.SecurityDenied(messageEn = messageEn, messageFa = messageFa),
        durationMs = elapsed(startedMs),
    )

    private fun mapRouteOutcome(
        ctx: AfrinaCoreContext,
        outcome: CoreAiRouteOutcome,
        startedMs: Long,
    ): AfrinaCoreResponse = when (outcome) {
        is CoreAiRouteOutcome.Success -> AfrinaCoreResponse.Success(
            context = ctx,
            payload = AfrinaCoreResultPayload.AiRouteResult(outcome),
            isSimulated = outcome.isSimulatedExecution,
            durationMs = elapsed(startedMs),
        )
        is CoreAiRouteOutcome.PaidApprovalRequired -> AfrinaCoreResponse.AwaitingApproval(
            context = ctx,
            approvalReferenceId = outcome.proposal.id,
            reasonEn = outcome.proposal.reasonEn,
            reasonFa = outcome.proposal.reasonFa,
            payload = AfrinaCoreResultPayload.AiRouteResult(outcome),
            durationMs = elapsed(startedMs),
        )
        is CoreAiRouteOutcome.PrivacyAuthorizationRequired -> AfrinaCoreResponse.Failure(
            context = ctx,
            error = AfrinaCoreError.PrivacyGateBlocked(
                dataClassification = outcome.dataClassification,
                blockedProviders = outcome.blockedProviders,
                messageEn = outcome.messageEn,
                messageFa = outcome.messageFa,
            ),
            durationMs = elapsed(startedMs),
        )
        is CoreAiRouteOutcome.PausedQuotaOrProviderUnavailable -> AfrinaCoreResponse.Failure(
            context = ctx,
            error = AfrinaCoreError.QuotaExhausted(
                attemptedProviders = outcome.attemptedProviders,
                messageEn = outcome.messageEn,
                messageFa = outcome.messageFa,
            ),
            durationMs = elapsed(startedMs),
        )
    }

    private fun elapsed(startedMs: Long): Long =
        (System.currentTimeMillis() - startedMs).coerceAtLeast(0L)

    fun auditCoreReadiness(): List<CoreCapabilityAuditItem> {
        val adapterModes = providerRegistry.summaryModes()
        val hasLiveAi = adapterModes.values.any { it == AdapterRuntimeMode.LIVE_CONFIGURED }
        val voiceCaps: VoiceEngineCapabilitySummary = voiceEngine.runtimeCapabilitiesSummary()
        val deployCfg = securityPolicyEngine.deploymentConfig()

        return listOf(
            CoreCapabilityAuditItem(
                domain = "AI Model Routing",
                componentName = aiRouter::class.simpleName ?: "CoreAiModelRouter",
                state = CoreCapabilityState.IMPLEMENTED_REAL,
                detail = "Deterministic $0.00 spending guard, privacy classification filter, retries, health/circuit breaker, preferred-provider & fallback routing.",
            ),
            CoreCapabilityAuditItem(
                domain = "Provider Adapters",
                componentName = "ProviderAdapterRegistry",
                state = if (hasLiveAi) CoreCapabilityState.IMPLEMENTED_REAL else CoreCapabilityState.CONFIG_GATED_PENDING_CREDENTIALS,
                detail = "Lifecycle & health tracked. Modes: $adapterModes",
            ),
            CoreCapabilityAuditItem(
                domain = "Persona Management",
                componentName = personaOrchestrator::class.simpleName ?: "CorePersonaOrchestrator",
                state = CoreCapabilityState.IMPLEMENTED_REAL,
                detail = "4 isolated personas, Room-backed profiles, app-scoped availability, affective tone guidance, Guardian twin guard, and tenant customization.",
            ),
            CoreCapabilityAuditItem(
                domain = "Memory",
                componentName = memoryStore::class.simpleName ?: "CoreMemoryStore",
                state = CoreCapabilityState.IMPLEMENTED_REAL,
                detail = "Room v6 persistent 3-layer store with tenant/app/user/session isolation, context-window compaction, extensible embedding hook, & JSON import/export.",
            ),
            CoreCapabilityAuditItem(
                domain = "Agent Execution",
                componentName = agentExecutor::class.simpleName ?: "CoreAgentExecutor",
                state = CoreCapabilityState.IMPLEMENTED_REAL,
                detail = "Role tool allowlists, human approval gate, task planning/handoff, cancellation/retries, and security policy enforcement.",
            ),
            CoreCapabilityAuditItem(
                domain = "Workflow Orchestration",
                componentName = workflowOrchestrator::class.simpleName ?: "CoreWorkflowOrchestrator",
                state = CoreCapabilityState.IMPLEMENTED_REAL,
                detail = "Room-persisted conditional/dependency workflows with retries, progress stream, interruption recovery, reusable templates, & scheduling.",
            ),
            CoreCapabilityAuditItem(
                domain = "Voice & Conversation",
                componentName = voiceEngine::class.simpleName ?: "CoreVoiceConversationEngine",
                state = if (voiceCaps.ttsConfigured || voiceCaps.sttConfigured) {
                    CoreCapabilityState.IMPLEMENTED_REAL
                } else {
                    CoreCapabilityState.CONFIG_GATED_PENDING_CREDENTIALS
                },
                detail = "VAD=${voiceCaps.vadReady}, Mic=${voiceCaps.microphoneHardwareReady}, STT=${voiceCaps.sttConfigured}, TTS=${voiceCaps.ttsConfigured}",
            ),
            CoreCapabilityAuditItem(
                domain = "Security & Permissions",
                componentName = securityPolicyEngine::class.simpleName ?: "CoreSecurityPolicyEngine",
                state = CoreCapabilityState.IMPLEMENTED_REAL,
                detail = "Keystore AES-GCM & token expiry, RBAC, TLS/backup lock, redacted audit; public=${deployCfg.publicCustomerAccessEnabled}, commercialApi=${deployCfg.commercialApiAccessEnabled}.",
            ),
            CoreCapabilityAuditItem(
                domain = "External App Integration",
                componentName = externalAppGateway::class.simpleName ?: "CoreExternalAppGateway",
                state = CoreCapabilityState.IMPLEMENTED_REAL,
                detail = "Registered apps: ${externalAppGateway.observeRegisteredApps().value.map { it.appId }}",
            ),
            CoreCapabilityAuditItem(
                domain = "AI Director & Production Orchestration",
                componentName = aiDirectorOrchestrator?.let { it::class.simpleName } ?: "AiDirectorOrchestrator",
                state = if (aiDirectorOrchestrator != null) CoreCapabilityState.IMPLEMENTED_REAL else CoreCapabilityState.SIMULATED_SANDBOX_FALLBACK,
                detail = "Coordinates creative projects, task dependencies, approval gates, and progress tracking.",
            ),
        )
    }
}
