package com.afrina.core.multimodal.composition

import com.afrina.core.security.CoreActorPrincipal
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class SandboxMediaProcessingAdapter : MediaProcessingAdapter {
    override suspend fun composeTimeline(timeline: VideoTimeline, profile: MediaExportProfile): Result<CompositionJob> {
        val jobId = "comp-${UUID.randomUUID().toString().take(8)}"
        val exportedUri = "file:///simulated/export/${timeline.projectId}/final_${profile.profileId}.${profile.containerFormat}"
        return Result.success(
            CompositionJob(
                jobId = jobId,
                projectId = timeline.projectId,
                status = CompositionStatus.COMPLETED,
                progressPercent = 100,
                exportedAssetUri = exportedUri,
                syncMismatchDetected = false,
            )
        )
    }
}

class DefaultAudioVideoSyncService : AudioVideoSyncService {
    override fun alignDurationAndSync(timeline: VideoTimeline): Pair<VideoTimeline, Boolean> {
        val videoTrack = timeline.tracks.firstOrNull { it.trackKind == TrackKind.VIDEO }
        val audioTrack = timeline.tracks.firstOrNull { it.trackKind == TrackKind.AUDIO }
        if (videoTrack == null || audioTrack == null) {
            return Pair(timeline, false)
        }
        val maxVideoEnd = videoTrack.clips.maxOfOrNull { it.startOffsetMs + it.durationMs } ?: 0L
        val maxAudioEnd = audioTrack.clips.maxOfOrNull { it.startOffsetMs + it.durationMs } ?: 0L
        val mismatch = kotlin.math.abs(maxVideoEnd - maxAudioEnd) > 500L
        val updatedDuration = kotlin.math.max(maxVideoEnd, maxAudioEnd)
        val updatedTimeline = timeline.copy(durationMs = updatedDuration)
        return Pair(updatedTimeline, mismatch)
    }
}

class DefaultMediaCompositionEngine(
    private val processingAdapter: MediaProcessingAdapter = SandboxMediaProcessingAdapter(),
    private val syncService: AudioVideoSyncService = DefaultAudioVideoSyncService(),
) : MediaCompositionEngine {

    private val timelines = ConcurrentHashMap<String, VideoTimeline>()
    private val jobs = ConcurrentHashMap<String, CompositionJob>()

    override suspend fun createTimeline(actor: CoreActorPrincipal, projectId: String, clips: List<TimelineClip>): Result<VideoTimeline> {
        val timelineId = "timeline-${UUID.randomUUID().toString().take(8)}"
        val videoTrack = TimelineTrack(
            trackId = "track-video-1",
            trackKind = TrackKind.VIDEO,
            clips = clips,
        )
        val maxEnd = clips.maxOfOrNull { it.startOffsetMs + it.durationMs } ?: 0L
        val timeline = VideoTimeline(
            timelineId = timelineId,
            projectId = projectId,
            tenantNamespace = actor.tenantNamespace,
            appId = actor.tenantNamespace,
            tracks = listOf(videoTrack),
            durationMs = maxEnd,
        )
        val (synced, _) = syncService.alignDurationAndSync(timeline)
        timelines[timelineId] = synced
        return Result.success(synced)
    }

    override suspend fun addAudioTrack(actor: CoreActorPrincipal, timelineId: String, audioUri: String, startMs: Long, volume: Float): Result<VideoTimeline> {
        val timeline = timelines[timelineId] ?: return Result.failure(IllegalArgumentException("Timeline $timelineId not found."))
        val clip = TimelineClip(
            clipId = "oclip-${UUID.randomUUID().toString().take(8)}",
            assetUri = audioUri,
            startOffsetMs = startMs,
            durationMs = 5000L,
            volume = volume,
        )
        val existingAudioTrack = timeline.tracks.firstOrNull { it.trackKind == TrackKind.AUDIO }
        val updatedTracks = if (existingAudioTrack != null) {
            timeline.tracks.map { if (it.trackId == existingAudioTrack.trackId) it.copy(clips = it.clips + clip) else it }
        } else {
            timeline.tracks + TimelineTrack(trackId = "track-audio-1", trackKind = TrackKind.AUDIO, clips = listOf(clip))
        }
        val updated = timeline.copy(tracks = updatedTracks)
        val (synced, _) = syncService.alignDurationAndSync(updated)
        timelines[timelineId] = synced
        return Result.success(synced)
    }

    override suspend fun addSubtitles(actor: CoreActorPrincipal, timelineId: String, subtitles: List<TimelineClip>): Result<VideoTimeline> {
        val timeline = timelines[timelineId] ?: return Result.failure(IllegalArgumentException("Timeline $timelineId not found."))
        val subTrack = TimelineTrack(
            trackId = "track-sub-1",
            trackKind = TrackKind.SUBTITLE,
            clips = subtitles,
        )
        val updatedTracks = timeline.tracks.filter { it.trackKind != TrackKind.SUBTITLE } + subTrack
        val updated = timeline.copy(tracks = updatedTracks)
        timelines[timelineId] = updated
        return Result.success(updated)
    }

    override suspend fun exportComposition(actor: CoreActorPrincipal, timelineId: String, profile: MediaExportProfile): Result<CompositionJob> {
        val timeline = timelines[timelineId] ?: return Result.failure(IllegalArgumentException("Timeline $timelineId not found."))
        val (synced, mismatch) = syncService.alignDurationAndSync(timeline)
        val jobRes = processingAdapter.composeTimeline(synced, profile)
        jobRes.onSuccess {
            val job = it.copy(syncMismatchDetected = mismatch)
            jobs[job.jobId] = job
            return Result.success(job)
        }
        return jobRes
    }
}
