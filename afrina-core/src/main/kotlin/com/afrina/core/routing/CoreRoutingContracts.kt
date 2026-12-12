package com.afrina.core.routing

import com.afrina.core.provider.ProviderErrorKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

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

data class CoreExecutionPolicy(
    val requestTimeoutMs: Long = 15_000L,
    val maxRetriesPerProvider: Int = 1,
    val retryBackoffMs: Long = 120L,
    val retryOnErrorKinds: Set<ProviderErrorKind> = setOf(
        ProviderErrorKind.TIMEOUT,
        ProviderErrorKind.NETWORK_TRANSIENT,
        ProviderErrorKind.SERVER_ERROR,
    ),
    val circuitBreakerFailureThreshold: Int = 3,
    val circuitBreakerCooldownMs: Long = 30_000L,
    val allowSimulatedFallback: Boolean = true,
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
    val preferredProviderIds: List<String> = emptyList(),
    val preferredModelId: String? = null,
    val executionPolicy: CoreExecutionPolicy = CoreExecutionPolicy(),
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
        val errorKind: ProviderErrorKind = ProviderErrorKind.RATE_LIMITED_QUOTA,
    ) : CoreAiRouteOutcome
}

sealed interface CoreRouterStreamEvent {
    data class ProviderSelected(val providerId: String, val modelId: String, val isFallback: Boolean) : CoreRouterStreamEvent
    data class TextDelta(val providerId: String, val modelId: String, val deltaEn: String, val deltaFa: String = "", val chunkIndex: Int) : CoreRouterStreamEvent
    data class Completed(val outcome: CoreAiRouteOutcome) : CoreRouterStreamEvent
}

/**
 * Stable AI Model Routing contract for AFRINA AI CORE.
 */
interface CoreAiModelRouter {
    fun spendingPolicy(): CoreSpendingPolicy
    fun providerStatuses(): List<CoreProviderQuotaStatus>
    suspend fun routeAndExecute(request: CoreTaskRoutingRequest): CoreAiRouteOutcome

    fun streamAndExecute(request: CoreTaskRoutingRequest): Flow<CoreRouterStreamEvent> = flow {
        val outcome = routeAndExecute(request)
        if (outcome is CoreAiRouteOutcome.Success) {
            emit(CoreRouterStreamEvent.ProviderSelected(outcome.providerId, outcome.modelId, outcome.fallbackTriggered))
            emit(CoreRouterStreamEvent.TextDelta(outcome.providerId, outcome.modelId, outcome.outputEn, outcome.outputFa, 0))
        }
        emit(CoreRouterStreamEvent.Completed(outcome))
    }
}
