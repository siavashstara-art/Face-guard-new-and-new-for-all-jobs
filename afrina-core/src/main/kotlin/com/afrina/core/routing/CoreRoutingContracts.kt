package com.afrina.core.routing

enum class CorePersonaRole {
    ARCHITECT_STRATEGIST,
    BUILDER_ENGINEER,
    COMPANION_EMPATHY,
    GUARDIAN_SENTINEL,
}

enum class CoreProviderTier {
    FREE_CLOUD,
    LOCAL_OPEN_WEIGHT,
    PAID_CLOUD;

    val isExternalCloud: Boolean
        get() = this == FREE_CLOUD || this == PAID_CLOUD
}

enum class CoreAiModality {
    TEXT,
    IMAGE,
    AUDIO,
    VIDEO,
}

enum class CoreTaskComplexity {
    SIMPLE,
    STANDARD,
    COMPLEX_REASONING,
}

enum class CoreDataClassification(val isSensitiveOwnerData: Boolean) {
    PUBLIC_OR_SYNTHETIC(false),
    PROJECT_CODE(false),
    OWNER_PRIVATE(true),
    DIGITAL_TWIN_SENSITIVE(true),
}

enum class CoreUsageCostCategory {
    FREE_TIER,
    SELF_HOSTED_INFRA,
    PAID_API,
}

data class CoreProviderRetentionPolicy(
    val summaryEn: String,
    val summaryFa: String,
    val trainsOnInput: Boolean,
    val allowsSensitiveDataByDefault: Boolean,
)

data class CoreAiModelDescriptor(
    val modelId: String,
    val providerId: String,
    val displayName: String,
    val tier: CoreProviderTier,
    val maxComplexity: CoreTaskComplexity,
    val supportsCoding: Boolean,
    val supportsMultilingualFaEn: Boolean,
    val supportedModalities: Set<CoreAiModality>,
    val avgLatencyMs: Int,
    val costPer1kInputUsd: Double,
    val costPer1kOutputUsd: Double,
    val estimatedInfraCostPerCallUsd: Double = 0.0,
    val requiresGpuWorker: Boolean = false,
)

data class CoreProviderQuotaStatus(
    val providerId: String,
    val displayName: String,
    val tier: CoreProviderTier,
    val isAvailable: Boolean,
    val remainingFreeRequests: Int,
    val dailyFreeLimit: Int,
    val retentionPolicy: CoreProviderRetentionPolicy,
    val noteEn: String,
    val noteFa: String,
    val isSimulatedQuota: Boolean,
)

data class CoreSpendingPolicy(
    val defaultAutoBudgetUsd: Double = 0.0,
    val currentAutoSpendLimitUsd: Double = 0.0,
    val allowAutomaticPaidCalls: Boolean = false,
    val allowAutomaticCreditPurchase: Boolean = false,
    val allowAutomaticBillingActivation: Boolean = false,
)

data class CoreTaskRoutingRequest(
    val persona: CorePersonaRole,
    val taskTitle: String,
    val prompt: String,
    val complexity: CoreTaskComplexity,
    val requiresCoding: Boolean = false,
    val requiresMultilingualFaEn: Boolean = true,
    val requiredModalities: Set<CoreAiModality> = setOf(CoreAiModality.TEXT),
    val dataClassification: CoreDataClassification = CoreDataClassification.PROJECT_CODE,
    val explicitSensitiveDataAuthorized: Boolean = false,
    val explicitPaidApprovalId: String? = null,
    val allowLocalOpenWeight: Boolean = true,
)

data class CorePaidInferenceProposal(
    val id: String,
    val persona: CorePersonaRole,
    val taskTitle: String,
    val complexity: CoreTaskComplexity = CoreTaskComplexity.STANDARD,
    val requiresCoding: Boolean = false,
    val requiredModalities: Set<CoreAiModality> = setOf(CoreAiModality.TEXT),
    val dataClassification: CoreDataClassification = CoreDataClassification.PROJECT_CODE,
    val explicitSensitiveDataAuthorized: Boolean = false,
    val targetProviderId: String,
    val targetModelId: String,
    val estimatedCostUsd: Double,
    val reasonEn: String,
    val reasonFa: String,
    val isSimulated: Boolean,
    val createdAtEpochMs: Long,
)

sealed interface CoreAiRouteOutcome {
    data class Success(
        val persona: CorePersonaRole,
        val providerId: String,
        val modelId: String,
        val tier: CoreProviderTier,
        val usageCategory: CoreUsageCostCategory,
        val dataClassification: CoreDataClassification,
        val outputEn: String,
        val outputFa: String,
        val inputTokens: Int,
        val outputTokens: Int,
        val estimatedApiCostUsd: Double,
        val estimatedInfraCostUsd: Double,
        val fallbackTriggered: Boolean,
        val fallbackFromProviderId: String? = null,
        val fallbackReason: String? = null,
        val isSimulatedExecution: Boolean,
    ) : CoreAiRouteOutcome

    data class PaidApprovalRequired(
        val proposal: CorePaidInferenceProposal,
    ) : CoreAiRouteOutcome

    data class PrivacyAuthorizationRequired(
        val dataClassification: CoreDataClassification,
        val blockedProviders: List<String>,
        val messageEn: String,
        val messageFa: String,
    ) : CoreAiRouteOutcome

    data class PausedQuotaOrProviderUnavailable(
        val messageEn: String,
        val messageFa: String,
        val attemptedProviders: List<String>,
    ) : CoreAiRouteOutcome
}

/**
 * Stable AI Model Routing contract for AFRINA AI CORE.
 */
interface CoreAiModelRouter {
    fun spendingPolicy(): CoreSpendingPolicy
    fun providerStatuses(): List<CoreProviderQuotaStatus>
    suspend fun routeAndExecute(request: CoreTaskRoutingRequest): CoreAiRouteOutcome
}
