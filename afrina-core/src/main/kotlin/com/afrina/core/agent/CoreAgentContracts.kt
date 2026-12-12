package com.afrina.core.agent

import com.afrina.core.provider.ProviderErrorKind
import com.afrina.core.routing.CoreAiModality
import com.afrina.core.routing.CoreAiModelRouter
import com.afrina.core.routing.CoreAiRouteOutcome
import com.afrina.core.routing.CoreDataClassification
import com.afrina.core.routing.CorePersonaRole
import com.afrina.core.routing.CoreTaskComplexity
import com.afrina.core.routing.CoreTaskRoutingRequest
import com.afrina.core.security.CoreActorPrincipal
import com.afrina.core.security.CoreEditionKind
import com.afrina.core.security.CoreGovernanceAction
import com.afrina.core.security.CoreSecurityDecision
import com.afrina.core.security.CoreSecurityPolicyEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeout
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class CoreAgentRole(
    val defaultPersona: CorePersonaRole,
    val defaultComplexity: CoreTaskComplexity,
    val requiresCoding: Boolean,
    val allowedTools: Set<String>,
    val humanGatedTools: Set<String>,
) {
    ARCHITECT(
        defaultPersona = CorePersonaRole.ARCHITECT_STRATEGIST,
        defaultComplexity = CoreTaskComplexity.STANDARD,
        requiresCoding = false,
        allowedTools = setOf("repo.read_tree", "docs.write_adr", "schema.diff"),
        humanGatedTools = setOf("architecture.breaking_migration"),
    ),
    PROGRAMMER(
        defaultPersona = CorePersonaRole.BUILDER_ENGINEER,
        defaultComplexity = CoreTaskComplexity.STANDARD,
        requiresCoding = true,
        allowedTools = setOf("repo.read", "sandbox.write_patch", "git.create_branch"),
        humanGatedTools = setOf("git.push_protected", "deps.add_major"),
    ),
    CODE_REVIEWER(
        defaultPersona = CorePersonaRole.BUILDER_ENGINEER,
        defaultComplexity = CoreTaskComplexity.STANDARD,
        requiresCoding = true,
        allowedTools = setOf("git.diff", "lint.inspect", "pr.comment"),
        humanGatedTools = setOf("pr.merge_main"),
    ),
    DEBUGGER(
        defaultPersona = CorePersonaRole.BUILDER_ENGINEER,
        defaultComplexity = CoreTaskComplexity.STANDARD,
        requiresCoding = true,
        allowedTools = setOf("logs.read", "sandbox.reproduce"),
        humanGatedTools = setOf("prod.restart_service"),
    ),
    TESTER(
        defaultPersona = CorePersonaRole.BUILDER_ENGINEER,
        defaultComplexity = CoreTaskComplexity.STANDARD,
        requiresCoding = true,
        allowedTools = setOf("gradle.test_unit", "coverage.report"),
        humanGatedTools = setOf("ci.override_failing_gate"),
    ),
    SECURITY_AUDITOR(
        defaultPersona = CorePersonaRole.GUARDIAN_SENTINEL,
        defaultComplexity = CoreTaskComplexity.COMPLEX_REASONING,
        requiresCoding = false,
        allowedTools = setOf("sast.scan", "secrets.entropy_check", "sbom.audit"),
        humanGatedTools = setOf("vault.rotate_keys", "policy.waive_cve"),
    ),
    DEPLOYMENT_ASSISTANT(
        defaultPersona = CorePersonaRole.ARCHITECT_STRATEGIST,
        defaultComplexity = CoreTaskComplexity.STANDARD,
        requiresCoding = false,
        allowedTools = setOf("docker.build_dryrun", "release.verify_checksum"),
        humanGatedTools = setOf("deploy.production", "deploy.rollback", "vps.exec_shell"),
    ),
}

enum class CoreAgentExecutionStatus {
    COMPLETED,
    PLANNED_ONLY,
    AWAITING_HUMAN_APPROVAL,
    REJECTED_BY_HUMAN,
    BLOCKED_SECURITY_POLICY,
    PAUSED_QUOTA_OR_UNAVAILABLE,
    FAILED,
    CANCELLED,
}

enum class CoreAgentLifecycleState {
    REGISTERED,
    ACTIVE,
    PAUSED,
    RETIRED,
}

enum class CoreAgentStepPhase {
    PENDING,
    RUNNING,
    AWAITING_APPROVAL,
    COMPLETED,
    FAILED,
    CANCELLED,
    SKIPPED,
}

data class CoreAgentDescriptor(
    val agentId: String,
    val role: CoreAgentRole,
    val displayName: String,
    val lifecycleState: CoreAgentLifecycleState = CoreAgentLifecycleState.ACTIVE,
    val timeoutMs: Long = 30_000L,
    val maxRetries: Int = 1,
    val customAllowedTools: Set<String>? = null,
)

data class CoreAgentPlanStep(
    val stepId: String,
    val index: Int,
    val role: CoreAgentRole,
    val title: String,
    val toolName: String,
    val requiresHumanApproval: Boolean,
    val dependsOnStepIds: List<String> = emptyList(),
    val phase: CoreAgentStepPhase = CoreAgentStepPhase.PENDING,
)

data class CoreAgentPlan(
    val planId: String,
    val projectId: String,
    val goalTitle: String,
    val steps: List<CoreAgentPlanStep>,
    val planOnly: Boolean = true,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
)

