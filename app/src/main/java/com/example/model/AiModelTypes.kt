package com.example.model

import com.squareup.moshi.JsonClass

enum class DeviceTier {
    ENTRY,            // < 4 GB RAM
    BALANCED,         // 4 .. 7 GB RAM
    HIGH_PERFORMANCE  // >= 8 GB RAM
}

data class DeviceCapabilityProfile(
    val totalRamGb: Double,
    val availableRamGb: Double,
    val cpuCores: Int,
    val primaryAbi: String,
    val supportedAbis: List<String>,
    val vulkanSupported: Boolean,
    val glEsVersion: String,
    val deviceLabel: String,
    val tier: DeviceTier,
    val maxRecommendedModelSizeMb: Long,
    val isLowSpecForLocalLlm: Boolean = tier == DeviceTier.ENTRY || supportedAbis.none { it.contains("64") }
)

enum class StudioThemeStyle {
    DARKROOM_STUDIO,
    MATERIAL_DESIGN_3,
    MINIMALIST_MONO,
    CLASSIC_WARM
}

enum class ThemeBrightnessMode {
    SYSTEM,
    DARK,
    LIGHT
}

enum class AiExecutionMode {
    ON_DEVICE,
    CLOUD_FIREBASE_AI,
    CLOUD_PERSONAL_GEMINI_KEY;

    val isOnline: Boolean
        get() = this == CLOUD_FIREBASE_AI || this == CLOUD_PERSONAL_GEMINI_KEY
}

enum class CloudGeminiPath {
    FIREBASE_AI_LOGIC,
    PERSONAL_API_KEY
}

data class GoogleAccountSession(
    val isSignedIn: Boolean = false,
    val uid: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    val selectedPath: CloudGeminiPath = CloudGeminiPath.FIREBASE_AI_LOGIC,
    val hasPersonalApiKey: Boolean = false
)

enum class ModelSource {
    HUGGING_FACE,
    LOCAL_FILE,
    CUSTOM_URL,
    LOCAL_ENDPOINT
}

enum class ModelFormat {
    LITERTLM,
    MEDIAPIPE_TASK,
    GGUF,
    TFLITE,
    ONNX,
    OPENAI_ENDPOINT,
    A1111_SERVER,
    COMFYUI_SERVER
}

enum class CompatibilityRating {
    OPTIMAL,
    RECOMMENDED,
    HEAVY,
    UNSUPPORTED_ABI
}

data class RecommendedModelSpec(
    val id: String,
    val displayName: String,
    val repoId: String,
    val fileName: String,
    val family: String,
    val parameterCount: String,
    val quantization: String,
    val format: ModelFormat,
    val sizeMb: Long,
    val minRamGb: Double,
    val gatedRepo: Boolean,
    val summaryKey: String
)

/** A downloadable on-device text-to-image model set (multiple files). */
data class ImageModelSpec(
    val id: String,
    val displayName: String,
    val repoId: String,
    val files: List<String>,
    val tokenizerRepoId: String = "openai/clip-vit-large-patch14",
    val sizeMb: Long,
    val minRamGb: Double,
    val summary: String
)

data class HfModelSummary(
    val id: String,
    val author: String,
    val downloads: Long,
    val likes: Int,
    val tags: List<String>,
    val isPrivate: Boolean,
    val isGated: Boolean
)

data class HfRepoFile(
    val path: String,
    val sizeBytes: Long,
    val format: ModelFormat?,
    val compatibility: CompatibilityRating
)

@JsonClass(generateAdapter = true)
data class InstalledAiModel(
    val id: String,
    val displayName: String,
    val source: ModelSource,
    val format: ModelFormat,
    val repoOrOrigin: String,
    val localPathOrEndpoint: String,
    val sizeBytes: Long,
    val minRamGb: Double,
    val isActive: Boolean,
    val addedAtMillis: Long
)

@JsonClass(generateAdapter = true)
data class AiStudioRecipe(
    val summary: String,
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val saturation: Float = 0f,
    val vibrance: Float = 0f,
    val temperature: Float = 0f,
    val sharpness: Float = 0f,
    val filterPreset: String = "NONE",
    val enhancedPrompt: String = ""
)

sealed interface StudioAiAction {
    data class AdjustTone(
        val summary: String,
        val exposure: Float = 0f,
        val contrast: Float = 0f,
        val highlights: Float = 0f,
        val shadows: Float = 0f,
        val saturation: Float = 0f,
        val vibrance: Float = 0f,
        val temperature: Float = 0f,
        val sharpness: Float = 0f
    ) : StudioAiAction

    data class AdjustCurves(
        val presetName: String,
        val points: List<CurvePoint>
    ) : StudioAiAction

    data class ApplyFilter(
        val filterPreset: FilterPreset,
        val intensity: Float = 0.85f
    ) : StudioAiAction

    data object RemoveBackground : StudioAiAction
    data class ReplaceBackground(val prompt: String) : StudioAiAction
    data class RetouchClothes(val smoothness: Float = 0.72f) : StudioAiAction
    data class StyleHair(val clarity: Float = 0.55f, val gloss: Float = 0.45f) : StudioAiAction
    data object AutoEnhance : StudioAiAction
    data class DrawOverlay(val prompt: String) : StudioAiAction
    data class InpaintWithLocalServer(val prompt: String) : StudioAiAction
    data class GenerateWithLocalServer(val prompt: String) : StudioAiAction
    data class CloudGeminiImageEdit(val prompt: String) : StudioAiAction
    data class GenerateNewImage(val prompt: String) : StudioAiAction
    data class RequiresOnlineOrDiffusion(val prompt: String) : StudioAiAction
    data class Upscale(val factor: Int) : StudioAiAction
}

data class EditorAiPlan(
    val assistantReply: String,
    val actions: List<StudioAiAction>,
    val engineLabel: String
)

data class EditorChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val engineBadge: String = "",
    val actionTags: List<String> = emptyList(),
    val canUndoAction: Boolean = false,
    val isError: Boolean = false,
    val timestampMillis: Long = System.currentTimeMillis()
)
