package com.example.afrina.core.persona

import com.afrina.core.persona.CoreApplicationAffectivePolicy
import com.afrina.core.persona.CoreConversationalToneGuidance
import com.afrina.core.persona.CoreEmotionalCue
import com.afrina.core.persona.CoreEscalationLevel
import com.afrina.core.persona.CoreInferredEmotionalSignal
import com.afrina.core.routing.CorePersonaRole
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * Conceptual computational affective self-regulation & conversational tone guidance engine.
 *
 * Safeguards:
 * - Models bounded computational signals under strict owner policy control.
 * - Recognizes non-diagnostic conversational cues (EN/FA) as INFERRED hypotheses only
 *   (`isInferredHypothesis = true`, `isConfirmedFact = false`), NEVER medical/psychiatric diagnoses.
 * - Supports distress de-escalation, per-application affective policies, and privacy-safe clearing
 *   of transient conversational state without leaking emotional cues into long-term confirmed facts.
 */
class AffectiveRegulationEngine(
    initialPolicy: AffectiveControlPolicy = AffectiveControlPolicy(),
    initialState: AffectiveState = AffectiveState(
        dopamineLike = initialPolicy.baselineDopamine,
        serotoninLike = initialPolicy.baselineSerotonin,
        endorphinLike = initialPolicy.baselineEndorphin,
        cortisolLike = initialPolicy.baselineCortisol,
        isConceptualComputationalModel = true,
        isFrozenByOwner = initialPolicy.ownerLockFrozen,
    ),
) {
    private val policyFlow = MutableStateFlow(initialPolicy)
    private val stateFlow = MutableStateFlow(initialState)
    private val appPolicies = ConcurrentHashMap<String, CoreApplicationAffectivePolicy>()
    private val transientConversationSignals = ConcurrentHashMap<String, CoreConversationalToneGuidance>()

    fun observeState(): StateFlow<AffectiveState> = stateFlow.asStateFlow()
    fun observePolicy(): StateFlow<AffectiveControlPolicy> = policyFlow.asStateFlow()

    @Synchronized
    fun currentState(): AffectiveState = stateFlow.value

    @Synchronized
    fun currentPolicy(): AffectiveControlPolicy = policyFlow.value

    fun configureApplicationPolicy(policy: CoreApplicationAffectivePolicy): CoreApplicationAffectivePolicy {
        val sanitized = policy.copy(
            maxExpressiveness = policy.maxExpressiveness.coerceIn(0.1, 1.0),
            defaultSupportiveWarmth = policy.defaultSupportiveWarmth.coerceIn(0.1, 1.0),
        )
        appPolicies[sanitized.appId] = sanitized
        return sanitized
    }

    fun getApplicationPolicy(appId: String): CoreApplicationAffectivePolicy =
        appPolicies[appId] ?: CoreApplicationAffectivePolicy(appId = appId)

    fun observeConversationGuidance(
        appId: String,
        tenantNamespace: String = "tenant:master_owner",
    ): CoreConversationalToneGuidance? = transientConversationSignals[contextKey(appId, tenantNamespace)]

    fun clearConversationContext(
        appId: String? = null,
        tenantNamespace: String = "tenant:master_owner",
    ) {
        if (appId == null) {
            transientConversationSignals.keys
                .filter { it.endsWith("@$tenantNamespace") }
                .forEach { transientConversationSignals.remove(it) }
        } else {
            transientConversationSignals.remove(contextKey(appId, tenantNamespace))
        }
    }

    @Synchronized
    fun analyzeTextAndBuildGuidance(
        text: String,
        appId: String = "afrina_core",
        persona: CorePersonaRole = CorePersonaRole.COMPANION_EMPATHY,
        tenantNamespace: String = "tenant:master_owner",
        userPreferences: InteractionPreferencesConfig? = null,
    ): CoreConversationalToneGuidance {
        val appPolicy = getApplicationPolicy(appId)
        val signal = if (appPolicy.enableEmotionSignalDetection) {
            detectConversationalCue(text)
        } else {
            CoreInferredEmotionalSignal(
                detectedCue = CoreEmotionalCue.CALM_NEUTRAL,
                confidence = 1.0,
                escalationLevel = CoreEscalationLevel.NONE,
            )
        }

        val deEscalation = appPolicy.enableDistressDeEscalation &&
            (signal.escalationLevel == CoreEscalationLevel.HIGH_DISTRESS ||
                signal.detectedCue == CoreEmotionalCue.OVERWHELMED_OR_DISTRESSED ||
                signal.detectedCue == CoreEmotionalCue.FRUSTRATED_OR_URGENT)

        // Update bounded computational state gently on distress cues if learning allowed
        val policy = policyFlow.value
        if (!policy.ownerLockFrozen && policy.allowAdaptiveLearning) {
            when (signal.detectedCue) {
                CoreEmotionalCue.OVERWHELMED_OR_DISTRESSED,
                CoreEmotionalCue.FRUSTRATED_OR_URGENT -> applyEvent(
                    AffectiveSignalEvent.RISK_OR_PRIVACY_ALERT,
                    "De-escalation tone calibration for $appId",
                )
                CoreEmotionalCue.GRATITUDE_OR_POSITIVE -> applyEvent(
                    AffectiveSignalEvent.OWNER_POSITIVE_FEEDBACK,
                    "Positive user cue calibration for $appId",
                )
                else -> Unit
            }
        }

        val personaBaseEmpathy = when (persona) {
            CorePersonaRole.COMPANION_EMPATHY -> 0.85
            CorePersonaRole.ARCHITECT_STRATEGIST -> 0.50
            CorePersonaRole.BUILDER_ENGINEER -> 0.45
            CorePersonaRole.GUARDIAN_SENTINEL -> 0.40
        }
        val personaBaseDirectness = when (persona) {
            CorePersonaRole.COMPANION_EMPATHY -> 0.55
            CorePersonaRole.ARCHITECT_STRATEGIST -> 0.85
            CorePersonaRole.BUILDER_ENGINEER -> 0.90
            CorePersonaRole.GUARDIAN_SENTINEL -> 0.88
        }

        val effectiveEmpathy = if (!appPolicy.allowToneAdaptation) {
            appPolicy.defaultSupportiveWarmth
        } else if (deEscalation) {
            maxOf(personaBaseEmpathy, appPolicy.defaultSupportiveWarmth, 0.85).coerceAtMost(appPolicy.maxExpressiveness.coerceAtLeast(0.85))
        } else {
            ((personaBaseEmpathy + appPolicy.defaultSupportiveWarmth) / 2.0).coerceAtMost(appPolicy.maxExpressiveness.coerceAtLeast(0.4))
        }

        val effectiveDirectness = if (deEscalation) {
            (personaBaseDirectness - 0.15).coerceIn(0.35, 0.85)
        } else {
            personaBaseDirectness
        }

        val toneLabel = when {
            signal.escalationLevel == CoreEscalationLevel.HIGH_DISTRESS && appPolicy.enableDistressDeEscalation ->
                "calm_deescalating_empathetic"
            signal.detectedCue == CoreEmotionalCue.FRUSTRATED_OR_URGENT && appPolicy.enableDistressDeEscalation ->
                "patient_reassuring_actionable"
            signal.detectedCue == CoreEmotionalCue.CURIOUS_ENTHUSIASTIC ->
                "encouraging_collaborative"
            signal.detectedCue == CoreEmotionalCue.GRATITUDE_OR_POSITIVE ->
                "warm_affirming"
            else -> "${persona.name.lowercase()}_balanced"
        }

        val lengthGuidance = when (userPreferences?.responseLength ?: runCatching { ResponseLengthPreference.valueOf(appPolicy.preferredResponseLength) }.getOrDefault(ResponseLengthPreference.BALANCED)) {
            ResponseLengthPreference.CONCISE -> "Keep reply concise and focused."
            ResponseLengthPreference.BALANCED -> "Provide clear, balanced guidance."
            ResponseLengthPreference.DETAILED -> "Provide thorough step-by-step detail."
        }

        val promptSummary = buildString {
            append("Tone=").append(toneLabel).append(". ")
            if (deEscalation) {
                append("De-escalate calmly with grounding, non-judgmental empathy; do not diagnose any medical or psychological condition. ")
            } else {
                append("Maintain persona-consistent tone without treating inferred mood cues as confirmed user facts. ")
            }
            append(lengthGuidance)
        }

        val guidance = CoreConversationalToneGuidance(
            appId = appId,
            persona = persona,
            recommendedToneLabel = toneLabel,
            deEscalationActive = deEscalation,
            empathyLevel = effectiveEmpathy.coerceIn(0.0, 1.0),
            directnessLevel = effectiveDirectness.coerceIn(0.0, 1.0),
            promptInstructionSummary = promptSummary,
            inferredSignal = signal,
        )

        // Store transient metadata only (no raw prompt stored); omit entirely if persistEmotionalContextInMemory is strictly transient/off
        transientConversationSignals[contextKey(appId, tenantNamespace)] = guidance
        return guidance
    }

    @Synchronized
    fun updateOwnerPolicy(newPolicy: AffectiveControlPolicy): AffectiveControlPolicy {
        val sanitized = newPolicy.copy(
            maxStepDelta = newPolicy.maxStepDelta.coerceIn(0.01, 0.25),
            baselineDopamine = newPolicy.baselineDopamine.coerceIn(0.0, 1.0),
            baselineSerotonin = newPolicy.baselineSerotonin.coerceIn(0.0, 1.0),
            baselineEndorphin = newPolicy.baselineEndorphin.coerceIn(0.0, 1.0),
            baselineCortisol = newPolicy.baselineCortisol.coerceIn(0.0, 1.0),
        )
        policyFlow.value = sanitized
        stateFlow.value = stateFlow.value.copy(
            isFrozenByOwner = sanitized.ownerLockFrozen,
            isConceptualComputationalModel = true,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        return sanitized
    }

    @Synchronized
    fun applyEvent(event: AffectiveSignalEvent, reason: String): AffectiveState {
        val policy = policyFlow.value
        val current = stateFlow.value
        if (policy.ownerLockFrozen || !policy.allowAdaptiveLearning) {
            return current
        }

        val step = policy.maxStepDelta
        val (dDelta, sDelta, eDelta, cDelta) = when (event) {
            AffectiveSignalEvent.TASK_SUCCESS -> Quadruple(+0.06, +0.02, +0.04, -0.04)
            AffectiveSignalEvent.COMPLEX_PROGRESS -> Quadruple(+0.08, +0.01, +0.05, -0.02)
            AffectiveSignalEvent.RISK_OR_PRIVACY_ALERT -> Quadruple(-0.04, -0.03, -0.02, +0.10)
            AffectiveSignalEvent.CALM_STEADY_INTERACTION -> Quadruple(+0.01, +0.05, +0.02, -0.05)
            AffectiveSignalEvent.OWNER_POSITIVE_FEEDBACK -> Quadruple(+0.08, +0.05, +0.06, -0.06)
        }

        val updated = current.copy(
            dopamineLike = (current.dopamineLike + dDelta.coerceIn(-step, step)).coerceIn(0.0, 1.0),
            serotoninLike = (current.serotoninLike + sDelta.coerceIn(-step, step)).coerceIn(0.0, 1.0),
            endorphinLike = (current.endorphinLike + eDelta.coerceIn(-step, step)).coerceIn(0.0, 1.0),
            cortisolLike = (current.cortisolLike + cDelta.coerceIn(-step, step)).coerceIn(0.0, 1.0),
            isConceptualComputationalModel = true,
            isFrozenByOwner = false,
            lastRegulationReason = reason,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        stateFlow.value = updated
        return updated
    }

    @Synchronized
    fun regulateHomeostasis(factor: Double = 0.25): AffectiveState {
        val policy = policyFlow.value
        val current = stateFlow.value
        if (policy.ownerLockFrozen || !policy.allowSelfRegulation) {
            return current
        }

        val alpha = factor.coerceIn(0.05, 1.0)
        val step = policy.maxStepDelta

        fun moveToward(value: Double, target: Double): Double =
            (value + ((target - value) * alpha).coerceIn(-step, step)).coerceIn(0.0, 1.0)

        val regulated = current.copy(
            dopamineLike = moveToward(current.dopamineLike, policy.baselineDopamine),
            serotoninLike = moveToward(current.serotoninLike, policy.baselineSerotonin),
            endorphinLike = moveToward(current.endorphinLike, policy.baselineEndorphin),
            cortisolLike = moveToward(current.cortisolLike, policy.baselineCortisol),
            isConceptualComputationalModel = true,
            lastRegulationReason = "Homeostatic self-regulation toward owner baseline",
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        stateFlow.value = regulated
        return regulated
    }

    @Synchronized
    fun resetToOwnerBaselines(): AffectiveState {
        val policy = policyFlow.value
        val reset = AffectiveState(
            dopamineLike = policy.baselineDopamine,
            serotoninLike = policy.baselineSerotonin,
            endorphinLike = policy.baselineEndorphin,
            cortisolLike = policy.baselineCortisol,
            isConceptualComputationalModel = true,
            isFrozenByOwner = policy.ownerLockFrozen,
            lastRegulationReason = "Owner reset to baseline",
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        stateFlow.value = reset
        return reset
    }

    private fun detectConversationalCue(rawText: String): CoreInferredEmotionalSignal {
        val text = rawText.lowercase()
        val highDistressKeywords = listOf(
            "overwhelmed", "panicking", "panic", "hopeless", "stressed out", "cant cope", "can't cope",
            "خسته شدم", "نگرانم", "مضطرب", "استرس", "کلافه", "ناامید", "کم آوردم", "تحت فشار",
        )
        val frustrationKeywords = listOf(
            "broken", "urgent", "angry", "annoyed", "failing again", "why doesn't", "useless", "blocked",
            "عصبانی", "خراب", "فوری", "نمی‌شود", "ناراحت", "گیر کرده",
        )
        val positiveKeywords = listOf(
            "thank", "thanks", "great", "awesome", "perfect", "helpful", "love it",
            "ممنون", "سپاس", "عالی", "خوب بود", "دمت گرم",
        )
        val curiousKeywords = listOf(
            "how does", "explore", "curious", "idea", "design", "what if",
            "چطور", "پیشنهاد", "ایده", "کنجکاو",
        )

        return when {
            highDistressKeywords.any { it in text } -> CoreInferredEmotionalSignal(
                detectedCue = CoreEmotionalCue.OVERWHELMED_OR_DISTRESSED,
                confidence = 0.82,
                escalationLevel = CoreEscalationLevel.HIGH_DISTRESS,
            )
            frustrationKeywords.any { it in text } -> CoreInferredEmotionalSignal(
                detectedCue = CoreEmotionalCue.FRUSTRATED_OR_URGENT,
                confidence = 0.76,
                escalationLevel = CoreEscalationLevel.ELEVATED,
            )
            positiveKeywords.any { it in text } -> CoreInferredEmotionalSignal(
                detectedCue = CoreEmotionalCue.GRATITUDE_OR_POSITIVE,
                confidence = 0.80,
                escalationLevel = CoreEscalationLevel.NONE,
            )
            curiousKeywords.any { it in text } -> CoreInferredEmotionalSignal(
                detectedCue = CoreEmotionalCue.CURIOUS_ENTHUSIASTIC,
                confidence = 0.72,
                escalationLevel = CoreEscalationLevel.NONE,
            )
            else -> CoreInferredEmotionalSignal(
                detectedCue = CoreEmotionalCue.CALM_NEUTRAL,
                confidence = 0.60,
                escalationLevel = CoreEscalationLevel.NONE,
            )
        }
    }

    private fun contextKey(appId: String, tenantNamespace: String) = "$appId@$tenantNamespace"

    private data class Quadruple(
        val dopamine: Double,
        val serotonin: Double,
        val endorphin: Double,
        val cortisol: Double,
    )
}
