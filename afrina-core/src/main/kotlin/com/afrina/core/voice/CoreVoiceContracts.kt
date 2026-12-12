package com.afrina.core.voice

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlin.math.log10
import kotlin.math.max

enum class CoreVoiceVadDecision {
    SILENCE,
    NOISE_REJECTED,
    SPEECH_ACTIVE,
    PAUSE_HOLDING,
    END_OF_TURN,
}

enum class CoreAudioSessionState {
    IDLE,
    PERMISSION_REQUIRED,
    LISTENING,
    THINKING,
    SPEAKING,
    INTERRUPTED,
    PAUSED_ERROR,
    CANCELLED,
}

data class CoreVoiceSessionHandle(
    val sessionId: String,
    val personaName: String,
    val localeTag: String,
    val state: CoreAudioSessionState,
    val micHardwareReady: Boolean,
    val sttConfigured: Boolean,
    val ttsConfigured: Boolean,
)

fun interface CoreAudioPermissionChecker {
    fun hasRecordAudioPermission(): Boolean
}

data class CoreAudioFrame(
    val sequenceId: Long,
    val timestampMs: Long,
    val rmsEnergy: Double,
    val peakAmplitude: Double = rmsEnergy,
    val zeroCrossingRate: Double = 0.15,
    val durationMs: Int = 20,
)

data class CoreEndOfTurnPolicy(
    val sampleRateHz: Int = 16_000,
    val frameDurationMs: Int = 20,
    val pauseToleranceMs: Long = 550L,
    val endOfTurnSilenceMs: Long = 1_100L,
    val minSpeechBurstMs: Long = 160L,
    val minSnrDb: Double = 6.0,
    val initialNoiseFloorRms: Double = 0.02,
    val noiseAdaptationRate: Double = 0.08,
)

data class CoreVadEvaluation(
    val decision: CoreVoiceVadDecision,
    val signalToNoiseRatioDb: Double,
    val noiseFloorRms: Double,
    val activeSpeechDurationMs: Long,
    val silenceElapsedMs: Long,
    val timestampMs: Long,
)

data class CoreSpeechPartial(
    val utteranceId: String,
    val text: String,
    val localeTag: String,
    val confidence: Double,
    val isFinal: Boolean = false,
)

data class CoreSpeechFinal(
    val utteranceId: String,
    val text: String,
    val localeTag: String,
    val confidence: Double,
    val engineId: String,
    val isRealSpeechRecognition: Boolean,
)

data class CoreSpeechOutputRequest(
    val turnId: String,
    val text: String,
    val localeTag: String,
    val pitchShift: Double = 0.0,
    val speakingRate: Double = 1.0,
)

data class CoreSpeechOutputResult(
    val turnId: String,
    val portId: String,
    val isSynthesisEngineConfigured: Boolean,
    val completedNaturally: Boolean,
    val interruptedByOwner: Boolean,
    val statusNote: String,
)

/**
 * Stable Voice & Conversation ports exposed by AFRINA AI CORE.
 */
interface CoreMicrophoneCapturePort {
    val isCapturing: StateFlow<Boolean>
    val isHardwareReady: Boolean get() = true
    suspend fun startCapture(frameDurationMs: Int = 20, sampleRateHz: Int = 16_000): Result<Unit>
    suspend fun stopCapture()
    fun frames(): Flow<CoreAudioFrame>
}

interface CoreVoiceActivityDetector {
    fun reset()
    fun evaluateFrame(frame: CoreAudioFrame, policy: CoreEndOfTurnPolicy = CoreEndOfTurnPolicy()): CoreVadEvaluation
}

interface CoreSpeechToTextPort {
    val engineId: String
    val isConfigured: Boolean
    val supportedLocales: List<String>
    suspend fun beginStream(localeTag: String): Result<String>
    suspend fun pushAudioFrame(sessionId: String, frame: CoreAudioFrame): Result<CoreSpeechPartial?>
    suspend fun finalizeUtterance(sessionId: String): Result<CoreSpeechFinal>
    suspend fun cancelStream(sessionId: String)
    fun partialResults(): Flow<CoreSpeechPartial> = emptyFlow()
}

