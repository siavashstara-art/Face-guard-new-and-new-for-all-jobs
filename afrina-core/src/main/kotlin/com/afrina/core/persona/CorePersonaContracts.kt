package com.afrina.core.persona

import com.afrina.core.routing.CoreAiModality
import com.afrina.core.routing.CoreAiRouteOutcome
import com.afrina.core.routing.CoreDataClassification
import com.afrina.core.routing.CorePersonaRole
import com.afrina.core.routing.CoreTaskComplexity
import kotlinx.coroutines.flow.Flow

enum class CoreAffectiveSignal {
    TASK_SUCCESS,
    COMPLEX_PROGRESS,
    RISK_OR_PRIVACY_ALERT,
    CALM_STEADY_INTERACTION,
    OWNER_POSITIVE_FEEDBACK,
}

enum class CoreEmotionalCue {
    CALM_NEUTRAL,
    FOCUSED_TASK,
    CURIOUS_ENTHUSIASTIC,
    FRUSTRATED_OR_URGENT,
    OVERWHELMED_OR_DISTRESSED,
    GRATITUDE_OR_POSITIVE,
}

enum class CoreEscalationLevel {
    NONE,
    ELEVATED,
    HIGH_DISTRESS,
}

data class CoreAffectiveStateSnapshot(
    val dopamineLike: Double = 0.55,
    val serotoninLike: Double = 0.65,
    val endorphinLike: Double = 0.50,
    val cortisolLike: Double = 0.20,
    val isFrozenByOwner: Boolean = false,
    val lastRegulationReason: String = "Initialized",
)

data class CoreAffectivePolicyConfig(
    val allowAdaptiveLearning: Boolean = true,
    val allowSelfRegulation: Boolean = true,
    val maxStepDelta: Double = 0.12,
    val ownerLockFrozen: Boolean = false,
)

data class CoreApplicationAffectivePolicy(
    val appId: String,
    val enableEmotionSignalDetection: Boolean = true,
    val allowToneAdaptation: Boolean = true,
    val enableDistressDeEscalation: Boolean = true,
    val persistEmotionalContextInMemory: Boolean = false,
    val maxExpressiveness: Double = 0.75,
    val defaultSupportiveWarmth: Double = 0.70,
    val preferredResponseLength: String = "BALANCED",
)

data class CoreInferredEmotionalSignal(
    val detectedCue: CoreEmotionalCue,
    val confidence: Double,
    val escalationLevel: CoreEscalationLevel,
    val isInferredHypothesis: Boolean = true,
    val isConfirmedFact: Boolean = false,
    val nonDiagnosticNotice: String = "Inferred conversational tone cue only; not a factual assertion or medical/mental-health diagnosis.",
)

data class CoreConversationalToneGuidance(
    val appId: String,
    val persona: CorePersonaRole,
    val recommendedToneLabel: String,
    val deEscalationActive: Boolean,
    val empathyLevel: Double,
    val directnessLevel: Double,
    val promptInstructionSummary: String,
    val inferredSignal: CoreInferredEmotionalSignal,
)

data class CorePersonaApplicationPolicy(
    val appId: String,
    val allowedPersonas: Set<CorePersonaRole> = CorePersonaRole.entries.toSet(),
    val allowDigitalTwin: Boolean = false,
    val allowIdentityCustomization: Boolean = true,
    val maxDataClassification: CoreDataClassification = CoreDataClassification.PROJECT_CODE,
)

data class CorePersonaInteractionRequest(
    val tenantNamespace: String,
    val persona: CorePersonaRole,
    val taskTitle: String,
    val prompt: String,
    val projectId: String? = null,
    val complexity: CoreTaskComplexity? = null,
    val requiresCoding: Boolean? = null,
    val requiredModalities: Set<CoreAiModality> = setOf(CoreAiModality.TEXT),
    val dataClassification: CoreDataClassification? = null,
    val explicitSensitiveDataAuthorized: Boolean = false,
    val allowLocalOpenWeight: Boolean = true,
    val useGuardianDigitalTwinIdentity: Boolean = false,
    val appId: String = "afrina_core",
    val sessionId: String? = null,
    val preferredProviderIds: List<String> = emptyList(),
)

