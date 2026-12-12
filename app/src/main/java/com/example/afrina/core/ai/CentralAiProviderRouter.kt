package com.example.afrina.core.ai

import com.afrina.core.provider.AdapterRuntimeMode
import com.afrina.core.provider.CoreAdapterCallResult
import com.afrina.core.provider.CoreAdapterStreamEvent
import com.afrina.core.provider.ProviderErrorKind
import com.afrina.core.provider.ProviderHealthReport
import com.afrina.core.provider.ProviderHealthState
import com.afrina.core.provider.ProviderLifecycleState
import com.example.afrina.core.model.AfrinaPersona
import com.example.afrina.core.model.AiModality
import com.example.afrina.core.model.AiModelDescriptor
import com.example.afrina.core.model.AiRouteOutcome
import com.example.afrina.core.model.AiStreamEvent
import com.example.afrina.core.model.DataClassification
import com.example.afrina.core.model.OwnerSpendingPolicy
import com.example.afrina.core.model.PaidApprovalGrant
import com.example.afrina.core.model.PaidInferenceProposal
import com.example.afrina.core.model.ProviderQuotaStatus
import com.example.afrina.core.model.ProviderTier
import com.example.afrina.core.model.TaskComplexity
import com.example.afrina.core.model.TaskRoutingRequest
import com.example.afrina.core.model.UsageCostCategory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Shared AI client interface consumed by all four AFRINA personas.
 * Personas depend solely on this interface—never on individual provider adapters.
 */
interface PersonaAiRouter {
    fun spendingPolicy(): OwnerSpendingPolicy
    fun providerStatuses(): List<ProviderQuotaStatus>
    suspend fun routeAndExecute(request: TaskRoutingRequest): AiRouteOutcome
    fun routeAndStream(request: TaskRoutingRequest): Flow<AiStreamEvent> = flow {
        emit(AiStreamEvent.Completed(routeAndExecute(request)))
    }
}

/**
 * Centralized Free-First Multi-Model Provider Router enforcing:
 * 1. Provider registration, lifecycle state (ACTIVE/PAUSED/SHUTDOWN), health checks, and circuit breaker.
 * 2. Free-tier priority, preferred provider/model routing, and automatic fallback.
 * 3. Timeout, cancellation propagation, bounded retries, and normalized error classification.
 * 4. Owner Mode $0.00 default API budget (no automatic paid calls, credits, or billing).
 * 5. Explicit privacy gate for Digital Twin & owner-private data before external transmission.
 * 6. Fail-closed PaidApprovalGrant verification matching all parameters and cost ceiling.
 */
