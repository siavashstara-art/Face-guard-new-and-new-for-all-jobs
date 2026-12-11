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
}

interface CoreGuardianDigitalTwinService {
    fun isOwnerIdentityAuthorized(): Boolean
    fun authorizeIdentity(authorized: Boolean, approvedSummary: String?, approvedStyle: String?): Result<Unit>
    fun revokeIdentity()
}

interface CorePersonaIdentityService {
    fun activeCustomName(tenantNamespace: String, persona: CorePersonaRole): String?
    fun rollbackRevision(tenantNamespace: String, persona: CorePersonaRole, targetVersion: Int): Result<Unit>
}

interface CorePersonaOrchestrator {
    fun observeAffectiveSnapshot(): Flow<CoreAffectiveStateSnapshot>
    suspend fun interact(request: CorePersonaInteractionRequest): CoreAiRouteOutcome
    suspend fun delegate(request: CorePersonaDelegationRequest): CorePersonaDelegationOutcome
}
