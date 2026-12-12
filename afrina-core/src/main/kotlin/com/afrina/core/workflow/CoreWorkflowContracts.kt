package com.afrina.core.workflow

import com.afrina.core.agent.CoreAgentExecutionStatus
import com.afrina.core.agent.CoreAgentExecutor
import com.afrina.core.agent.CoreAgentRole
import com.afrina.core.agent.CoreAgentTaskRequest
import com.afrina.core.integration.CoreExternalAppGateway
import com.afrina.core.memory.CoreMemoryLayer
import com.afrina.core.memory.CoreMemorySourceKind
import com.afrina.core.memory.CoreMemoryStore
import com.afrina.core.routing.CoreAiModality
import com.afrina.core.routing.CoreAiModelRouter
import com.afrina.core.routing.CoreAiRouteOutcome
import com.afrina.core.routing.CoreDataClassification
import com.afrina.core.routing.CorePersonaRole
import com.afrina.core.routing.CoreTaskComplexity
import com.afrina.core.routing.CoreTaskRoutingRequest
import com.afrina.core.security.CoreActorPrincipal
import com.afrina.core.security.CoreGovernanceAction
import com.afrina.core.security.CoreRolePermission
import com.afrina.core.security.CoreSecurityDecision
import com.afrina.core.security.CoreSecurityPolicyEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class WorkflowExecutionMode {
    LOCAL_DRY_RUN_SANDBOX,
    CONFIGURED_REMOTE_CONTROL_PLANE,
}

enum class WorkflowStepKind {
    AGENT_REASONING,
    POLICY_VERIFICATION,
    REMOTE_BUILD_OR_DEPLOY,
    AI_ROUTER_TASK,
    MEMORY_OPERATION,
    EXTERNAL_APP_ACTION,
}

enum class WorkflowStepStatus {
    PENDING,
    RUNNING,
    AWAITING_APPROVAL,
    COMPLETED,
    FAILED,
    SKIPPED_CANCELLED,
    SKIPPED_CONDITION,
}

enum class WorkflowRunStatus {
    RUNNING,
    PAUSED_FOR_APPROVAL,
    COMPLETED,
    FAILED_ROLLED_BACK,
    CANCELLED,
    INTERRUPTED_RECOVERABLE,
}

sealed interface WorkflowStepCondition {
    data object Always : WorkflowStepCondition
    data class OnStepSucceeded(val stepId: String) : WorkflowStepCondition
    data class ContextEquals(val key: String, val expectedValue: String) : WorkflowStepCondition
    data class ContextKeyPresent(val key: String) : WorkflowStepCondition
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
    val condition: WorkflowStepCondition = WorkflowStepCondition.Always,
    val maxRetries: Int = 0,
    val retryDelayMs: Long = 25L,
    val requiredPermission: CoreRolePermission? = null,
    val contextKey: String? = null,
    val personaRole: CorePersonaRole = CorePersonaRole.ARCHITECT_STRATEGIST,
)

data class WorkflowDefinition(
    val workflowId: String,
    val projectId: String,
    val name: String,
    val mode: WorkflowExecutionMode = WorkflowExecutionMode.LOCAL_DRY_RUN_SANDBOX,
    val steps: List<WorkflowStepSpec>,
    val appId: String = "afrina_core",
    val templateId: String? = null,
    val initialContext: Map<String, String> = emptyMap(),
)

data class WorkflowStepRecord(
    val stepId: String,
    val title: String,
    val status: WorkflowStepStatus,
    val outputSummary: String,
    val isSimulated: Boolean,
    val attempts: Int = 1,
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
    val appId: String = "afrina_core",
    val startedByActorId: String = "founder",
    val approvedStepIds: Set<String> = emptySet(),
    val contextVariables: Map<String, String> = emptyMap(),
    val templateId: String? = null,
    val createdAtEpochMs: Long = updatedAtEpochMs,
)

data class WorkflowProgressSnapshot(
    val runId: String,
    val workflowId: String,
    val appId: String,
    val currentStepId: String?,
    val completedSteps: Int,
    val totalSteps: Int,
    val percentComplete: Int,
    val status: WorkflowRunStatus,
    val updatedAtEpochMs: Long,
)

data class WorkflowTemplateDescriptor(
    val templateId: String,
    val name: String,
    val description: String,
    val allowedAppIds: Set<String> = emptySet(),
    val defaultMode: WorkflowExecutionMode = WorkflowExecutionMode.LOCAL_DRY_RUN_SANDBOX,
    val stepTemplates: List<WorkflowStepSpec>,
)

enum class WorkflowScheduleKind {
    ONE_SHOT_DELAYED,
    PERIODIC_INTERVAL,
}

