package com.afrina.core.runtime

import com.afrina.core.CoreCapabilityAuditItem
import com.afrina.core.agent.CoreAgentExecutionRecord
import com.afrina.core.agent.CoreAgentHandoffRecord
import com.afrina.core.agent.CoreAgentHandoffRequest
import com.afrina.core.agent.CoreAgentPlan
import com.afrina.core.agent.CoreAgentRole
import com.afrina.core.agent.CoreAgentTaskRequest
import com.afrina.core.integration.ExternalAppActionRequest
import com.afrina.core.integration.ExternalAppActionResult
import com.afrina.core.memory.CoreContextWindowRequest
import com.afrina.core.memory.CoreContextWindowResult
import com.afrina.core.memory.CoreMemoryEntry
import com.afrina.core.memory.CoreMemoryLayer
import com.afrina.core.memory.CoreMemorySearchQuery
import com.afrina.core.memory.CoreMemorySearchResult
import com.afrina.core.persona.CoreApplicationAffectivePolicy
import com.afrina.core.persona.CoreConversationalToneGuidance
import com.afrina.core.persona.CorePersonaDelegationOutcome
import com.afrina.core.persona.CorePersonaDelegationRequest
import com.afrina.core.persona.CorePersonaInteractionRequest
import com.afrina.core.provider.ProviderHealthReport
import com.afrina.core.routing.CoreAiRouteOutcome
import com.afrina.core.routing.CoreDataClassification
import com.afrina.core.routing.CorePersonaRole
import com.afrina.core.routing.CoreTaskRoutingRequest
import com.afrina.core.security.CoreActorPrincipal
import com.afrina.core.workflow.CoreWorkflowScheduleRequest
import com.afrina.core.workflow.WorkflowDefinition
import com.afrina.core.workflow.WorkflowRunRecord
import com.afrina.core.workflow.WorkflowScheduleRecord
import java.util.UUID

/**
 * Standardized execution context carried across all AFRINA AI CORE runtime calls.
 */
data class AfrinaCoreContext(
    val actor: CoreActorPrincipal,
    val requestId: String = "req-${UUID.randomUUID().toString().take(8)}",
    val correlationId: String = requestId,
    val localeTag: String = "fa-IR",
    val activeProjectId: String? = null,
    val externalAppId: String? = null,
    val timestampEpochMs: Long = System.currentTimeMillis(),
    val metadata: Map<String, String> = emptyMap(),
)

/**
 * Standardized error taxonomy for AFRINA AI CORE runtime execution.
 */
sealed interface AfrinaCoreError {
    val code: String
    val messageEn: String
    val messageFa: String
    val recoverable: Boolean

    data class SecurityDenied(
        override val code: String = "SEC_DENIED",
        override val messageEn: String,
        override val messageFa: String,
    ) : AfrinaCoreError {
        override val recoverable: Boolean = false
    }

    data class PrivacyGateBlocked(
        val dataClassification: CoreDataClassification,
        val blockedProviders: List<String>,
        override val code: String = "PRIVACY_GATE_BLOCKED",
        override val messageEn: String,
        override val messageFa: String,
    ) : AfrinaCoreError {
        override val recoverable: Boolean = true
    }

    data class ApprovalRequired(
        val approvalId: String,
        val targetProviderId: String?,
        val targetModelId: String?,
        val estimatedCostUsd: Double?,
        override val code: String = "APPROVAL_REQUIRED",
        override val messageEn: String,
        override val messageFa: String,
    ) : AfrinaCoreError {
        override val recoverable: Boolean = true
    }

    data class UnconfiguredService(
        val serviceName: String,
        val missingConfigKey: String,
        override val code: String = "SERVICE_UNCONFIGURED",
        override val messageEn: String,
        override val messageFa: String,
    ) : AfrinaCoreError {
        override val recoverable: Boolean = true
    }

    data class QuotaExhausted(
        val attemptedProviders: List<String>,
        override val code: String = "QUOTA_EXHAUSTED",
        override val messageEn: String,
        override val messageFa: String,
    ) : AfrinaCoreError {
        override val recoverable: Boolean = true
    }