interface CoreSpeechOutputPort {
    val portId: String
    val isSynthesisEngineConfigured: Boolean
    val isPlaying: StateFlow<Boolean>
    suspend fun synthesizeAndPlay(request: CoreSpeechOutputRequest): Result<CoreSpeechOutputResult>
    suspend fun interruptPlayback(): Boolean
}

interface CoreVoiceConversationEngine {
    fun runtimeCapabilitiesSummary(): VoiceEngineCapabilitySummary
    suspend fun interruptActiveOutput(reason: String = "Interrupted"): Boolean
    suspend fun stopVoiceSession(tenantNamespace: String = "tenant:master_owner") {}
    suspend fun cancelVoiceSession(
        tenantNamespace: String = "tenant:master_owner",
        reason: String = "Voice session cancelled",
    ): Boolean = false
    fun activeSessionHandle(tenantNamespace: String = "tenant:master_owner"): CoreVoiceSessionHandle? = null
}

data class VoiceEngineCapabilitySummary(
    val microphoneHardwareReady: Boolean,
    val sttConfigured: Boolean,
    val ttsConfigured: Boolean,
    val vadReady: Boolean = true,
)

class CoreLightweightEnergyVad(
    initialNoiseFloorRms: Double = 0.02,
) : CoreVoiceActivityDetector {
    private var noiseFloorRms: Double = initialNoiseFloorRms.coerceAtLeast(0.002)
    private var speechDetectedInTurn: Boolean = false
    private var activeSpeechDurationMs: Long = 0L
    private var silenceElapsedMs: Long = 0L
    private var continuousCandidateSpeechMs: Long = 0L

    @Synchronized
    override fun reset() {
        speechDetectedInTurn = false
        activeSpeechDurationMs = 0L
        silenceElapsedMs = 0L
        continuousCandidateSpeechMs = 0L
    }

    @Synchronized
    override fun evaluateFrame(frame: CoreAudioFrame, policy: CoreEndOfTurnPolicy): CoreVadEvaluation {
        val safeNoiseFloor = max(noiseFloorRms, 0.002)
        val snrDb = 20.0 * log10(max(frame.rmsEnergy, 0.0001) / safeNoiseFloor)
        val passes = snrDb >= policy.minSnrDb && frame.rmsEnergy > safeNoiseFloor * 1.5 && frame.zeroCrossingRate in 0.03..0.65

        val decision = if (passes) {
            continuousCandidateSpeechMs += frame.durationMs
            silenceElapsedMs = 0L
            if (continuousCandidateSpeechMs >= policy.minSpeechBurstMs || speechDetectedInTurn) {
                speechDetectedInTurn = true
                activeSpeechDurationMs += frame.durationMs
                CoreVoiceVadDecision.SPEECH_ACTIVE
            } else {
                CoreVoiceVadDecision.NOISE_REJECTED
            }
        } else {
            continuousCandidateSpeechMs = 0L
            noiseFloorRms = ((1.0 - policy.noiseAdaptationRate) * noiseFloorRms) +
                (policy.noiseAdaptationRate * frame.rmsEnergy.coerceAtLeast(0.002))
            if (!speechDetectedInTurn) {
                if (frame.rmsEnergy > safeNoiseFloor * 1.2) CoreVoiceVadDecision.NOISE_REJECTED else CoreVoiceVadDecision.SILENCE
            } else {
                silenceElapsedMs += frame.durationMs
                if (silenceElapsedMs >= policy.endOfTurnSilenceMs) {
                    CoreVoiceVadDecision.END_OF_TURN
                } else {
                    CoreVoiceVadDecision.PAUSE_HOLDING
                }
            }
        }

        return CoreVadEvaluation(
            decision = decision,
            signalToNoiseRatioDb = snrDb,
            noiseFloorRms = noiseFloorRms,
            activeSpeechDurationMs = activeSpeechDurationMs,
            silenceElapsedMs = silenceElapsedMs,
            timestampMs = frame.timestampMs,
        )
    }
}
