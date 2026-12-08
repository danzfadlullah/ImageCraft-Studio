package com.example.engine.image

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

enum class ProceduralArtStyle {
    AUTO_FROM_PROMPT,
    MOUNTAIN_HORIZON,
    OCEAN_AURORA,
    CYBER_NEON,
    BOKEH_STUDIO,
    ABSTRACT_FLUID,
    COSMIC_NEBULA
}

object LocalPromptImageEngine {

    /**
     * Synthesizes a 1024x1024 artwork bitmap locally on-device from multilingual prompts
     * (Indonesian, English, Chinese, Russian, Japanese, Spanish) with zero network dependency.
     */
    suspend fun generateFromPrompt(
        prompt: String,
        styleOverride: ProceduralArtStyle = ProceduralArtStyle.AUTO_FROM_PROMPT,
        size: Int = 1024
    ): Bitmap = withContext(Dispatchers.Default) {
        val normalized = prompt.lowercase()
        val seed = normalized.hashCode().toLong() xor 0x5DEECE66DL
        val rng = Random(seed)

        val resolvedStyle = if (styleOverride != ProceduralArtStyle.AUTO_FROM_PROMPT) {
            styleOverride
        } else {
            inferStyleFromPrompt(normalized)
        }

        val palette = inferPaletteFromPrompt(normalized, resolvedStyle)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Base atmospheric gradient
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, size * 0.35f, size.toFloat(),
                intArrayOf(palette.skyTop, palette.skyMid, palette.horizon),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bgPaint)

        when (resolvedStyle) {
            ProceduralArtStyle.MOUNTAIN_HORIZON,
            ProceduralArtStyle.AUTO_FROM_PROMPT -> drawMountainScene(canvas, size, palette, rng)
            ProceduralArtStyle.OCEAN_AURORA -> drawOceanAuroraScene(canvas, size, palette, rng)
            ProceduralArtStyle.CYBER_NEON -> drawCyberNeonScene(canvas, size, palette, rng)
            ProceduralArtStyle.BOKEH_STUDIO -> drawBokehStudioScene(canvas, size, palette, rng)
            ProceduralArtStyle.ABSTRACT_FLUID -> drawAbstractFluidScene(canvas, size, palette, rng)
            ProceduralArtStyle.COSMIC_NEBULA -> drawCosmicNebulaScene(canvas, size, palette, rng)
        }

