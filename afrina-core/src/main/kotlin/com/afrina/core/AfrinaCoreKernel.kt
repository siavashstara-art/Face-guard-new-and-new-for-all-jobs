package com.afrina.core

import com.afrina.core.agent.CoreAgentExecutor
import com.afrina.core.integration.CoreExternalAppGateway
import com.afrina.core.memory.CoreMemoryStore
import com.afrina.core.persona.CoreAffectiveRegulator
import com.afrina.core.persona.CoreGuardianDigitalTwinService
import com.afrina.core.persona.CorePersonaIdentityService
import com.afrina.core.persona.CorePersonaOrchestrator
import com.afrina.core.provider.AdapterRuntimeMode
import com.afrina.core.provider.ProviderAdapterRegistry
import com.afrina.core.routing.CoreAiModelRouter
import com.afrina.core.security.CoreSecretVaultPort
import com.afrina.core.security.CoreSecurityPolicyEngine
import com.afrina.core.voice.CoreVoiceConversationEngine
import com.afrina.core.voice.VoiceEngineCapabilitySummary
import com.afrina.core.workflow.CoreWorkflowOrchestrator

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
 * Unified entry-point facade for AFRINA AI CORE exposing all 9 stable core domains:
 * 1. AI Model Routing
 * 2. Provider Adapters
 * 3. Persona Management
 * 4. Memory
 * 5. Agent Execution
 * 6. Workflow Orchestration
 * 7. Voice & Conversation
 * 8. Security & Permissions
 * 9. External Application Integration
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
) {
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
                detail = "Deterministic $0.00 spending guard, privacy classification filter, and automatic fallback.",
            ),
            CoreCapabilityAuditItem(
                domain = "Provider Adapters",
                componentName = "ProviderAdapterRegistry",
                state = if (hasLiveAi) CoreCapabilityState.IMPLEMENTED_REAL else CoreCapabilityState.CONFIG_GATED_PENDING_CREDENTIALS,
                detail = "Modes: $adapterModes",
            ),
            CoreCapabilityAuditItem(
                domain = "Persona Management",
                componentName = personaOrchestrator::class.simpleName ?: "CorePersonaOrchestrator",
                state = CoreCapabilityState.IMPLEMENTED_REAL,
                detail = "4 isolated personas, affective homeostasis, Guardian twin guard, and tenant customization.",
            ),
            CoreCapabilityAuditItem(
                domain = "Memory",
                componentName = memoryStore::class.simpleName ?: "CoreMemoryStore",
                state = CoreCapabilityState.IMPLEMENTED_REAL,
                detail = "3-layer working/episodic/semantic store with provenance & owner verification.",
            ),
            CoreCapabilityAuditItem(
                domain = "Agent Execution",
                componentName = agentExecutor::class.simpleName ?: "CoreAgentExecutor",
                state = CoreCapabilityState.IMPLEMENTED_REAL,
                detail = "Role tool allowlists, human approval gate, and security policy enforcement.",
            ),
            CoreCapabilityAuditItem(
                domain = "Workflow Orchestration",
                componentName = workflowOrchestrator::class.simpleName ?: "CoreWorkflowOrchestrator",
                state = CoreCapabilityState.IMPLEMENTED_REAL,
                detail = "Dependency-ordered multi-step workflows with per-step approvals & rollback markers.",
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
                detail = "Founder/Customer lock active; public=${deployCfg.publicCustomerAccessEnabled}, commercialApi=${deployCfg.commercialApiAccessEnabled}.",
            ),
            CoreCapabilityAuditItem(
                domain = "External App Integration",
                componentName = externalAppGateway::class.simpleName ?: "CoreExternalAppGateway",
                state = CoreCapabilityState.IMPLEMENTED_REAL,
                detail = "Registered apps: ${externalAppGateway.observeRegisteredApps().value.map { it.appId }}",
            ),
        )
    }
}
