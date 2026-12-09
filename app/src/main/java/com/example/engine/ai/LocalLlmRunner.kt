package com.example.engine.ai

import android.content.Context
import android.util.Log
import com.example.model.AiStudioRecipe
import com.example.model.InstalledAiModel
import com.example.model.ModelFormat
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class LlmInferenceOutput(
    val recipe: AiStudioRecipe,
    val engineLabel: String,
    val usedExternalLlm: Boolean
)

class LocalLlmRunner(private val context: Context) {

    suspend fun generateStudioRecipe(
        userGoal: String,
        activeModel: InstalledAiModel?
    ): LlmInferenceOutput = withContext(Dispatchers.IO) {
        // Local LLM inference removed: grading recipes are heuristic-only.
        LlmInferenceOutput(
            recipe = buildHeuristicRecipe(userGoal),
            engineLabel = "ImageCraft Built-In Engine",
            usedExternalLlm = false
        )
    }

    private fun buildHeuristicRecipe(goal: String): AiStudioRecipe {
        val text = goal.lowercase()
        return when {
            listOf("noir", "bw", "b&w", "hitam putih", "black and white", "monochrome", "monokrom", "чёрно", "黑白").any { it in text } ->
                AiStudioRecipe(
                    summary = "High-contrast monochrome noir grade",
                    exposure = 0.05f,
                    contrast = 0.35f,
                    highlights = -0.15f,
                    shadows = -0.10f,
                    saturation = -1.0f,
                    sharpness = 0.45f,
                    filterPreset = "MONOCHROME_NOIR",
                    enhancedPrompt = "$goal, dramatic monochrome contrast, crisp grain"
                )
            listOf("cyber", "neon", "malam", "night", "futuristic", "неон", "霓虹").any { it in text } ->
                AiStudioRecipe(
                    summary = "Electric cyan & amber night look",
                    exposure = 0.12f,
                    contrast = 0.28f,
                    shadows = 0.18f,
                    vibrance = 0.42f,
                    temperature = -0.18f,
                    sharpness = 0.38f,
                    filterPreset = "CYBER_NEON",
                    enhancedPrompt = "$goal, vibrant cyan amber neon reflections, moody mist"
                )
            listOf("warm", "golden", "senja", "sunset", "vintage", "film", "hangat", "закат", "日落").any { it in text } ->
                AiStudioRecipe(
                    summary = "Golden hour Kodak film warmth",
                    exposure = 0.08f,
                    contrast = 0.14f,
                    highlights = -0.22f,
                    shadows = 0.24f,
                    vibrance = 0.26f,
                    temperature = 0.28f,
                    sharpness = 0.28f,
                    filterPreset = "KODAK_WARM",
                    enhancedPrompt = "$goal, warm golden sunset light, atmospheric depth"
                )
            listOf("cinema", "movie", "teal", "film", "dramatis", "sinematik", "кино", "电影").any { it in text } ->
                AiStudioRecipe(
                    summary = "Cinematic teal-orange color separation",
                    exposure = 0.04f,
                    contrast = 0.24f,
                    highlights = -0.18f,
                    shadows = 0.16f,
                    vibrance = 0.22f,
                    sharpness = 0.35f,
                    filterPreset = "CINEMATIC_TEAL_ORANGE",
                    enhancedPrompt = "$goal, cinematic teal shadows and warm highlights"
                )
            else ->
                AiStudioRecipe(
                    summary = "Balanced studio clarity & dynamic range",
                    exposure = 0.08f,
                    contrast = 0.18f,
                    highlights = -0.16f,
                    shadows = 0.22f,
                    vibrance = 0.24f,
                    sharpness = 0.38f,
                    filterPreset = "FUJI_VELVET",
                    enhancedPrompt = "$goal, crisp studio lighting, balanced atmosphere"
                )
        }
    }

