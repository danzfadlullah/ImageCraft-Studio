package com.example.model

import com.squareup.moshi.JsonClass

enum class LayerType {
    IMAGE,
    AI_GENERATED,
    SOLID_COLOR
}

enum class LayerBlendMode {
    NORMAL,
    MULTIPLY,
    SCREEN,
    OVERLAY,
    SOFT_LIGHT,
    DARKEN,
    LIGHTEN
}

enum class CurveChannel {
    MASTER,
    RED,
    GREEN,
    BLUE
}

@JsonClass(generateAdapter = true)
data class CurvePoint(
    val x: Float,
    val y: Float
)

@JsonClass(generateAdapter = true)
data class CurveAdjustments(
    val master: List<CurvePoint> = defaultCurvePoints(),
    val red: List<CurvePoint> = defaultCurvePoints(),
    val green: List<CurvePoint> = defaultCurvePoints(),
    val blue: List<CurvePoint> = defaultCurvePoints()
) {
    fun pointsFor(channel: CurveChannel): List<CurvePoint> = when (channel) {
        CurveChannel.MASTER -> master
        CurveChannel.RED -> red
        CurveChannel.GREEN -> green
        CurveChannel.BLUE -> blue
    }

    fun withChannelPoints(channel: CurveChannel, points: List<CurvePoint>): CurveAdjustments = when (channel) {
        CurveChannel.MASTER -> copy(master = points)
        CurveChannel.RED -> copy(red = points)
        CurveChannel.GREEN -> copy(green = points)
        CurveChannel.BLUE -> copy(blue = points)
    }

    fun isIdentity(): Boolean {
        return isIdentityPoints(master) &&
            isIdentityPoints(red) &&
            isIdentityPoints(green) &&
            isIdentityPoints(blue)
    }

    companion object {
        fun defaultCurvePoints(): List<CurvePoint> = listOf(
            CurvePoint(0f, 0f),
            CurvePoint(1f, 1f)
        )

        private fun isIdentityPoints(pts: List<CurvePoint>): Boolean {
            if (pts.size != 2) return false
            return pts[0].x == 0f && pts[0].y == 0f && pts[1].x == 1f && pts[1].y == 1f
        }
    }
}

enum class FilterPreset {
    NONE,
    CINEMATIC_TEAL_ORANGE,
    MONOCHROME_NOIR,
    KODAK_WARM,
    FUJI_VELVET,
    CYBER_NEON,
    MATTE_EDITORIAL,
    BLEACH_BYPASS
}

@JsonClass(generateAdapter = true)
data class ToneAdjustments(
    val exposure: Float = 0f,      // -2f .. 2f
    val contrast: Float = 0f,      // -1f .. 1f
    val highlights: Float = 0f,    // -1f .. 1f
    val shadows: Float = 0f,       // -1f .. 1f
    val whites: Float = 0f,        // -1f .. 1f
    val blacks: Float = 0f,        // -1f .. 1f
    val saturation: Float = 0f,    // -1f .. 1f
    val vibrance: Float = 0f,      // -1f .. 1f
    val temperature: Float = 0f,   // -1f .. 1f
    val tint: Float = 0f,          // -1f .. 1f
    val sharpness: Float = 0f,     // 0f .. 1f
    val vignette: Float = 0f,      // 0f .. 1f
    val activeFilter: FilterPreset = FilterPreset.NONE,
    val filterIntensity: Float = 0.85f
)

@JsonClass(generateAdapter = true)
data class EditorLayer(
    val id: String,
    val name: String,
    val type: LayerType = LayerType.IMAGE,
    val imageFileName: String? = null,
    val maskFileName: String? = null,
    val solidColorArgb: Int? = null,
    val visible: Boolean = true,
    val opacity: Float = 1f,
    val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    val maskInverted: Boolean = false
)

enum class BrushMode {
    HIDE,   // Paints black onto alpha mask (erases/hides region)
    REVEAL  // Paints white onto alpha mask (restores region)
}

data class MaskBrushConfig(
    val mode: BrushMode = BrushMode.HIDE,
    val radiusNormalized: Float = 0.045f, // relative to min(width, height)
    val hardness: Float = 0.65f,          // 0.1f soft .. 1.0f hard
    val opacity: Float = 1.0f
)

enum class AspectRatioOption(val ratio: Float?) {
    FREE(null),
    SQUARE(1f),
    PORTRAIT_4_5(4f / 5f),
    PORTRAIT_3_4(3f / 4f),
    LANDSCAPE_16_9(16f / 9f)
}

enum class EditorToolMode {
    LAYERS,
    MASK_BRUSH,
    AI_TARGET_BRUSH,
    CURVES,
    ADJUST,
    FILTERS,
    AI_STUDIO,
    CROP_TRANSFORM
}

@JsonClass(generateAdapter = true)
data class ProjectDocumentState(
    val projectId: String,
    val title: String,
    val canvasWidth: Int,
    val canvasHeight: Int,
    val layers: List<EditorLayer>,
    val activeLayerId: String,
    val curves: CurveAdjustments = CurveAdjustments(),
    val tone: ToneAdjustments = ToneAdjustments(),
    val rotationDegrees: Int = 0,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val cropRatio: AspectRatioOption = AspectRatioOption.FREE
)

data class HistogramData(
    val master: IntArray = IntArray(256),
    val red: IntArray = IntArray(256),
    val green: IntArray = IntArray(256),
    val blue: IntArray = IntArray(256)
)

data class EditorSnapshot(
    val state: ProjectDocumentState,
    val maskVersion: Long
)
