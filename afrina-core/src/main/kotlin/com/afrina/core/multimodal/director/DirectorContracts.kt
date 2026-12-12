package com.afrina.core.multimodal.director

import com.afrina.core.security.CoreActorPrincipal

enum class ProductionTaskType {
    SCRIPT_ANALYSIS,
    IMAGE_GENERATION,
    VIDEO_GENERATION,
    VOICE_GENERATION,
    MEDIA_COMPOSITION
}

enum class TaskStatus {
    PENDING,
    AWAITING_APPROVAL,
    IN_PROGRESS,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class ProductionTaskDependency(
    val taskId: String,
    val dependsOnTaskId: String,
)

data class ProductionTask(
    val taskId: String,
    val projectId: String,
    val taskType: ProductionTaskType,
    val title: String,
    val description: String,
    val status: TaskStatus = TaskStatus.PENDING,
    val requiresApproval: Boolean = false,
    val estimatedCostUsd: Double = 0.0,
    val assignedProviderId: String? = null,
    val outputAssetUri: String? = null,
    val errorMessage: String? = null,
    val retryCount: Int = 0,
    val maxRetries: Int = 3,
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
)

data class ShotProductionPlan(
    val shotId: String,
    val sceneId: String,
    val visualPrompt: String,
    val dialogueText: String? = null,
    val imageTaskId: String? = null,
    val videoTaskId: String? = null,
    val voiceTaskId: String? = null,
)

data class ProductionProject(
    val projectId: String,
    val tenantNamespace: String,
    val appId: String,
    val creativeProjectId: String,
    val title: String,
    val tasks: List<ProductionTask> = emptyList(),
    val dependencies: List<ProductionTaskDependency> = emptyList(),
    val shots: List<ShotProductionPlan> = emptyList(),
    val status: String = "INITIALIZED",
    val progressPercent: Int = 0,
    val totalCostUsd: Double = 0.0,
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
)

data class ProductionSchedule(
    val projectId: String,
    val parallelExecutionAllowed: Boolean = true,
    val activeTaskIds: List<String> = emptyList(),
    val completedTaskIds: List<String> = emptyList(),
    val blockedTaskIds: List<String> = emptyList(),
)

data class ProductionProgress(
    val projectId: String,
    val totalTasks: Int,
    val completedTasks: Int,
    val failedTasks: Int,
    val pendingApprovalTasks: Int,
    val overallPercent: Int,
)

data class ProductionApproval(
    val approvalId: String,
    val projectId: String,
    val taskId: String,
    val actionDescriptionEn: String,
    val actionDescriptionFa: String,
    val estimatedCostUsd: Double,
    val status: String = "PENDING",
    val requestedAtEpochMs: Long = System.currentTimeMillis(),
)

data class ProductionCostRecord(
    val recordId: String,
    val projectId: String,
    val taskId: String,
    val providerId: String,
    val modelId: String,
    val actualCostUsd: Double,
    val isRealPricing: Boolean = false,
    val timestampEpochMs: Long = System.currentTimeMillis(),
)

data class ProductionQualityReport(
    val projectId: String,
    val totalShots: Int,
    val missingAssetsCount: Int,
    val durationMismatchCount: Int,
    val continuityCheckPassed: Boolean,
    val recommendations: List<String>,
)

interface AiDirectorOrchestrator {
    suspend fun initializeProductionProject(actor: CoreActorPrincipal, creativeProjectId: String, creativeProjectTitle: String): Result<ProductionProject>
    suspend fun getProductionProject(actor: CoreActorPrincipal, projectId: String): Result<ProductionProject?>
    suspend fun executeNextProductionStep(actor: CoreActorPrincipal, projectId: String): Result<ProductionProject>
    suspend fun approveTask(actor: CoreActorPrincipal, projectId: String, taskId: String): Result<ProductionProject>
    suspend fun rejectTask(actor: CoreActorPrincipal, projectId: String, taskId: String): Result<ProductionProject>
    suspend fun requestAssetRegeneration(actor: CoreActorPrincipal, projectId: String, taskId: String): Result<ProductionProject>
    suspend fun generateCompletionReport(actor: CoreActorPrincipal, projectId: String): Result<ProductionQualityReport>
}
