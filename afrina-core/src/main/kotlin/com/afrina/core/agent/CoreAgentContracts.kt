package com.afrina.core.agent

import com.afrina.core.routing.CoreAiModality
import com.afrina.core.routing.CoreAiModelRouter
import com.afrina.core.routing.CoreAiRouteOutcome
import com.afrina.core.routing.CoreDataClassification
import com.afrina.core.routing.CorePersonaRole
import com.afrina.core.routing.CoreTaskComplexity
import com.afrina.core.routing.CoreTaskRoutingRequest
import com.afrina.core.security.CoreActorPrincipal
import com.afrina.core.security.CoreGovernanceAction
import com.afrina.core.security.CoreSecurityPolicyEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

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
    AWAITING_HUMAN_APPROVAL,
    REJECTED_BY_HUMAN,
    BLOCKED_SECURITY_POLICY,
    PAUSED_QUOTA_OR_UNAVAILABLE,
}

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
)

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
 * Stable Agent Execution contract for AFRINA AI CORE.
 */
interface CoreAgentExecutor {
    fun observeExecutions(): StateFlow<List<CoreAgentExecutionRecord>>
    suspend fun executeAgentTask(request: CoreAgentTaskRequest): CoreAgentExecutionRecord
    suspend fun resolvePendingApproval(executionId: String, approved: Boolean): CoreAgentExecutionRecord?
}

class DefaultCoreAgentExecutor(
    private val aiModelRouter: CoreAiModelRouter,
    private val securityPolicyEngine: CoreSecurityPolicyEngine,
    private val toolGuard: CoreToolExecutionGuard = DefaultCoreToolExecutionGuard(),
) : CoreAgentExecutor {

    private val executionsFlow = MutableStateFlow<List<CoreAgentExecutionRecord>>(emptyList())
    private val pendingRequests = mutableMapOf<String, CoreAgentTaskRequest>()

    override fun observeExecutions(): StateFlow<List<CoreAgentExecutionRecord>> =
        executionsFlow.asStateFlow()

    override suspend fun executeAgentTask(request: CoreAgentTaskRequest): CoreAgentExecutionRecord {
        val now = System.currentTimeMillis()
        val executionId = "aexec-${UUID.randomUUID().toString().take(8)}"
        val toolToCheck = request.requestedTool ?: request.role.allowedTools.first()

        // 1. Check edition/governance security rules before running engineering/security tools
        val govAction = if (request.role.requiresCoding) {
            CoreGovernanceAction.PROPOSE_CODE
        } else {
            CoreGovernanceAction.INVOKE_CUSTOMER_AI_WORKSPACE
        }
        if (request.actor.edition == com.afrina.core.security.CoreEditionKind.CUSTOMER_STANDARD &&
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
                        outputEn = (deployDecision as com.afrina.core.security.CoreSecurityDecision.Denied).reasonEn,
                        outputFa = deployDecision.reasonFa,
                        isSimulated = false,
                        createdAtEpochMs = now,
                    )
                )
            }
        }
        val actionDecision = securityPolicyEngine.evaluateGovernanceAction(
            actor = request.actor,
            action = govAction,
        )
        if (!actionDecision.isAllowed && request.actor.edition == com.afrina.core.security.CoreEditionKind.CUSTOMER_STANDARD && request.role.requiresCoding) {
            val denied = actionDecision as com.afrina.core.security.CoreSecurityDecision.Denied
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
                    )
                )
            }
            is CoreToolGuardDecision.RequiresHumanApproval -> {
                synchronized(pendingRequests) {
                    pendingRequests[executionId] = request
                }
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
                    )
                )
            }
            CoreToolGuardDecision.Permitted -> Unit
        }

        // 3. Route through CoreAiModelRouter
        val routeOutcome = aiModelRouter.routeAndExecute(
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

        val record = when (routeOutcome) {
            is CoreAiRouteOutcome.Success -> CoreAgentExecutionRecord(
                executionId = executionId,
                projectId = request.projectId,
                role = request.role,
                toolEvaluated = toolToCheck,
                status = CoreAgentExecutionStatus.COMPLETED,
                outputEn = routeOutcome.outputEn,
                outputFa = routeOutcome.outputFa,
                providerId = routeOutcome.providerId,
                modelId = routeOutcome.modelId,
                isSimulated = routeOutcome.isSimulatedExecution,
                createdAtEpochMs = now,
            )

            is CoreAiRouteOutcome.PaidApprovalRequired -> CoreAgentExecutionRecord(
                executionId = executionId,
                projectId = request.projectId,
                role = request.role,
                toolEvaluated = toolToCheck,
                status = CoreAgentExecutionStatus.AWAITING_HUMAN_APPROVAL,
                outputEn = routeOutcome.proposal.reasonEn,
                outputFa = routeOutcome.proposal.reasonFa,
                isSimulated = routeOutcome.proposal.isSimulated,
                createdAtEpochMs = now,
            )

            is CoreAiRouteOutcome.PrivacyAuthorizationRequired -> CoreAgentExecutionRecord(
                executionId = executionId,
                projectId = request.projectId,
                role = request.role,
                toolEvaluated = toolToCheck,
                status = CoreAgentExecutionStatus.BLOCKED_SECURITY_POLICY,
                outputEn = routeOutcome.messageEn,
                outputFa = routeOutcome.messageFa,
                isSimulated = false,
                createdAtEpochMs = now,
            )

            is CoreAiRouteOutcome.PausedQuotaOrProviderUnavailable -> CoreAgentExecutionRecord(
                executionId = executionId,
                projectId = request.projectId,
                role = request.role,
                toolEvaluated = toolToCheck,
                status = CoreAgentExecutionStatus.PAUSED_QUOTA_OR_UNAVAILABLE,
                outputEn = routeOutcome.messageEn,
                outputFa = routeOutcome.messageFa,
                isSimulated = false,
                createdAtEpochMs = now,
            )
        }

        return publishRecord(record)
    }

    override suspend fun resolvePendingApproval(
        executionId: String,
        approved: Boolean,
    ): CoreAgentExecutionRecord? {
        val original = synchronized(pendingRequests) { pendingRequests.remove(executionId) } ?: return null
        if (!approved) {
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
}
