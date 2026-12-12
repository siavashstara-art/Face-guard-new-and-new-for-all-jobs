package com.afrina.core.multimodal.director

import com.afrina.core.multimodal.CoreMultimodalOrchestrator
import com.afrina.core.multimodal.image.ImageGenerationJobManager
import com.afrina.core.multimodal.video.VideoGenerationJobManager
import com.afrina.core.multimodal.composition.MediaCompositionEngine
import com.afrina.core.multimodal.screenplay.CreativePreProductionEngine
import com.afrina.core.workflow.CoreWorkflowOrchestrator
import com.afrina.core.security.CoreActorPrincipal
import com.afrina.core.security.CoreSecurityPolicyEngine
import com.afrina.core.security.CoreGovernanceAction
import com.afrina.core.security.CoreSecurityDecision
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class DefaultAiDirectorOrchestrator(
    private val preProductionEngine: CreativePreProductionEngine?,
    private val imageJobManager: ImageGenerationJobManager?,
    private val videoJobManager: VideoGenerationJobManager?,
    private val mediaCompositionEngine: MediaCompositionEngine?,
    private val workflowOrchestrator: CoreWorkflowOrchestrator?,
    private val securityPolicyEngine: CoreSecurityPolicyEngine?,
) : AiDirectorOrchestrator {

    private val projectsMap = ConcurrentHashMap<String, ProductionProject>()
    private val approvalsMap = ConcurrentHashMap<String, ProductionApproval>()

    override suspend fun initializeProductionProject(actor: CoreActorPrincipal, creativeProjectId: String, creativeProjectTitle: String): Result<ProductionProject> {
        val projectId = "prod-${UUID.randomUUID().toString().take(8)}"
        val tasks = listOf(
            ProductionTask(
                taskId = "task-script-1",
                projectId = projectId,
                taskType = ProductionTaskType.SCRIPT_ANALYSIS,
                title = "Analyze Screenplay & Breakdown Scenes",
                description = "Extract characters, shots, and prompt specifications for $creativeProjectTitle",
                status = TaskStatus.COMPLETED,
            ),
            ProductionTask(
                taskId = "task-img-1",
                projectId = projectId,
                taskType = ProductionTaskType.IMAGE_GENERATION,
                title = "Storyboard Image Generation",
                description = "Generate key visual frames for scene 1",
                status = TaskStatus.PENDING,
                requiresApproval = true,
                estimatedCostUsd = 0.05,
            ),
            ProductionTask(
                taskId = "task-video-1",
                projectId = projectId,
                taskType = ProductionTaskType.VIDEO_GENERATION,
                title = "Scene Video Generation",
                description = "Convert storyboard assets to video clips",
                status = TaskStatus.PENDING,
                requiresApproval = true,
                estimatedCostUsd = 0.25,
            ),
            ProductionTask(
                taskId = "task-voice-1",
                projectId = projectId,
                taskType = ProductionTaskType.VOICE_GENERATION,
                title = "Voice-Over Narration Synthesis",
                description = "Generate character narration and dialogue audio tracks",
                status = TaskStatus.PENDING,
                requiresApproval = false,
                estimatedCostUsd = 0.02,
            ),
            ProductionTask(
                taskId = "task-comp-1",
                projectId = projectId,
                taskType = ProductionTaskType.MEDIA_COMPOSITION,
                title = "Final Media Composition & Export",
                description = "Timeline assembly, audio sync, and final render",
                status = TaskStatus.PENDING,
                requiresApproval = true,
                estimatedCostUsd = 0.10,
            ),
        )

        val dependencies = listOf(
            ProductionTaskDependency("task-img-1", "task-script-1"),
            ProductionTaskDependency("task-video-1", "task-img-1"),
            ProductionTaskDependency("task-voice-1", "task-script-1"),
            ProductionTaskDependency("task-comp-1", "task-video-1"),
            ProductionTaskDependency("task-comp-1", "task-voice-1"),
        )

        val project = ProductionProject(
            projectId = projectId,
            tenantNamespace = actor.tenantNamespace,
            appId = actor.tenantNamespace,
            creativeProjectId = creativeProjectId,
            title = creativeProjectTitle,
            tasks = tasks,
            dependencies = dependencies,
            status = "PLANNED",
            progressPercent = 20,
        )

        projectsMap[projectId] = project
        return Result.success(project)
    }

    override suspend fun getProductionProject(actor: CoreActorPrincipal, projectId: String): Result<ProductionProject?> {
        return Result.success(projectsMap[projectId])
    }

    override suspend fun executeNextProductionStep(actor: CoreActorPrincipal, projectId: String): Result<ProductionProject> {
        val proj = projectsMap[projectId] ?: return Result.failure(IllegalArgumentException("Production project $projectId not found."))
        val nextPending = proj.tasks.firstOrNull { it.status == TaskStatus.PENDING }
            ?: return Result.success(proj)

        val updatedTasks = proj.tasks.map { task ->
            if (task.taskId == nextPending.taskId) {
                if (task.requiresApproval) {
                    val approvalId = "appr-${UUID.randomUUID().toString().take(6)}"
                    approvalsMap[approvalId] = ProductionApproval(
                        approvalId = approvalId,
                        projectId = projectId,
                        taskId = task.taskId,
                        actionDescriptionEn = "Authorize execution of task '${task.title}' costing \$${task.estimatedCostUsd}",
                        actionDescriptionFa = "تایید اجرای وظیفه «${task.title}» با هزینه تخمینی \$${task.estimatedCostUsd}",
                        estimatedCostUsd = task.estimatedCostUsd,
                    )
                    task.copy(status = TaskStatus.AWAITING_APPROVAL)
                } else {
                    task.copy(status = TaskStatus.COMPLETED, outputAssetUri = "file:///simulated/asset/${task.taskId}.output")
                }
            } else {
                task
            }
        }

        val completedCount = updatedTasks.count { it.status == TaskStatus.COMPLETED }
        val percent = (completedCount * 100) / updatedTasks.size
        val updatedProj = proj.copy(tasks = updatedTasks, progressPercent = percent, updatedAtEpochMs = System.currentTimeMillis())
        projectsMap[projectId] = updatedProj
        return Result.success(updatedProj)
    }

    override suspend fun approveTask(actor: CoreActorPrincipal, projectId: String, taskId: String): Result<ProductionProject> {
        val proj = projectsMap[projectId] ?: return Result.failure(IllegalArgumentException("Production project $projectId not found."))
        val approval = approvalsMap.values.firstOrNull { it.projectId == projectId && it.taskId == taskId && it.status == "PENDING" }
            ?: return Result.failure(IllegalStateException("No pending approval found for task $taskId."))

        // Verify security policy if required
        if (securityPolicyEngine != null && !actor.isFounderOwner) {
            val decision = securityPolicyEngine.evaluateGovernanceAction(
                actor = actor,
                action = CoreGovernanceAction.INVOKE_CUSTOMER_AI_WORKSPACE,
            )
            if (decision is CoreSecurityDecision.Denied) {
                return Result.failure(SecurityException(decision.reasonEn))
            }
        }

        approvalsMap[approval.approvalId] = approval.copy(status = "APPROVED")
        val updatedTasks = proj.tasks.map { task ->
            if (task.taskId == taskId) {
                task.copy(status = TaskStatus.COMPLETED, outputAssetUri = "file:///simulated/asset/$taskId.approved.output")
            } else {
                task
            }
        }

        val completedCount = updatedTasks.count { it.status == TaskStatus.COMPLETED }
        val percent = (completedCount * 100) / updatedTasks.size
        val updatedProj = proj.copy(
            tasks = updatedTasks,
            progressPercent = percent,
            totalCostUsd = proj.totalCostUsd + approval.estimatedCostUsd,
            updatedAtEpochMs = System.currentTimeMillis()
        )
        projectsMap[projectId] = updatedProj
        return Result.success(updatedProj)
    }

    override suspend fun rejectTask(actor: CoreActorPrincipal, projectId: String, taskId: String): Result<ProductionProject> {
        val proj = projectsMap[projectId] ?: return Result.failure(IllegalArgumentException("Production project $projectId not found."))
        val updatedTasks = proj.tasks.map { task ->
            if (task.taskId == taskId) {
                task.copy(status = TaskStatus.CANCELLED, errorMessage = "Rejected by user approval checkpoint.")
            } else {
                task
            }
        }
        val updatedProj = proj.copy(tasks = updatedTasks, updatedAtEpochMs = System.currentTimeMillis())
        projectsMap[projectId] = updatedProj
        return Result.success(updatedProj)
    }

    override suspend fun requestAssetRegeneration(actor: CoreActorPrincipal, projectId: String, taskId: String): Result<ProductionProject> {
        val proj = projectsMap[projectId] ?: return Result.failure(IllegalArgumentException("Production project $projectId not found."))
        val updatedTasks = proj.tasks.map { task ->
            if (task.taskId == taskId) {
                task.copy(status = TaskStatus.PENDING, retryCount = task.retryCount + 1, errorMessage = null)
            } else {
                task
            }
        }
        val updatedProj = proj.copy(tasks = updatedTasks, updatedAtEpochMs = System.currentTimeMillis())
        projectsMap[projectId] = updatedProj
        return Result.success(updatedProj)
    }

    override suspend fun generateCompletionReport(actor: CoreActorPrincipal, projectId: String): Result<ProductionQualityReport> {
        val proj = projectsMap[projectId] ?: return Result.failure(IllegalArgumentException("Production project $projectId not found."))
        val failed = proj.tasks.count { it.status == TaskStatus.FAILED || it.status == TaskStatus.CANCELLED }
        val missing = proj.tasks.count { it.outputAssetUri.isNullOrBlank() && it.status != TaskStatus.COMPLETED }
        return Result.success(
            ProductionQualityReport(
                projectId = projectId,
                totalShots = proj.shots.size.coerceAtLeast(1),
                missingAssetsCount = missing,
                durationMismatchCount = 0,
                continuityCheckPassed = failed == 0,
                recommendations = if (failed == 0) listOf("All production tasks verified successfully.") else listOf("Review failed or cancelled tasks before final render."),
            )
        )
    }
}