        // Subtle organic film grain overlay for studio texture
        applySubtleFilmGrain(bitmap, rng, strength = 10)
        bitmap
    }

    private fun inferStyleFromPrompt(text: String): ProceduralArtStyle = when {
        listOf("neon", "cyber", "kota", "city", "malam", "night", "赛博", "霓虹", "неон", "кибер", "都市", "ciudad")
            .any { it in text } -> ProceduralArtStyle.CYBER_NEON
        listOf("laut", "ocean", "sea", "wave", "aurora", "ombak", "海", "极光", "море", "океан", "сияние", "mar")
            .any { it in text } -> ProceduralArtStyle.OCEAN_AURORA
        listOf("bokeh", "studio", "portrait", "cahaya", "blur", "potret", "散景", "боке", "студия", "ボケ")
            .any { it in text } -> ProceduralArtStyle.BOKEH_STUDIO
        listOf("space", "galaksi", "galaxy", "nebula", "bintang", "angkasa", "太空", "星云", "космос", "звезд", "宇宙")
            .any { it in text } -> ProceduralArtStyle.COSMIC_NEBULA
        listOf("abstract", "abstrak", "fluid", "marble", "marmer", "gradient", "抽象", "абстракт", "抽象的")
            .any { it in text } -> ProceduralArtStyle.ABSTRACT_FLUID
        else -> ProceduralArtStyle.MOUNTAIN_HORIZON
    }

    private data class ScenePalette(
        val skyTop: Int,
        val skyMid: Int,
        val horizon: Int,
        val accentWarm: Int,
        val accentCool: Int,
        val silhouetteDeep: Int
    )

    private fun inferPaletteFromPrompt(text: String, style: ProceduralArtStyle): ScenePalette {
        val isSunset = listOf("senja", "sunset", "golden", "emas", "hangat", "warm", "日落", "закат", "夕焼け", "atardecer")
            .any { it in text }
        val isForest = listOf("hutan", "forest", "hijau", "green", "alam", "nature", "森林", "лес", "森", "bosque")
            .any { it in text }

        return when {
            isSunset -> ScenePalette(
                skyTop = Color.rgb(24, 24, 52),
                skyMid = Color.rgb(148, 62, 78),
                horizon = Color.rgb(245, 166, 76),
                accentWarm = Color.rgb(255, 212, 128),
                accentCool = Color.rgb(66, 135, 198),
                silhouetteDeep = Color.rgb(16, 18, 28)
            )
            isForest -> ScenePalette(
                skyTop = Color.rgb(14, 34, 36),
                skyMid = Color.rgb(26, 74, 68),
                horizon = Color.rgb(122, 188, 152),
                accentWarm = Color.rgb(232, 206, 130),
                accentCool = Color.rgb(56, 189, 248),
                silhouetteDeep = Color.rgb(10, 22, 20)
            )
            style == ProceduralArtStyle.CYBER_NEON -> ScenePalette(
                skyTop = Color.rgb(10, 12, 26),
                skyMid = Color.rgb(26, 20, 56),
                horizon = Color.rgb(14, 54, 78),
                accentWarm = Color.rgb(245, 158, 11),
                accentCool = Color.rgb(56, 189, 248),
                silhouetteDeep = Color.rgb(8, 10, 16)
            )
            style == ProceduralArtStyle.COSMIC_NEBULA -> ScenePalette(
                skyTop = Color.rgb(8, 10, 22),
                skyMid = Color.rgb(34, 24, 68),
                horizon = Color.rgb(18, 68, 92),
                accentWarm = Color.rgb(244, 114, 182),
                accentCool = Color.rgb(56, 189, 248),
                silhouetteDeep = Color.rgb(6, 8, 14)
            )
            else -> ScenePalette(
                skyTop = Color.rgb(14, 22, 38),
                skyMid = Color.rgb(32, 68, 104),
                horizon = Color.rgb(142, 194, 216),
                accentWarm = Color.rgb(245, 185, 92),
                accentCool = Color.rgb(56, 189, 248),
                silhouetteDeep = Color.rgb(14, 18, 26)
            )
        }
    }

    private fun drawMountainScene(canvas: Canvas, size: Int, palette: ScenePalette, rng: Random) {
        val sunX = size * (0.35f + rng.nextFloat() * 0.3f)
        val sunY = size * (0.28f + rng.nextFloat() * 0.14f)
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                sunX, sunY, size * 0.42f,
                intArrayOf(palette.accentWarm, Color.argb(90, 255, 200, 140), Color.TRANSPARENT),
                floatArrayOf(0f, 0.35f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(sunX, sunY, size * 0.42f, glowPaint)

        // Layered mountain ridges with atmospheric haze
        val layers = 4
        for (layerIdx in 0 until layers) {
            val baseY = size * (0.48f + layerIdx * 0.12f)
            val amp = size * (0.14f - layerIdx * 0.02f)
            val path = Path().apply {
                moveTo(0f, size.toFloat())
                lineTo(0f, baseY)
                val steps = 64
                val phase = rng.nextFloat() * 10f
                for (i in 0..steps) {
                    val x = (i.toFloat() / steps) * size
                    val nx = i.toFloat() / steps * 4.5f + phase
                    val ridge = abs(sin(nx) * 0.6f + cos(nx * 2.3f) * 0.3f + sin(nx * 5.1f) * 0.1f)
                    lineTo(x, baseY - ridge * amp)
                }
                lineTo(size.toFloat(), size.toFloat())
                close()
            }
            val t = (layerIdx + 1).toFloat() / layers.toFloat()
            val color = blendColors(palette.horizon, palette.silhouetteDeep, t * 0.92f)
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        }
    }

    private fun drawOceanAuroraScene(canvas: Canvas, size: Int, palette: ScenePalette, rng: Random) {
        // Aurora ribbons in sky
        val ribbonPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 5) {
            val yBase = size * (0.16f + i * 0.07f)
            val ribbonColor = if (i % 2 == 0) palette.accentCool else palette.accentWarm
            ribbonPaint.shader = LinearGradient(
                0f, yBase - size * 0.1f, 0f, yBase + size * 0.14f,
                intArrayOf(Color.TRANSPARENT, Color.argb(110, Color.red(ribbonColor), Color.green(ribbonColor), Color.blue(ribbonColor)), Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
            val path = Path().apply {
                moveTo(0f, yBase)
                for (s in 0..32) {
                    val x = s / 32f * size
                    val wave = sin(s * 0.35f + i) * size * 0.06f
                    lineTo(x, yBase + wave)
                }
                lineTo(size.toFloat(), yBase + size * 0.18f)
                lineTo(0f, yBase + size * 0.18f)
                close()
            }
            canvas.drawPath(path, ribbonPaint)
        }

        // Reflective water surface
        val horizonY = size * 0.56f
        val waterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, horizonY, 0f, size.toFloat(),
                intArrayOf(palette.horizon, palette.silhouetteDeep),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, horizonY, size.toFloat(), size.toFloat(), waterPaint)

        // Ripples
        val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = 3f
            color = Color.argb(48, 255, 255, 255)
        }
        for (r in 0 until 45) {
            val ry = horizonY + rng.nextFloat() * (size - horizonY)
            val rx = rng.nextFloat() * size
            val rw = size * (0.04f + rng.nextFloat() * 0.16f)
            canvas.drawLine(rx - rw * 0.5f, ry, rx + rw * 0.5f, ry, ripplePaint)
        }
    }

    private fun drawCyberNeonScene(canvas: Canvas, size: Int, palette: ScenePalette, rng: Random) {
        // Neon perspective grid + glowing vertical light bars
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(65, Color.red(palette.accentCool), Color.green(palette.accentCool), Color.blue(palette.accentCool))
            strokeWidth = 2f
        }
        val horizonY = size * 0.54f
        val vanishX = size * 0.5f
        for (i in -10..10) {
            canvas.drawLine(vanishX + i * 24f, horizonY, vanishX + i * 180f, size.toFloat(), gridPaint)
        }
        for (row in 1..10) {
            val t = (row / 10f)
            val y = horizonY + t * t * (size - horizonY)
            canvas.drawLine(0f, y, size.toFloat(), y, gridPaint)
        }

        // Neon architectural towers & glowing signs
        for (b in 0 until 14) {
            val bw = size * (0.06f + rng.nextFloat() * 0.11f)
            val bh = size * (0.25f + rng.nextFloat() * 0.42f)
            val bx = rng.nextFloat() * (size - bw)
            val by = horizonY - bh + size * 0.08f
            canvas.drawRect(bx, by, bx + bw, horizonY + size * 0.04f, Paint().apply {
                color = Color.argb(220, 12, 16, 26)
            })
            val neonColor = if (b % 2 == 0) palette.accentCool else palette.accentWarm
            canvas.drawRect(bx + 6f, by + 12f, bx + bw - 6f, by + 22f, Paint().apply {
                color = neonColor
            })
        }
    }

    private fun drawBokehStudioScene(canvas: Canvas, size: Int, palette: ScenePalette, rng: Random) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 38) {
            val radius = size * (0.03f + rng.nextFloat() * 0.13f)
            val cx = rng.nextFloat() * size
            val cy = rng.nextFloat() * size
            val baseColor = when (i % 3) {
                0 -> palette.accentWarm
                1 -> palette.accentCool
                else -> palette.horizon
            }
            val alpha = 28 + rng.nextInt(75)
            paint.shader = RadialGradient(
                cx, cy, radius,
                intArrayOf(
                    Color.argb(alpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)),
                    Color.argb((alpha * 0.4f).toInt(), Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.78f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, radius, paint)
        }
    }

    private fun drawAbstractFluidScene(canvas: Canvas, size: Int, palette: ScenePalette, rng: Random) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (wave in 0 until 7) {
            val path = Path()
            val yBase = size * (0.12f + wave * 0.14f)
            path.moveTo(0f, size.toFloat())
            path.lineTo(0f, yBase)
            val freq = 1.8f + rng.nextFloat() * 2.4f
            val phase = rng.nextFloat() * 6.28f
            for (i in 0..48) {
                val x = i / 48f * size
                val angle = (i / 48f) * PI.toFloat() * freq + phase
                val y = yBase + sin(angle) * size * 0.11f + cos(angle * 0.6f) * size * 0.05f
                path.lineTo(x, y)
            }
            path.lineTo(size.toFloat(), size.toFloat())
            path.close()
            val c = when (wave % 3) {
                0 -> palette.accentCool
                1 -> palette.accentWarm
                else -> palette.skyMid
            }
            paint.color = Color.argb(120, Color.red(c), Color.green(c), Color.blue(c))
            canvas.drawPath(path, paint)
        }
    }

    private fun drawCosmicNebulaScene(canvas: Canvas, size: Int, palette: ScenePalette, rng: Random) {
        val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 10) {
            val cx = rng.nextFloat() * size
            val cy = rng.nextFloat() * size
            val rad = size * (0.22f + rng.nextFloat() * 0.35f)
            val c = if (i % 2 == 0) palette.accentCool else palette.accentWarm
            glow.shader = RadialGradient(
                cx, cy, rad,
                intArrayOf(Color.argb(85, Color.red(c), Color.green(c), Color.blue(c)), Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, rad, glow)
        }
        val starPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (s in 0 until 240) {
            val sx = rng.nextFloat() * size
            val sy = rng.nextFloat() * size
            val sr = 1f + rng.nextFloat() * 2.4f
            starPaint.color = Color.argb(130 + rng.nextInt(125), 245, 248, 255)
            canvas.drawCircle(sx, sy, sr, starPaint)
        }
    }

    private fun applySubtleFilmGrain(bitmap: Bitmap, rng: Random, strength: Int) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val px = pixels[i]
            val n = rng.nextInt(-strength, strength + 1)
            val r = (((px ushr 16) and 0xFF) + n).coerceIn(0, 255)
            val g = (((px ushr 8) and 0xFF) + n).coerceIn(0, 255)
            val b = ((px and 0xFF) + n).coerceIn(0, 255)
            pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun blendColors(c1: Int, c2: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        val r = (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * f).roundToInt()
        val g = (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * f).roundToInt()
        val b = (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * f).roundToInt()
        return Color.rgb(r, g, b)
    }
}
