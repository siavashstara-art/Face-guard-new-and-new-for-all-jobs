package com.afrina.core.integration

import com.afrina.core.agent.CoreAgentExecutionRecord
import com.afrina.core.agent.CoreAgentExecutionStatus
import com.afrina.core.agent.CoreAgentExecutor
import com.afrina.core.agent.CoreAgentRole
import com.afrina.core.agent.CoreAgentTaskRequest
import com.afrina.core.memory.CoreMemoryEntry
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
import com.afrina.core.security.CoreEditionKind
import com.afrina.core.security.CoreGovernanceAction
import com.afrina.core.security.CoreSecurityDecision
import com.afrina.core.security.CoreSecurityPolicyEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ExternalAppCapability {
    AI_ASSISTANT_QUERY,
    TENANT_MEMORY_READ_WRITE,
    AGENT_OPERATIONAL_REVIEW,
    PUBLIC_OR_COMMERCIAL_EXPOSURE,
    MODIFY_CORE_OR_SECURITY,
}

data class ExternalAppDescriptor(
    val appId: String,
    val displayName: String,
    val verticalDomain: String,
    val maxEdition: CoreEditionKind,
    val tenantNamespace: String,
    val grantedCapabilities: Set<ExternalAppCapability>,
)

sealed interface ExternalAppActionPayload {
    data class AiAssistantQuery(
        val persona: CorePersonaRole,
        val title: String,
        val prompt: String,
        val complexity: CoreTaskComplexity = CoreTaskComplexity.STANDARD,
        val dataClassification: CoreDataClassification = CoreDataClassification.PROJECT_CODE,
        val explicitSensitiveDataAuthorized: Boolean = false,
    ) : ExternalAppActionPayload

    data class RecordScopedMemory(
        val layer: CoreMemoryLayer,
        val summary: String,
        val projectId: String? = null,
    ) : ExternalAppActionPayload

    data class RunScopedAgentReview(
        val role: CoreAgentRole,
        val title: String,
        val prompt: String,
    ) : ExternalAppActionPayload

    data object AttemptProtectedCoreMutation : ExternalAppActionPayload
    data object AttemptCommercialApiExposure : ExternalAppActionPayload
}

data class ExternalAppActionRequest(
    val appId: String,
    val actor: CoreActorPrincipal,
    val payload: ExternalAppActionPayload,
)

sealed interface ExternalAppActionResult {
    data class CompletedAi(val outcome: CoreAiRouteOutcome) : ExternalAppActionResult
    data class MemoryRecorded(val entry: CoreMemoryEntry) : ExternalAppActionResult
    data class AgentExecuted(val record: CoreAgentExecutionRecord) : ExternalAppActionResult
    data class DeniedSecurity(val reasonEn: String, val reasonFa: String) : ExternalAppActionResult
    data class UnregisteredApp(val appId: String) : ExternalAppActionResult
}

/**
 * Stable External Application Integration gateway for AFRINA AI CORE.
 * Vertical apps (such as FaceCard) connect exclusively through this contract.
 */
interface CoreExternalAppGateway {
    fun observeRegisteredApps(): StateFlow<List<ExternalAppDescriptor>>
    fun registerApp(descriptor: ExternalAppDescriptor)
    suspend fun dispatchAction(request: ExternalAppActionRequest): ExternalAppActionResult
}