class CentralAiProviderRouter(
    adapters: List<AiProviderAdapter>,
    private val gpuWorkerAvailable: Boolean = false,
    private val policy: OwnerSpendingPolicy = OwnerSpendingPolicy(),
    private val approvalGrantResolver: suspend (String) -> PaidApprovalGrant? = { null },
) : PersonaAiRouter {

    private data class RuntimeTelemetry(
        val lifecycleState: ProviderLifecycleState = ProviderLifecycleState.ACTIVE,
        val healthState: ProviderHealthState = ProviderHealthState.HEALTHY,
        val consecutiveFailures: Int = 0,
        val circuitOpenUntilEpochMs: Long? = null,
        val lastLatencyMs: Long? = null,
        val lastErrorKind: ProviderErrorKind? = null,
        val lastErrorMessage: String? = null,
        val lastCheckedEpochMs: Long = System.currentTimeMillis(),
    )

    private val registeredAdapters = CopyOnWriteArrayList(adapters)
    private val telemetryMap = ConcurrentHashMap<String, RuntimeTelemetry>()
    private val healthReportsFlow = MutableStateFlow<List<ProviderHealthReport>>(emptyList())

    init {
        adapters.forEach { adapter ->
            telemetryMap[adapter.providerId] = RuntimeTelemetry(
                lifecycleState = if (adapter.runtimeMode == AdapterRuntimeMode.UNCONFIGURED) {
                    ProviderLifecycleState.REGISTERED
                } else {
                    ProviderLifecycleState.ACTIVE
                },
                healthState = if (adapter.runtimeMode == AdapterRuntimeMode.UNCONFIGURED) {
                    ProviderHealthState.UNCONFIGURED
                } else {
                    ProviderHealthState.HEALTHY
                },
            )
        }
        publishHealthSnapshot()
    }

    override fun spendingPolicy(): OwnerSpendingPolicy = policy

    override fun providerStatuses(): List<ProviderQuotaStatus> =
        registeredAdapters.map { it.quotaStatus() }

    fun observeHealthReports(): StateFlow<List<ProviderHealthReport>> = healthReportsFlow.asStateFlow()

    fun getLifecycleState(providerId: String): ProviderLifecycleState? =
        telemetryMap[providerId]?.lifecycleState

    @Synchronized
    fun registerProvider(adapter: AiProviderAdapter) {
        registeredAdapters.removeAll { it.providerId == adapter.providerId }
        registeredAdapters.add(adapter)
        telemetryMap[adapter.providerId] = RuntimeTelemetry(
            lifecycleState = if (adapter.runtimeMode == AdapterRuntimeMode.UNCONFIGURED) {
                ProviderLifecycleState.REGISTERED
            } else {
                ProviderLifecycleState.ACTIVE
            },
            healthState = if (adapter.runtimeMode == AdapterRuntimeMode.UNCONFIGURED) {
                ProviderHealthState.UNCONFIGURED
            } else {
                ProviderHealthState.HEALTHY
            },
        )
        publishHealthSnapshot()
    }

    @Synchronized
    fun unregisterProvider(providerId: String): Boolean {
        val removed = registeredAdapters.removeAll { it.providerId == providerId }
        telemetryMap.remove(providerId)
        if (removed) publishHealthSnapshot()
        return removed
    }

    @Synchronized
    fun pauseProvider(providerId: String, reason: String? = null): Boolean {
        val current = telemetryMap[providerId] ?: return false
        telemetryMap[providerId] = current.copy(
            lifecycleState = ProviderLifecycleState.PAUSED,
            lastErrorMessage = reason ?: current.lastErrorMessage,
            lastCheckedEpochMs = System.currentTimeMillis(),
        )
        publishHealthSnapshot()
        return true
    }

    @Synchronized
    fun resumeProvider(providerId: String): Boolean {
        val adapter = registeredAdapters.firstOrNull { it.providerId == providerId } ?: return false
        val current = telemetryMap[providerId] ?: RuntimeTelemetry()
        telemetryMap[providerId] = current.copy(
            lifecycleState = ProviderLifecycleState.ACTIVE,
            healthState = if (adapter.runtimeMode == AdapterRuntimeMode.UNCONFIGURED) {
                ProviderHealthState.UNCONFIGURED
            } else {
                ProviderHealthState.HEALTHY
            },
            consecutiveFailures = 0,
            circuitOpenUntilEpochMs = null,
            lastErrorKind = null,
            lastErrorMessage = null,
            lastCheckedEpochMs = System.currentTimeMillis(),
        )
        publishHealthSnapshot()
        return true
    }

    suspend fun initializeAll() {
        for (adapter in registeredAdapters) {
            adapter.initialize()
            val cur = telemetryMap[adapter.providerId] ?: RuntimeTelemetry()
            telemetryMap[adapter.providerId] = cur.copy(
                lifecycleState = if (adapter.runtimeMode == AdapterRuntimeMode.UNCONFIGURED) {
                    ProviderLifecycleState.REGISTERED
                } else {
                    ProviderLifecycleState.ACTIVE
                },
                lastCheckedEpochMs = System.currentTimeMillis(),
            )
        }
        refreshProviderHealth()
    }

    suspend fun shutdownAll() {
        for (adapter in registeredAdapters) {
            runCatching { adapter.shutdown() }
            val cur = telemetryMap[adapter.providerId] ?: RuntimeTelemetry()
            telemetryMap[adapter.providerId] = cur.copy(
                lifecycleState = ProviderLifecycleState.SHUTDOWN,
                lastCheckedEpochMs = System.currentTimeMillis(),
            )
        }
        publishHealthSnapshot()
    }

    suspend fun refreshProviderHealth(): List<ProviderHealthReport> {
        val now = System.currentTimeMillis()
        for (adapter in registeredAdapters) {
            val probed = adapter.checkHealth()
            val cur = telemetryMap[adapter.providerId] ?: RuntimeTelemetry()
            telemetryMap[adapter.providerId] = cur.copy(
                healthState = when {
                    cur.circuitOpenUntilEpochMs != null && cur.circuitOpenUntilEpochMs > now -> ProviderHealthState.DEGRADED
                    else -> probed.healthState
                },
                lastLatencyMs = probed.lastLatencyMs ?: cur.lastLatencyMs,
                lastErrorMessage = probed.lastErrorMessage ?: cur.lastErrorMessage,
                lastCheckedEpochMs = now,
            )
        }
        return publishHealthSnapshot()
    }

    fun setSimulatedQuota(providerId: String, remaining: Int) {
        registeredAdapters.firstOrNull { it.providerId == providerId }?.setSimulatedQuotaRemaining(remaining)
        publishHealthSnapshot()
    }

    fun setSimulatedHealthy(providerId: String, healthy: Boolean) {
        registeredAdapters.firstOrNull { it.providerId == providerId }?.setSimulatedHealthy(healthy)
        val cur = telemetryMap[providerId]
        if (cur != null) {
            telemetryMap[providerId] = cur.copy(
                healthState = if (healthy) ProviderHealthState.HEALTHY else ProviderHealthState.UNHEALTHY,
                consecutiveFailures = if (healthy) 0 else cur.consecutiveFailures,
                circuitOpenUntilEpochMs = if (healthy) null else cur.circuitOpenUntilEpochMs,
                lastCheckedEpochMs = System.currentTimeMillis(),
            )
        }
        publishHealthSnapshot()
    }

    override fun routeAndStream(request: TaskRoutingRequest): Flow<AiStreamEvent> = flow {
        val activeAdapters = activeAdaptersSnapshot(request.executionPolicy.allowSimulatedFallback)
        val isSensitive = request.dataClassification.isSensitiveOwnerData
        val privacyEligibleAdapters = filterPrivacyEligible(activeAdapters, isSensitive, request.explicitSensitiveDataAuthorized)
        val orderedFreeCandidates = sortCandidatesIntelligently(
            collectCapableModels(
                adaptersToSearch = privacyEligibleAdapters.filter {
                    it.tier == ProviderTier.FREE_CLOUD ||
                        (request.allowLocalOpenWeight && it.tier == ProviderTier.LOCAL_OPEN_WEIGHT)
                },
                request = request,
            ),
            request,
        )

        val attemptedProviders = mutableListOf<String>()
        var fallbackReason: String? = null

        for ((adapter, model) in orderedFreeCandidates) {
            if (!isCircuitAllowingTraffic(adapter.providerId)) {
                attemptedProviders += adapter.providerId
                fallbackReason = "${adapter.displayName} paused/circuit-open"
                continue
            }
            if (!adapter.quotaStatus().isAvailable) {
                attemptedProviders += adapter.providerId
                fallbackReason = "${adapter.displayName} unavailable or quota exhausted"
                continue
            }

            if (adapter.supportsStreaming) {
                var emittedAnyToken = false
                var completedOutcome: AiRouteOutcome.Success? = null
                var failedResult: CoreAdapterCallResult? = null
                val startMs = System.currentTimeMillis()
                try {
                    withTimeout(request.executionPolicy.requestTimeoutMs.coerceIn(250L, 120_000L)) {
                        adapter.invokeStream(model, request).collect { evt ->
                            when (evt) {
                                is CoreAdapterStreamEvent.Delta -> {
                                    emittedAnyToken = true
                                    emit(
                                        AiStreamEvent.Delta(
                                            textDelta = evt.textDeltaEn,
                                            providerId = adapter.providerId,
                                            modelId = model.modelId,
                                            isSimulated = adapter.runtimeMode == AdapterRuntimeMode.SIMULATED_SANDBOX,
                                        )
                                    )
                                }
                                is CoreAdapterStreamEvent.Finished -> {
                                    when (val r = evt.result) {
                                        is CoreAdapterCallResult.Success -> {
                                            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
                                            recordOutcomeTelemetry(adapter.providerId, true, latency, null, null)
                                            val category = if (adapter.tier == ProviderTier.LOCAL_OPEN_WEIGHT) {
                                                UsageCostCategory.SELF_HOSTED_INFRA
                                            } else {
                                                UsageCostCategory.FREE_TIER
                                            }
                                            completedOutcome = AiRouteOutcome.Success(
                                                persona = request.persona,
                                                providerId = adapter.providerId,
                                                modelId = model.modelId,
                                                tier = adapter.tier,
                                                usageCategory = category,
                                                dataClassification = request.dataClassification,
                                                outputEn = r.outputEn,
                                                outputFa = r.outputFa,
                                                inputTokens = r.inputTokens,
                                                outputTokens = r.outputTokens,
                                                estimatedApiCostUsd = 0.0,
                                                estimatedInfraCostUsd = model.estimatedInfraCostPerCallUsd,
                                                fallbackTriggered = attemptedProviders.isNotEmpty(),
                                                fallbackFromProviderId = attemptedProviders.firstOrNull(),
                                                fallbackReason = fallbackReason,
                                                isSimulatedExecution = r.isSimulatedExecution,
                                            )
                                        }
                                        else -> {
                                            failedResult = r
                                        }
                                    }
                                }
                            }
                        }
                    }
                } catch (_: TimeoutCancellationException) {
                    recordOutcomeTelemetry(adapter.providerId, false, request.executionPolicy.requestTimeoutMs, ProviderErrorKind.TIMEOUT, "Stream timeout")
                    attemptedProviders += adapter.providerId
                    fallbackReason = "${adapter.displayName} stream timed out"
                    if (emittedAnyToken) {
                        emit(
                            AiStreamEvent.Completed(
                                AiRouteOutcome.PausedQuotaOrProviderUnavailable(
                                    messageEn = "Stream interrupted after timeout on ${adapter.providerId}.",
                                    messageFa = "جریان پاسخ در ${adapter.displayName} به علت اتمام زمان قطع شد.",
                                    attemptedProviders = attemptedProviders,
                                    errorKind = ProviderErrorKind.TIMEOUT,
                                )
                            )
                        )
                        return@flow
                    }
                    continue
                } catch (ce: CancellationException) {
                    throw ce
                }

                if (completedOutcome != null) {
                    emit(AiStreamEvent.Completed(completedOutcome!!))
                    return@flow
                }
                if (failedResult != null) {
                    val reason = when (val f = failedResult!!) {
                        is CoreAdapterCallResult.Unavailable -> {
                            recordOutcomeTelemetry(adapter.providerId, false, null, f.errorKind, f.reason)
                            f.reason
                        }
                        is CoreAdapterCallResult.QuotaExhausted -> {
                            recordOutcomeTelemetry(adapter.providerId, false, f.latencyMs, ProviderErrorKind.RATE_LIMITED_QUOTA, f.reason)
                            f.reason
                        }
                        is CoreAdapterCallResult.Unconfigured -> f.reason
                        is CoreAdapterCallResult.Success -> ""
                    }
                    attemptedProviders += adapter.providerId
                    fallbackReason = reason
                    if (emittedAnyToken) {
                        emit(
                            AiStreamEvent.Completed(
                                AiRouteOutcome.PausedQuotaOrProviderUnavailable(
                                    messageEn = reason,
                                    messageFa = "خطا در ادامه جریان پاسخ از ${adapter.displayName}.",
                                    attemptedProviders = attemptedProviders,
                                    errorKind = ProviderErrorKind.SERVER_ERROR,
                                )
                            )
                        )
                        return@flow
                    }
                    continue
                }
            } else {
                // Non-streaming adapter fallback
                val outcome = routeAndExecute(request)
                if (outcome is AiRouteOutcome.Success) {
                    emit(
                        AiStreamEvent.Delta(
                            textDelta = outcome.outputEn,
                            providerId = outcome.providerId,
                            modelId = outcome.modelId,
                            isSimulated = outcome.isSimulatedExecution,
                        )
                    )
                }
                emit(AiStreamEvent.Completed(outcome))
                return@flow
            }
        }

        // Fall back to standard routeAndExecute for privacy, paid approval, or exhaustion reporting
        val finalOutcome = routeAndExecute(request)
        if (finalOutcome is AiRouteOutcome.Success) {
            emit(
                AiStreamEvent.Delta(
                    textDelta = finalOutcome.outputEn,
                    providerId = finalOutcome.providerId,
                    modelId = finalOutcome.modelId,
                    isSimulated = finalOutcome.isSimulatedExecution,
                )
            )
        }
        emit(AiStreamEvent.Completed(finalOutcome))
    }

    override suspend fun routeAndExecute(request: TaskRoutingRequest): AiRouteOutcome {
        val activeAdapters = activeAdaptersSnapshot(request.executionPolicy.allowSimulatedFallback)

        // 1. Privacy & Data Classification Check
        val isSensitive = request.dataClassification.isSensitiveOwnerData
        val privacyEligibleAdapters = filterPrivacyEligible(
            adapters = activeAdapters,
            isSensitive = isSensitive,
            explicitSensitiveDataAuthorized = request.explicitSensitiveDataAuthorized,
        )

        // 2. Collect candidate models matching technical capability requirements
        val capableFreeCandidates = collectCapableModels(
            adaptersToSearch = privacyEligibleAdapters.filter {
                it.tier == ProviderTier.FREE_CLOUD ||
                    (request.allowLocalOpenWeight && it.tier == ProviderTier.LOCAL_OPEN_WEIGHT)
            },
            request = request,
        )

        val orderedFreeCandidates = sortCandidatesIntelligently(capableFreeCandidates, request)

        val attemptedProviders = mutableListOf<String>()
        var fallbackReason: String? = null
        var lastErrorKind = ProviderErrorKind.RATE_LIMITED_QUOTA

        for ((adapter, model) in orderedFreeCandidates) {
            if (!isCircuitAllowingTraffic(adapter.providerId)) {
                attemptedProviders += adapter.providerId
                fallbackReason = "${adapter.displayName} circuit open or paused"
                lastErrorKind = ProviderErrorKind.SERVER_ERROR
                continue
            }
            val status = adapter.quotaStatus()
            if (!status.isAvailable) {
                attemptedProviders += adapter.providerId
                fallbackReason = if (status.remainingFreeRequests <= 0) {
                    lastErrorKind = ProviderErrorKind.RATE_LIMITED_QUOTA
                    "${adapter.displayName} quota exhausted"
                } else {
                    lastErrorKind = if (adapter.runtimeMode == AdapterRuntimeMode.UNCONFIGURED) {
                        ProviderErrorKind.UNAUTHENTICATED_OR_UNCONFIGURED
                    } else {
                        ProviderErrorKind.SERVER_ERROR
                    }
                    "${adapter.displayName} unavailable"
                }
                continue
            }

            when (val result = invokeWithPolicy(adapter, model, request)) {
                is AdapterCallResult.Success -> {
                    val category = if (adapter.tier == ProviderTier.LOCAL_OPEN_WEIGHT) {
                        UsageCostCategory.SELF_HOSTED_INFRA
                    } else {
                        UsageCostCategory.FREE_TIER
                    }
                    return AiRouteOutcome.Success(
                        persona = request.persona,
                        providerId = adapter.providerId,
                        modelId = model.modelId,
                        tier = adapter.tier,
                        usageCategory = category,
                        dataClassification = request.dataClassification,
                        outputEn = result.outputEn,
                        outputFa = result.outputFa,
                        inputTokens = result.inputTokens,
                        outputTokens = result.outputTokens,
                        estimatedApiCostUsd = 0.0,
                        estimatedInfraCostUsd = model.estimatedInfraCostPerCallUsd,
                        fallbackTriggered = attemptedProviders.isNotEmpty(),
                        fallbackFromProviderId = attemptedProviders.firstOrNull(),
                        fallbackReason = fallbackReason,
                        isSimulatedExecution = result.isSimulatedExecution,
                    )
                }

                is AdapterCallResult.QuotaExhausted -> {
                    attemptedProviders += adapter.providerId
                    fallbackReason = result.reason
                    lastErrorKind = result.errorKind
                }

                is AdapterCallResult.Unavailable -> {
                    attemptedProviders += adapter.providerId
                    fallbackReason = result.reason
                    lastErrorKind = result.errorKind
                }

                is AdapterCallResult.Unconfigured -> {
                    attemptedProviders += adapter.providerId
                    fallbackReason = result.reason
                    lastErrorKind = result.errorKind
                }
            }
        }

        // If sensitive data blocked external cloud providers and self-hosted couldn't fulfill it, reject on privacy
        if (isSensitive && !request.explicitSensitiveDataAuthorized) {
            val blockedExternal = activeAdapters
                .filter { it.tier.isExternalCloud }
                .map { it.providerId }
            if (blockedExternal.isNotEmpty()) {
                return AiRouteOutcome.PrivacyAuthorizationRequired(
                    dataClassification = request.dataClassification,
                    blockedProviders = blockedExternal,
                    messageEn = "Sensitive ${request.dataClassification.name} data blocked from external cloud providers. Authorize external transmission explicitly or route via capable self-hosted VPS worker.",
                    messageFa = "داده حساس (${request.dataClassification.name}) از ارسال به سرویس‌دهندگان ابری خارجی مسدود شد. بدون مجوز صریح مالک ارسال نمی‌شود.",
                )
            }
        }

        // 3. No eligible free/self-hosted model succeeded -> Enforce Spending Policy & Paid Approval Grant
        val paidCandidates = sortCandidatesIntelligently(
            collectCapableModels(
                adaptersToSearch = privacyEligibleAdapters.filter { it.tier == ProviderTier.PAID_CLOUD },
                request = request,
            ),
            request,
        )

        val bestPaid = paidCandidates.firstOrNull()
        if (bestPaid != null) {
            val (paidAdapter, paidModel) = bestPaid
            val estimatedUsd = estimateCostUsd(paidModel, inputTokens = 300, outputTokens = 400)

            val approvalId = request.explicitPaidApprovalId
            if (approvalId != null) {
                if (approvalId.isBlank()) {
                    return AiRouteOutcome.PausedQuotaOrProviderUnavailable(
                        messageEn = "Paid execution blocked: blank approval ID under $0.00 spending policy.",
                        messageFa = "اجرای پولی مسدود شد: شناسه تایید خالی است و بودجه خودکار ۰.۰۰ دلار می‌باشد.",
                        attemptedProviders = attemptedProviders + paidAdapter.providerId,
                        errorKind = ProviderErrorKind.POLICY_BLOCKED,
                    )
                }

                val grant = approvalGrantResolver(approvalId)
                if (grant == null) {
                    return AiRouteOutcome.PausedQuotaOrProviderUnavailable(
                        messageEn = "Paid execution blocked: approval ID '$approvalId' is missing, unapproved, or already consumed.",
                        messageFa = "اجرای پولی مسدود شد: شناسه تایید یافت نشد، تایید نشده یا قبلاً مصرف شده است.",
                        attemptedProviders = attemptedProviders + paidAdapter.providerId,
                        errorKind = ProviderErrorKind.POLICY_BLOCKED,
                    )
                }

                if (!matchesGrant(grant, approvalId, request, paidAdapter.providerId, paidModel.modelId, estimatedUsd)) {
                    return AiRouteOutcome.PausedQuotaOrProviderUnavailable(
                        messageEn = "Paid execution blocked: request parameters or estimated cost ($estimatedUsd USD) do not match approved proposal '$approvalId' (ceiling ${grant.maxApprovedCostUsd} USD).",
                        messageFa = "اجرای پولی مسدود شد: پارامترهای درخواست یا سقف هزینه با تایید ثبت‌شده مطابقت ندارد.",
                        attemptedProviders = attemptedProviders + paidAdapter.providerId,
                        errorKind = ProviderErrorKind.POLICY_BLOCKED,
                    )
                }

                when (val paidResult = invokeWithPolicy(paidAdapter, paidModel, request)) {
                    is AdapterCallResult.Success -> {
                        val realCost = estimateCostUsd(paidModel, paidResult.inputTokens, paidResult.outputTokens)
                        if (realCost > grant.maxApprovedCostUsd + COST_EPSILON) {
                            return AiRouteOutcome.PausedQuotaOrProviderUnavailable(
                                messageEn = "Paid execution blocked: actual cost ($realCost USD) exceeded approved ceiling (${grant.maxApprovedCostUsd} USD).",
                                messageFa = "اجرای پولی مسدود شد: هزینه واقعی از سقف تاییدشده فراتر رفت.",
                                attemptedProviders = attemptedProviders + paidAdapter.providerId,
                                errorKind = ProviderErrorKind.RATE_LIMITED_QUOTA,
                            )
                        }
                        return AiRouteOutcome.Success(
                            persona = request.persona,
                            providerId = paidAdapter.providerId,
                            modelId = paidModel.modelId,
                            tier = ProviderTier.PAID_CLOUD,
                            usageCategory = UsageCostCategory.PAID_API,
                            dataClassification = request.dataClassification,
                            outputEn = paidResult.outputEn,
                            outputFa = paidResult.outputFa,
                            inputTokens = paidResult.inputTokens,
                            outputTokens = paidResult.outputTokens,
                            estimatedApiCostUsd = realCost,
                            estimatedInfraCostUsd = 0.0,
                            fallbackTriggered = attemptedProviders.isNotEmpty(),
                            fallbackFromProviderId = attemptedProviders.firstOrNull(),
                            fallbackReason = fallbackReason,
                            isSimulatedExecution = paidResult.isSimulatedExecution,
                        )
                    }

                    is AdapterCallResult.QuotaExhausted -> {
                        return AiRouteOutcome.PausedQuotaOrProviderUnavailable(
                            messageEn = "Approved paid provider quota exhausted; operation paused.",
                            messageFa = "سهمیه ارائه‌دهنده پولی تاییدشده تمام شده است؛ عملیات متوقف شد.",
                            attemptedProviders = attemptedProviders + paidAdapter.providerId,
                            errorKind = paidResult.errorKind,
                        )
                    }

                    is AdapterCallResult.Unavailable -> {
                        return AiRouteOutcome.PausedQuotaOrProviderUnavailable(
                            messageEn = "Approved paid provider is currently unavailable; operation paused.",
                            messageFa = "ارائه‌دهنده پولی تاییدشده در دسترس نیست؛ عملیات متوقف شد.",
                            attemptedProviders = attemptedProviders + paidAdapter.providerId,
                            errorKind = paidResult.errorKind,
                        )
                    }

                    is AdapterCallResult.Unconfigured -> {
                        return AiRouteOutcome.PausedQuotaOrProviderUnavailable(
                            messageEn = "Approved paid provider is unconfigured: ${paidResult.reason}",
                            messageFa = "ارائه‌دهنده پولی تاییدشده پیکربندی نشده است.",
                            attemptedProviders = attemptedProviders + paidAdapter.providerId,
                            errorKind = paidResult.errorKind,
                        )
                    }
                }
            }

            // Enforce OwnerSpendingPolicy: automatic paid calls are blocked unless explicitly permitted
            val autoAllowed = policy.allowAutomaticPaidCalls &&
                policy.defaultAutoBudgetUsd > 0.0 &&
                policy.currentAutoSpendLimitUsd > 0.0 &&
                estimatedUsd <= policy.currentAutoSpendLimitUsd + COST_EPSILON

            if (autoAllowed) {
                when (val autoResult = invokeWithPolicy(paidAdapter, paidModel, request)) {
                    is AdapterCallResult.Success -> {
                        val realCost = estimateCostUsd(paidModel, autoResult.inputTokens, autoResult.outputTokens)
                        if (realCost > policy.currentAutoSpendLimitUsd + COST_EPSILON) {
                            return AiRouteOutcome.PausedQuotaOrProviderUnavailable(
                                messageEn = "Auto-spend cap (${policy.currentAutoSpendLimitUsd} USD) exceeded; operation paused.",
                                messageFa = "سقف هزینه خودکار رد شد؛ عملیات متوقف گردید.",
                                attemptedProviders = attemptedProviders + paidAdapter.providerId,
                                errorKind = ProviderErrorKind.RATE_LIMITED_QUOTA,
                            )
                        }
                        return AiRouteOutcome.Success(
                            persona = request.persona,
                            providerId = paidAdapter.providerId,
                            modelId = paidModel.modelId,
                            tier = ProviderTier.PAID_CLOUD,
                            usageCategory = UsageCostCategory.PAID_API,
                            dataClassification = request.dataClassification,
                            outputEn = autoResult.outputEn,
                            outputFa = autoResult.outputFa,
                            inputTokens = autoResult.inputTokens,
                            outputTokens = autoResult.outputTokens,
                            estimatedApiCostUsd = realCost,
                            estimatedInfraCostUsd = 0.0,
                            fallbackTriggered = attemptedProviders.isNotEmpty(),
                            fallbackFromProviderId = attemptedProviders.firstOrNull(),
                            fallbackReason = fallbackReason,
                            isSimulatedExecution = autoResult.isSimulatedExecution,
                        )
                    }

                    is AdapterCallResult.QuotaExhausted -> {
                        return AiRouteOutcome.PausedQuotaOrProviderUnavailable(
                            messageEn = "Paid provider quota exhausted; operation paused.",
                            messageFa = "سهمیه ارائه‌دهنده پولی تمام شد؛ عملیات متوقف گردید.",
                            attemptedProviders = attemptedProviders + paidAdapter.providerId,
                            errorKind = autoResult.errorKind,
                        )
                    }

                    is AdapterCallResult.Unavailable -> {
                        return AiRouteOutcome.PausedQuotaOrProviderUnavailable(
                            messageEn = "Paid provider unavailable; operation paused.",
                            messageFa = "ارائه‌دهنده پولی در دسترس نیست؛ عملیات متوقف شد.",
                            attemptedProviders = attemptedProviders + paidAdapter.providerId,
                            errorKind = autoResult.errorKind,
                        )
                    }

                    is AdapterCallResult.Unconfigured -> {
                        return AiRouteOutcome.PausedQuotaOrProviderUnavailable(
                            messageEn = "Paid provider unconfigured; operation paused.",
                            messageFa = "ارائه‌دهنده پولی پیکربندی نشده است؛ عملیات متوقف شد.",
                            attemptedProviders = attemptedProviders + paidAdapter.providerId,
                            errorKind = autoResult.errorKind,
                        )
                    }
                }
            }

            // Default Owner Mode ($0.00 auto budget): pause and request explicit owner approval
            return AiRouteOutcome.PaidApprovalRequired(
                proposal = PaidInferenceProposal(
                    id = "paid-${UUID.randomUUID().toString().take(8)}",
                    persona = request.persona,
                    taskTitle = request.taskTitle,
                    complexity = request.complexity,
                    requiresCoding = request.requiresCoding,
                    requiredModalities = request.requiredModalities,
                    dataClassification = request.dataClassification,
                    explicitSensitiveDataAuthorized = request.explicitSensitiveDataAuthorized,
                    targetProviderId = paidAdapter.providerId,
                    targetModelId = paidModel.modelId,
                    estimatedCostUsd = estimatedUsd,
                    reasonEn = "No eligible free or open-weight model available (${fallbackReason ?: "capability/quota requirement"}). Owner Mode auto-budget is $${policy.currentAutoSpendLimitUsd}; explicit approval required.",
                    reasonFa = "مدل رایگان یا متن‌باز واجد شرایط در دسترس نیست (${fallbackReason ?: "نیازمندی مدل/سهمیه"}). بودجه خودکار مالک ${policy.currentAutoSpendLimitUsd} دلار است؛ تایید صریح لازم است.",
                    isSimulated = paidAdapter.runtimeMode == AdapterRuntimeMode.SIMULATED_SANDBOX,
                    createdAtEpochMs = System.currentTimeMillis(),
                )
            )
        }

        return AiRouteOutcome.PausedQuotaOrProviderUnavailable(
            messageEn = fallbackReason
                ?: "No configured or available providers matched request; operation paused without spending ($0.00).",
            messageFa = "ارائه‌دهنده واجد شرایط یا دارای سهمیه در دسترس نیست؛ عملیات بدون ایجاد هزینه (۰.۰۰ دلار) متوقف شد.",
            attemptedProviders = attemptedProviders,
            errorKind = lastErrorKind,
        )
    }

    private suspend fun invokeWithPolicy(
        adapter: AiProviderAdapter,
        model: AiModelDescriptor,
        request: TaskRoutingRequest,
    ): AdapterCallResult {
        val maxRetries = request.executionPolicy.maxRetriesPerProvider.coerceIn(0, 3)
        val timeoutMs = request.executionPolicy.requestTimeoutMs.coerceIn(250L, 120_000L)
        val baseBackoff = request.executionPolicy.retryBackoffMs.coerceIn(0L, 2_000L)

        var attempt = 0
        while (true) {
            val startedMs = System.currentTimeMillis()
            val callResult = try {
                withTimeout(timeoutMs) {
                    adapter.invoke(model, request)
                }
            } catch (_: TimeoutCancellationException) {
                AdapterCallResult.Unavailable(
                    reason = "Provider '${adapter.providerId}' timed out after ${timeoutMs}ms.",
                    errorKind = ProviderErrorKind.TIMEOUT,
                    isRetryable = true,
                )
            } catch (ce: CancellationException) {
                throw ce
            }

            val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(0L)
            when (callResult) {
                is AdapterCallResult.Success -> {
                    recordOutcomeTelemetry(adapter.providerId, true, elapsed, null, null)
                    return callResult.copy(latencyMs = elapsed)
                }
                is AdapterCallResult.QuotaExhausted -> {
                    recordOutcomeTelemetry(adapter.providerId, false, elapsed, callResult.errorKind, callResult.reason)
                    return callResult
                }
                is AdapterCallResult.Unconfigured -> {
                    recordOutcomeTelemetry(adapter.providerId, false, elapsed, callResult.errorKind, callResult.reason)
                    return callResult
                }
                is AdapterCallResult.Unavailable -> {
                    recordOutcomeTelemetry(adapter.providerId, false, elapsed, callResult.errorKind, callResult.reason)
                    if (!callResult.isRetryable || attempt >= maxRetries) {
                        return callResult
                    }
                    attempt++
                    if (baseBackoff > 0L) {
                        delay(baseBackoff * attempt)
                    }
                }
            }
        }
    }

    private fun activeAdaptersSnapshot(allowSimulatedFallback: Boolean): List<AiProviderAdapter> =
        registeredAdapters.filter { adapter ->
            val state = telemetryMap[adapter.providerId]?.lifecycleState ?: ProviderLifecycleState.ACTIVE
            state != ProviderLifecycleState.PAUSED &&
                state != ProviderLifecycleState.SHUTDOWN &&
                (allowSimulatedFallback || adapter.runtimeMode != AdapterRuntimeMode.SIMULATED_SANDBOX)
        }

    private fun isCircuitAllowingTraffic(providerId: String): Boolean {
        val t = telemetryMap[providerId] ?: return true
        if (t.lifecycleState == ProviderLifecycleState.PAUSED || t.lifecycleState == ProviderLifecycleState.SHUTDOWN) {
            return false
        }
        val openUntil = t.circuitOpenUntilEpochMs ?: return true
        return System.currentTimeMillis() >= openUntil
    }

    private fun recordOutcomeTelemetry(
        providerId: String,
        succeeded: Boolean,
        latencyMs: Long?,
        errorKind: ProviderErrorKind?,
        errorMessage: String?,
    ) {
        val now = System.currentTimeMillis()
        val prev = telemetryMap[providerId] ?: RuntimeTelemetry()
        val updated = if (succeeded) {
            prev.copy(
                healthState = ProviderHealthState.HEALTHY,
                consecutiveFailures = 0,
                circuitOpenUntilEpochMs = null,
                lastLatencyMs = latencyMs ?: prev.lastLatencyMs,
                lastErrorKind = null,
                lastErrorMessage = null,
                lastCheckedEpochMs = now,
            )
        } else {
            val failures = prev.consecutiveFailures + 1
            val openUntil = if (failures >= CIRCUIT_BREAKER_THRESHOLD &&
                errorKind != ProviderErrorKind.UNAUTHENTICATED_OR_UNCONFIGURED
            ) {
                now + CIRCUIT_COOLDOWN_MS
            } else {
                prev.circuitOpenUntilEpochMs
            }
            val nextHealth = when {
                errorKind == ProviderErrorKind.UNAUTHENTICATED_OR_UNCONFIGURED -> ProviderHealthState.UNCONFIGURED
                openUntil != null -> ProviderHealthState.UNHEALTHY
                else -> ProviderHealthState.DEGRADED
            }
            prev.copy(
                healthState = nextHealth,
                consecutiveFailures = failures,
                circuitOpenUntilEpochMs = openUntil,
                lastLatencyMs = latencyMs ?: prev.lastLatencyMs,
                lastErrorKind = errorKind,
                lastErrorMessage = errorMessage,
                lastCheckedEpochMs = now,
            )
        }
        telemetryMap[providerId] = updated
        publishHealthSnapshot()
    }

    private fun publishHealthSnapshot(): List<ProviderHealthReport> {
        val reports = registeredAdapters.map { adapter ->
            val t = telemetryMap[adapter.providerId] ?: RuntimeTelemetry()
            ProviderHealthReport(
                providerId = adapter.providerId,
                displayName = adapter.displayName,
                runtimeMode = adapter.runtimeMode,
                lifecycleState = t.lifecycleState,
                healthState = t.healthState,
                supportsStreaming = adapter.supportsStreaming,
                consecutiveFailures = t.consecutiveFailures,
                lastLatencyMs = t.lastLatencyMs,
                lastErrorKind = t.lastErrorKind,
                lastErrorMessage = t.lastErrorMessage,
                circuitOpenUntilEpochMs = t.circuitOpenUntilEpochMs,
                lastCheckedEpochMs = t.lastCheckedEpochMs,
            )
        }
        healthReportsFlow.value = reports
        return reports
    }

    private fun filterPrivacyEligible(
        adapters: List<AiProviderAdapter>,
        isSensitive: Boolean,
        explicitSensitiveDataAuthorized: Boolean,
    ): List<AiProviderAdapter> =
        adapters.filter { adapter ->
            if (!isSensitive) {
                true
            } else if (!adapter.tier.isExternalCloud && adapter.retentionPolicy.allowsSensitiveDataByDefault) {
                true
            } else {
                explicitSensitiveDataAuthorized
            }
        }

    private fun matchesGrant(
        grant: PaidApprovalGrant,
        approvalId: String,
        request: TaskRoutingRequest,
        providerId: String,
        modelId: String,
        estimatedUsd: Double,
    ): Boolean =
        grant.approvalId == approvalId &&
            grant.persona == request.persona &&
            grant.targetProviderId == providerId &&
            grant.targetModelId == modelId &&
            grant.complexity == request.complexity &&
            grant.requiresCoding == request.requiresCoding &&
            grant.requiredModalities == request.requiredModalities &&
            grant.dataClassification == request.dataClassification &&
            grant.explicitSensitiveDataAuthorized == request.explicitSensitiveDataAuthorized &&
            grant.maxApprovedCostUsd >= 0.0 &&
            estimatedUsd <= grant.maxApprovedCostUsd + COST_EPSILON

    private companion object {
        const val COST_EPSILON = 1e-9
        const val CIRCUIT_BREAKER_THRESHOLD = 3
        const val CIRCUIT_COOLDOWN_MS = 30_000L
    }

    private fun collectCapableModels(
        adaptersToSearch: List<AiProviderAdapter>,
        request: TaskRoutingRequest,
    ): List<Pair<AiProviderAdapter, AiModelDescriptor>> =
        adaptersToSearch.flatMap { adapter ->
            adapter.models.filter { model ->
                model.maxComplexity.ordinal >= request.complexity.ordinal &&
                    (!request.requiresCoding || model.supportsCoding) &&
                    (!request.requiresMultilingualFaEn || model.supportsMultilingualFaEn) &&
                    request.requiredModalities.all { it in model.supportedModalities } &&
                    (!model.requiresGpuWorker || gpuWorkerAvailable)
            }.map { model -> adapter to model }
        }

    private fun sortCandidatesIntelligently(
        candidates: List<Pair<AiProviderAdapter, AiModelDescriptor>>,
        request: TaskRoutingRequest,
    ): List<Pair<AiProviderAdapter, AiModelDescriptor>> =
        candidates.sortedWith(
            compareBy<Pair<AiProviderAdapter, AiModelDescriptor>>(
                // 1. Free cloud first, then self-hosted open-weight, then paid cloud (spending policy protected)
                { (adapter, _) ->
                    when (adapter.tier) {
                        ProviderTier.FREE_CLOUD -> 0
                        ProviderTier.LOCAL_OPEN_WEIGHT -> 1
                        ProviderTier.PAID_CLOUD -> 2
                    }
                },
                // 2. Caller's preferred provider order within tier
                { (adapter, _) ->
                    val idx = request.preferredProviderIds.indexOf(adapter.providerId)
                    if (idx >= 0) idx else Int.MAX_VALUE
                },
                // 3. Live configured providers ahead of simulated fallbacks and unconfigured endpoints
                { (adapter, _) ->
                    when (adapter.runtimeMode) {
                        AdapterRuntimeMode.LIVE_CONFIGURED -> 0
                        AdapterRuntimeMode.SIMULATED_SANDBOX -> 1
                        AdapterRuntimeMode.UNCONFIGURED -> 2
                    }
                },
                // 4. Preferred model ID if specified
                { (_, model) ->
                    if (request.preferredModelId != null && model.modelId == request.preferredModelId) 0 else 1
                },
                // 5. For simple tasks, avoid burning scarce high-tier reasoning models when a lighter model suffices
                { (_, model) ->
                    if (request.complexity == TaskComplexity.SIMPLE) model.maxComplexity.ordinal else 0
                },
                // 6. Lower latency
                { (_, model) -> model.avgLatencyMs },
            )
        )

    private fun estimateCostUsd(model: AiModelDescriptor, inputTokens: Int, outputTokens: Int): Double =
        ((inputTokens / 1000.0) * model.costPer1kInputUsd) +
            ((outputTokens / 1000.0) * model.costPer1kOutputUsd)
}