    data class ValidationFailed(
        val fieldName: String,
        override val code: String = "VALIDATION_FAILED",
        override val messageEn: String,
        override val messageFa: String,
    ) : AfrinaCoreError {
        override val recoverable: Boolean = true
    }

    data class UpstreamUnavailable(
        val targetService: String,
        override val code: String = "UPSTREAM_UNAVAILABLE",
        override val messageEn: String,
        override val messageFa: String,
    ) : AfrinaCoreError {
        override val recoverable: Boolean = true
    }

    data class InternalFailure(
        val causeType: String,
        override val code: String = "INTERNAL_CORE_ERROR",
        override val messageEn: String,
        override val messageFa: String,
    ) : AfrinaCoreError {
        override val recoverable: Boolean = false
    }
}

/**
 * Standardized requests accepted by the central [AfrinaCoreRuntime] entry point.
 */
sealed interface AfrinaCoreRequest {
    val context: AfrinaCoreContext

    data class RouteAiInference(
        override val context: AfrinaCoreContext,
        val task: CoreTaskRoutingRequest,
    ) : AfrinaCoreRequest

    data class PersonaInteract(
        override val context: AfrinaCoreContext,
        val interaction: CorePersonaInteractionRequest,
    ) : AfrinaCoreRequest

    data class PersonaDelegate(
        override val context: AfrinaCoreContext,
        val delegation: CorePersonaDelegationRequest,
    ) : AfrinaCoreRequest

    data class SelectPersona(
        override val context: AfrinaCoreContext,
        val appId: String,
        val persona: CorePersonaRole,
    ) : AfrinaCoreRequest

    data class AnalyzeAffectiveContext(
        override val context: AfrinaCoreContext,
        val text: String,
        val appId: String,
        val persona: CorePersonaRole,
    ) : AfrinaCoreRequest

    data class UpdateAffectiveAppPolicy(
        override val context: AfrinaCoreContext,
        val policy: CoreApplicationAffectivePolicy,
    ) : AfrinaCoreRequest

    data class ExecuteAgentTask(
        override val context: AfrinaCoreContext,
        val task: CoreAgentTaskRequest,
    ) : AfrinaCoreRequest

    data class PlanAgentTask(
        override val context: AfrinaCoreContext,
        val projectId: String,
        val primaryRole: CoreAgentRole,
        val goalTitle: String,
        val goalPrompt: String,
    ) : AfrinaCoreRequest

    data class HandoffAgentTask(
        override val context: AfrinaCoreContext,
        val handoff: CoreAgentHandoffRequest,
    ) : AfrinaCoreRequest

    data class ExecuteWorkflow(
        override val context: AfrinaCoreContext,
        val workflow: WorkflowDefinition,
        val approvedStepIds: Set<String> = emptySet(),
    ) : AfrinaCoreRequest

    data class ResumeWorkflow(
        override val context: AfrinaCoreContext,
        val runId: String,
    ) : AfrinaCoreRequest

    data class CancelWorkflow(
        override val context: AfrinaCoreContext,
        val runId: String,
    ) : AfrinaCoreRequest

    data class ScheduleWorkflow(
        override val context: AfrinaCoreContext,
        val scheduleRequest: CoreWorkflowScheduleRequest,
    ) : AfrinaCoreRequest

    data class RecoverInterruptedWorkflows(
        override val context: AfrinaCoreContext,
    ) : AfrinaCoreRequest

    data class RecordMemory(
        override val context: AfrinaCoreContext,
        val layer: CoreMemoryLayer,
        val contentSummary: String,
        val sourcePersona: CorePersonaRole,
        val dataClassification: CoreDataClassification = CoreDataClassification.PROJECT_CODE,
        val projectId: String? = null,
        val preferenceKey: String? = null,
        val ownerDirect: Boolean = true,
        val sessionId: String? = null,
    ) : AfrinaCoreRequest

    data class QueryMemory(
        override val context: AfrinaCoreContext,
        val layer: CoreMemoryLayer? = null,
        val projectId: String? = null,
        val includeSensitiveOwnerData: Boolean = false,
        val sessionId: String? = null,
    ) : AfrinaCoreRequest