data class CoreAgentExecutionProgress(
    val executionId: String,
    val projectId: String,
    val role: CoreAgentRole,
    val phase: CoreAgentStepPhase,
    val completedSteps: Int,
    val totalSteps: Int,
    val currentTool: String? = null,
    val isCancelled: Boolean = false,
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
)

data class CoreAgentTaskRequest(
    val actor: CoreActorPrincipal,
    val projectId: String,
    val role: CoreAgentRole,
    val taskTitle: String,
    val prompt: String,
    val requestedTool: String? = null,
    val dataClassification: CoreDataClassification = CoreDataClassification.PROJECT_CODE,
    val explicitSensitiveDataAuthorized: Boolean = false,
    val humanApprovalToken: String? = null,
    val timeoutMs: Long = 30_000L,
    val maxRetries: Int = 1,
    val toolArguments: Map<String, String> = emptyMap(),
    val parentExecutionId: String? = null,
    val handedOffFromRole: CoreAgentRole? = null,
)

data class CoreAgentExecutionRecord(
    val executionId: String,
    val projectId: String,
    val role: CoreAgentRole,
    val toolEvaluated: String,
    val status: CoreAgentExecutionStatus,
    val outputEn: String,
    val outputFa: String,
    val providerId: String? = null,
    val modelId: String? = null,
    val isSimulated: Boolean,
    val createdAtEpochMs: Long,
    val planOnly: Boolean = false,
    val parentExecutionId: String? = null,
    val handedOffFromRole: CoreAgentRole? = null,
    val toolExecutionOutcome: String? = null,
)

data class CoreAgentHandoffRequest(
    val handoffId: String = "ho-${UUID.randomUUID().toString().take(8)}",
    val actor: CoreActorPrincipal,
    val projectId: String,
    val fromRole: CoreAgentRole,
    val toRole: CoreAgentRole,
    val parentExecutionId: String? = null,
    val taskTitle: String,
    val prompt: String,
    val handoffContextSummary: String,
    val requestedTool: String? = null,
    val dataClassification: CoreDataClassification = CoreDataClassification.PROJECT_CODE,
    val explicitSensitiveDataAuthorized: Boolean = false,
    val humanApprovalToken: String? = null,
)

data class CoreAgentHandoffRecord(
    val handoffId: String,
    val projectId: String,
    val fromRole: CoreAgentRole,
    val toRole: CoreAgentRole,
    val parentExecutionId: String?,
    val handoffContextSummary: String,
    val executionRecord: CoreAgentExecutionRecord,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
)

data class CoreAgentToolInvocation(
    val executionId: String,
    val projectId: String,
    val role: CoreAgentRole,
    val toolId: String,
    val actionTitle: String,
    val prompt: String,
    val actor: CoreActorPrincipal,
    val arguments: Map<String, String> = emptyMap(),
)

sealed interface CoreAgentToolResult {
    data class Executed(
        val outputEn: String,
        val outputFa: String,
        val artifacts: Map<String, String> = emptyMap(),
        val isSimulated: Boolean = false,
    ) : CoreAgentToolResult

    data class Unconfigured(
        val missingConfigReason: String,
        val errorKind: ProviderErrorKind = ProviderErrorKind.UNAUTHENTICATED_OR_UNCONFIGURED,
    ) : CoreAgentToolResult

    data class Failed(
        val reason: String,
        val retryable: Boolean = false,
    ) : CoreAgentToolResult
}

/**
 * Extensible tool port for external development/CI/GitHub integrations.
 */
interface CoreAgentToolExecutor {
    val toolId: String
    val isConfigured: Boolean
    suspend fun executeTool(invocation: CoreAgentToolInvocation): CoreAgentToolResult
}

/**
 * Explicit unconfigured GitHub tool port placeholder. Never pretends a GitHub mutation ran
 * until real credentials & HTTPS repository bindings are supplied.
 */
class UnconfiguredGitHubToolExecutor(
    override val toolId: String = "git.create_branch",
) : CoreAgentToolExecutor {
    override val isConfigured: Boolean = false

    override suspend fun executeTool(invocation: CoreAgentToolInvocation): CoreAgentToolResult =
        CoreAgentToolResult.Unconfigured(
            missingConfigReason = "GitHub tool '$toolId' requires configured OAuth/PAT runtime credentials and repository endpoint.",
            errorKind = ProviderErrorKind.UNAUTHENTICATED_OR_UNCONFIGURED,
        )
}

sealed interface CoreToolGuardDecision {
    data object Permitted : CoreToolGuardDecision
    data class RequiresHumanApproval(val reason: String) : CoreToolGuardDecision
    data class Denied(val reason: String) : CoreToolGuardDecision
}

/**
 * Tool allowlist & human-gate verification interface.
 */
interface CoreToolExecutionGuard {
    fun evaluateTool(
        role: CoreAgentRole,
        requestedTool: String,
        humanApprovalToken: String?,
    ): CoreToolGuardDecision
}

class DefaultCoreToolExecutionGuard : CoreToolExecutionGuard {
    override fun evaluateTool(
        role: CoreAgentRole,
        requestedTool: String,
        humanApprovalToken: String?,
    ): CoreToolGuardDecision {
        if (requestedTool in role.humanGatedTools) {
            return if (!humanApprovalToken.isNullOrBlank()) {
                CoreToolGuardDecision.Permitted
            } else {
                CoreToolGuardDecision.RequiresHumanApproval(
                    "Tool '$requestedTool' for ${role.name} requires explicit human approval."
                )
            }
        }
        if (requestedTool in role.allowedTools) {
            return CoreToolGuardDecision.Permitted
        }
        return CoreToolGuardDecision.Denied(
            "Tool '$requestedTool' is outside ${role.name} allowlist."
        )
    }
}

