package com.example.engine.image

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

enum class AutoTargetZone {
    HAIR_HEAD,
    CLOTHES_TORSO,
    FULL_SUBJECT,
    BACKGROUND
}

object LocalAiRetouchEngine {

    /**
     * Generates a soft spatial region mask either from ML Kit subject segmentation or proportional framing.
     */
    suspend fun estimateAutoZoneMask(source: Bitmap, zone: AutoTargetZone): Bitmap = withContext(Dispatchers.Default) {
        val subjectMask = OfflineBgRemover.removeBackground(source).maskBitmap
        val w = subjectMask.width
        val h = subjectMask.height
        val subjPixels = IntArray(w * h)
        subjectMask.getPixels(subjPixels, 0, w, 0, 0, w, h)
        subjectMask.recycle()

        var minY = h
        var maxY = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (((subjPixels[y * w + x] ushr 16) and 0xFF) > 100) {
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (minY >= maxY) {
            minY = (h * 0.1f).roundToInt()
            maxY = (h * 0.9f).roundToInt()
        }
        val span = (maxY - minY).coerceAtLeast(1)

        val outPixels = IntArray(w * h)
        for (y in 0 until h) {
            val relY = (y - minY).toFloat() / span.toFloat()
            val yWeight = when (zone) {
                AutoTargetZone.HAIR_HEAD -> when {
                    relY < 0.0f -> 0.4f
                    relY <= 0.30f -> 1f
                    relY <= 0.40f -> 1f - ((relY - 0.30f) / 0.10f)
                    else -> 0f
                }
                AutoTargetZone.CLOTHES_TORSO -> when {
                    relY < 0.32f -> 0f
                    relY < 0.42f -> (relY - 0.32f) / 0.10f
                    relY <= 0.85f -> 1f
                    relY <= 0.96f -> 1f - ((relY - 0.85f) / 0.11f)
                    else -> 0f
                }
                AutoTargetZone.FULL_SUBJECT -> 1f
                AutoTargetZone.BACKGROUND -> 1f
            }

            for (x in 0 until w) {
                val idx = y * w + x
                val fg = ((subjPixels[idx] ushr 16) and 0xFF) / 255f
                val alpha = when (zone) {
                    AutoTargetZone.BACKGROUND -> (1f - fg)
                    else -> (fg * yWeight).coerceIn(0f, 1f)
                }
                val v = (alpha * 255f).roundToInt().coerceIn(0, 255)
                outPixels[idx] = Color.argb(v, 255, 255, 255)
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPixels, 0, w, 0, 0, w, h)
        out
    }

    /**
     * Smooths cloth creases and harsh midtone wrinkles inside the mask using edge-preserving bilateral approximation.
     */
    suspend fun retouchClothes(
        source: Bitmap,
        targetMask: Bitmap,
        smoothness: Float = 0.72f
    ): Bitmap = withContext(Dispatchers.Default) {
        val w = source.width
        val h = source.height
        val maskScaled = if (targetMask.width != w || targetMask.height != h) {
            Bitmap.createScaledBitmap(targetMask, w, h, true)
        } else {
            targetMask
        }

        val srcPixels = IntArray(w * h)
        val maskPixels = IntArray(w * h)
        source.getPixels(srcPixels, 0, w, 0, 0, w, h)
        maskScaled.getPixels(maskPixels, 0, w, 0, 0, w, h)
        if (maskScaled !== targetMask) maskScaled.recycle()

        val outPixels = srcPixels.copyOf()
        val strength = smoothness.coerceIn(0.2f, 0.95f)
        val radius = 3
        val rangeSigma = 42f // preserves strong garment seams & collars while smoothing fabric folds

        for (y in radius until h - radius) {
            for (x in radius until w - radius) {
                val idx = y * w + x
                val mAlpha = ((maskPixels[idx] ushr 24) and 0xFF) / 255f
                if (mAlpha < 0.05f) continue

                val c = srcPixels[idx]
                val aC = (c ushr 24) and 0xFF
                val rC = (c ushr 16) and 0xFF
                val gC = (c ushr 8) and 0xFF
                val bC = c and 0xFF
                val lumaC = 0.299f * rC + 0.587f * gC + 0.114f * bC

                var sumR = 0f
                var sumG = 0f
                var sumB = 0f
                var wSum = 0f

                for (dy in -radius..radius step 2) {
                    val row = (y + dy) * w
                    for (dx in -radius..radius step 2) {
                        val n = srcPixels[row + x + dx]
                        val nR = (n ushr 16) and 0xFF
                        val nG = (n ushr 8) and 0xFF
                        val nB = n and 0xFF
                        val nLuma = 0.299f * nR + 0.587f * nG + 0.114f * nB
                        val diff = abs(nLuma - lumaC)
                        if (diff < rangeSigma) {
                            val weight = 1f - (diff / rangeSigma)
                            sumR += nR * weight
                            sumG += nG * weight
                            sumB += nB * weight
                            wSum += weight
                        }
                    }
                }

                if (wSum > 0f) {
                    val smoothR = sumR / wSum
                    val smoothG = sumG / wSum
                    val smoothB = sumB / wSum
                    val blend = strength * mAlpha
                    val finalR = (rC + (smoothR - rC) * blend).roundToInt().coerceIn(0, 255)
                    val finalG = (gC + (smoothG - gC) * blend).roundToInt().coerceIn(0, 255)
                    val finalB = (bC + (smoothB - bC) * blend).roundToInt().coerceIn(0, 255)
                    outPixels[idx] = Color.argb(aC, finalR, finalG, finalB)
                }
            }
        }

        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(outPixels, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Enhances hair strand definition and studio sheen inside the hair/head mask.
     */
    suspend fun styleHairAndGloss(
        source: Bitmap,
        targetMask: Bitmap,
        clarity: Float = 0.58f,
        gloss: Float = 0.45f
    ): Bitmap = withContext(Dispatchers.Default) {
        val w = source.width
        val h = source.height
        val maskScaled = if (targetMask.width != w || targetMask.height != h) {
            Bitmap.createScaledBitmap(targetMask, w, h, true)
        } else {
            targetMask
        }

        val srcPixels = IntArray(w * h)
        val maskPixels = IntArray(w * h)
        source.getPixels(srcPixels, 0, w, 0, 0, w, h)
        maskScaled.getPixels(maskPixels, 0, w, 0, 0, w, h)
        if (maskScaled !== targetMask) maskScaled.recycle()

        val outPixels = srcPixels.copyOf()
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val idx = y * w + x
                val mAlpha = ((maskPixels[idx] ushr 24) and 0xFF) / 255f
                if (mAlpha < 0.05f) continue

                val c = srcPixels[idx]
                val aC = (c ushr 24) and 0xFF
                val rC = (c ushr 16) and 0xFF
                val gC = (c ushr 8) and 0xFF
                val bC = c and 0xFF

                val up = srcPixels[(y - 1) * w + x]
                val dn = srcPixels[(y + 1) * w + x]
                val lf = srcPixels[idx - 1]
                val rt = srcPixels[idx + 1]

                val avgR = (((up ushr 16) and 0xFF) + ((dn ushr 16) and 0xFF) + ((lf ushr 16) and 0xFF) + ((rt ushr 16) and 0xFF)) * 0.25f
                val avgG = (((up ushr 8) and 0xFF) + ((dn ushr 8) and 0xFF) + ((lf ushr 8) and 0xFF) + ((rt ushr 8) and 0xFF)) * 0.25f
                val avgB = ((up and 0xFF) + (dn and 0xFF) + (lf and 0xFF) + (rt and 0xFF)) * 0.25f

                // Micro-clarity for strands + controlled specular gloss in upper midtones
                val cGain = clarity * mAlpha
                val luma = (0.299f * rC + 0.587f * gC + 0.114f * bC) / 255f
                val sheen = if (luma in 0.22f..0.72f) gloss * 18f * mAlpha else 0f

                val rOut = (rC + (rC - avgR) * cGain + sheen).roundToInt().coerceIn(0, 255)
                val gOut = (gC + (gC - avgG) * cGain + sheen * 0.96f).roundToInt().coerceIn(0, 255)
                val bOut = (bC + (bC - avgB) * cGain + sheen * 0.9f).roundToInt().coerceIn(0, 255)
                outPixels[idx] = Color.argb(aC, rOut, gOut, bOut)
            }
        }

        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(outPixels, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Synthesizes a procedural non-destructive lighting/atmosphere/effect overlay bitmap
     * constrained optionally to the brushed target mask.
     */
    suspend fun paintProceduralOverlayLayer(
        width: Int,
        height: Int,
        prompt: String,
        targetMask: Bitmap?
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val text = prompt.lowercase()
        val seed = text.hashCode()
        val rng = Random(seed)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val wF = width.toFloat()
        val hF = height.toFloat()

        when {
            listOf("rim", "gold", "emas", "sun", "warm", "sunset", "senja").any { it in text } -> {
                paint.shader = RadialGradient(
                    wF * 0.85f,
                    hF * 0.18f,
                    wF * 0.78f,
                    intArrayOf(Color.argb(190, 251, 191, 36), Color.argb(80, 249, 115, 22), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, wF, hF, paint)
            }
            listOf("neon", "cyber", "blue", "cyan", "biru", "ungu", "purple").any { it in text } -> {
                paint.shader = LinearGradient(
                    0f, 0f, wF, hF,
                    intArrayOf(Color.argb(145, 56, 189, 248), Color.argb(60, 168, 85, 247), Color.argb(145, 245, 158, 11)),
                    null,
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, wF, hF, paint)
            }
            listOf("bokeh", "sparkle", "kilau", "glitter", "light", "cahaya").any { it in text } -> {
                repeat(28) {
                    val cx = rng.nextFloat() * wF
                    val cy = rng.nextFloat() * hF
                    val r = (0.015f + rng.nextFloat() * 0.055f) * minOf(wF, hF)
                    val isGold = rng.nextBoolean()
                    paint.shader = null
                    paint.color = if (isGold) Color.argb(120, 253, 224, 71) else Color.argb(120, 125, 211, 252)
                    paint.maskFilter = BlurMaskFilter(r * 0.38f, BlurMaskFilter.Blur.NORMAL)
                    canvas.drawCircle(cx, cy, r, paint)
                }
            }
            else -> {
                paint.shader = RadialGradient(
                    wF * 0.5f,
                    hF * 0.45f,
                    wF * 0.65f,
                    intArrayOf(Color.argb(130, 56, 189, 248), Color.argb(40, 245, 158, 11), Color.TRANSPARENT),
                    null,
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, wF, hF, paint)
            }
        }

        // Clip overlay painting to target mask if user painted an area
        if (targetMask != null && !targetMask.isRecycled) {
            val maskScaled = Bitmap.createScaledBitmap(targetMask, width, height, true)
            val layerPixels = IntArray(width * height)
            val maskPixels = IntArray(width * height)
            out.getPixels(layerPixels, 0, width, 0, 0, width, height)
            maskScaled.getPixels(maskPixels, 0, width, 0, 0, width, height)
            if (maskScaled !== targetMask) maskScaled.recycle()

            for (i in layerPixels.indices) {
                val mA = ((maskPixels[i] ushr 24) and 0xFF) / 255f
                val p = layerPixels[i]
                val pA = ((p ushr 24) and 0xFF)
                val finalA = (pA * mA).roundToInt().coerceIn(0, 255)
                layerPixels[i] = (p and 0x00FFFFFF) or (finalA shl 24)
            }
            out.setPixels(layerPixels, 0, width, 0, 0, width, height)
        }

        out
    }
}