    suspend fun planInSessionPrompt(
        prompt: String,
        activeModel: InstalledAiModel?,
        hasLocalDiffusionServer: Boolean,
        hasNeuralDiffusionServer: Boolean = hasLocalDiffusionServer
    ): com.example.model.EditorAiPlan = withContext(Dispatchers.IO) {
        val trimmed = prompt.trim()
        val text = trimmed.lowercase()
        val actions = mutableListOf<com.example.model.StudioAiAction>()
        val summaryParts = mutableListOf<String>()

        val wantsUpscale4x = listOf("4x", "4×", "ultra hd", "4k").any { it in text } &&
            listOf("upscale", "perbesar", "tajam", "hd", "resolusi", "super", "scale", "放大", "увелич").any { it in text }
        val wantsUpscale2x = !wantsUpscale4x &&
            listOf("upscale", "2x", "2×", "perbesar", "resolusi", "super res", "放大", "увелич").any { it in text }

        if (wantsUpscale4x) {
            actions += com.example.model.StudioAiAction.Upscale(4)
            summaryParts += "Upscale 4×"
        } else if (wantsUpscale2x) {
            actions += com.example.model.StudioAiAction.Upscale(2)
            summaryParts += "Upscale 2×"
        }

        val wantsBgTopic = listOf("latar", "background", "bg", "背景", "фон").any { it in text }
        val wantsBgRemove = wantsBgTopic &&
            listOf("hapus", "remove", "hilang", "cutout", "transparan", "transparent", "bersih", "clean", "удали", "移除", "消").any { it in text }
        val wantsBgReplace = wantsBgTopic &&
            listOf("ganti", "replace", "change", "ubah", "jadi", "menjadi", "senja", "sunset", "studio", "neon", "pantai", "beach", "kota", "city", "hutan", "forest", "kantor", "office", "смени", "替换", "変").any { it in text }

        if (wantsBgReplace) {
            actions += com.example.model.StudioAiAction.ReplaceBackground(trimmed)
            summaryParts += "Replace Background"
        } else if (wantsBgRemove) {
            actions += com.example.model.StudioAiAction.RemoveBackground
            summaryParts += "Remove Background"
        }

        val wantsClothes = listOf("baju", "pakaian", "shirt", "clothes", "suit", "jacket", "kemeja", "kerutan", "rapikan baju", "outfit", "jas", "dress", "gaun", "одежд", "衣服", "服").any { it in text }
        val wantsHair = listOf("rambut", "hair", "poni", "gaya rambut", "kilau rambut", "hairstyle", "tata rambut", "волос", "头发", "髪").any { it in text }
        val wantsReplaceStyle = listOf("ubah gaya", "ganti", "replace", "change to", "turn into", "wear", "pakai", "berubah", "tukar").any { it in text }

        if ((wantsClothes || wantsHair) && hasNeuralDiffusionServer && wantsReplaceStyle) {
            actions += com.example.model.StudioAiAction.InpaintWithLocalServer(trimmed)
            summaryParts += "Local Diffusion Edit"
        } else {
            if (wantsClothes) {
                actions += com.example.model.StudioAiAction.RetouchClothes(smoothness = 0.76f)
                summaryParts += "Clothes Retouch"
            }
            if (wantsHair) {
                actions += com.example.model.StudioAiAction.StyleHair(clarity = 0.58f, gloss = 0.48f)
                summaryParts += "Hair Styling & Sheen"
            }
        }

        val hasExplicitObjectOrImagePhrase = listOf(
            "buat gambar", "buatkan gambar", "generate", "create image", "create art", "create a ",
            "text to image", "txt2img", "draw ", "gambar ", "lukis", "ilustrasi", "illustrate",
            "stable diffusion", "tambah ", "tambahkan", "tamahkan", "sisipkan", "masukkan",
            "taruh ", "letakkan", "add ", "insert ", "put a ", "place a ",
            "сгенерируй", "нарисуй", "добавь", "生成", "作成", "添加", "generar", "añadir", "agregar"
        ).any { it in text } || text == "gambar"

        val hasStandaloneScenePhrase = listOf(
            "pemandangan", "landscape", "wallpaper", "dari nol", "from scratch", "tanpa foto"
        ).any { it in text }

        val wantsAutoEnhance = actions.isEmpty() && !hasExplicitObjectOrImagePhrase && listOf(
            "sempurnakan", "enhance", "perbaiki foto", "auto fix", "jernihkan",
            "improve", "hd", "remini", "tajamkan", "sharpen", "улучш", "增强", "補正", "mejorar"
        ).any { it in text }
        if (wantsAutoEnhance) {
            actions += com.example.model.StudioAiAction.AutoEnhance
            summaryParts += "1-Tap Enhance"
        }

        val wantsGlowOverlay = actions.isEmpty() && !hasExplicitObjectOrImagePhrase &&
            listOf("rim light", "rimlight", "bokeh", "glow", "cahaya", "sparkle", "kilau").any { it in text }
        if (wantsGlowOverlay) {
            actions += com.example.model.StudioAiAction.DrawOverlay(trimmed)
            summaryParts += "Light Overlay"
        }

        val hasExplicitColorKeywords = listOf(
            "kurva", "curve", "warna", "color", "tone", "film", "cinematic", "sinematik",
            "senja", "sunset", "hangat", "warm", "dingin", "cool", "noir", "monochrome",
            "monokrom", "hitam putih", "black and white", "bw", "b&w", "kontras", "contrast",
            "cerah", "bright", "gelap", "dark", "filter", "preset", "matte", "vintage",
            "kodak", "fuji", "saturasi", "saturation", "vibrance", "eksposur", "exposure",
            "shadow", "bayangan", "highlight", "sorotan", "temperatur", "temperature",
            "bleach", "dramatis", "dramatic", "mood", "grading", "colorist", "nuansa",
            "тепл", "контраст", "цвет", "фильтр", "曲线", "调色", "色调", "滤镜",
            "对比度", "カラー", "カーブ", "フィルター", "彩度", "coloración", "contraste", "filtro", "curva"
        ).any { it in text }

        val wantsGrading = actions.isEmpty() && !hasExplicitObjectOrImagePhrase && hasExplicitColorKeywords

        if (wantsGrading) {
            val out = generateStudioRecipe(trimmed, activeModel)
            val recipe = out.recipe
            actions += com.example.model.StudioAiAction.AdjustTone(
                summary = recipe.summary,
                exposure = recipe.exposure,
                contrast = recipe.contrast,
                highlights = recipe.highlights,
                shadows = recipe.shadows,
                saturation = recipe.saturation,
                vibrance = recipe.vibrance,
                temperature = recipe.temperature,
                sharpness = recipe.sharpness
            )
            val preset = runCatching {
                com.example.model.FilterPreset.valueOf(recipe.filterPreset)
            }.getOrDefault(com.example.model.FilterPreset.NONE)
            if (preset != com.example.model.FilterPreset.NONE) {
                actions += com.example.model.StudioAiAction.ApplyFilter(preset, 0.85f)
            }
            if ("kurva" in text || "curve" in text || "dramatis" in text || "s-curve" in text) {
                actions += com.example.model.StudioAiAction.AdjustCurves(
                    "S-Curve",
                    listOf(
                        com.example.model.CurvePoint(0f, 0f),
                        com.example.model.CurvePoint(0.25f, 0.19f),
                        com.example.model.CurvePoint(0.75f, 0.82f),
                        com.example.model.CurvePoint(1f, 1f)
                    )
                )
            }
            summaryParts += recipe.summary
        } else if (actions.isEmpty()) {
            // Object addition or image creation (including short subject prompts like "gambar kucing" or "kucing lucu"):
            // Never silently alter photo colors or paint fake landscapes when offline without an SD server.
            if (hasStandaloneScenePhrase && hasLocalDiffusionServer) {
                actions += com.example.model.StudioAiAction.GenerateWithLocalServer(trimmed)
                summaryParts += "SD Text-to-Image"
            } else if (hasNeuralDiffusionServer) {
                // Adding a real object into the photo needs neural img2img.
                // The embedded in-app server only grades/restyles, so it must
                // never satisfy object-add prompts (would look like a tone change).
                actions += com.example.model.StudioAiAction.InpaintWithLocalServer(trimmed)
                summaryParts += "SD Object Edit"
            } else {
                actions += com.example.model.StudioAiAction.RequiresOnlineOrDiffusion(trimmed)
                summaryParts += "Requires Online / SD Server"
            }
        }

        val label = activeModel?.displayName ?: "Offline · ImageCraft AI"
        com.example.model.EditorAiPlan(
            assistantReply = summaryParts.distinct().joinToString(" · "),
            actions = actions,
            engineLabel = label
        )
    }

    fun release() {
        // No native LLM engine remains to release.
    }
}