/**
 * Stable Agent Orchestration contract for AFRINA AI CORE.
 */
interface CoreAgentExecutor {
    fun observeExecutions(): StateFlow<List<CoreAgentExecutionRecord>>
    fun observeRegisteredAgents(): StateFlow<List<CoreAgentDescriptor>>
    fun observeProgress(): StateFlow<List<CoreAgentExecutionProgress>>
    fun observeHandoffs(): StateFlow<List<CoreAgentHandoffRecord>>
    fun registerAgent(descriptor: CoreAgentDescriptor)
    fun setAgentLifecycleState(agentId: String, state: CoreAgentLifecycleState): Boolean
    fun registerToolExecutor(executor: CoreAgentToolExecutor)
    suspend fun planTask(
        actor: CoreActorPrincipal,
        projectId: String,
        primaryRole: CoreAgentRole,
        goalTitle: String,
        goalPrompt: String,
    ): CoreAgentPlan
    suspend fun executeAgentTask(request: CoreAgentTaskRequest): CoreAgentExecutionRecord
    suspend fun handoffTask(request: CoreAgentHandoffRequest): CoreAgentHandoffRecord
    suspend fun cancelExecution(executionId: String): Boolean
    suspend fun resolvePendingApproval(executionId: String, approved: Boolean): CoreAgentExecutionRecord?
}

