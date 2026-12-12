package com.afrina.core.multimodal.brand

enum class OverlayPosition {
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    CENTER
}

data class BrandKitConfig(
    val brandId: String,
    val brandName: String,
    val logoAssetUri: String,
    val position: OverlayPosition = OverlayPosition.TOP_RIGHT,
    val opacity: Float = 0.9f,
    val watermarkText: String? = null,
    val outroDurationSeconds: Int = 3,
    val callToActionText: String? = null,
    val primaryColorHex: String = "#FF6B00",
)

enum class IndustryPresetType {
    INSTAGRAM_REELS_FASHION,
    PRODUCT_COMMERCIAL,
    NEWS_OR_EXPLAINER,
    SALON_AND_BEAUTY_SHOWCASE
}

data class IndustryPresetDefinition(
    val presetType: IndustryPresetType,
    val title: String,
    val description: String,
    val recommendedAspectRatio: String,
    val recommendedDurationSeconds: Int,
    val defaultPacing: String, // "FAST", "NORMAL", "CALM"
    val visualPromptTemplate: String,
)

interface AfrinaIndustryPresetEngine {
    fun getPreset(presetType: IndustryPresetType): IndustryPresetDefinition
    fun listAllPresets(): List<IndustryPresetDefinition>
    fun buildStructuredPrompt(presetType: IndustryPresetType, userIdea: String, brandName: String?): String
}

class DefaultAfrinaIndustryPresetEngine : AfrinaIndustryPresetEngine {
    private val presets = mapOf(
        IndustryPresetType.INSTAGRAM_REELS_FASHION to IndustryPresetDefinition(
            presetType = IndustryPresetType.INSTAGRAM_REELS_FASHION,
            title = "Instagram Fashion Reels (9:16)",
            description = "High-energy vertical video with rhythmic pacing and vivid model lighting",
            recommendedAspectRatio = "9:16",
            recommendedDurationSeconds = 15,
            defaultPacing = "FAST",
            visualPromptTemplate = "Cinematic 9:16 vertical fashion reel, dynamic model walk, vibrant editorial lighting: ",
        ),
        IndustryPresetType.PRODUCT_COMMERCIAL to IndustryPresetDefinition(
            presetType = IndustryPresetType.PRODUCT_COMMERCIAL,
            title = "Product Commercial (16:9)",
            description = "Studio macro lighting, slow pan, product highlight focus",
            recommendedAspectRatio = "16:9",
            recommendedDurationSeconds = 30,
            defaultPacing = "NORMAL",
            visualPromptTemplate = "Premium commercial showcase, soft studio keylight, 4k macro reflections: ",
        ),
        IndustryPresetType.NEWS_OR_EXPLAINER to IndustryPresetDefinition(
            presetType = IndustryPresetType.NEWS_OR_EXPLAINER,
            title = "Explainer & News Presentation",
            description = "Presenter talking head side-by-side with graphic lower-thirds",
            recommendedAspectRatio = "16:9",
            recommendedDurationSeconds = 60,
            defaultPacing = "NORMAL",
            visualPromptTemplate = "Broadcast studio news anchor, neutral background, sharp presentation framing: ",
        ),
        IndustryPresetType.SALON_AND_BEAUTY_SHOWCASE to IndustryPresetDefinition(
            presetType = IndustryPresetType.SALON_AND_BEAUTY_SHOWCASE,
            title = "Beauty & Salon Showcase",
            description = "Elegantly lit salon transformation, hairstyle showcase, soft acoustic aura",
            recommendedAspectRatio = "9:16",
            recommendedDurationSeconds = 20,
            defaultPacing = "CALM",
            visualPromptTemplate = "Luxury salon transformation, glowing beauty lighting, premium hair & skincare aesthetic: ",
        ),
    )

    override fun getPreset(presetType: IndustryPresetType): IndustryPresetDefinition {
        return presets[presetType] ?: presets.values.first()
    }

    override fun listAllPresets(): List<IndustryPresetDefinition> = presets.values.toList()

    override fun buildStructuredPrompt(presetType: IndustryPresetType, userIdea: String, brandName: String?): String {
        val def = getPreset(presetType)
        val brandPrefix = if (!brandName.isNullOrBlank()) "[$brandName Showcase] " else ""
        return "$brandPrefix${def.visualPromptTemplate}$userIdea"
    }
}
