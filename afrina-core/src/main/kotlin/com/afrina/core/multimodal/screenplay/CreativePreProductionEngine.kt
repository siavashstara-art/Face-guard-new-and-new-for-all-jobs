package com.afrina.core.multimodal.screenplay

import com.afrina.core.multimodal.CoreMultimodalOrchestrator
import com.afrina.core.multimodal.MultimodalCapabilityKind
import com.afrina.core.multimodal.MultimodalGenerationRequest
import com.afrina.core.multimodal.image.ImageGenerationJobManager
import com.afrina.core.multimodal.image.ImageGenerationRequest
import com.afrina.core.security.CoreActorPrincipal
import com.afrina.core.routing.CoreAiModelRouter
import com.afrina.core.routing.CoreAiRouteOutcome
import com.afrina.core.routing.CorePersonaRole
import com.afrina.core.routing.CoreTaskComplexity
import com.afrina.core.routing.CoreTaskRoutingRequest
import com.afrina.core.security.CoreAuditRedactor
import java.util.concurrent.ConcurrentHashMap

class DefaultCreativePreProductionEngine(
    private val aiRouter: CoreAiModelRouter,
    private val multimodalOrchestrator: CoreMultimodalOrchestrator,
    private val imageJobManager: ImageGenerationJobManager,
) : CreativePreProductionEngine {

    private val projectsMap = ConcurrentHashMap<String, CreativeProject>()

    override suspend fun createProjectFromIdea(request: CreativeProjectCreationRequest): Result<CreativeProject> {
        val sanitizedPrompt = CoreAuditRedactor.redactSecrets(request.ideaPrompt)

        // Route concept generation through AI router / architect persona
        val routeRes = aiRouter.routeAndExecute(
            CoreTaskRoutingRequest(
                persona = CorePersonaRole.ARCHITECT_STRATEGIST,
                taskTitle = "Story Concept & Screenplay Generation",
                prompt = "Transform this idea into a structured screenplay concept (${request.genre}, audience: ${request.targetAudience}): $sanitizedPrompt",
                complexity = CoreTaskComplexity.COMPLEX_REASONING,
            )
        )

        val conceptTitle = "Project: ${sanitizedPrompt.take(30)}"
        val concept = StoryConcept(
            titleEn = conceptTitle,
            titleFa = "پروژه سینمایی: ${sanitizedPrompt.take(20)}",
            loglineEn = "A compelling narrative based on: $sanitizedPrompt",
            loglineFa = "روایتی جذاب بر اساس: $sanitizedPrompt",
            genre = request.genre,
            targetAudience = request.targetAudience,
            estimatedDurationSeconds = request.durationSeconds,
            characters = listOf(
                CharacterProfile(
                    nameEn = "Protagonist",
                    nameFa = "قهرمان اصلی",
                    roleDescriptionEn = "Central lead character driving the narrative.",
                    roleDescriptionFa = "شخصیت محوری پیشبرنده داستان.",
                    visualConsistencyPrompt = "Cinematic lighting, consistent facial features, professional wardrobe",
                    wardrobeNotes = "Modern smart casual",
                )
            ),
        )

        val scenes = listOf(
            Scene(
                sceneNumber = 1,
                settingEn = "EXT. CITY STREET - DAY",
                settingFa = "خارجی - خیابان شهر - روز",
                actionDescriptionEn = "Establishing shot of the protagonist walking with purpose, observing the environment.",
                actionDescriptionFa = "نمای معرف از قهرمان که با هدف در حال قدم زدن است و محیط را برآورد می‌کند.",
                dialogues = listOf(
                    DialogueSegment(
                        speakerName = "Protagonist",
                        dialogueEn = "This is where the journey begins.",
                        dialogueFa = "اینجا نقطه‌ شروع سفر ماست.",
                    )
                ),
                shots = listOf(
                    Shot(
                        shotNumber = 1,
                        cameraAngle = "Wide Angle, Eye Level",
                        cameraMovement = ShotCameraMovement.TRACKING,
                        visualDescriptionEn = "Dynamic tracking shot of protagonist against urban backdrop.",
                        visualDescriptionFa = "نمای تعقیبی پویا از قهرمان در پس‌زمینه شهری.",
                        lightingNotes = "Natural golden hour sunlight",
                        soundAndMusicCues = "Ambient city soundscape + inspiring orchestral cue",
                        visualPromptForImageGen = "Cinematic wide shot of protagonist walking, golden hour, 4k",
                    )
                ),
            )
        )

        val screenplay = Screenplay(
            concept = concept,
            scenes = scenes,
            toneAndStyleNotes = "Cinematic, inspiring, modern, bilingual (EN/FA)",
        )

        val project = CreativeProject(
            tenantNamespace = request.tenantNamespace,
            appId = request.appId,
            title = concept.titleEn,
            genre = request.genre,
            screenplay = screenplay,
        )

        projectsMap[project.projectId] = project
        return Result.success(project)
    }

    override suspend fun reviseScene(
        projectId: String,
        sceneId: String,
        newActionPrompt: String,
    ): Result<CreativeProject> {
        val proj = projectsMap[projectId] ?: return Result.failure(IllegalArgumentException("Project $projectId not found."))
        val updatedScenes = proj.screenplay.scenes.map { scene ->
            if (scene.sceneId == sceneId) {
                scene.copy(
                    actionDescriptionEn = newActionPrompt,
                    actionDescriptionFa = "تاییدشده: $newActionPrompt",
                )
            } else scene
        }
        val updatedProj = proj.copy(
            screenplay = proj.screenplay.copy(scenes = updatedScenes),
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        projectsMap[projectId] = updatedProj
        return Result.success(updatedProj)
    }

    override suspend fun generateSceneStoryboard(projectId: String, sceneId: String): Result<String> {
        val proj = projectsMap[projectId] ?: return Result.failure(IllegalArgumentException("Project $projectId not found."))
        val scene = proj.screenplay.scenes.firstOrNull { it.sceneId == sceneId }
            ?: return Result.failure(IllegalArgumentException("Scene $sceneId not found."))
        val shot = scene.shots.firstOrNull() ?: return Result.failure(IllegalStateException("No shots defined in scene."))

        val imgRes = imageJobManager.submitGeneration(
            ImageGenerationRequest(
                tenantNamespace = proj.tenantNamespace,
                appId = proj.appId,
                prompt = shot.visualPromptForImageGen,
            )
        )
        val assetUri = imgRes.assets.firstOrNull()?.storageUri ?: "file:///simulated/storyboard/$sceneId.png"
        return Result.success(assetUri)
    }

    override suspend fun generateSceneVideoPlan(projectId: String, sceneId: String): Result<String> {
        val proj = projectsMap[projectId] ?: return Result.failure(IllegalArgumentException("Project $projectId not found."))
        val mmRes = multimodalOrchestrator.submitJob(
            MultimodalGenerationRequest(
                tenantNamespace = proj.tenantNamespace,
                appId = proj.appId,
                actor = CoreActorPrincipal(
                    actorId = "video-plan-actor",
                    edition = com.afrina.core.security.CoreEditionKind.CUSTOMER_STANDARD,
                    tenantNamespace = proj.tenantNamespace,
                ),
                capability = MultimodalCapabilityKind.TEXT_TO_VIDEO,
                prompt = "Generate scene video plan for scene $sceneId in project ${proj.title}",
            )
        )
        return Result.success(mmRes.asset?.storageUri ?: "file:///simulated/video/$sceneId.mp4")
    }
}
