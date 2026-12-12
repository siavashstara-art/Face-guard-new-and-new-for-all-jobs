package com.afrina.core.multimodal.publishing

import com.afrina.core.security.CoreActorPrincipal

data class MediaValidationResult(
    val assetUri: String,
    val isValid: Boolean,
    val codec: String,
    val resolution: String,
    val durationMs: Long,
    val frameRate: Int,
    val hasAudio: Boolean,
    val errors: List<String> = emptyList(),
)

data class MediaQualityReport(
    val reportId: String,
    val assetUri: String,
    val technicalValid: Boolean,
    val missingScenesCount: Int,
    val subtitleSyncValid: Boolean,
    val timelineOrderValid: Boolean,
    val recommendations: List<String>,
    val generatedAtEpochMs: Long = System.currentTimeMillis(),
)

enum class ExportPresetCategory {
    LANDSCAPE_1080P,
    PORTRAIT_VERTICAL,
    SQUARE_1X1,
    SOCIAL_MEDIA_CLIP,
    WEB_PLAYBACK,
    ARCHIVAL_HIGH_QUALITY
}

data class ExportPreset(
    val presetId: String,
    val category: ExportPresetCategory,
    val width: Int,
    val height: Int,
    val videoBitrateBps: Long,
    val audioBitrateBps: Long,
    val containerFormat: String,
)

data class PublishingMetadata(
    val title: String,
    val description: String,
    val captionsText: String,
    val tagsCsv: String,
    val thumbnailUri: String?,
)

enum class ExportJobStatus {
    QUEUED,
    PROCESSING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class ExportJobRecord(
    val jobId: String,
    val projectId: String,
    val presetId: String,
    val status: ExportJobStatus,
    val progressPercent: Int = 0,
    val outputUri: String? = null,
    val errorMessage: String? = null,
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
)

interface MediaQualityAnalyzer {
    suspend fun analyzeAsset(assetUri: String): Result<MediaValidationResult>
    suspend fun generateQualityReport(projectId: String, assetUris: List<String>): Result<MediaQualityReport>
}

interface ThumbnailGenerationService {
    suspend fun generateThumbnail(videoUri: String, timestampMs: Long = 1000L): Result<String>
}

interface MediaExportHistoryRepository {
    suspend fun recordExport(job: ExportJobRecord): Result<Unit>
    suspend fun getExport(jobId: String): ExportJobRecord?
    suspend fun listExportsForProject(projectId: String): List<ExportJobRecord>
}

interface MediaExportOrchestrator {
    suspend fun validateAndPrepareExport(actor: CoreActorPrincipal, projectId: String, assetUri: String, preset: ExportPreset): Result<ExportJobRecord>
    suspend fun cancelExportJob(actor: CoreActorPrincipal, jobId: String): Result<Boolean>
    suspend fun preparePublishingMetadata(actor: CoreActorPrincipal, projectId: String, rawTitle: String, rawDescription: String): Result<PublishingMetadata>
}
