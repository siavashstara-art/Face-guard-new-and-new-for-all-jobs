package com.afrina.core.workflow

import com.afrina.core.agent.CoreAgentExecutionStatus
import com.afrina.core.agent.CoreAgentExecutor
import com.afrina.core.agent.CoreAgentRole
import com.afrina.core.agent.CoreAgentTaskRequest
import com.afrina.core.security.CoreActorPrincipal
import com.afrina.core.security.CoreGovernanceAction
import com.afrina.core.security.CoreSecurityDecision
import com.afrina.core.security.CoreSecurityPolicyEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

enum class WorkflowExecutionMode {
    LOCAL_DRY_RUN_SANDBOX,
    CONFIGURED_REMOTE_CONTROL_PLANE,
}

enum class WorkflowStepKind {
    AGENT_REASONING,
    POLICY_VERIFICATION,
    REMOTE_BUILD_OR_DEPLOY,
}

enum class WorkflowStepStatus {
    PENDING,
    RUNNING,
    AWAITING_APPROVAL,
    COMPLETED,
    FAILED,
    SKIPPED_CANCELLED,
}

enum class WorkflowRunStatus {
    RUNNING,
    PAUSED_FOR_APPROVAL,
    COMPLETED,
    FAILED_ROLLED_BACK,
    CANCELLED,
}

data class WorkflowStepSpec(
    val stepId: String,
    val title: String,
    val kind: WorkflowStepKind,
    val agentRole: CoreAgentRole = CoreAgentRole.ARCHITECT,
    val toolName: String? = null,
    val prompt: String = "",
    val requiresHumanApproval: Boolean = false,
    val dependsOnStepIds: List<String> = emptyList(),
)

data class WorkflowDefinition(
    val workflowId: String,
    val projectId: String,
    val name: String,
    val mode: WorkflowExecutionMode = WorkflowExecutionMode.LOCAL_DRY_RUN_SANDBOX,
    val steps: List<WorkflowStepSpec>,
)

data class WorkflowStepRecord(
    val stepId: String,
    val title: String,
    val status: WorkflowStepStatus,
    val outputSummary: String,
    val isSimulated: Boolean,
)

data class WorkflowRunRecord(
    val runId: String,
    val workflowId: String,
    val projectId: String,
    val mode: WorkflowExecutionMode,
    val status: WorkflowRunStatus,
    val stepRecords: List<WorkflowStepRecord>,
    val rollbackTriggered: Boolean = false,
    val isSimulated: Boolean,
    val updatedAtEpochMs: Long,
)

data class RemoteStepOutcome(
    val succeeded: Boolean,
    val summary: String,
    val isSimulated: Boolean,
)

/**
 * Pluggable step runner interface so remote CI/CD HTTP steps only run when
 * a valid remote endpoint & credential are configured.
 */
interface CoreWorkflowStepRunner {
    val isRemoteConfigured: Boolean
    suspend fun executeRemoteStep(
        definition: WorkflowDefinition,
        step: WorkflowStepSpec,
        actor: CoreActorPrincipal,
    ): RemoteStepOutcome
}

class UnconfiguredRemoteWorkflowStepRunner : CoreWorkflowStepRunner {
    override val isRemoteConfigured: Boolean = false

    override suspend fun executeRemoteStep(
        definition: WorkflowDefinition,
        step: WorkflowStepSpec,
        actor: CoreActorPrincipal,
    ): RemoteStepOutcome = RemoteStepOutcome(
        succeeded = false,
        summary = "Remote Control Plane endpoint/token unconfigured for step '${step.stepId}'.",
        isSimulated = false,
    )
}

/**
 * Stable Workflow Orchestration contract for AFRINA AI CORE.
 */
interface CoreWorkflowOrchestrator {
    fun observeRuns(): StateFlow<List<WorkflowRunRecord>>
    suspend fun executeWorkflow(
        definition: WorkflowDefinition,
        actor: CoreActorPrincipal,
        approvedStepIds: Set<String> = emptySet(),
    ): WorkflowRunRecord

    suspend fun approvePausedStep(
        runId: String,
        stepId: String,
        actor: CoreActorPrincipal,
    ): WorkflowRunRecord?

    suspend fun cancelRun(runId: String): WorkflowRunRecord?
}

