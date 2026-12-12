package com.example.afrina.core.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import com.afrina.core.security.CoreRuntimeSecretProvider
import com.afrina.core.voice.CoreAudioFrame
import com.afrina.core.voice.CoreAudioPermissionChecker
import com.afrina.core.voice.CoreMicrophoneCapturePort
import com.afrina.core.voice.CoreSpeechFinal
import com.afrina.core.voice.CoreSpeechOutputPort
import com.afrina.core.voice.CoreSpeechOutputRequest
import com.afrina.core.voice.CoreSpeechOutputResult
import com.afrina.core.voice.CoreSpeechPartial
import com.afrina.core.voice.CoreSpeechToTextPort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URI
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.math.sqrt

/**
 * Hardware-backed Android [AudioRecord] capture port implementing both app and Core contracts.
 * Enforces explicit `RECORD_AUDIO` permission check and fails closed when unavailable.
 */
class AndroidAudioRecordCapturePort(
    private val context: Context,
) : CoreMicrophoneCapturePort, CoreAudioPermissionChecker {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val capturing = MutableStateFlow(false)
    override val isCapturing: StateFlow<Boolean> = capturing.asStateFlow()
    override val isHardwareReady: Boolean = true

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

    override fun hasRecordAudioPermission(): Boolean = hasRecordPermission()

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
                } catch (ce: CancellationException) {
                    throw ce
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
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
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

class AppAndroidMicrophoneCapturePort(
    private val hardwarePort: AndroidAudioRecordCapturePort,
) : MicrophoneAudioCapturePort {
    override val isCapturing: StateFlow<Boolean> = hardwarePort.isCapturing
    override val isHardwareReady: Boolean = hardwarePort.isHardwareReady
    override suspend fun startCapture(frameDurationMs: Int, sampleRateHz: Int): Result<Unit> =
        hardwarePort.startCapture(frameDurationMs, sampleRateHz)

    override suspend fun stopCapture() = hardwarePort.stopCapture()
    override fun frames(): Flow<AudioFramePacket> = hardwarePort.appFrames()
}

/**
 * Genuine Android platform [SpeechRecognizer] streaming STT port supporting partial results.
 * Reports [isConfigured] honestly as false when recognition service is absent or `RECORD_AUDIO` is denied.
 * Never simulates transcripts.
 */
class AndroidSpeechRecognizerSttPort(
    private val context: Context,
) : SpeechToTextEngine {
    override val engineId: String = "android-speech-recognizer"
    override val supportedLocales: List<String> = listOf("fa-IR", "en-US")

    private val appCtx = context.applicationContext ?: context
    private val mainHandler = Handler(Looper.getMainLooper())
    private val partialsFlow = MutableSharedFlow<SpeechRecognitionPartial>(
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    private val corePartialsFlow = MutableSharedFlow<CoreSpeechPartial>(
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private var activeRecognizer: SpeechRecognizer? = null
    private var activeSessionId: String? = null
    private var activeLocale: String = "fa-IR"
    private var latestPartialText: String = ""
    private var finalDeferred: CompletableDeferred<Result<SpeechRecognitionFinal>>? = null

    private fun hasRecordPermission(): Boolean =
        ContextCompat.checkSelfPermission(appCtx, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    override val isConfigured: Boolean
        get() = hasRecordPermission() && runCatching {
            SpeechRecognizer.isRecognitionAvailable(appCtx)
        }.getOrDefault(false)

    override fun partialResults(): Flow<SpeechRecognitionPartial> = partialsFlow.asSharedFlow()

    fun asCorePort(): CoreSpeechToTextPort = object : CoreSpeechToTextPort {
        override val engineId: String get() = this@AndroidSpeechRecognizerSttPort.engineId
        override val isConfigured: Boolean get() = this@AndroidSpeechRecognizerSttPort.isConfigured
        override val supportedLocales: List<String> get() = this@AndroidSpeechRecognizerSttPort.supportedLocales
        override suspend fun beginStream(localeTag: String): Result<String> =
            this@AndroidSpeechRecognizerSttPort.beginStream(localeTag)
        override suspend fun pushAudioFrame(sessionId: String, frame: CoreAudioFrame): Result<CoreSpeechPartial?> =
            this@AndroidSpeechRecognizerSttPort.pushAudioFrame(
                sessionId,
                AudioFramePacket(frame.sequenceId, frame.timestampMs, frame.rmsEnergy, frame.peakAmplitude, frame.zeroCrossingRate, frame.durationMs),
            ).map { p -> p?.let { CoreSpeechPartial(it.utteranceId, it.text, it.localeTag, it.confidence, it.isFinal) } }
        override suspend fun finalizeUtterance(sessionId: String): Result<CoreSpeechFinal> =
            this@AndroidSpeechRecognizerSttPort.finalizeUtterance(sessionId).map {
                CoreSpeechFinal(it.utteranceId, it.text, it.localeTag, it.confidence, it.engineId, it.isRealSpeechRecognition)
            }
        override suspend fun cancelStream(sessionId: String) =
            this@AndroidSpeechRecognizerSttPort.cancelStream(sessionId)
        override fun partialResults(): Flow<CoreSpeechPartial> = corePartialsFlow.asSharedFlow()
    }

    override suspend fun beginStream(localeTag: String): Result<String> {
        if (!hasRecordPermission()) {
            return Result.failure(SecurityException("RECORD_AUDIO permission required for Android SpeechRecognizer."))
        }
        val available = runCatching { SpeechRecognizer.isRecognitionAvailable(appCtx) }.getOrDefault(false)
        if (!available) {
            return Result.failure(IllegalStateException("Android SpeechRecognizer service is unavailable on this device."))
        }
        val sessionId = "asr-${UUID.randomUUID().toString().take(8)}"
        val startedDeferred = CompletableDeferred<Result<String>>()
        mainHandler.post {
            runCatching {
                activeRecognizer?.destroy()
                val recognizer = SpeechRecognizer.createSpeechRecognizer(appCtx)
                val finalWaiter = CompletableDeferred<Result<SpeechRecognitionFinal>>()
                activeRecognizer = recognizer
                activeSessionId = sessionId
                activeLocale = localeTag
                latestPartialText = ""
                finalDeferred = finalWaiter

                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit

                    override fun onPartialResults(partialResults: Bundle?) {
                        val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()?.trim().orEmpty()
                        if (text.isNotEmpty()) {
                            latestPartialText = text
                            partialsFlow.tryEmit(
                                SpeechRecognitionPartial(
                                    utteranceId = sessionId,
                                    text = text,
                                    localeTag = localeTag,
                                    confidence = 0.70,
                                    isFinal = false,
                                )
                            )
                            corePartialsFlow.tryEmit(
                                CoreSpeechPartial(
                                    utteranceId = sessionId,
                                    text = text,
                                    localeTag = localeTag,
                                    confidence = 0.70,
                                    isFinal = false,
                                )
                            )
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                        val scores = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                        val text = matches.firstOrNull()?.trim().orEmpty().ifBlank { latestPartialText }
                        val conf = scores?.firstOrNull()?.toDouble()?.coerceIn(0.0, 1.0) ?: 0.85
                        if (!finalWaiter.isCompleted) {
                            if (text.isNotBlank()) {
                                finalWaiter.complete(
                                    Result.success(
                                        SpeechRecognitionFinal(
                                            utteranceId = sessionId,
                                            text = text,
                                            localeTag = localeTag,
                                            confidence = conf,
                                            engineId = engineId,
                                            isRealSpeechRecognition = true,
                                        )
                                    )
                                )
                            } else {
                                finalWaiter.complete(Result.failure(IllegalStateException("SpeechRecognizer returned empty transcript.")))
                            }
                        }
                    }

                    override fun onError(error: Int) {
                        val fallback = latestPartialText.trim()
                        if (!finalWaiter.isCompleted) {
                            if (fallback.isNotBlank() && error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                                finalWaiter.complete(
                                    Result.success(
                                        SpeechRecognitionFinal(
                                            utteranceId = sessionId,
                                            text = fallback,
                                            localeTag = localeTag,
                                            confidence = 0.65,
                                            engineId = engineId,
                                            isRealSpeechRecognition = true,
                                        )
                                    )
                                )
                            } else {
                                finalWaiter.complete(Result.failure(IllegalStateException("SpeechRecognizer error code=$error")))
                            }
                        }
                    }
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                }
                recognizer.startListening(intent)
                sessionId
            }.also { res ->
                startedDeferred.complete(res)
            }
        }
        return startedDeferred.await()
    }

    override suspend fun pushAudioFrame(sessionId: String, frame: AudioFramePacket): Result<SpeechRecognitionPartial?> {
        if (!isConfigured || activeSessionId != sessionId) {
            return Result.failure(IllegalStateException("Android SpeechRecognizer session '$sessionId' not active."))
        }
        val text = latestPartialText
        return Result.success(
            if (text.isNotBlank()) {
                SpeechRecognitionPartial(
                    utteranceId = sessionId,
                    text = text,
                    localeTag = activeLocale,
                    confidence = 0.70,
                    isFinal = false,
                )
            } else null
        )
    }

    override suspend fun finalizeUtterance(sessionId: String): Result<SpeechRecognitionFinal> {
        val waiter = finalDeferred
            ?: return Result.failure(IllegalStateException("No active SpeechRecognizer utterance '$sessionId'."))
        mainHandler.post { runCatching { activeRecognizer?.stopListening() } }
        return waiter.await()
    }

    override suspend fun cancelStream(sessionId: String) {
        val cancelled = IllegalStateException("STT stream '$sessionId' cancelled.")
        finalDeferred?.takeIf { !it.isCompleted }?.complete(Result.failure(cancelled))
        mainHandler.post {
            runCatching { activeRecognizer?.cancel() }
            runCatching { activeRecognizer?.destroy() }
            activeRecognizer = null
        }
        activeSessionId = null
        latestPartialText = ""
    }
}

/**
 * Config-gated remote HTTPS Speech-to-Text adapter (never uses cleartext HTTP or local loopback in release,
 * and never simulates transcripts when unconfigured).
 */
class RemoteHttpSpeechToTextPort(
    private val endpointUrlProvider: () -> String?,
    private val secretProvider: CoreRuntimeSecretProvider,
    private val httpClient: OkHttpClient,
    private val credentialAlias: String = "vps_control_plane_token",
    private val allowLocalHostForTest: Boolean = false,
) : SpeechToTextEngine {

    override val engineId: String = "remote-https-asr"
    override val supportedLocales: List<String> = listOf("fa-IR", "en-US")

    private val sessions = ConcurrentHashMap<String, MutableList<AudioFramePacket>>()
    private val sessionLocales = ConcurrentHashMap<String, String>()

    private fun validatedUri(): URI? = runCatching {
        val raw = endpointUrlProvider()?.trim().orEmpty()
        if (raw.isBlank()) return null
        val uri = URI(raw)
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        if (host.isBlank()) return null
        if (!allowLocalHostForTest) {
            if (scheme != "https") return null
            if (host == "localhost" || host == "127.0.0.1" || host.endsWith(".local")) return null
        } else if (scheme != "https" && scheme != "http") {
            return null
        }
        uri
    }.getOrNull()

    override val isConfigured: Boolean
        get() = validatedUri() != null && !secretProvider.resolveRuntimeToken(credentialAlias).isNullOrBlank()

    override suspend fun beginStream(localeTag: String): Result<String> {
        if (!isConfigured) {
            return Result.failure(IllegalStateException("Remote HTTPS ASR endpoint or runtime credential not configured."))
        }
        val id = "rasr-${UUID.randomUUID().toString().take(8)}"
        sessions[id] = mutableListOf()
        sessionLocales[id] = localeTag
        return Result.success(id)
    }

    override suspend fun pushAudioFrame(sessionId: String, frame: AudioFramePacket): Result<SpeechRecognitionPartial?> {
        val list = sessions[sessionId]
            ?: return Result.failure(IllegalStateException("Remote ASR session '$sessionId' not found."))
        list.add(frame)
        return Result.success(null)
    }

    override suspend fun finalizeUtterance(sessionId: String): Result<SpeechRecognitionFinal> {
        val frames = sessions.remove(sessionId)
            ?: return Result.failure(IllegalStateException("Remote ASR session '$sessionId' not found."))
        val localeTag = sessionLocales.remove(sessionId) ?: "fa-IR"
        val uri = validatedUri()
            ?: return Result.failure(IllegalStateException("Remote ASR HTTPS endpoint invalid or unconfigured."))
        val token = secretProvider.resolveRuntimeToken(credentialAlias)?.trim()
        if (token.isNullOrBlank()) {
            return Result.failure(IllegalStateException("Remote ASR token missing."))
        }

        val payload = JSONObject().apply {
            put("sessionId", sessionId)
            put("locale", localeTag)
            put("frameCount", frames.size)
            put("durationMs", frames.sumOf { it.durationMs })
        }.toString()

        val req = Request.Builder()
            .url(uri.toString())
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Authorization", "Bearer $token")
            .build()

        return withContext(Dispatchers.IO) {
            runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("Remote ASR returned HTTP ${resp.code}")
                    }
                    val body = resp.body?.string().orEmpty()
                    val json = JSONObject(body)
                    val text = json.optString("text", "").trim()
                    if (text.isBlank()) error("Remote ASR returned empty transcript")
                    SpeechRecognitionFinal(
                        utteranceId = sessionId,
                        text = text,
                        localeTag = localeTag,
                        confidence = json.optDouble("confidence", 0.90),
                        engineId = engineId,
                        isRealSpeechRecognition = true,
                    )
                }
            }
        }
    }

    override suspend fun cancelStream(sessionId: String) {
        sessions.remove(sessionId)
        sessionLocales.remove(sessionId)
    }
}

/**
 * Selects the highest-priority configured STT port (e.g., Remote HTTPS ASR when configured,
 * else Android SpeechRecognizer when available), failing closed without simulating transcripts if none configured.
 */
class CompositeSpeechToTextPort(
    private val candidates: List<SpeechToTextEngine>,
) : SpeechToTextEngine {

    private var activeEngine: SpeechToTextEngine? = null

    private fun selected(): SpeechToTextEngine? = candidates.firstOrNull { it.isConfigured }

    override val engineId: String
        get() = selected()?.engineId ?: "unconfigured-stt-composite"

    override val isConfigured: Boolean
        get() = selected() != null

    override val supportedLocales: List<String>
        get() = candidates.flatMap { it.supportedLocales }.distinct()

    override suspend fun beginStream(localeTag: String): Result<String> {
        val engine = selected()
            ?: return Result.failure(IllegalStateException("No configured STT engine available (Android SpeechRecognizer or Remote ASR required)."))
        activeEngine = engine
        return engine.beginStream(localeTag)
    }

    override suspend fun pushAudioFrame(sessionId: String, frame: AudioFramePacket): Result<SpeechRecognitionPartial?> =
        activeEngine?.pushAudioFrame(sessionId, frame)
            ?: Result.failure(IllegalStateException("No active STT session '$sessionId'."))

    override suspend fun finalizeUtterance(sessionId: String): Result<SpeechRecognitionFinal> =
        activeEngine?.finalizeUtterance(sessionId)
            ?: Result.failure(IllegalStateException("No active STT session '$sessionId'."))

    override suspend fun cancelStream(sessionId: String) {
        activeEngine?.cancelStream(sessionId)
        activeEngine = null
    }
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
        playing.value = false
    }
}
