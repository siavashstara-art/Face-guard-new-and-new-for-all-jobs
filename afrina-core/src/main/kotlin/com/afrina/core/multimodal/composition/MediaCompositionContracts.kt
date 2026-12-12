package com.afrina.core.multimodal.composition

import com.afrina.core.security.CoreActorPrincipal

data class VideoTimeline(
    val timelineId: String,
    val projectId: String,
    val tenantNamespace: String,
    val appId: String,
    val tracks: List<TimelineTrack> = emptyList(),
    val durationMs: Long = 0L,
    val resolution: String = "1080p",
    val frameRate: Int = 24,
    val aspectRatio: String = "16:9",
)

enum class TrackKind {
    VIDEO,
    AUDIO,
    SUBTITLE,
    EFFECT
}

data class TimelineTrack(
    val trackId: String,
    val trackKind: TrackKind,
    val clips: List<TimelineClip> = emptyList(),
)

data class TimelineClip(
    val clipId: String,
    val assetUri: String,
    val startOffsetMs: Long,
    val durationMs: Long,
    val trimInMs: Long = 0L,
    val trimOutMs: Long = 0L,
    val volume: Float = 1.0f,
    val transitionIn: SceneTransition? = null,
    val transitionOut: SceneTransition? = null,
    val textContent: String? = null,
)

data class SceneTransition(
    val type: String,
    val durationMs: Long = 500L,
)

data class MediaExportProfile(
    val profileId: String = "standard-mp4",
    val containerFormat: String = "mp4",
    val videoCodec: String = "h264",
    val audioCodec: String = "aac",
    val targetResolution: String = "1080p",
    val targetBitrateBps: Long = 5000000L,
)

enum class CompositionStatus {
    QUEUED,
    PROCESSING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class CompositionJob(
    val jobId: String,
    val projectId: String,
    val status: CompositionStatus,
    val progressPercent: Int = 0,
    val exportedAssetUri: String? = null,
    val errorMessage: String? = null,
    val syncMismatchDetected: Boolean = false,
)

interface MediaProcessingAdapter {
    suspend fun composeTimeline(timeline: VideoTimeline, profile: MediaExportProfile): Result<CompositionJob>
}

interface AudioVideoSyncService {
    fun alignDurationAndSync(timeline: VideoTimeline): Pair<VideoTimeline, Boolean>
}

interface MediaCompositionEngine {
    suspend fun createTimeline(actor: CoreActorPrincipal, projectId: String, clips: List<TimelineClip>): Result<VideoTimeline>
    suspend fun addAudioTrack(actor: CoreActorPrincipal, timelineId: String, audioUri: String, startMs: Long, volume: Float): Result<VideoTimeline>
    suspend fun addSubtitles(actor: CoreActorPrincipal, timelineId: String, subtitles: List<TimelineClip>): Result<VideoTimeline>
    suspend fun exportComposition(actor: CoreActorPrincipal, timelineId: String, profile: MediaExportProfile): Result<CompositionJob>
}