class DefaultCoreWorkflowOrchestrator(
    private val agentExecutor: CoreAgentExecutor,
    private val securityPolicyEngine: CoreSecurityPolicyEngine,
    private val remoteStepRunner: CoreWorkflowStepRunner = UnconfiguredRemoteWorkflowStepRunner(),
) : CoreWorkflowOrchestrator {

    private val runsFlow = MutableStateFlow<List<WorkflowRunRecord>>(emptyList())
    private val runContexts = mutableMapOf<String, Pair<WorkflowDefinition, MutableSet<String>>>()

    override fun observeRuns(): StateFlow<List<WorkflowRunRecord>> = runsFlow.asStateFlow()

    override suspend fun executeWorkflow(
        definition: WorkflowDefinition,
        actor: CoreActorPrincipal,
        approvedStepIds: Set<String>,
    ): WorkflowRunRecord {
        val runId = "wfr-${UUID.randomUUID().toString().take(8)}"
        val approved = approvedStepIds.toMutableSet()
        synchronized(runContexts) {
            runContexts[runId] = definition to approved
        }
        return runWorkflowSteps(runId, definition, actor, approved)
    }

    override suspend fun approvePausedStep(
        runId: String,
        stepId: String,
        actor: CoreActorPrincipal,
    ): WorkflowRunRecord? {
        val context = synchronized(runContexts) { runContexts[runId] } ?: return null
        val (definition, approved) = context
        approved.add(stepId)
        return runWorkflowSteps(runId, definition, actor, approved)
    }

    override suspend fun cancelRun(runId: String): WorkflowRunRecord? {
        val current = runsFlow.value.firstOrNull { it.runId == runId } ?: return null
        val cancelledSteps = current.stepRecords.map { step ->
            if (step.status == WorkflowStepStatus.COMPLETED) step
            else step.copy(status = WorkflowStepStatus.SKIPPED_CANCELLED)
        }
        val updated = current.copy(
            status = WorkflowRunStatus.CANCELLED,
            stepRecords = cancelledSteps,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        publishRun(updated)
        return updated
    }

    private suspend fun runWorkflowSteps(
        runId: String,
        definition: WorkflowDefinition,
        actor: CoreActorPrincipal,
        approvedStepIds: Set<String>,
    ): WorkflowRunRecord {
        val stepResults = mutableListOf<WorkflowStepRecord>()
        val completedIds = mutableSetOf<String>()
        var pausedForApproval = false
        var failed = false
        var anySimulated = definition.mode == WorkflowExecutionMode.LOCAL_DRY_RUN_SANDBOX

        for (step in definition.steps) {
            if (failed || pausedForApproval) {
                stepResults += WorkflowStepRecord(
                    stepId = step.stepId,
                    title = step.title,
                    status = WorkflowStepStatus.PENDING,
                    outputSummary = if (failed) "Aborted due to earlier step failure." else "Waiting on prior approval gate.",
                    isSimulated = anySimulated,
                )
                continue
            }

            // Dependency check
            val missingDeps = step.dependsOnStepIds.filterNot { it in completedIds }
            if (missingDeps.isNotEmpty()) {
                failed = true
                stepResults += WorkflowStepRecord(
                    stepId = step.stepId,
                    title = step.title,
                    status = WorkflowStepStatus.FAILED,
                    outputSummary = "Unmet step dependencies: ${missingDeps.joinToString()}",
                    isSimulated = false,
                )
                continue
            }

            // Human gate check
            if (step.requiresHumanApproval && step.stepId !in approvedStepIds) {
                pausedForApproval = true
                stepResults += WorkflowStepRecord(
                    stepId = step.stepId,
                    title = step.title,
                    status = WorkflowStepStatus.AWAITING_APPROVAL,
                    outputSummary = "Paused: step '${step.title}' requires explicit human approval.",
                    isSimulated = false,
                )
                continue
            }

            when (step.kind) {
                WorkflowStepKind.POLICY_VERIFICATION -> {
                    val decision = securityPolicyEngine.evaluateGovernanceAction(
                        actor = actor,
                        action = CoreGovernanceAction.INVOKE_CUSTOMER_AI_WORKSPACE,
                    )
                    if (decision is CoreSecurityDecision.Allowed) {
                        completedIds += step.stepId
                        stepResults += WorkflowStepRecord(
                            stepId = step.stepId,
                            title = step.title,
                            status = WorkflowStepStatus.COMPLETED,
                            outputSummary = decision.reasonEn,
                            isSimulated = false,
                        )
                    } else {
                        val denied = decision as CoreSecurityDecision.Denied
                        failed = true
                        stepResults += WorkflowStepRecord(
                            stepId = step.stepId,
                            title = step.title,
                            status = WorkflowStepStatus.FAILED,
                            outputSummary = denied.reasonEn,
                            isSimulated = false,
                        )
                    }
                }

                WorkflowStepKind.AGENT_REASONING -> {
                    val exec = agentExecutor.executeAgentTask(
                        CoreAgentTaskRequest(
                            actor = actor,
                            projectId = definition.projectId,
                            role = step.agentRole,
                            taskTitle = step.title,
                            prompt = step.prompt,
                            requestedTool = step.toolName,
                            humanApprovalToken = if (step.stepId in approvedStepIds) "workflow-step-${step.stepId}" else null,
                        )
                    )
                    if (exec.isSimulated) anySimulated = true
                    when (exec.status) {
                        CoreAgentExecutionStatus.COMPLETED -> {
                            completedIds += step.stepId
                            stepResults += WorkflowStepRecord(
                                stepId = step.stepId,
                                title = step.title,
                                status = WorkflowStepStatus.COMPLETED,
                                outputSummary = exec.outputEn,
                                isSimulated = exec.isSimulated,
                            )
                        }
                        CoreAgentExecutionStatus.AWAITING_HUMAN_APPROVAL -> {
                            pausedForApproval = true
                            stepResults += WorkflowStepRecord(
                                stepId = step.stepId,
                                title = step.title,
                                status = WorkflowStepStatus.AWAITING_APPROVAL,
                                outputSummary = exec.outputEn,
                                isSimulated = exec.isSimulated,
                            )
                        }
                        else -> {
                            failed = true
                            stepResults += WorkflowStepRecord(
                                stepId = step.stepId,
                                title = step.title,
                                status = WorkflowStepStatus.FAILED,
                                outputSummary = exec.outputEn,
                                isSimulated = exec.isSimulated,
                            )
                        }
                    }
                }

                WorkflowStepKind.REMOTE_BUILD_OR_DEPLOY -> {
                    if (definition.mode == WorkflowExecutionMode.CONFIGURED_REMOTE_CONTROL_PLANE && !remoteStepRunner.isRemoteConfigured) {
                        failed = true
                        stepResults += WorkflowStepRecord(
                            stepId = step.stepId,
                            title = step.title,
                            status = WorkflowStepStatus.FAILED,
                            outputSummary = "Remote control plane runner is not configured (missing HTTPS endpoint or token).",
                            isSimulated = false,
                        )
                    } else if (definition.mode == WorkflowExecutionMode.LOCAL_DRY_RUN_SANDBOX) {
                        anySimulated = true
                        completedIds += step.stepId
                        stepResults += WorkflowStepRecord(
                            stepId = step.stepId,
                            title = step.title,
                            status = WorkflowStepStatus.COMPLETED,
                            outputSummary = "[Dry-Run Sandbox] Validated step '${step.title}' without modifying external VPS.",
                            isSimulated = true,
                        )
                    } else {
                        val remote = remoteStepRunner.executeRemoteStep(definition, step, actor)
                        if (remote.isSimulated) anySimulated = true
                        if (remote.succeeded) {
                            completedIds += step.stepId
                            stepResults += WorkflowStepRecord(
                                stepId = step.stepId,
                                title = step.title,
                                status = WorkflowStepStatus.COMPLETED,
                                outputSummary = remote.summary,
                                isSimulated = remote.isSimulated,
                            )
                        } else {
                            failed = true
                            stepResults += WorkflowStepRecord(
                                stepId = step.stepId,
                                title = step.title,
                                status = WorkflowStepStatus.FAILED,
                                outputSummary = remote.summary,
                                isSimulated = remote.isSimulated,
                            )
                        }
                    }
                }
            }
        }

        val finalStatus = when {
            failed -> WorkflowRunStatus.FAILED_ROLLED_BACK
            pausedForApproval -> WorkflowRunStatus.PAUSED_FOR_APPROVAL
            else -> WorkflowRunStatus.COMPLETED
        }

        val runRecord = WorkflowRunRecord(
            runId = runId,
            workflowId = definition.workflowId,
            projectId = definition.projectId,
            mode = definition.mode,
            status = finalStatus,
            stepRecords = stepResults,
            rollbackTriggered = failed,
            isSimulated = anySimulated,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        publishRun(runRecord)
        return runRecord
    }

    @Synchronized
    private fun publishRun(record: WorkflowRunRecord) {
        runsFlow.value = listOf(record) + runsFlow.value.filterNot { it.runId == record.runId }
    }
}