enum class WorkflowScheduleStatus {
    SCHEDULED,
    TRIGGERED,
    CANCELLED,
    COMPLETED,
}

data class CoreWorkflowScheduleRequest(
    val scheduleId: String = "wfs-${UUID.randomUUID().toString().take(8)}",
    val appId: String = "afrina_core",
    val definition: WorkflowDefinition,
    val actor: CoreActorPrincipal,
    val kind: WorkflowScheduleKind,
    val initialDelayMs: Long,
    val intervalMs: Long? = null,
)

data class WorkflowScheduleRecord(
    val scheduleId: String,
    val workflowId: String,
    val appId: String,
    val kind: WorkflowScheduleKind,
    val status: WorkflowScheduleStatus,
    val nextRunAtEpochMs: Long,
    val intervalMs: Long? = null,
    val lastRunId: String? = null,
    val updatedAtEpochMs: Long,
)

interface WorkflowRunStore {
    suspend fun saveRun(record: WorkflowRunRecord, definition: WorkflowDefinition?)
    suspend fun loadAllRuns(): List<Pair<WorkflowRunRecord, WorkflowDefinition?>>
    suspend fun markActiveRunsInterruptedRecoverable(): Int
    suspend fun saveSchedule(record: WorkflowScheduleRecord) {}
    suspend fun loadSchedules(): List<WorkflowScheduleRecord> = emptyList()
}

interface CoreWorkflowScheduler {
    val isDurableBackgroundEngine: Boolean
    fun observeSchedules(): StateFlow<List<WorkflowScheduleRecord>>
    suspend fun hydrateSchedules(records: List<WorkflowScheduleRecord>) {}
    suspend fun schedule(
        request: CoreWorkflowScheduleRequest,
        onTrigger: suspend (WorkflowDefinition, CoreActorPrincipal) -> WorkflowRunRecord,
    ): Result<WorkflowScheduleRecord>

    suspend fun cancelSchedule(scheduleId: String): Boolean
}

class InProcessWorkflowScheduler(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val store: WorkflowRunStore? = null,
) : CoreWorkflowScheduler {
    override val isDurableBackgroundEngine: Boolean = false

    private val schedulesFlow = MutableStateFlow<List<WorkflowScheduleRecord>>(emptyList())
    private val jobs = ConcurrentHashMap<String, Job>()

    override fun observeSchedules(): StateFlow<List<WorkflowScheduleRecord>> = schedulesFlow.asStateFlow()

    override suspend fun hydrateSchedules(records: List<WorkflowScheduleRecord>) {
        schedulesFlow.value = records
    }

    override suspend fun schedule(
        request: CoreWorkflowScheduleRequest,
        onTrigger: suspend (WorkflowDefinition, CoreActorPrincipal) -> WorkflowRunRecord,
    ): Result<WorkflowScheduleRecord> {
        if (request.initialDelayMs < 0L) {
            return Result.failure(IllegalArgumentException("initialDelayMs must be non-negative."))
        }
        if (request.kind == WorkflowScheduleKind.PERIODIC_INTERVAL && (request.intervalMs == null || request.intervalMs <= 0L)) {
            return Result.failure(IllegalArgumentException("PERIODIC_INTERVAL requires positive intervalMs."))
        }
        jobs.remove(request.scheduleId)?.cancel()
        val now = System.currentTimeMillis()
        val initialRecord = WorkflowScheduleRecord(
            scheduleId = request.scheduleId,
            workflowId = request.definition.workflowId,
            appId = request.appId,
            kind = request.kind,
            status = WorkflowScheduleStatus.SCHEDULED,
            nextRunAtEpochMs = now + request.initialDelayMs,
            intervalMs = request.intervalMs,
            lastRunId = null,
            updatedAtEpochMs = now,
        )
        publishSchedule(initialRecord)
        store?.saveSchedule(initialRecord)

        val job = scope.launch {
            delay(request.initialDelayMs)
            when (request.kind) {
                WorkflowScheduleKind.ONE_SHOT_DELAYED -> {
                    if (!isActive) return@launch
                    val run = onTrigger(request.definition, request.actor)
                    val done = initialRecord.copy(
                        status = WorkflowScheduleStatus.COMPLETED,
                        lastRunId = run.runId,
                        updatedAtEpochMs = System.currentTimeMillis(),
                    )
                    publishSchedule(done)
                    store?.saveSchedule(done)
                }
                WorkflowScheduleKind.PERIODIC_INTERVAL -> {
                    val period = request.intervalMs ?: return@launch
                    while (isActive) {
                        val run = onTrigger(request.definition, request.actor)
                        val tickTime = System.currentTimeMillis()
                        val ticked = initialRecord.copy(
                            status = WorkflowScheduleStatus.TRIGGERED,
                            nextRunAtEpochMs = tickTime + period,
                            lastRunId = run.runId,
                            updatedAtEpochMs = tickTime,
                        )
                        publishSchedule(ticked)
                        store?.saveSchedule(ticked)
                        delay(period)
                    }
                }
            }
        }
        jobs[request.scheduleId] = job
        return Result.success(initialRecord)
    }

    override suspend fun cancelSchedule(scheduleId: String): Boolean {
        val job = jobs.remove(scheduleId)
        job?.cancel()
        val current = schedulesFlow.value.firstOrNull { it.scheduleId == scheduleId } ?: return job != null
        val cancelled = current.copy(
            status = WorkflowScheduleStatus.CANCELLED,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        publishSchedule(cancelled)
        store?.saveSchedule(cancelled)
        return true
    }

    @Synchronized
    private fun publishSchedule(record: WorkflowScheduleRecord) {
        schedulesFlow.value = listOf(record) + schedulesFlow.value.filterNot { it.scheduleId == record.scheduleId }
    }
}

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
    fun observeProgress(): StateFlow<Map<String, WorkflowProgressSnapshot>> =
        MutableStateFlow(emptyMap())

    fun observeTemplates(): StateFlow<List<WorkflowTemplateDescriptor>> =
        MutableStateFlow(emptyList())

    fun observeSchedules(): StateFlow<List<WorkflowScheduleRecord>> =
        MutableStateFlow(emptyList())

    fun registerTemplate(template: WorkflowTemplateDescriptor) {}
    fun instantiateTemplate(
        templateId: String,
        projectId: String,
        appId: String = "afrina_core",
        overrides: Map<String, String> = emptyMap(),
    ): Result<WorkflowDefinition> =
        Result.failure(IllegalStateException("Template registry not implemented."))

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

    suspend fun resumeRun(
        runId: String,
        actor: CoreActorPrincipal,
    ): WorkflowRunRecord? = null

    suspend fun hydrateAndRecoverInterruptedRuns(): List<WorkflowRunRecord> = emptyList()

    suspend fun cancelRun(runId: String): WorkflowRunRecord?

    suspend fun scheduleWorkflow(request: CoreWorkflowScheduleRequest): Result<WorkflowScheduleRecord> =
        Result.failure(IllegalStateException("Workflow scheduler not configured."))

    suspend fun cancelSchedule(scheduleId: String): Boolean = false
}