class DefaultCoreExternalAppGateway(
    private val aiModelRouter: CoreAiModelRouter,
    private val memoryStore: CoreMemoryStore,
    private val agentExecutor: CoreAgentExecutor,
    private val securityPolicyEngine: CoreSecurityPolicyEngine,
) : CoreExternalAppGateway {

    private val appsById = linkedMapOf<String, ExternalAppDescriptor>()
    private val appsFlow = MutableStateFlow<List<ExternalAppDescriptor>>(emptyList())

    override fun observeRegisteredApps(): StateFlow<List<ExternalAppDescriptor>> = appsFlow.asStateFlow()

    @Synchronized
    override fun registerApp(descriptor: ExternalAppDescriptor) {
        appsById[descriptor.appId] = descriptor
        appsFlow.value = appsById.values.toList()
    }

    override suspend fun dispatchAction(request: ExternalAppActionRequest): ExternalAppActionResult {
        val descriptor = synchronized(this) { appsById[request.appId] }
            ?: return ExternalAppActionResult.UnregisteredApp(request.appId)

        // Isolate tenant namespace strictly to registered app's boundary unless Founder
        if (!request.actor.isFounderOwner && request.actor.tenantNamespace != descriptor.tenantNamespace) {
            return ExternalAppActionResult.DeniedSecurity(
                reasonEn = "External app '${descriptor.appId}' blocked cross-tenant actor namespace '${request.actor.tenantNamespace}'.",
                reasonFa = "اپلیکیشن «${descriptor.displayName}» دسترسی بین‌مستاجری را مسدود کرد.",
            )
        }

        return when (val payload = request.payload) {
            is ExternalAppActionPayload.AttemptProtectedCoreMutation -> {
                val decision = securityPolicyEngine.evaluateGovernanceAction(
                    actor = request.actor,
                    action = CoreGovernanceAction.MODIFY_AFRINA_CORE,
                    targetTenantNamespace = descriptor.tenantNamespace,
                )
                if (decision is CoreSecurityDecision.Denied) {
                    ExternalAppActionResult.DeniedSecurity(decision.reasonEn, decision.reasonFa)
                } else if (ExternalAppCapability.MODIFY_CORE_OR_SECURITY !in descriptor.grantedCapabilities) {
                    ExternalAppActionResult.DeniedSecurity(
                        reasonEn = "External app bridge '${descriptor.appId}' does not possess core modification capability.",
                        reasonFa = "پل اپلیکیشن خارجی «${descriptor.displayName}» مجوز تغییر هسته را ندارد.",
                    )
                } else {
                    ExternalAppActionResult.DeniedSecurity(
                        reasonEn = "Core modification cannot be performed over external app integration gateway.",
                        reasonFa = "تغییر هسته از طریق درگاه اپلیکیشن خارجی مجاز نیست.",
                    )
                }
            }

            is ExternalAppActionPayload.AttemptCommercialApiExposure -> {
                val decision = securityPolicyEngine.evaluateGovernanceAction(
                    actor = request.actor,
                    action = CoreGovernanceAction.ENABLE_COMMERCIAL_API_ACCESS,
                    targetTenantNamespace = descriptor.tenantNamespace,
                )
                when (decision) {
                    is CoreSecurityDecision.Denied ->
                        ExternalAppActionResult.DeniedSecurity(decision.reasonEn, decision.reasonFa)
                    is CoreSecurityDecision.Allowed ->
                        ExternalAppActionResult.CompletedAi(
                            CoreAiRouteOutcome.PausedQuotaOrProviderUnavailable(
                                messageEn = "Commercial API gate explicitly enabled for '${descriptor.appId}'; supply live proxy endpoint to dispatch.",
                                messageFa = "دسترسی تجاری برای «${descriptor.displayName}» فعال است؛ پروکسی زنده را متصل کنید.",
                                attemptedProviders = emptyList(),
                            )
                        )
                }
            }

            is ExternalAppActionPayload.AiAssistantQuery -> {
                if (ExternalAppCapability.AI_ASSISTANT_QUERY !in descriptor.grantedCapabilities) {
                    return ExternalAppActionResult.DeniedSecurity(
                        reasonEn = "App '${descriptor.appId}' lacks AI_ASSISTANT_QUERY capability.",
                        reasonFa = "دسترسی دستیار هوش مصنوعی برای این اپلیکیشن فعال نیست.",
                    )
                }
                val workspaceDecision = securityPolicyEngine.evaluateGovernanceAction(
                    actor = request.actor,
                    action = CoreGovernanceAction.INVOKE_CUSTOMER_AI_WORKSPACE,
                    targetTenantNamespace = descriptor.tenantNamespace,
                )
                if (workspaceDecision is CoreSecurityDecision.Denied) {
                    return ExternalAppActionResult.DeniedSecurity(workspaceDecision.reasonEn, workspaceDecision.reasonFa)
                }
                val outcome = aiModelRouter.routeAndExecute(
                    CoreTaskRoutingRequest(
                        persona = payload.persona,
                        taskTitle = "[${descriptor.displayName}] ${payload.title}",
                        prompt = payload.prompt,
                        complexity = payload.complexity,
                        requiresCoding = false,
                        requiresMultilingualFaEn = true,
                        requiredModalities = setOf(CoreAiModality.TEXT),
                        dataClassification = payload.dataClassification,
                        explicitSensitiveDataAuthorized = payload.explicitSensitiveDataAuthorized,
                    )
                )
                ExternalAppActionResult.CompletedAi(outcome)
            }

            is ExternalAppActionPayload.RecordScopedMemory -> {
                if (ExternalAppCapability.TENANT_MEMORY_READ_WRITE !in descriptor.grantedCapabilities) {
                    return ExternalAppActionResult.DeniedSecurity(
                        reasonEn = "App '${descriptor.appId}' lacks TENANT_MEMORY_READ_WRITE capability.",
                        reasonFa = "دسترسی حافظه برای این اپلیکیشن فعال نیست.",
                    )
                }
                val entry = memoryStore.recordMemory(
                    tenantNamespace = descriptor.tenantNamespace,
                    layer = payload.layer,
                    contentSummary = payload.summary,
                    sourcePersona = CorePersonaRole.COMPANION_EMPATHY,
                    sourceKind = CoreMemorySourceKind.INTERACTION,
                    sourceReferenceId = "ext-${descriptor.appId}",
                    dataClassification = CoreDataClassification.PROJECT_CODE,
                    projectId = payload.projectId ?: descriptor.appId,
                    ownerDirect = request.actor.isFounderOwner,
                )
                ExternalAppActionResult.MemoryRecorded(entry)
            }

            is ExternalAppActionPayload.RunScopedAgentReview -> {
                if (ExternalAppCapability.AGENT_OPERATIONAL_REVIEW !in descriptor.grantedCapabilities) {
                    return ExternalAppActionResult.DeniedSecurity(
                        reasonEn = "App '${descriptor.appId}' lacks AGENT_OPERATIONAL_REVIEW capability.",
                        reasonFa = "دسترسی تحلیل عامل برای این اپلیکیشن فعال نیست.",
                    )
                }
                val rec = agentExecutor.executeAgentTask(
                    CoreAgentTaskRequest(
                        actor = request.actor,
                        projectId = descriptor.appId,
                        role = payload.role,
                        taskTitle = payload.title,
                        prompt = payload.prompt,
                    )
                )
                if (rec.status == CoreAgentExecutionStatus.BLOCKED_SECURITY_POLICY) {
                    ExternalAppActionResult.DeniedSecurity(rec.outputEn, rec.outputFa)
                } else {
                    ExternalAppActionResult.AgentExecuted(rec)
                }
            }
        }
    }
}
