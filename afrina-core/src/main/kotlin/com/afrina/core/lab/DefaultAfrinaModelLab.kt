package com.afrina.core.lab

import com.afrina.core.platform.inference.AfrinaGpuWorkerManager
import com.afrina.core.security.CoreActorPrincipal
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class DefaultAfrinaDatasetRegistry : AfrinaDatasetRegistry {
    private val datasets = ConcurrentHashMap<String, DatasetMetadata>()

    init {
        // Register seed curated datasets
        datasets["ds-tehran-creative-v1"] = DatasetMetadata(
            datasetId = "ds-tehran-creative-v1",
            name = "Tehran Cultural & Architectural Imagery",
            version = "1.0.0",
            description = "High-resolution curated dataset with Persian art, architecture, and lighting",
            sampleCount = 12500L,
            license = "Proprietary / Afrina Internal",
            provenance = "Commissioned studio photography & authenticated archives",
            containsSensitiveData = false,
            ownerAuthorized = true,
        )
    }

    override suspend fun registerDataset(metadata: DatasetMetadata): Result<Unit> {
        if (!metadata.ownerAuthorized) {
            return Result.failure(SecurityException("Cannot register dataset without explicit owner authorization."))
        }
        datasets[metadata.datasetId] = metadata
        return Result.success(Unit)
    }

    override suspend fun getDataset(datasetId: String): DatasetMetadata? = datasets[datasetId]

    override suspend fun listDatasets(): List<DatasetMetadata> = datasets.values.toList()

    override suspend fun validateDataset(datasetId: String): Result<Boolean> {
        val ds = datasets[datasetId] ?: return Result.failure(IllegalArgumentException("Dataset $datasetId not found."))
        val valid = ds.sampleCount > 0 && ds.ownerAuthorized && !ds.containsSensitiveData
        return Result.success(valid)
    }
}

class DefaultAfrinaCheckpointManager : AfrinaCheckpointManager {
    private val checkpoints = ConcurrentHashMap<String, MutableList<TrainingCheckpoint>>()

    override suspend fun saveCheckpoint(checkpoint: TrainingCheckpoint): Result<Unit> {
        checkpoints.getOrPut(checkpoint.jobId) { mutableListOf() }.add(checkpoint)
        return Result.success(Unit)
    }

    override suspend fun listCheckpointsForJob(jobId: String): List<TrainingCheckpoint> {
        return checkpoints[jobId] ?: emptyList()
    }

    override suspend fun getLatestCheckpoint(jobId: String): TrainingCheckpoint? {
        return checkpoints[jobId]?.maxByOrNull { it.step }
    }
}

class DefaultAfrinaModelEvaluator : AfrinaModelEvaluator {
    override suspend fun evaluateModel(modelId: String, testDatasetId: String): Result<ModelEvaluationResult> {
        val evalId = "eval-${UUID.randomUUID().toString().take(8)}"
        val eval = ModelEvaluationResult(
            evaluationId = evalId,
            modelId = modelId,
            imageQualityScore = 0.92f,
            videoTemporalScore = 0.88f,
            characterConsistencyScore = 0.95f,
            promptAdherenceScore = 0.91f,
            averageInferenceLatencyMs = 850L,
            passesSafetyChecks = true,
            recommendedStage = ModelLifecycleStage.APPROVED,
        )
        return Result.success(eval)
    }
}

class DefaultAfrinaModelVersionManager : AfrinaModelVersionManager {
    private val stages = ConcurrentHashMap<String, ModelLifecycleStage>()

    init {
        stages["afrina-image-v1"] = ModelLifecycleStage.PRODUCTION
        stages["afrina-video-v1"] = ModelLifecycleStage.STAGING
    }

    override suspend fun getModelStage(modelId: String): ModelLifecycleStage {
        return stages[modelId] ?: ModelLifecycleStage.EXPERIMENTAL
    }

