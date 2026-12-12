package com.afrina.core.lab

import com.afrina.core.security.CoreActorPrincipal

enum class ModelLifecycleStage {
    EXPERIMENTAL,
    EVALUATED,
    APPROVED,
    STAGING,
    PRODUCTION
}

enum class TrainingJobStatus {
    QUEUED,
    RUNNING,
    CHECKPOINTED,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class DatasetMetadata(
    val datasetId: String,
    val name: String,
    val version: String,
    val description: String,
    val sampleCount: Long,
    val license: String,
    val provenance: String,
    val containsSensitiveData: Boolean = false,
    val ownerAuthorized: Boolean = true,
    val trainSplitRatio: Float = 0.8f,
    val valSplitRatio: Float = 0.1f,
    val testSplitRatio: Float = 0.1f,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
)

data class TrainingConfig(
    val jobId: String,
    val baseModelId: String,
    val datasetId: String,
    val trainingType: String, // "LORA", "FULL_FINE_TUNE", "ADAPTER"
    val learningRate: Double = 1e-4,
    val epochs: Int = 5,
    val batchSize: Int = 4,
    val targetVramMb: Long = 24000L,
    val checkpointFrequencyEpochs: Int = 1,
    val requiresOwnerApproval: Boolean = true,
)

data class TrainingCheckpoint(
    val checkpointId: String,
    val jobId: String,
    val epoch: Int,
    val step: Long,
    val loss: Double,
    val storageUri: String,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
)

data class TrainingJobRecord(
    val jobId: String,
    val baseModelId: String,
    val status: TrainingJobStatus,
    val currentEpoch: Int = 0,
    val totalEpochs: Int = 5,
    val progressPercent: Int = 0,
    val checkpoints: List<TrainingCheckpoint> = emptyList(),
    val finalArtifactUri: String? = null,
    val errorMessage: String? = null,
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
)

data class ModelEvaluationResult(
    val evaluationId: String,
    val modelId: String,
    val imageQualityScore: Float = 0.0f,
    val videoTemporalScore: Float = 0.0f,
    val characterConsistencyScore: Float = 0.0f,
    val promptAdherenceScore: Float = 0.0f,
    val averageInferenceLatencyMs: Long = 0L,
    val passesSafetyChecks: Boolean = true,
    val recommendedStage: ModelLifecycleStage = ModelLifecycleStage.EVALUATED,
    val timestampEpochMs: Long = System.currentTimeMillis(),
)

data class ExperimentLog(
    val experimentId: String,
    val name: String,
    val parameters: Map<String, String>,
    val metrics: Map<String, Double>,
    val timestampEpochMs: Long = System.currentTimeMillis(),
)

interface AfrinaDatasetRegistry {
    suspend fun registerDataset(metadata: DatasetMetadata): Result<Unit>
    suspend fun getDataset(datasetId: String): DatasetMetadata?
    suspend fun listDatasets(): List<DatasetMetadata>
    suspend fun validateDataset(datasetId: String): Result<Boolean>
}

interface AfrinaTrainingManager {
    suspend fun submitTrainingJob(actor: CoreActorPrincipal, config: TrainingConfig): Result<TrainingJobRecord>
    suspend fun getTrainingJob(jobId: String): TrainingJobRecord?
    suspend fun cancelTrainingJob(actor: CoreActorPrincipal, jobId: String): Result<Boolean>
}

interface AfrinaFineTuningManager {
    suspend fun startLoraFineTuning(actor: CoreActorPrincipal, baseModel: String, datasetId: String): Result<TrainingJobRecord>
}

interface AfrinaCheckpointManager {
    suspend fun saveCheckpoint(checkpoint: TrainingCheckpoint): Result<Unit>
    suspend fun listCheckpointsForJob(jobId: String): List<TrainingCheckpoint>
    suspend fun getLatestCheckpoint(jobId: String): TrainingCheckpoint?
}

interface AfrinaModelEvaluator {
    suspend fun evaluateModel(modelId: String, testDatasetId: String): Result<ModelEvaluationResult>
}

interface AfrinaModelVersionManager {
    suspend fun getModelStage(modelId: String): ModelLifecycleStage
    suspend fun promoteModel(actor: CoreActorPrincipal, modelId: String, targetStage: ModelLifecycleStage): Result<ModelLifecycleStage>
}

interface AfrinaExperimentTracker {
    suspend fun logExperiment(experiment: ExperimentLog): Result<Unit>
    suspend fun getExperiments(): List<ExperimentLog>
}

interface AfrinaModelLab {
    val datasetRegistry: AfrinaDatasetRegistry
    val trainingManager: AfrinaTrainingManager
    val fineTuningManager: AfrinaFineTuningManager
    val checkpointManager: AfrinaCheckpointManager
    val modelEvaluator: AfrinaModelEvaluator
    val versionManager: AfrinaModelVersionManager
    val experimentTracker: AfrinaExperimentTracker
}