    data class SearchMemory(
        override val context: AfrinaCoreContext,
        val query: CoreMemorySearchQuery,
    ) : AfrinaCoreRequest

    data class BuildMemoryContextWindow(
        override val context: AfrinaCoreContext,
        val request: CoreContextWindowRequest,
    ) : AfrinaCoreRequest

    data class ExternalAppDispatch(
        override val context: AfrinaCoreContext,
        val actionRequest: ExternalAppActionRequest,
    ) : AfrinaCoreRequest

    data class InspectCapabilities(
        override val context: AfrinaCoreContext,
    ) : AfrinaCoreRequest

    data class RefreshProviderHealth(
        override val context: AfrinaCoreContext,
    ) : AfrinaCoreRequest
}

/**
 * Typed payload delivered inside [AfrinaCoreResponse.Success] or [AfrinaCoreResponse.AwaitingApproval].
 */
sealed interface AfrinaCoreResultPayload {
    data class AiRouteResult(val outcome: CoreAiRouteOutcome) : AfrinaCoreResultPayload
    data class DelegationResult(val outcome: CorePersonaDelegationOutcome) : AfrinaCoreResultPayload
    data class PersonaSelectedResult(val appId: String, val selectedPersona: CorePersonaRole) : AfrinaCoreResultPayload
    data class AffectiveGuidanceResult(val guidance: CoreConversationalToneGuidance) : AfrinaCoreResultPayload
    data class AffectivePolicyResult(val policy: CoreApplicationAffectivePolicy) : AfrinaCoreResultPayload
    data class AgentExecutionResult(val record: CoreAgentExecutionRecord) : AfrinaCoreResultPayload
    data class AgentPlanResult(val plan: CoreAgentPlan) : AfrinaCoreResultPayload
    data class AgentHandoffResult(val handoff: CoreAgentHandoffRecord) : AfrinaCoreResultPayload
    data class WorkflowResult(val run: WorkflowRunRecord) : AfrinaCoreResultPayload
    data class WorkflowListResult(val runs: List<WorkflowRunRecord>) : AfrinaCoreResultPayload
    data class WorkflowScheduleResult(val record: WorkflowScheduleRecord) : AfrinaCoreResultPayload
    data class MemoryRecordedResult(val entry: CoreMemoryEntry) : AfrinaCoreResultPayload
    data class MemoryQueryResult(val entries: List<CoreMemoryEntry>) : AfrinaCoreResultPayload
    data class MemorySearchPayload(val result: CoreMemorySearchResult) : AfrinaCoreResultPayload
    data class MemoryContextWindowPayload(val result: CoreContextWindowResult) : AfrinaCoreResultPayload
    data class ExternalAppResult(val result: ExternalAppActionResult) : AfrinaCoreResultPayload
    data class CapabilitiesResult(val items: List<CoreCapabilityAuditItem>) : AfrinaCoreResultPayload
    data class ProviderHealthPayload(val reports: List<ProviderHealthReport>) : AfrinaCoreResultPayload
}

/**
 * Standardized runtime response returned by [AfrinaCoreRuntime.execute].
 */
sealed interface AfrinaCoreResponse {
    val context: AfrinaCoreContext
    val durationMs: Long

    data class Success(
        override val context: AfrinaCoreContext,
        val payload: AfrinaCoreResultPayload,
        val isSimulated: Boolean,
        override val durationMs: Long,
    ) : AfrinaCoreResponse

    data class AwaitingApproval(
        override val context: AfrinaCoreContext,
        val approvalReferenceId: String,
        val reasonEn: String,
        val reasonFa: String,
        val payload: AfrinaCoreResultPayload,
        override val durationMs: Long,
    ) : AfrinaCoreResponse

    data class Failure(
        override val context: AfrinaCoreContext,
        val error: AfrinaCoreError,
        override val durationMs: Long,
    ) : AfrinaCoreResponse
}

/**
 * Single central runtime entry point for AFRINA AI CORE.
 */
interface AfrinaCoreRuntime {
    suspend fun execute(request: AfrinaCoreRequest): AfrinaCoreResponse
    fun inspectReadiness(): List<CoreCapabilityAuditItem>
}