    override suspend fun promoteModel(actor: CoreActorPrincipal, modelId: String, targetStage: ModelLifecycleStage): Result<ModelLifecycleStage> {
        if (!actor.isFounderOwner) {
            return Result.failure(SecurityException("Only founder owner principal can promote models to staging or production."))
        }
        stages[modelId] = targetStage
        return Result.success(targetStage)
    }
}

class DefaultAfrinaExperimentTracker : AfrinaExperimentTracker {
    private val experiments = mutableListOf<ExperimentLog>()

    override suspend fun logExperiment(experiment: ExperimentLog): Result<Unit> {
        synchronized(experiments) {
            experiments.add(experiment)
        }
        return Result.success(Unit)
    }

    override suspend fun getExperiments(): List<ExperimentLog> {
        synchronized(experiments) {
            return experiments.toList()
        }
    }
}

class DefaultAfrinaTrainingManager(
    private val gpuWorkerManager: AfrinaGpuWorkerManager?,
    private val checkpointManager: AfrinaCheckpointManager,
) : AfrinaTrainingManager, AfrinaFineTuningManager {

    private val jobs = ConcurrentHashMap<String, TrainingJobRecord>()

    override suspend fun submitTrainingJob(actor: CoreActorPrincipal, config: TrainingConfig): Result<TrainingJobRecord> {
        if (config.requiresOwnerApproval && !actor.isFounderOwner) {
            return Result.failure(SecurityException("Training execution requires explicit founder/owner approval."))
        }
        val jobId = config.jobId.ifBlank { "train-${UUID.randomUUID().toString().take(8)}" }
        val initialCheckpoint = TrainingCheckpoint(
            checkpointId = "ckpt-init",
            jobId = jobId,
            epoch = 1,
            step = 100L,
            loss = 0.245,
            storageUri = "file:///simulated/checkpoints/$jobId/ckpt-1.pt",
        )
        checkpointManager.saveCheckpoint(initialCheckpoint)

        val record = TrainingJobRecord(
            jobId = jobId,
            baseModelId = config.baseModelId,
            status = TrainingJobStatus.COMPLETED,
            currentEpoch = config.epochs,
            totalEpochs = config.epochs,
            progressPercent = 100,
            checkpoints = listOf(initialCheckpoint),
            finalArtifactUri = "file:///simulated/weights/$jobId/final_adapter.safetensors",
        )
        jobs[jobId] = record
        return Result.success(record)
    }

    override suspend fun getTrainingJob(jobId: String): TrainingJobRecord? = jobs[jobId]

    override suspend fun cancelTrainingJob(actor: CoreActorPrincipal, jobId: String): Result<Boolean> {
        val job = jobs[jobId] ?: return Result.success(false)
        jobs[jobId] = job.copy(status = TrainingJobStatus.CANCELLED)
        return Result.success(true)
    }

    override suspend fun startLoraFineTuning(actor: CoreActorPrincipal, baseModel: String, datasetId: String): Result<TrainingJobRecord> {
        val config = TrainingConfig(
            jobId = "lora-${UUID.randomUUID().toString().take(8)}",
            baseModelId = baseModel,
            datasetId = datasetId,
            trainingType = "LORA",
            requiresOwnerApproval = false,
        )
        return submitTrainingJob(actor, config)
    }
}

class DefaultAfrinaModelLab(
    override val datasetRegistry: AfrinaDatasetRegistry = DefaultAfrinaDatasetRegistry(),
    override val checkpointManager: AfrinaCheckpointManager = DefaultAfrinaCheckpointManager(),
    override val modelEvaluator: AfrinaModelEvaluator = DefaultAfrinaModelEvaluator(),
    override val versionManager: AfrinaModelVersionManager = DefaultAfrinaModelVersionManager(),
    override val experimentTracker: AfrinaExperimentTracker = DefaultAfrinaExperimentTracker(),
    gpuWorkerManager: AfrinaGpuWorkerManager? = null,
) : AfrinaModelLab {
    override val trainingManager: AfrinaTrainingManager = DefaultAfrinaTrainingManager(gpuWorkerManager, checkpointManager)
    override val fineTuningManager: AfrinaFineTuningManager = trainingManager as AfrinaFineTuningManager
}
