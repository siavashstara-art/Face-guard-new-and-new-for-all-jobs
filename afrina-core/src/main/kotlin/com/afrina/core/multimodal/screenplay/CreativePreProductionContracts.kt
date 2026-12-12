package com.afrina.core.multimodal.screenplay

import com.afrina.core.security.CoreActorPrincipal
import java.util.UUID

enum class ProductionGenre {
    DRAMA,
    SCI_FI,
    COMMERCIAL_AD,
    DOCUMENTARY,
    ANIMATION,
    CINEMATIC_PROMO,
}

enum class ShotCameraMovement {
    STATIC,
    PAN_LEFT,
    PAN_RIGHT,
    TILT_UP,
    TILT_DOWN,
    ZOOM_IN,
    ZOOM_OUT,
    TRACKING,
    DOLLY,
}

data class CharacterProfile(
    val characterId: String = "char-${UUID.randomUUID().toString().take(6)}",
    val nameEn: String,
    val nameFa: String,
    val roleDescriptionEn: String,
    val roleDescriptionFa: String,
    val visualConsistencyPrompt: String,
    val wardrobeNotes: String,
)

data class StoryConcept(
    val conceptId: String = "concept-${UUID.randomUUID().toString().take(6)}",
    val titleEn: String,
    val titleFa: String,
    val loglineEn: String,
    val loglineFa: String,
    val genre: ProductionGenre,
    val targetAudience: String,
    val estimatedDurationSeconds: Int = 30,
    val characters: List<CharacterProfile> = emptyList(),
)

data class DialogueSegment(
    val speakerName: String,
    val dialogueEn: String,
    val dialogueFa: String,
    val parentheticalNote: String? = null,
)

data class Shot(
    val shotId: String = "shot-${UUID.randomUUID().toString().take(6)}",
    val shotNumber: Int,
    val cameraAngle: String,
    val cameraMovement: ShotCameraMovement,
    val visualDescriptionEn: String,
    val visualDescriptionFa: String,
    val lightingNotes: String,
    val soundAndMusicCues: String,
    val visualPromptForImageGen: String,
)

data class Scene(
    val sceneId: String = "scene-${UUID.randomUUID().toString().take(6)}",
    val sceneNumber: Int,
    val settingEn: String, // e.g., EXT. CAFE - DAY
    val settingFa: String,
    val actionDescriptionEn: String,
    val actionDescriptionFa: String,
    val dialogues: List<DialogueSegment> = emptyList(),
    val shots: List<Shot> = emptyList(),
    val storyboardAssetUri: String? = null,
    val sceneVideoUri: String? = null,
)

data class Screenplay(
    val screenplayId: String = "scr-${UUID.randomUUID().toString().take(6)}",
    val concept: StoryConcept,
    val scenes: List<Scene> = emptyList(),
    val toneAndStyleNotes: String,
)

data class CreativeProject(
    val projectId: String = "proj-${UUID.randomUUID().toString().take(8)}",
    val tenantNamespace: String,
    val appId: String,
    val title: String,
    val genre: ProductionGenre,
    val screenplay: Screenplay,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = createdAtEpochMs,
)

data class CreativeProjectCreationRequest(
    val tenantNamespace: String,
    val appId: String,
    val actor: CoreActorPrincipal,
    val ideaPrompt: String,
    val genre: ProductionGenre = ProductionGenre.COMMERCIAL_AD,
    val targetAudience: String = "General Audience",
    val durationSeconds: Int = 30,
)

interface CreativePreProductionEngine {
    suspend fun createProjectFromIdea(request: CreativeProjectCreationRequest): Result<CreativeProject>
    suspend fun reviseScene(
        projectId: String,
        sceneId: String,
        newActionPrompt: String,
    ): Result<CreativeProject>
    suspend fun generateSceneStoryboard(projectId: String, sceneId: String): Result<String>
    suspend fun generateSceneVideoPlan(projectId: String, sceneId: String): Result<String>
}