class DefaultCoreAgentExecutor(
    private val aiModelRouter: CoreAiModelRouter,
    private val securityPolicyEngine: CoreSecurityPolicyEngine,
    private val toolGuard: CoreToolExecutionGuard = DefaultCoreToolExecutionGuard(),
    initialToolExecutors: List<CoreAgentToolExecutor> = emptyList(),
) : CoreAgentExecutor {

    private val executionsFlow = MutableStateFlow<List<CoreAgentExecutionRecord>>(emptyList())
    private val progressFlow = MutableStateFlow<List<CoreAgentExecutionProgress>>(emptyList())
    private val handoffsFlow = MutableStateFlow<List<CoreAgentHandoffRecord>>(emptyList())
    private val pendingRequests = mutableMapOf<String, CoreAgentTaskRequest>()
    private val cancelledExecutionIds = ConcurrentHashMap.newKeySet<String>()
    private val toolExecutors = ConcurrentHashMap<String, CoreAgentToolExecutor>()

    private val agentsFlow = MutableStateFlow(
        CoreAgentRole.entries.map { role ->
            CoreAgentDescriptor(
                agentId = "agent-${role.name.lowercase()}",
                role = role,
                displayName = role.name.lowercase().replace('_', ' ')
                    .replaceFirstChar { it.uppercase() },
                lifecycleState = CoreAgentLifecycleState.ACTIVE,
            )
        }
    )

    init {
        initialToolExecutors.forEach { toolExecutors[it.toolId] = it }
    }

    override fun observeExecutions(): StateFlow<List<CoreAgentExecutionRecord>> =
        executionsFlow.asStateFlow()

    override fun observeRegisteredAgents(): StateFlow<List<CoreAgentDescriptor>> =
        agentsFlow.asStateFlow()

    override fun observeProgress(): StateFlow<List<CoreAgentExecutionProgress>> =
        progressFlow.asStateFlow()

    override fun observeHandoffs(): StateFlow<List<CoreAgentHandoffRecord>> =
        handoffsFlow.asStateFlow()

    @Synchronized
    override fun registerAgent(descriptor: CoreAgentDescriptor) {
        agentsFlow.value = listOf(descriptor) + agentsFlow.value.filterNot { it.agentId == descriptor.agentId }
    }

    @Synchronized
    override fun setAgentLifecycleState(agentId: String, state: CoreAgentLifecycleState): Boolean {
        val existing = agentsFlow.value.firstOrNull { it.agentId == agentId } ?: return false
        agentsFlow.value = agentsFlow.value.map {
            if (it.agentId == agentId) existing.copy(lifecycleState = state) else it
        }
        return true
    }

    override fun registerToolExecutor(executor: CoreAgentToolExecutor) {
        toolExecutors[executor.toolId] = executor
    }

    override suspend fun planTask(
        actor: CoreActorPrincipal,
        projectId: String,
        primaryRole: CoreAgentRole,
        goalTitle: String,
        goalPrompt: String,
    ): CoreAgentPlan {
        val now = System.currentTimeMillis()
        val planId = "plan-${UUID.randomUUID().toString().take(8)}"
        val steps = buildList {
            add(
                CoreAgentPlanStep(
                    stepId = "$planId-s1",
                    index = 1,
                    role = CoreAgentRole.ARCHITECT,
                    title = "Inspect architecture & boundaries: ${goalTitle.take(48)}",
                    toolName = "repo.read_tree",
                    requiresHumanApproval = false,
                )
            )
            if (primaryRole != CoreAgentRole.ARCHITECT) {
                add(
                    CoreAgentPlanStep(
                        stepId = "$planId-s2",
                        index = 2,
                        role = primaryRole,
                        title = "Prepare scoped change for ${goalTitle.take(48)}",
                        toolName = primaryRole.allowedTools.first(),
                        requiresHumanApproval = primaryRole == CoreAgentRole.DEPLOYMENT_ASSISTANT,
                        dependsOnStepIds = listOf("$planId-s1"),
                    )
                )
            }
            if (primaryRole.requiresCoding) {
                add(
                    CoreAgentPlanStep(
                        stepId = "$planId-s3",
                        index = size + 1,
                        role = CoreAgentRole.CODE_REVIEWER,
                        title = "Review patch & inspect lint",
                        toolName = "lint.inspect",
                        requiresHumanApproval = false,
                        dependsOnStepIds = listOf(last().stepId),
                    )
                )
                add(
                    CoreAgentPlanStep(
                        stepId = "$planId-s4",
                        index = size + 1,
                        role = CoreAgentRole.SECURITY_AUDITOR,
                        title = "Security & secret audit gate",
                        toolName = "sast.scan",
                        requiresHumanApproval = false,
                        dependsOnStepIds = listOf(last().stepId),
                    )
                )
            }
        }
        val plan = CoreAgentPlan(
            planId = planId,
            projectId = projectId,
            goalTitle = goalTitle,
            steps = steps,
            planOnly = true,
            createdAtEpochMs = now,
        )
        // Explicitly record plan generation as PLANNED_ONLY (never claim an action executed)
        publishRecord(
            CoreAgentExecutionRecord(
                executionId = planId,
                projectId = projectId,
                role = primaryRole,
                toolEvaluated = "planner.decompose",
                status = CoreAgentExecutionStatus.PLANNED_ONLY,
                outputEn = "Generated ${steps.size}-step plan '${goalTitle}' (planOnly=true; no external tool actions executed).",
                outputFa = "برنامه ${steps.size} مرحله‌ای برای «${goalTitle}» تولید شد (صرفاً طرح؛ هیچ اقدام اجرایی انجام نشد).",
                isSimulated = false,
                createdAtEpochMs = now,
                planOnly = true,
                toolExecutionOutcome = "PLAN_GENERATED_ONLY",
            )
        )
        return plan
    }

    override suspend fun cancelExecution(executionId: String): Boolean {
        cancelledExecutionIds += executionId
        synchronized(pendingRequests) {
            pendingRequests.remove(executionId)
        }
        val existingProgress = progressFlow.value.firstOrNull { it.executionId == executionId }
        if (existingProgress != null) {
            updateProgress(
                existingProgress.copy(
                    phase = CoreAgentStepPhase.CANCELLED,
                    isCancelled = true,
                    updatedAtEpochMs = System.currentTimeMillis(),
                )
            )
        }
        val existingRecord = executionsFlow.value.firstOrNull { it.executionId == executionId } ?: return true
        publishRecord(
            existingRecord.copy(
                status = CoreAgentExecutionStatus.CANCELLED,
                outputEn = "Agent execution '$executionId' was cancelled.",
                outputFa = "اجرای عامل «$executionId» لغو شد.",
                toolExecutionOutcome = "CANCELLED_BY_CALLER",
            )
        )
        return true
    }

    override suspend fun handoffTask(request: CoreAgentHandoffRequest): CoreAgentHandoffRecord {
        if (request.fromRole == request.toRole) {
            val blocked = CoreAgentExecutionRecord(
                executionId = "aexec-${UUID.randomUUID().toString().take(8)}",
                projectId = request.projectId,
                role = request.toRole,
                toolEvaluated = request.requestedTool ?: request.toRole.allowedTools.first(),
                status = CoreAgentExecutionStatus.FAILED,
                outputEn = "Agent handoff denied: source and target role cannot be identical (${request.fromRole.name}).",
                outputFa = "واگذاری کار بین دو نقش یکسان (${request.fromRole.name}) مجاز نیست.",
                isSimulated = false,
                createdAtEpochMs = System.currentTimeMillis(),
                parentExecutionId = request.parentExecutionId,
                handedOffFromRole = request.fromRole,
                toolExecutionOutcome = "HANDOFF_VALIDATION_FAILED",
            )
            publishRecord(blocked)
            val record = CoreAgentHandoffRecord(
                handoffId = request.handoffId,
                projectId = request.projectId,
                fromRole = request.fromRole,
                toRole = request.toRole,
                parentExecutionId = request.parentExecutionId,
                handoffContextSummary = request.handoffContextSummary,
                executionRecord = blocked,
            )
            publishHandoff(record)
            return record
        }

        val combinedPrompt = "[Handoff from ${request.fromRole.name}] Context: ${request.handoffContextSummary}\nTask: ${request.prompt}"
        val exec = executeAgentTask(
            CoreAgentTaskRequest(
                actor = request.actor,
                projectId = request.projectId,
                role = request.toRole,
                taskTitle = request.taskTitle,
                prompt = combinedPrompt,
                requestedTool = request.requestedTool,
                dataClassification = request.dataClassification,
                explicitSensitiveDataAuthorized = request.explicitSensitiveDataAuthorized,
                humanApprovalToken = request.humanApprovalToken,
                parentExecutionId = request.parentExecutionId,
                handedOffFromRole = request.fromRole,
            )
        )
        val handoff = CoreAgentHandoffRecord(
            handoffId = request.handoffId,
            projectId = request.projectId,
            fromRole = request.fromRole,
            toRole = request.toRole,
            parentExecutionId = request.parentExecutionId,
            handoffContextSummary = request.handoffContextSummary,
            executionRecord = exec,
        )
        publishHandoff(handoff)
        return handoff
    }

    override suspend fun executeAgentTask(request: CoreAgentTaskRequest): CoreAgentExecutionRecord {
        val now = System.currentTimeMillis()
        val executionId = "aexec-${UUID.randomUUID().toString().take(8)}"
        val descriptor = agentsFlow.value.firstOrNull { it.role == request.role }
        val toolToCheck = request.requestedTool ?: request.role.allowedTools.first()

        // 0. Agent lifecycle verification
        if (descriptor != null &&
            (descriptor.lifecycleState == CoreAgentLifecycleState.PAUSED ||
                descriptor.lifecycleState == CoreAgentLifecycleState.RETIRED)
        ) {
            return publishRecord(
                CoreAgentExecutionRecord(
                    executionId = executionId,
                    projectId = request.projectId,
                    role = request.role,
                    toolEvaluated = toolToCheck,
                    status = CoreAgentExecutionStatus.BLOCKED_SECURITY_POLICY,
                    outputEn = "Agent '${descriptor.agentId}' is ${descriptor.lifecycleState.name} and not accepting tasks.",
                    outputFa = "عامل «${descriptor.agentId}» در وضعیت ${descriptor.lifecycleState.name} است و کار جدید نمی‌پذیرد.",
                    isSimulated = false,
                    createdAtEpochMs = now,
                    parentExecutionId = request.parentExecutionId,
                    handedOffFromRole = request.handedOffFromRole,
                    toolExecutionOutcome = "AGENT_LIFECYCLE_${descriptor.lifecycleState.name}",
                )
            )
        }

        // 1. Check edition/governance security rules before running engineering/security tools
        val govAction = if (request.role.requiresCoding) {
            CoreGovernanceAction.PROPOSE_CODE
        } else {
            CoreGovernanceAction.INVOKE_CUSTOMER_AI_WORKSPACE
        }
        if (request.actor.edition == CoreEditionKind.CUSTOMER_STANDARD &&
            request.role == CoreAgentRole.DEPLOYMENT_ASSISTANT
        ) {
            val deployDecision = securityPolicyEngine.evaluateGovernanceAction(
                actor = request.actor,
                action = CoreGovernanceAction.UNRESTRICTED_EXTERNAL_DEPLOYMENT,
            )
            if (!deployDecision.isAllowed) {
                return publishRecord(
                    CoreAgentExecutionRecord(
                        executionId = executionId,
                        projectId = request.projectId,
                        role = request.role,
                        toolEvaluated = toolToCheck,
                        status = CoreAgentExecutionStatus.BLOCKED_SECURITY_POLICY,
                        outputEn = (deployDecision as CoreSecurityDecision.Denied).reasonEn,
                        outputFa = deployDecision.reasonFa,
                        isSimulated = false,
                        createdAtEpochMs = now,
                        parentExecutionId = request.parentExecutionId,
                        handedOffFromRole = request.handedOffFromRole,
                    )
                )
            }
        }
        val actionDecision = securityPolicyEngine.evaluateGovernanceAction(
            actor = request.actor,
            action = govAction,
        )
        if (!actionDecision.isAllowed && request.actor.edition == CoreEditionKind.CUSTOMER_STANDARD && request.role.requiresCoding) {
            val denied = actionDecision as CoreSecurityDecision.Denied
            return publishRecord(
                CoreAgentExecutionRecord(
                    executionId = executionId,
                    projectId = request.projectId,
                    role = request.role,
                    toolEvaluated = toolToCheck,
                    status = CoreAgentExecutionStatus.BLOCKED_SECURITY_POLICY,
                    outputEn = denied.reasonEn,
                    outputFa = denied.reasonFa,
                    isSimulated = false,
                    createdAtEpochMs = now,
                    parentExecutionId = request.parentExecutionId,
                    handedOffFromRole = request.handedOffFromRole,
                )
            )
        }

        // 2. Tool allowlist & human gate evaluation
        when (val guardDecision = toolGuard.evaluateTool(request.role, toolToCheck, request.humanApprovalToken)) {
            is CoreToolGuardDecision.Denied -> {
                return publishRecord(
                    CoreAgentExecutionRecord(
                        executionId = executionId,
                        projectId = request.projectId,
                        role = request.role,
                        toolEvaluated = toolToCheck,
                        status = CoreAgentExecutionStatus.BLOCKED_SECURITY_POLICY,
                        outputEn = guardDecision.reason,
                        outputFa = "ابزار «$toolToCheck» در فهرست مجاز این عامل نیست.",
                        isSimulated = false,
                        createdAtEpochMs = now,
                        parentExecutionId = request.parentExecutionId,
                        handedOffFromRole = request.handedOffFromRole,
                    )
                )
            }
            is CoreToolGuardDecision.RequiresHumanApproval -> {
                synchronized(pendingRequests) {
                    pendingRequests[executionId] = request
                }
                updateProgress(
                    CoreAgentExecutionProgress(
                        executionId = executionId,
                        projectId = request.projectId,
                        role = request.role,
                        phase = CoreAgentStepPhase.AWAITING_APPROVAL,
                        completedSteps = 0,
                        totalSteps = 1,
                        currentTool = toolToCheck,
                    )
                )
                return publishRecord(
                    CoreAgentExecutionRecord(
                        executionId = executionId,
                        projectId = request.projectId,
                        role = request.role,
                        toolEvaluated = toolToCheck,
                        status = CoreAgentExecutionStatus.AWAITING_HUMAN_APPROVAL,
                        outputEn = guardDecision.reason,
                        outputFa = "اجرای ابزار «$toolToCheck» منتظر تایید انسانی مالک است.",
                        isSimulated = false,
                        createdAtEpochMs = now,
                        parentExecutionId = request.parentExecutionId,
                        handedOffFromRole = request.handedOffFromRole,
                    )
                )
            }
            CoreToolGuardDecision.Permitted -> Unit
        }

        if (cancelledExecutionIds.remove(executionId)) {
            return publishRecord(
                CoreAgentExecutionRecord(
                    executionId = executionId,
                    projectId = request.projectId,
                    role = request.role,
                    toolEvaluated = toolToCheck,
                    status = CoreAgentExecutionStatus.CANCELLED,
                    outputEn = "Execution '$executionId' cancelled prior to execution.",
                    outputFa = "اجرا پیش از شروع لغو شد.",
                    isSimulated = false,
                    createdAtEpochMs = now,
                    parentExecutionId = request.parentExecutionId,
                    handedOffFromRole = request.handedOffFromRole,
                )
            )
        }

        updateProgress(
            CoreAgentExecutionProgress(
                executionId = executionId,
                projectId = request.projectId,
                role = request.role,
                phase = CoreAgentStepPhase.RUNNING,
                completedSteps = 0,
                totalSteps = 1,
                currentTool = toolToCheck,
            )
        )

        val effectiveTimeout = request.timeoutMs.coerceIn(250L, 120_000L)
        val effectiveRetries = request.maxRetries.coerceIn(0, 3)

        // 3. If a registered CoreAgentToolExecutor handles this tool, run it honestly;
        //    otherwise execute AI reasoning via CoreAiModelRouter.
        val registeredTool = toolExecutors[toolToCheck]
        return try {
            withTimeout(effectiveTimeout) {
                if (registeredTool != null) {
                    executeWithToolPort(executionId, request, toolToCheck, registeredTool, effectiveRetries, now)
                } else {
                    executeWithAiRouter(executionId, request, toolToCheck, effectiveRetries, now)
                }
            }
        } catch (_: TimeoutCancellationException) {
            updateProgress(
                CoreAgentExecutionProgress(
                    executionId = executionId,
                    projectId = request.projectId,
                    role = request.role,
                    phase = CoreAgentStepPhase.FAILED,
                    completedSteps = 0,
                    totalSteps = 1,
                    currentTool = toolToCheck,
                )
            )
            publishRecord(
                CoreAgentExecutionRecord(
                    executionId = executionId,
                    projectId = request.projectId,
                    role = request.role,
                    toolEvaluated = toolToCheck,
                    status = CoreAgentExecutionStatus.FAILED,
                    outputEn = "Agent execution '$executionId' timed out after ${effectiveTimeout}ms.",
                    outputFa = "اجرای عامل «$executionId» پس از ${effectiveTimeout} میلی‌ثانیه منقضی شد.",
                    isSimulated = false,
                    createdAtEpochMs = System.currentTimeMillis(),
                    parentExecutionId = request.parentExecutionId,
                    handedOffFromRole = request.handedOffFromRole,
                    toolExecutionOutcome = "TIMEOUT",
                )
            )
        } catch (ce: CancellationException) {
            updateProgress(
                CoreAgentExecutionProgress(
                    executionId = executionId,
                    projectId = request.projectId,
                    role = request.role,
                    phase = CoreAgentStepPhase.CANCELLED,
                    completedSteps = 0,
                    totalSteps = 1,
                    currentTool = toolToCheck,
                    isCancelled = true,
                )
            )
            publishRecord(
                CoreAgentExecutionRecord(
                    executionId = executionId,
                    projectId = request.projectId,
                    role = request.role,
                    toolEvaluated = toolToCheck,
                    status = CoreAgentExecutionStatus.CANCELLED,
                    outputEn = "Agent execution '$executionId' cancelled.",
                    outputFa = "اجرای عامل «$executionId» لغو شد.",
                    isSimulated = false,
                    createdAtEpochMs = System.currentTimeMillis(),
                    parentExecutionId = request.parentExecutionId,
                    handedOffFromRole = request.handedOffFromRole,
                    toolExecutionOutcome = "CANCELLED",
                )
            )
            throw ce
        }
    }

    private suspend fun executeWithToolPort(
        executionId: String,
        request: CoreAgentTaskRequest,
        toolId: String,
        executor: CoreAgentToolExecutor,
        maxRetries: Int,
        now: Long,
    ): CoreAgentExecutionRecord {
        if (!executor.isConfigured) {
            val unconfiguredRes = executor.executeTool(
                CoreAgentToolInvocation(
                    executionId = executionId,
                    projectId = request.projectId,
                    role = request.role,
                    toolId = toolId,
                    actionTitle = request.taskTitle,
                    prompt = request.prompt,
                    actor = request.actor,
                    arguments = request.toolArguments,
                )
            )
            val reason = (unconfiguredRes as? CoreAgentToolResult.Unconfigured)?.missingConfigReason
                ?: "Tool '$toolId' is unconfigured."
            updateProgress(
                CoreAgentExecutionProgress(
                    executionId = executionId,
                    projectId = request.projectId,
                    role = request.role,
                    phase = CoreAgentStepPhase.FAILED,
                    completedSteps = 0,
                    totalSteps = 1,
                    currentTool = toolId,
                )
            )
            return publishRecord(
                CoreAgentExecutionRecord(
                    executionId = executionId,
                    projectId = request.projectId,
                    role = request.role,
                    toolEvaluated = toolId,
                    status = CoreAgentExecutionStatus.PAUSED_QUOTA_OR_UNAVAILABLE,
                    outputEn = reason,
                    outputFa = "ابزار «$toolId» پیکربندی نشده است و اجرای آن شبیه‌سازی نشد.",
                    isSimulated = false,
                    createdAtEpochMs = now,
                    parentExecutionId = request.parentExecutionId,
                    handedOffFromRole = request.handedOffFromRole,
                    toolExecutionOutcome = "TOOL_UNCONFIGURED",
                )
            )
        }

        var attempt = 0
        var lastResult: CoreAgentToolResult = CoreAgentToolResult.Failed("Not executed")
        while (attempt <= maxRetries) {
            lastResult = executor.executeTool(
                CoreAgentToolInvocation(
                    executionId = executionId,
                    projectId = request.projectId,
                    role = request.role,
                    toolId = toolId,
                    actionTitle = request.taskTitle,
                    prompt = request.prompt,
                    actor = request.actor,
                    arguments = request.toolArguments,
                )
            )
            if (lastResult !is CoreAgentToolResult.Failed || !lastResult.retryable) break
            attempt++
        }

        val record = when (val res = lastResult) {
            is CoreAgentToolResult.Executed -> {
                updateProgress(
                    CoreAgentExecutionProgress(
                        executionId = executionId,
                        projectId = request.projectId,
                        role = request.role,
                        phase = CoreAgentStepPhase.COMPLETED,
                        completedSteps = 1,
                        totalSteps = 1,
                        currentTool = toolId,
                    )
                )
                CoreAgentExecutionRecord(
                    executionId = executionId,
                    projectId = request.projectId,
                    role = request.role,
                    toolEvaluated = toolId,
                    status = CoreAgentExecutionStatus.COMPLETED,
                    outputEn = res.outputEn,
                    outputFa = res.outputFa,
                    isSimulated = res.isSimulated,
                    createdAtEpochMs = now,
                    parentExecutionId = request.parentExecutionId,
                    handedOffFromRole = request.handedOffFromRole,
                    toolExecutionOutcome = "TOOL_EXECUTED:${executor.toolId}",
                )
            }
            is CoreAgentToolResult.Unconfigured -> {
                updateProgress(
                    CoreAgentExecutionProgress(
                        executionId = executionId,
                        projectId = request.projectId,
                        role = request.role,
                        phase = CoreAgentStepPhase.FAILED,
                        completedSteps = 0,
                        totalSteps = 1,
                        currentTool = toolId,
                    )
                )
                CoreAgentExecutionRecord(
                    executionId = executionId,
                    projectId = request.projectId,
                    role = request.role,
                    toolEvaluated = toolId,
                    status = CoreAgentExecutionStatus.PAUSED_QUOTA_OR_UNAVAILABLE,
                    outputEn = res.missingConfigReason,
                    outputFa = "پیکربندی ابزار کامل نیست.",
                    isSimulated = false,
                    createdAtEpochMs = now,
                    parentExecutionId = request.parentExecutionId,
                    handedOffFromRole = request.handedOffFromRole,
                    toolExecutionOutcome = "TOOL_UNCONFIGURED",
                )
            }
            is CoreAgentToolResult.Failed -> {
                updateProgress(
                    CoreAgentExecutionProgress(
                        executionId = executionId,
                        projectId = request.projectId,
                        role = request.role,
                        phase = CoreAgentStepPhase.FAILED,
                        completedSteps = 0,
                        totalSteps = 1,
                        currentTool = toolId,
                    )
                )
                CoreAgentExecutionRecord(
                    executionId = executionId,
                    projectId = request.projectId,
                    role = request.role,
                    toolEvaluated = toolId,
                    status = CoreAgentExecutionStatus.FAILED,
                    outputEn = "Tool '$toolId' failed after ${attempt + 1} attempt(s): ${res.reason}",
                    outputFa = "اجرای ابزار «$toolId» با خطا مواجه شد: ${res.reason}",
                    isSimulated = false,
                    createdAtEpochMs = now,
                    parentExecutionId = request.parentExecutionId,
                    handedOffFromRole = request.handedOffFromRole,
                    toolExecutionOutcome = "TOOL_FAILED",
                )
            }
        }
        return publishRecord(record)
    }

    private suspend fun executeWithAiRouter(
        executionId: String,
        request: CoreAgentTaskRequest,
        toolToCheck: String,
        maxRetries: Int,
        now: Long,
    ): CoreAgentExecutionRecord {
        var attempt = 0
        var routeOutcome: CoreAiRouteOutcome
        while (true) {
            routeOutcome = aiModelRouter.routeAndExecute(
                CoreTaskRoutingRequest(
                    persona = request.role.defaultPersona,
                    taskTitle = request.taskTitle.ifBlank { "${request.role.name} • ${request.projectId}" },
                    prompt = request.prompt,
                    complexity = request.role.defaultComplexity,
                    requiresCoding = request.role.requiresCoding,
                    requiresMultilingualFaEn = true,
                    requiredModalities = setOf(CoreAiModality.TEXT),
                    dataClassification = request.dataClassification,
                    explicitSensitiveDataAuthorized = request.explicitSensitiveDataAuthorized,
                )
            )
            if (routeOutcome !is CoreAiRouteOutcome.PausedQuotaOrProviderUnavailable || attempt >= maxRetries) {
                break
            }
            attempt++
        }

        val record = when (val outcome = routeOutcome) {
            is CoreAiRouteOutcome.Success -> {
                updateProgress(
                    CoreAgentExecutionProgress(
                        executionId = executionId,
                        projectId = request.projectId,
                        role = request.role,
                        phase = CoreAgentStepPhase.COMPLETED,
                        completedSteps = 1,
                        totalSteps = 1,
                        currentTool = toolToCheck,
                    )
                )
                CoreAgentExecutionRecord(
                    executionId = executionId,
                    projectId = request.projectId,
                    role = request.role,
                    toolEvaluated = toolToCheck,
                    status = CoreAgentExecutionStatus.COMPLETED,
                    outputEn = outcome.outputEn,
                    outputFa = outcome.outputFa,
                    providerId = outcome.providerId,
                    modelId = outcome.modelId,
                    isSimulated = outcome.isSimulatedExecution,
                    createdAtEpochMs = now,
                    parentExecutionId = request.parentExecutionId,
                    handedOffFromRole = request.handedOffFromRole,
                    toolExecutionOutcome = "AI_REASONING_COMPLETED",
                )
            }

            is CoreAiRouteOutcome.PaidApprovalRequired -> {
                updateProgress(
                    CoreAgentExecutionProgress(
                        executionId = executionId,
                        projectId = request.projectId,
                        role = request.role,
                        phase = CoreAgentStepPhase.AWAITING_APPROVAL,
                        completedSteps = 0,
                        totalSteps = 1,
                        currentTool = toolToCheck,
                    )
                )
                CoreAgentExecutionRecord(
                    executionId = executionId,
                    projectId = request.projectId,
                    role = request.role,
                    toolEvaluated = toolToCheck,
                    status = CoreAgentExecutionStatus.AWAITING_HUMAN_APPROVAL,
                    outputEn = outcome.proposal.reasonEn,
                    outputFa = outcome.proposal.reasonFa,
                    isSimulated = outcome.proposal.isSimulated,
                    createdAtEpochMs = now,
                    parentExecutionId = request.parentExecutionId,
                    handedOffFromRole = request.handedOffFromRole,
                )
            }

            is CoreAiRouteOutcome.PrivacyAuthorizationRequired -> {
                updateProgress(
                    CoreAgentExecutionProgress(
                        executionId = executionId,
                        projectId = request.projectId,
                        role = request.role,
                        phase = CoreAgentStepPhase.FAILED,
                        completedSteps = 0,
                        totalSteps = 1,
                        currentTool = toolToCheck,
                    )
                )
                CoreAgentExecutionRecord(
                    executionId = executionId,
                    projectId = request.projectId,
                    role = request.role,
                    toolEvaluated = toolToCheck,
                    status = CoreAgentExecutionStatus.BLOCKED_SECURITY_POLICY,
                    outputEn = outcome.messageEn,
                    outputFa = outcome.messageFa,
                    isSimulated = false,
                    createdAtEpochMs = now,
                    parentExecutionId = request.parentExecutionId,
                    handedOffFromRole = request.handedOffFromRole,
                )
            }

            is CoreAiRouteOutcome.PausedQuotaOrProviderUnavailable -> {
                updateProgress(
                    CoreAgentExecutionProgress(
                        executionId = executionId,
                        projectId = request.projectId,
                        role = request.role,
                        phase = CoreAgentStepPhase.FAILED,
                        completedSteps = 0,
                        totalSteps = 1,
                        currentTool = toolToCheck,
                    )
                )
                CoreAgentExecutionRecord(
                    executionId = executionId,
                    projectId = request.projectId,
                    role = request.role,
                    toolEvaluated = toolToCheck,
                    status = CoreAgentExecutionStatus.PAUSED_QUOTA_OR_UNAVAILABLE,
                    outputEn = outcome.messageEn,
                    outputFa = outcome.messageFa,
                    isSimulated = false,
                    createdAtEpochMs = now,
                    parentExecutionId = request.parentExecutionId,
                    handedOffFromRole = request.handedOffFromRole,
                )
            }
        }

        return publishRecord(record)
    }

    override suspend fun resolvePendingApproval(
        executionId: String,
        approved: Boolean,
    ): CoreAgentExecutionRecord? {
        val original = synchronized(pendingRequests) { pendingRequests.remove(executionId) } ?: return null
        if (!approved) {
            updateProgress(
                CoreAgentExecutionProgress(
                    executionId = executionId,
                    projectId = original.projectId,
                    role = original.role,
                    phase = CoreAgentStepPhase.CANCELLED,
                    completedSteps = 0,
                    totalSteps = 1,
                    currentTool = original.requestedTool,
                    isCancelled = true,
                )
            )
            val rejected = CoreAgentExecutionRecord(
                executionId = executionId,
                projectId = original.projectId,
                role = original.role,
                toolEvaluated = original.requestedTool ?: original.role.allowedTools.first(),
                status = CoreAgentExecutionStatus.REJECTED_BY_HUMAN,
                outputEn = "Execution '$executionId' rejected by human gate.",
                outputFa = "اجرای «$executionId» توسط دروازه انسانی رد شد.",
                isSimulated = false,
                createdAtEpochMs = System.currentTimeMillis(),
                parentExecutionId = original.parentExecutionId,
                handedOffFromRole = original.handedOffFromRole,
            )
            return publishRecord(rejected)
        }
        return executeAgentTask(original.copy(humanApprovalToken = "human-approved-$executionId"))
    }

    @Synchronized
    private fun publishRecord(record: CoreAgentExecutionRecord): CoreAgentExecutionRecord {
        executionsFlow.value = listOf(record) + executionsFlow.value.filterNot { it.executionId == record.executionId }
        return record
    }

    @Synchronized
    private fun updateProgress(progress: CoreAgentExecutionProgress) {
        progressFlow.value = listOf(progress) + progressFlow.value.filterNot { it.executionId == progress.executionId }
    }

    @Synchronized
    private fun publishHandoff(handoff: CoreAgentHandoffRecord) {
        handoffsFlow.value = listOf(handoff) + handoffsFlow.value
    }
}