/**
 * Persona-level service shared across all 4 AFRINA personas.
 * Consumes [PersonaAiRouter] so swapping or adding providers never alters persona logic.
 */
class PersonaDispatcher(private val router: PersonaAiRouter) {
    suspend fun runPersonaTask(
        persona: AfrinaPersona,
        taskTitle: String,
        prompt: String,
        complexity: TaskComplexity,
        requiresCoding: Boolean,
        requiredModalities: Set<AiModality> = setOf(AiModality.TEXT),
        dataClassification: DataClassification,
        explicitSensitiveDataAuthorized: Boolean = false,
        explicitPaidApprovalId: String? = null,
        allowLocalOpenWeight: Boolean = true,
        preferredProviderIds: List<String> = emptyList(),
        preferredModelId: String? = null,
    ): AiRouteOutcome =
        router.routeAndExecute(
            TaskRoutingRequest(
                persona = persona,
                taskTitle = taskTitle,
                prompt = prompt,
                complexity = complexity,
                requiresCoding = requiresCoding,
                requiresMultilingualFaEn = true,
                requiredModalities = requiredModalities,
                dataClassification = dataClassification,
                explicitSensitiveDataAuthorized = explicitSensitiveDataAuthorized,
                explicitPaidApprovalId = explicitPaidApprovalId,
                allowLocalOpenWeight = allowLocalOpenWeight,
                preferredProviderIds = preferredProviderIds,
                preferredModelId = preferredModelId,
            )
        )

    fun streamPersonaTask(
        persona: AfrinaPersona,
        taskTitle: String,
        prompt: String,
        complexity: TaskComplexity,
        requiresCoding: Boolean,
        requiredModalities: Set<AiModality> = setOf(AiModality.TEXT),
        dataClassification: DataClassification,
        explicitSensitiveDataAuthorized: Boolean = false,
        allowLocalOpenWeight: Boolean = true,
        preferredProviderIds: List<String> = emptyList(),
    ): Flow<AiStreamEvent> =
        router.routeAndStream(
            TaskRoutingRequest(
                persona = persona,
                taskTitle = taskTitle,
                prompt = prompt,
                complexity = complexity,
                requiresCoding = requiresCoding,
                requiresMultilingualFaEn = true,
                requiredModalities = requiredModalities,
                dataClassification = dataClassification,
                explicitSensitiveDataAuthorized = explicitSensitiveDataAuthorized,
                allowLocalOpenWeight = allowLocalOpenWeight,
                preferredProviderIds = preferredProviderIds,
            )
        )
}