class DefaultCoreWorkflowOrchestrator(
    private val agentExecutor: CoreAgentExecutor,
    private val securityPolicyEngine: CoreSecurityPolicyEngine,
    private val remoteStepRunner: CoreWorkflowStepRunner = UnconfiguredRemoteWorkflowStepRunner(),
    private val aiRouter: CoreAiModelRouter? = null,
    private val memoryStore: CoreMemoryStore? = null,
    private val externalAppGateway: CoreExternalAppGateway? = null,
    private val runStore: WorkflowRunStore? = null,
    private val scheduler: CoreWorkflowScheduler = InProcessWorkflowScheduler(),
) : CoreWorkflowOrchestrator {

    private val runsFlow = MutableStateFlow<List<WorkflowRunRecord>>(emptyList())
    private val progressFlow = MutableStateFlow<Map<String, WorkflowProgressSnapshot>>(emptyMap())
    private val templatesFlow = MutableStateFlow<List<WorkflowTemplateDescriptor>>(emptyList())

    private val runContexts = ConcurrentHashMap<String, MutableRunContext>()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val cancelledRunIds = ConcurrentHashMap.newKeySet<String>()
    private val templatesById = linkedMapOf<String, WorkflowTemplateDescriptor>()

    private data class MutableRunContext(
        val definition: WorkflowDefinition,
        val approvedStepIds: MutableSet<String>,
        val contextVars: MutableMap<String, String>,
        val startedByActorId: String,
        val createdAtEpochMs: Long,
    )

    override fun observeRuns(): StateFlow<List<WorkflowRunRecord>> = runsFlow.asStateFlow()
    override fun observeProgress(): StateFlow<Map<String, WorkflowProgressSnapshot>> = progressFlow.asStateFlow()
    override fun observeTemplates(): StateFlow<List<WorkflowTemplateDescriptor>> = templatesFlow.asStateFlow()
    override fun observeSchedules(): StateFlow<List<WorkflowScheduleRecord>> = scheduler.observeSchedules()

    @Synchronized
    override fun registerTemplate(template: WorkflowTemplateDescriptor) {
        templatesById[template.templateId] = template
        templatesFlow.value = templatesById.values.toList()
    }

    @Synchronized
    override fun instantiateTemplate(
        templateId: String,
        projectId: String,
        appId: String,
        overrides: Map<String, String>,
    ): Result<WorkflowDefinition> {
        val template = templatesById[templateId]
            ?: return Result.failure(IllegalArgumentException("Workflow template '$templateId' is not registered."))
        if (template.allowedAppIds.isNotEmpty() && appId !in template.allowedAppIds) {
            return Result.failure(SecurityException("Application '$appId' is not authorized to use template '$templateId'."))
        }
        val renderedSteps = template.stepTemplates.map { step ->
            var prompt = step.prompt
            for ((k, v) in overrides) {
                prompt = prompt.replace("{{$k}}", v)
            }
            step.copy(prompt = prompt)
        }
        return Result.success(
            WorkflowDefinition(
                workflowId = "${template.templateId}-${UUID.randomUUID().toString().take(6)}",
                projectId = projectId,
                name = template.name,
                mode = template.defaultMode,
                steps = renderedSteps,
                appId = appId,
                templateId = template.templateId,
                initialContext = overrides,
            )
        )
    }

    override suspend fun hydrateAndRecoverInterruptedRuns(): List<WorkflowRunRecord> {
        val store = runStore ?: return emptyList()
        store.markActiveRunsInterruptedRecoverable()
        val loaded = store.loadAllRuns()
        val loadedSchedules = store.loadSchedules()
        scheduler.hydrateSchedules(loadedSchedules)

        loaded.forEach { (record, def) ->
            if (def != null) {
                runContexts[record.runId] = MutableRunContext(
                    definition = def,
                    approvedStepIds = record.approvedStepIds.toMutableSet(),
                    contextVars = record.contextVariables.toMutableMap(),
                    startedByActorId = record.startedByActorId,
                    createdAtEpochMs = record.createdAtEpochMs,
                )
            }
            publishRun(record, def, persist = false)
        }
        return loaded.map { it.first }
    }

    override suspend fun executeWorkflow(
        definition: WorkflowDefinition,
        actor: CoreActorPrincipal,
        approvedStepIds: Set<String>,
    ): WorkflowRunRecord {
        val runId = "wfr-${UUID.randomUUID().toString().take(8)}"
        val now = System.currentTimeMillis()
        val ctx = MutableRunContext(
            definition = definition,
            approvedStepIds = approvedStepIds.toMutableSet(),
            contextVars = definition.initialContext.toMutableMap(),
            startedByActorId = actor.actorId,
            createdAtEpochMs = now,
        )
        runContexts[runId] = ctx
        currentCoroutineContext()[Job]?.let { activeJobs[runId] = it }
        return try {
            runWorkflowSteps(runId, ctx, actor, priorCompletedRecords = emptyMap())
        } finally {
            activeJobs.remove(runId)
        }
    }

    override suspend fun approvePausedStep(
        runId: String,
        stepId: String,
        actor: CoreActorPrincipal,
    ): WorkflowRunRecord? {
        val ctx = runContexts[runId] ?: return null
        val authDecision = securityPolicyEngine.authorizeRolePermission(
            actor = actor,
            permission = CoreRolePermission.AGENT_DESTRUCTIVE_APPROVE,
            targetTenantNamespace = actor.tenantNamespace,
            appId = ctx.definition.appId,
        )
        if (authDecision is CoreSecurityDecision.Denied) {
            return null
        }
        ctx.approvedStepIds.add(stepId)
        return resumeRun(runId, actor)
    }

    override suspend fun resumeRun(
        runId: String,
        actor: CoreActorPrincipal,
    ): WorkflowRunRecord? {
        val ctx = runContexts[runId] ?: return null
        val existingRun = runsFlow.value.firstOrNull { it.runId == runId }
        val priorCompleted = existingRun?.stepRecords
            ?.filter { it.status == WorkflowStepStatus.COMPLETED }
            ?.associateBy { it.stepId }
            ?: emptyMap()
        currentCoroutineContext()[Job]?.let { activeJobs[runId] = it }
        return try {
            runWorkflowSteps(runId, ctx, actor, priorCompletedRecords = priorCompleted)
        } finally {
            activeJobs.remove(runId)
        }
    }

    override suspend fun cancelRun(runId: String): WorkflowRunRecord? {
        cancelledRunIds += runId
        activeJobs.remove(runId)?.cancel()
        val current = runsFlow.value.firstOrNull { it.runId == runId } ?: return null
        val cancelledSteps = current.stepRecords.map { step ->
            if (step.status == WorkflowStepStatus.COMPLETED || step.status == WorkflowStepStatus.SKIPPED_CONDITION) step
            else step.copy(status = WorkflowStepStatus.SKIPPED_CANCELLED)
        }
        val updated = current.copy(
            status = WorkflowRunStatus.CANCELLED,
            stepRecords = cancelledSteps,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        publishRun(updated, runContexts[runId]?.definition, persist = true)
        return updated
    }

    override suspend fun scheduleWorkflow(request: CoreWorkflowScheduleRequest): Result<WorkflowScheduleRecord> {
        val permDecision = securityPolicyEngine.authorizeRolePermission(
            actor = request.actor,
            permission = CoreRolePermission.WORKFLOW_SCHEDULE,
            targetTenantNamespace = request.actor.tenantNamespace,
            appId = request.appId,
        )
        if (permDecision is CoreSecurityDecision.Denied) {
            return Result.failure(SecurityException(permDecision.reasonEn))
        }
        return scheduler.schedule(request) { def, actor ->
            executeWorkflow(def, actor)
        }
    }

    override suspend fun cancelSchedule(scheduleId: String): Boolean =
        scheduler.cancelSchedule(scheduleId)

    private suspend fun runWorkflowSteps(
        runId: String,
        ctx: MutableRunContext,
        actor: CoreActorPrincipal,
        priorCompletedRecords: Map<String, WorkflowStepRecord>,
    ): WorkflowRunRecord {
        val definition = ctx.definition
        val stepResults = mutableListOf<WorkflowStepRecord>()
        val completedIds = priorCompletedRecords.keys.toMutableSet()
        var pausedForApproval = false
        var failed = false
        var cancelled = runId in cancelledRunIds
        var anySimulated = definition.mode == WorkflowExecutionMode.LOCAL_DRY_RUN_SANDBOX

        try {
            val steps = definition.steps
            for ((index, step) in steps.withIndex()) {
                if (runId in cancelledRunIds || !currentCoroutineContext().isActive) {
                    cancelled = true
                }
                if (cancelled) {
                    stepResults += WorkflowStepRecord(
                        stepId = step.stepId,
                        title = step.title,
                        status = WorkflowStepStatus.SKIPPED_CANCELLED,
                        outputSummary = "Skipped due to workflow cancellation.",
                        isSimulated = false,
                    )
                    continue
                }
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

                // Preserve already completed step on recovery/resume
                priorCompletedRecords[step.stepId]?.let { prev ->
                    stepResults += prev
                    continue
                }

                // Evaluate condition before checking runtime execution
                if (!evaluateCondition(step.condition, completedIds, ctx.contextVars)) {
                    stepResults += WorkflowStepRecord(
                        stepId = step.stepId,
                        title = step.title,
                        status = WorkflowStepStatus.SKIPPED_CONDITION,
                        outputSummary = "Condition ${step.condition::class.simpleName} evaluated false; step skipped cleanly.",
                        isSimulated = false,
                    )
                    publishProgressSnapshot(runId, definition, step.stepId, stepResults.size, steps.size, WorkflowRunStatus.RUNNING)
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

                // Permission-aware tool & step guard
                if (step.requiredPermission != null) {
                    val rbac = securityPolicyEngine.authorizeRolePermission(
                        actor = actor,
                        permission = step.requiredPermission,
                        targetTenantNamespace = actor.tenantNamespace,
                        appId = definition.appId,
                    )
                    if (rbac is CoreSecurityDecision.Denied) {
                        failed = true
                        stepResults += WorkflowStepRecord(
                            stepId = step.stepId,
                            title = step.title,
                            status = WorkflowStepStatus.FAILED,
                            outputSummary = "Permission denied (${step.requiredPermission.name}): ${rbac.reasonEn}",
                            isSimulated = false,
                        )
                        continue
                    }
                }

                // Human approval gate check
                if (step.requiresHumanApproval && step.stepId !in ctx.approvedStepIds) {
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

                // Emit running checkpoint prior to step execution for process-crash recovery & live progress
                val interim = WorkflowRunRecord(
                    runId = runId,
                    workflowId = definition.workflowId,
                    projectId = definition.projectId,
                    mode = definition.mode,
                    status = WorkflowRunStatus.RUNNING,
                    stepRecords = stepResults + WorkflowStepRecord(
                        stepId = step.stepId,
                        title = step.title,
                        status = WorkflowStepStatus.RUNNING,
                        outputSummary = "Executing step ${index + 1}/${steps.size}",
                        isSimulated = anySimulated,
                    ),
                    rollbackTriggered = false,
                    isSimulated = anySimulated,
                    updatedAtEpochMs = System.currentTimeMillis(),
                    appId = definition.appId,
                    startedByActorId = ctx.startedByActorId,
                    approvedStepIds = ctx.approvedStepIds.toSet(),
                    contextVariables = ctx.contextVars.toMap(),
                    templateId = definition.templateId,
                    createdAtEpochMs = ctx.createdAtEpochMs,
                )
                publishRun(interim, definition, persist = true)
                publishProgressSnapshot(runId, definition, step.stepId, completedIds.size, steps.size, WorkflowRunStatus.RUNNING)

                // Execute step with bounded retries
                val executedRecord = executeSingleStepWithRetry(
                    definition = definition,
                    step = step,
                    actor = actor,
                    ctx = ctx,
                )
                if (executedRecord.isSimulated) anySimulated = true
                when (executedRecord.status) {
                    WorkflowStepStatus.COMPLETED -> {
                        completedIds += step.stepId
                        ctx.contextVars["last_completed_step"] = step.stepId
                        stepResults += executedRecord
                    }
                    WorkflowStepStatus.AWAITING_APPROVAL -> {
                        pausedForApproval = true
                        stepResults += executedRecord
                    }
                    else -> {
                        failed = true
                        stepResults += executedRecord
                    }
                }
            }
        } catch (ce: CancellationException) {
            cancelled = true
            val existingIds = stepResults.mapTo(mutableSetOf()) { it.stepId }
            val remaining = definition.steps
                .filterNot { it.stepId in existingIds }
                .map {
                    WorkflowStepRecord(
                        stepId = it.stepId,
                        title = it.title,
                        status = WorkflowStepStatus.SKIPPED_CANCELLED,
                        outputSummary = "Cancelled mid-execution.",
                        isSimulated = false,
                    )
                }
            val cancelledRecord = WorkflowRunRecord(
                runId = runId,
                workflowId = definition.workflowId,
                projectId = definition.projectId,
                mode = definition.mode,
                status = WorkflowRunStatus.CANCELLED,
                stepRecords = stepResults + remaining,
                rollbackTriggered = false,
                isSimulated = anySimulated,
                updatedAtEpochMs = System.currentTimeMillis(),
                appId = definition.appId,
                startedByActorId = ctx.startedByActorId,
                approvedStepIds = ctx.approvedStepIds.toSet(),
                contextVariables = ctx.contextVars.toMap(),
                templateId = definition.templateId,
                createdAtEpochMs = ctx.createdAtEpochMs,
            )
            publishRun(cancelledRecord, definition, persist = true)
            publishProgressSnapshot(runId, definition, null, completedIds.size, definition.steps.size, WorkflowRunStatus.CANCELLED)
            throw ce
        }

        val finalStatus = when {
            cancelled -> WorkflowRunStatus.CANCELLED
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
            appId = definition.appId,
            startedByActorId = ctx.startedByActorId,
            approvedStepIds = ctx.approvedStepIds.toSet(),
            contextVariables = ctx.contextVars.toMap(),
            templateId = definition.templateId,
            createdAtEpochMs = ctx.createdAtEpochMs,
        )
        publishRun(runRecord, definition, persist = true)
        publishProgressSnapshot(runId, definition, null, completedIds.size, definition.steps.size, finalStatus)
        return runRecord
    }

    private suspend fun executeSingleStepWithRetry(
        definition: WorkflowDefinition,
        step: WorkflowStepSpec,
        actor: CoreActorPrincipal,
        ctx: MutableRunContext,
    ): WorkflowStepRecord {
        val totalAttempts = 1 + step.maxRetries.coerceAtLeast(0)
        var lastResult: WorkflowStepRecord? = null
        for (attempt in 1..totalAttempts) {
            val result = executeStepOnce(definition, step, actor, ctx, attempt)
            lastResult = result
            if (result.status == WorkflowStepStatus.COMPLETED || result.status == WorkflowStepStatus.AWAITING_APPROVAL) {
                return result
            }
            if (attempt < totalAttempts && step.retryDelayMs > 0L) {
                delay(step.retryDelayMs)
            }
        }
        return lastResult ?: WorkflowStepRecord(
            stepId = step.stepId,
            title = step.title,
            status = WorkflowStepStatus.FAILED,
            outputSummary = "Step failed without result.",
            isSimulated = false,
            attempts = totalAttempts,
        )
    }

    private suspend fun executeStepOnce(
        definition: WorkflowDefinition,
        step: WorkflowStepSpec,
        actor: CoreActorPrincipal,
        ctx: MutableRunContext,
        attempt: Int,
    ): WorkflowStepRecord = when (step.kind) {
        WorkflowStepKind.POLICY_VERIFICATION -> {
            val decision = securityPolicyEngine.evaluateGovernanceAction(
                actor = actor,
                action = CoreGovernanceAction.INVOKE_CUSTOMER_AI_WORKSPACE,
                targetTenantNamespace = actor.tenantNamespace,
            )
            if (decision is CoreSecurityDecision.Allowed) {
                WorkflowStepRecord(
                    stepId = step.stepId,
                    title = step.title,
                    status = WorkflowStepStatus.COMPLETED,
                    outputSummary = decision.reasonEn,
                    isSimulated = false,
                    attempts = attempt,
                )
            } else {
                val denied = decision as CoreSecurityDecision.Denied
                WorkflowStepRecord(
                    stepId = step.stepId,
                    title = step.title,
                    status = WorkflowStepStatus.FAILED,
                    outputSummary = denied.reasonEn,
                    isSimulated = false,
                    attempts = attempt,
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
                    humanApprovalToken = if (step.stepId in ctx.approvedStepIds) "workflow-step-${step.stepId}" else null,
                )
            )
            val status = when (exec.status) {
                CoreAgentExecutionStatus.COMPLETED -> WorkflowStepStatus.COMPLETED
                CoreAgentExecutionStatus.AWAITING_HUMAN_APPROVAL -> WorkflowStepStatus.AWAITING_APPROVAL
                else -> WorkflowStepStatus.FAILED
            }
            if (status == WorkflowStepStatus.COMPLETED && step.contextKey != null) {
                ctx.contextVars[step.contextKey] = exec.outputEn
            }
            WorkflowStepRecord(
                stepId = step.stepId,
                title = step.title,
                status = status,
                outputSummary = exec.outputEn,
                isSimulated = exec.isSimulated,
                attempts = attempt,
            )
        }

        WorkflowStepKind.AI_ROUTER_TASK -> {
            val router = aiRouter
            if (router == null) {
                WorkflowStepRecord(
                    stepId = step.stepId,
                    title = step.title,
                    status = WorkflowStepStatus.FAILED,
                    outputSummary = "CoreAiModelRouter not attached to workflow orchestrator.",
                    isSimulated = false,
                    attempts = attempt,
                )
            } else {
                when (
                    val outcome = router.routeAndExecute(
                        CoreTaskRoutingRequest(
                            persona = step.personaRole,
                            taskTitle = step.title,
                            prompt = step.prompt.ifBlank { step.title },
                            complexity = CoreTaskComplexity.STANDARD,
                            requiresCoding = false,
                            requiresMultilingualFaEn = true,
                            requiredModalities = setOf(CoreAiModality.TEXT),
                            dataClassification = CoreDataClassification.PROJECT_CODE,
                        )
                    )
                ) {
                    is CoreAiRouteOutcome.Success -> {
                        if (step.contextKey != null) {
                            ctx.contextVars[step.contextKey] = outcome.outputEn
                        }
                        WorkflowStepRecord(
                            stepId = step.stepId,
                            title = step.title,
                            status = WorkflowStepStatus.COMPLETED,
                            outputSummary = outcome.outputEn,
                            isSimulated = outcome.isSimulatedExecution,
                            attempts = attempt,
                        )
                    }
                    is CoreAiRouteOutcome.PaidApprovalRequired -> WorkflowStepRecord(
                        stepId = step.stepId,
                        title = step.title,
                        status = WorkflowStepStatus.AWAITING_APPROVAL,
                        outputSummary = outcome.proposal.reasonEn,
                        isSimulated = false,
                        attempts = attempt,
                    )
                    is CoreAiRouteOutcome.PrivacyAuthorizationRequired -> WorkflowStepRecord(
                        stepId = step.stepId,
                        title = step.title,
                        status = WorkflowStepStatus.FAILED,
                        outputSummary = outcome.messageEn,
                        isSimulated = false,
                        attempts = attempt,
                    )
                    is CoreAiRouteOutcome.PausedQuotaOrProviderUnavailable -> WorkflowStepRecord(
                        stepId = step.stepId,
                        title = step.title,
                        status = WorkflowStepStatus.FAILED,
                        outputSummary = outcome.messageEn,
                        isSimulated = false,
                        attempts = attempt,
                    )
                }
            }
        }

        WorkflowStepKind.MEMORY_OPERATION -> {
            val mem = memoryStore
            if (mem == null) {
                WorkflowStepRecord(
                    stepId = step.stepId,
                    title = step.title,
                    status = WorkflowStepStatus.FAILED,
                    outputSummary = "CoreMemoryStore not attached to workflow orchestrator.",
                    isSimulated = false,
                    attempts = attempt,
                )
            } else {
                val entry = mem.recordMemory(
                    tenantNamespace = actor.tenantNamespace,
                    layer = CoreMemoryLayer.MEDIUM_TERM_EPISODIC_PROJECT,
                    contentSummary = step.prompt.ifBlank { step.title },
                    sourcePersona = step.personaRole,
                    sourceKind = CoreMemorySourceKind.INTERACTION,
                    sourceReferenceId = "wfs-${step.stepId}",
                    dataClassification = CoreDataClassification.PROJECT_CODE,
                    projectId = definition.projectId,
                    ownerDirect = actor.isFounderOwner,
                    appId = definition.appId,
                    userId = actor.actorId,
                )
                ctx.contextVars[step.contextKey ?: "memory_${step.stepId}"] = entry.id
                WorkflowStepRecord(
                    stepId = step.stepId,
                    title = step.title,
                    status = WorkflowStepStatus.COMPLETED,
                    outputSummary = "Persisted workflow memory '${entry.id}'.",
                    isSimulated = false,
                    attempts = attempt,
                )
            }
        }

        WorkflowStepKind.EXTERNAL_APP_ACTION -> {
            val gateway = externalAppGateway
            if (gateway == null) {
                WorkflowStepRecord(
                    stepId = step.stepId,
                    title = step.title,
                    status = WorkflowStepStatus.FAILED,
                    outputSummary = "ExternalAppGateway not attached to workflow orchestrator.",
                    isSimulated = false,
                    attempts = attempt,
                )
            } else {
                val isRegistered = gateway.observeRegisteredApps().value.any { it.appId == definition.appId }
                if (!isRegistered) {
                    WorkflowStepRecord(
                        stepId = step.stepId,
                        title = step.title,
                        status = WorkflowStepStatus.FAILED,
                        outputSummary = "App '${definition.appId}' is not registered in ExternalAppGateway.",
                        isSimulated = false,
                        attempts = attempt,
                    )
                } else {
                    ctx.contextVars[step.contextKey ?: "ext_${step.stepId}"] = definition.appId
                    WorkflowStepRecord(
                        stepId = step.stepId,
                        title = step.title,
                        status = WorkflowStepStatus.COMPLETED,
                        outputSummary = "Verified external app action channel for '${definition.appId}'.",
                        isSimulated = false,
                        attempts = attempt,
                    )
                }
            }
        }

        WorkflowStepKind.REMOTE_BUILD_OR_DEPLOY -> {
            if (definition.mode == WorkflowExecutionMode.CONFIGURED_REMOTE_CONTROL_PLANE && !remoteStepRunner.isRemoteConfigured) {
                WorkflowStepRecord(
                    stepId = step.stepId,
                    title = step.title,
                    status = WorkflowStepStatus.FAILED,
                    outputSummary = "Remote control plane runner is not configured (missing HTTPS endpoint or token).",
                    isSimulated = false,
                    attempts = attempt,
                )
            } else if (definition.mode == WorkflowExecutionMode.LOCAL_DRY_RUN_SANDBOX) {
                WorkflowStepRecord(
                    stepId = step.stepId,
                    title = step.title,
                    status = WorkflowStepStatus.COMPLETED,
                    outputSummary = "[Dry-Run Sandbox] Validated step '${step.title}' without modifying external VPS.",
                    isSimulated = true,
                    attempts = attempt,
                )
            } else {
                val remote = remoteStepRunner.executeRemoteStep(definition, step, actor)
                WorkflowStepRecord(
                    stepId = step.stepId,
                    title = step.title,
                    status = if (remote.succeeded) WorkflowStepStatus.COMPLETED else WorkflowStepStatus.FAILED,
                    outputSummary = remote.summary,
                    isSimulated = remote.isSimulated,
                    attempts = attempt,
                )
            }
        }
    }

    private fun evaluateCondition(
        condition: WorkflowStepCondition,
        completedIds: Set<String>,
        contextVars: Map<String, String>,
    ): Boolean = when (condition) {
        is WorkflowStepCondition.Always -> true
        is WorkflowStepCondition.OnStepSucceeded -> condition.stepId in completedIds
        is WorkflowStepCondition.ContextEquals -> contextVars[condition.key] == condition.expectedValue
        is WorkflowStepCondition.ContextKeyPresent -> !contextVars[condition.key].isNullOrBlank()
    }

    private suspend fun publishRun(
        record: WorkflowRunRecord,
        definition: WorkflowDefinition?,
        persist: Boolean,
    ) {
        synchronized(this) {
            runsFlow.value = listOf(record) + runsFlow.value.filterNot { it.runId == record.runId }
        }
        if (persist) {
            runStore?.saveRun(record, definition)
        }
    }

    @Synchronized
    private fun publishProgressSnapshot(
        runId: String,
        definition: WorkflowDefinition,
        currentStepId: String?,
        completedSteps: Int,
        totalSteps: Int,
        status: WorkflowRunStatus,
    ) {
        val percent = if (totalSteps <= 0) 100 else ((completedSteps * 100) / totalSteps).coerceIn(0, 100)
        val snap = WorkflowProgressSnapshot(
            runId = runId,
            workflowId = definition.workflowId,
            appId = definition.appId,
            currentStepId = currentStepId,
            completedSteps = completedSteps,
            totalSteps = totalSteps,
            percentComplete = if (status == WorkflowRunStatus.COMPLETED) 100 else percent,
            status = status,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        progressFlow.value = progressFlow.value + (runId to snap)
    }
}