data class CorePersonaDelegationRequest(
    val id: String,
    val fromPersona: CorePersonaRole,
    val toPersona: CorePersonaRole,
    val taskTitle: String,
    val taskPrompt: String,
    val targetProjectId: String? = null,
    val complexity: CoreTaskComplexity = CoreTaskComplexity.STANDARD,
    val requiresCoding: Boolean = false,
    val requiredModalities: Set<CoreAiModality> = setOf(CoreAiModality.TEXT),
    val dataClassification: CoreDataClassification = CoreDataClassification.PROJECT_CODE,
    val explicitSensitiveDataAuthorized: Boolean = false,
)

data class CorePersonaDelegationOutcome(
    val requestId: String,
    val accepted: Boolean,
    val denialReason: String? = null,
    val routeOutcome: CoreAiRouteOutcome? = null,
    val recordedTurnId: String? = null,
)

/**
 * Stable Persona Management interfaces for AFRINA AI CORE.
 */
interface CoreAffectiveRegulator {
    fun currentSnapshot(): CoreAffectiveStateSnapshot
    fun applySignal(signal: CoreAffectiveSignal, reason: String): CoreAffectiveStateSnapshot
    fun regulateHomeostasis(): CoreAffectiveStateSnapshot
    fun updatePolicy(config: CoreAffectivePolicyConfig): CoreAffectivePolicyConfig
    fun reset(): CoreAffectiveStateSnapshot

    fun configureApplicationPolicy(policy: CoreApplicationAffectivePolicy): CoreApplicationAffectivePolicy = policy

    fun analyzeTextAndBuildGuidance(
        text: String,
        appId: String = "afrina_core",
        persona: CorePersonaRole = CorePersonaRole.COMPANION_EMPATHY,
        tenantNamespace: String = "tenant:master_owner",
    ): CoreConversationalToneGuidance = CoreConversationalToneGuidance(
        appId = appId,
        persona = persona,
        recommendedToneLabel = "balanced_professional",
        deEscalationActive = false,
        empathyLevel = 0.6,
        directnessLevel = 0.7,
        promptInstructionSummary = "Maintain balanced, persona-consistent communication.",
        inferredSignal = CoreInferredEmotionalSignal(
            detectedCue = CoreEmotionalCue.CALM_NEUTRAL,
            confidence = 0.5,
            escalationLevel = CoreEscalationLevel.NONE,
        ),
    )

    fun clearConversationContext(appId: String, tenantNamespace: String = "tenant:master_owner") {}
}

interface CoreGuardianDigitalTwinService {
    fun isOwnerIdentityAuthorized(): Boolean
    fun authorizeIdentity(authorized: Boolean, approvedSummary: String?, approvedStyle: String?): Result<Unit>
    fun revokeIdentity()
}

interface CorePersonaIdentityService {
    suspend fun activeCustomName(tenantNamespace: String, persona: CorePersonaRole): String?
    suspend fun rollbackRevision(tenantNamespace: String, persona: CorePersonaRole, targetVersion: Int): Result<Unit>
}

interface CorePersonaOrchestrator {
    fun observeAffectiveSnapshot(): Flow<CoreAffectiveStateSnapshot>
    suspend fun interact(request: CorePersonaInteractionRequest): CoreAiRouteOutcome
    suspend fun delegate(request: CorePersonaDelegationRequest): CorePersonaDelegationOutcome

    suspend fun selectPersona(
        tenantNamespace: String,
        appId: String,
        persona: CorePersonaRole,
    ): Result<CorePersonaRole> = Result.success(persona)

    fun activePersona(tenantNamespace: String, appId: String): CorePersonaRole =
        CorePersonaRole.COMPANION_EMPATHY

    fun configureApplicationPolicy(policy: CorePersonaApplicationPolicy) {}

    fun isPersonaAvailableForApp(appId: String, persona: CorePersonaRole): Boolean = true
}
