package com.example.afrina.core.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import com.afrina.core.voice.CoreAudioFrame
import com.afrina.core.voice.CoreMicrophoneCapturePort
import com.afrina.core.voice.CoreSpeechOutputPort
import com.afrina.core.voice.CoreSpeechOutputRequest
import com.afrina.core.voice.CoreSpeechOutputResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.sqrt

/**
 * Hardware-backed Android [AudioRecord] capture port implementing both app and Core contracts.
 * Enforces explicit `RECORD_AUDIO` permission check and fails closed when unavailable.
 */
class AndroidAudioRecordCapturePort(
    private val context: Context,
) : CoreMicrophoneCapturePort {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val capturing = MutableStateFlow(false)
    override val isCapturing: StateFlow<Boolean> = capturing.asStateFlow()

    private val frameStream = MutableSharedFlow<AudioFramePacket>(
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    private val coreFrameStream = MutableSharedFlow<CoreAudioFrame>(
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private var audioRecord: AudioRecord? = null
    private var readerJob: Job? = null

    fun hasRecordPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    override suspend fun startCapture(frameDurationMs: Int, sampleRateHz: Int): Result<Unit> {
        if (!hasRecordPermission()) {
            return Result.failure(
                SecurityException("RECORD_AUDIO runtime permission not granted; microphone capture blocked.")
            )
        }
        if (capturing.value) return Result.success(Unit)

        return runCatching {
            val minBufferBytes = AudioRecord.getMinBufferSize(
                sampleRateHz,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            require(minBufferBytes > 0) { "AudioRecord hardware buffer size unsupported on this device." }
            val safeDurationMs = frameDurationMs.coerceIn(10, 100)
            val samplesPerFrame = (sampleRateHz * safeDurationMs) / 1000
            val bufferBytes = maxOf(minBufferBytes, samplesPerFrame * 2 * 2)

            val recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRateHz,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferBytes,
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                error("AudioRecord failed to initialize on current hardware.")
            }

            audioRecord = recorder
            recorder.startRecording()
            capturing.value = true

            readerJob = scope.launch {
                val pcmBuffer = ShortArray(samplesPerFrame)
                var seq = 0L
                try {
                    while (isActive && capturing.value) {
                        val readCount = recorder.read(pcmBuffer, 0, pcmBuffer.size)
                        if (readCount > 0) {
                            seq += 1L
                            val (rms, peak, zcr) = computeSignalMetrics(pcmBuffer, readCount)
                            val now = System.currentTimeMillis()
                            frameStream.tryEmit(
                                AudioFramePacket(
                                    sequenceId = seq,
                                    timestampMs = now,
                                    rmsEnergy = rms,
                                    peakAmplitude = peak,
                                    zeroCrossingRate = zcr,
                                    durationMs = safeDurationMs,
                                )
                            )
                            coreFrameStream.tryEmit(
                                CoreAudioFrame(
                                    sequenceId = seq,
                                    timestampMs = now,
                                    rmsEnergy = rms,
                                    peakAmplitude = peak,
                                    zeroCrossingRate = zcr,
                                    durationMs = safeDurationMs,
                                )
                            )
                        } else {
                            delay(safeDurationMs.toLong())
                        }
                    }
                } catch (_: CancellationException) {
                    // Normal stop
                }
            }
        }.onFailure {
            stopCapture()
        }
    }

    override suspend fun stopCapture() {
        capturing.value = false
        readerJob?.cancel()
        readerJob = null
        runCatching {
            audioRecord?.stop()
        }
        runCatching {
            audioRecord?.release()
        }
        audioRecord = null
    }

    @JvmName("appFrames")
    fun appFrames(): Flow<AudioFramePacket> = frameStream.asSharedFlow()

    override fun frames(): Flow<CoreAudioFrame> = coreFrameStream.asSharedFlow()

    private fun computeSignalMetrics(samples: ShortArray, count: Int): Triple<Double, Double, Double> {
        var sumSq = 0.0
        var peakAbs = 0.0
        var zeroCrossings = 0
        for (i in 0 until count) {
            val normalized = samples[i] / 32768.0
            val absVal = kotlin.math.abs(normalized)
            if (absVal > peakAbs) peakAbs = absVal
            sumSq += normalized * normalized
            if (i > 0 && ((samples[i - 1] >= 0 && samples[i] < 0) || (samples[i - 1] < 0 && samples[i] >= 0))) {
                zeroCrossings += 1
            }
        }
        val rms = sqrt(sumSq / count).coerceIn(0.0, 1.0)
        val zcr = if (count > 1) (zeroCrossings.toDouble() / (count - 1)).coerceIn(0.0, 1.0) else 0.0
        return Triple(rms, peakAbs.coerceIn(0.0, 1.0), zcr)
    }
}

/**
 * Note on [MicrophoneAudioCapturePort.frames] vs [CoreMicrophoneCapturePort.frames]:
 * Kotlin JVM cannot satisfy two unrelated interfaces with same-named method differing only in Flow generic erasure.
 * Keep a clean wrapper implementing [MicrophoneAudioCapturePort] backed by [AndroidAudioRecordCapturePort].
 */
class AppAndroidMicrophoneCapturePort(
    private val hardwarePort: AndroidAudioRecordCapturePort,
) : MicrophoneAudioCapturePort {
    override val isCapturing: StateFlow<Boolean> = hardwarePort.isCapturing
    override suspend fun startCapture(frameDurationMs: Int, sampleRateHz: Int): Result<Unit> =
        hardwarePort.startCapture(frameDurationMs, sampleRateHz)

    override suspend fun stopCapture() = hardwarePort.stopCapture()
    override fun frames(): Flow<AudioFramePacket> = hardwarePort.appFrames()
}

/**
 * Platform Android [TextToSpeech] adapter implementing both [SpeechOutputPort] and [CoreSpeechOutputPort].
 * Reports honest [isSynthesisEngineConfigured] based on real [TextToSpeech.OnInitListener] initialization.
 */
class AndroidTextToSpeechOutputPort(
    context: Context,
) : SpeechOutputPort, CoreSpeechOutputPort {

    override val portId: String = "android-platform-tts"

    private val playing = MutableStateFlow(false)
    override val isPlaying: StateFlow<Boolean> = playing.asStateFlow()

    @Volatile
    private var engineReady: Boolean = false

    @Volatile
    private var tts: TextToSpeech? = null

    private var activeCompletion: ((Boolean) -> Unit)? = null

    init {
        runCatching {
            val appCtx = context.applicationContext ?: context
            tts = TextToSpeech(appCtx) { status ->
                engineReady = (status == TextToSpeech.SUCCESS)
                if (engineReady) {
                    tts?.setOnUtteranceProgressListener(
                        object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                playing.value = true
                            }

                            override fun onDone(utteranceId: String?) {
                                playing.value = false
                                activeCompletion?.invoke(true)
                                activeCompletion = null
                            }

                            @Deprecated("Deprecated in Android API")
                            override fun onError(utteranceId: String?) {
                                playing.value = false
                                activeCompletion?.invoke(false)
                                activeCompletion = null
                            }

                            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                                playing.value = false
                                activeCompletion?.invoke(false)
                                activeCompletion = null
                            }
                        }
                    )
                }
            }
        }.onFailure {
            engineReady = false
            tts = null
        }
    }

    override val isSynthesisEngineConfigured: Boolean
        get() = engineReady && tts != null

    override suspend fun synthesizeAndPlay(request: SpeechSynthesisRequest): Result<SpeechPlaybackResult> {
        val spokenText = if (request.localeTag.startsWith("fa", ignoreCase = true)) {
            request.textFa.ifBlank { request.textEn }
        } else {
            request.textEn.ifBlank { request.textFa }
        }
        val coreRes = synthesizeAndPlay(
            CoreSpeechOutputRequest(
                turnId = request.turnId,
                text = spokenText,
                localeTag = request.localeTag,
                pitchShift = request.activeTuning.pitchShift,
                speakingRate = request.activeTuning.speakingRate,
            )
        )
        return coreRes.map { res ->
            SpeechPlaybackResult(
                turnId = res.turnId,
                portId = res.portId,
                isSynthesisEngineConfigured = res.isSynthesisEngineConfigured,
                completedNaturally = res.completedNaturally,
                interruptedByOwner = res.interruptedByOwner,
                durationMs = if (res.completedNaturally) 800L else 0L,
                statusNoteEn = res.statusNote,
                statusNoteFa = if (res.isSynthesisEngineConfigured) {
                    "خروجی صوتی Android TTS اجرا شد."
                } else {
                    "موتور Android TTS روی دستگاه آماده نیست (بسته صوتی یا سرویس TTS یافت نشد)."
                },
            )
        }
    }

    override suspend fun synthesizeAndPlay(request: CoreSpeechOutputRequest): Result<CoreSpeechOutputResult> {
        val engine = tts
        if (!engineReady || engine == null) {
            return Result.success(
                CoreSpeechOutputResult(
                    turnId = request.turnId,
                    portId = portId,
                    isSynthesisEngineConfigured = false,
                    completedNaturally = false,
                    interruptedByOwner = false,
                    statusNote = "Android TextToSpeech engine not initialized or voice data unavailable on device.",
                )
            )
        }

        val locale = Locale.forLanguageTag(request.localeTag)
        val langAvailability = engine.setLanguage(locale)
        if (langAvailability == TextToSpeech.LANG_MISSING_DATA || langAvailability == TextToSpeech.LANG_NOT_SUPPORTED) {
            return Result.success(
                CoreSpeechOutputResult(
                    turnId = request.turnId,
                    portId = portId,
                    isSynthesisEngineConfigured = false,
                    completedNaturally = false,
                    interruptedByOwner = false,
                    statusNote = "TTS locale '${request.localeTag}' missing voice data on device.",
                )
            )
        }

        engine.setPitch((1.0f + request.pitchShift.toFloat()).coerceIn(0.5f, 1.5f))
        engine.setSpeechRate(request.speakingRate.toFloat().coerceIn(0.5f, 1.8f))

        val completedNaturally = suspendCancellableCoroutine<Boolean> { cont ->
            activeCompletion = { ok ->
                if (cont.isActive) cont.resume(ok)
            }
            playing.value = true
            val speakResult = engine.speak(request.text, TextToSpeech.QUEUE_FLUSH, null, request.turnId)
            if (speakResult == TextToSpeech.ERROR) {
                playing.value = false
                activeCompletion = null
                if (cont.isActive) cont.resume(false)
            }
            cont.invokeOnCancellation {
                engine.stop()
                playing.value = false
                activeCompletion = null
            }
        }

        return Result.success(
            CoreSpeechOutputResult(
                turnId = request.turnId,
                portId = portId,
                isSynthesisEngineConfigured = true,
                completedNaturally = completedNaturally,
                interruptedByOwner = !completedNaturally,
                statusNote = if (completedNaturally) {
                    "Spoken cleanly via Android TextToSpeech (${request.localeTag})."
                } else {
                    "Speech interrupted or failed during playback."
                },
            )
        )
    }

    override suspend fun interruptPlayback(): Boolean {
        val wasPlaying = playing.value
        playing.value = false
        runCatching { tts?.stop() }
        activeCompletion?.invoke(false)
        activeCompletion = null
        return wasPlaying
    }

    fun shutdown() {
        runCatching { tts?.shutdown() }
        tts = null
        engineReady = false
    }
}
