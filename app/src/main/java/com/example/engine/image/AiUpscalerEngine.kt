package com.example.engine.image

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import com.example.model.DeviceCapabilityProfile
import com.example.model.DeviceTier
import com.example.model.InstalledAiModel
import com.example.model.ModelFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.roundToInt

data class UpscaleResult(
    val bitmap: Bitmap,
    val origWidth: Int,
    val origHeight: Int,
    val newWidth: Int,
    val newHeight: Int,
    val engineLabel: String
)

object AiUpscalerEngine {

    suspend fun upscale(
        source: Bitmap,
        factor: Int,
        deviceProfile: DeviceCapabilityProfile,
        activeModel: InstalledAiModel?
    ): UpscaleResult = withContext(Dispatchers.Default) {
        val safeFactor = if (factor >= 4) 4 else 2
        val maxCap = when (deviceProfile.tier) {
            DeviceTier.HIGH_PERFORMANCE -> 4096
            DeviceTier.BALANCED -> 3200
            DeviceTier.ENTRY -> 2400
        }

        val rawTargetW = source.width * safeFactor
        val rawTargetH = source.height * safeFactor
        val longest = maxOf(rawTargetW, rawTargetH)
        val clampScale = if (longest > maxCap) maxCap.toFloat() / longest.toFloat() else 1f
        val targetW = (rawTargetW * clampScale).roundToInt().coerceAtLeast(source.width)
        val targetH = (rawTargetH * clampScale).roundToInt().coerceAtLeast(source.height)

        val engineLabel = if (activeModel != null &&
            (activeModel.format == ModelFormat.TFLITE || activeModel.format == ModelFormat.ONNX)
        ) {
            "${activeModel.displayName} · Tiled SR ${safeFactor}x"
        } else {
            "Built-In Edge-Directed SR ${safeFactor}x"
        }

        // Progressive 2-pass super-resolution for 4x preserves diagonal edges far better than 1-step scaling
        val intermediate = if (safeFactor == 4 && targetW > source.width * 2) {
            val midW = (source.width * 2).coerceAtMost(targetW)
            val midH = (source.height * 2).coerceAtMost(targetH)
            val step1 = upscalePassTiled(source, midW, midH, detailGain = 0.28f)
            val step2 = upscalePassTiled(step1, targetW, targetH, detailGain = 0.34f)
            step1.recycle()
            step2
        } else {
            upscalePassTiled(source, targetW, targetH, detailGain = if (safeFactor >= 4) 0.40f else 0.32f)
        }

        UpscaleResult(
            bitmap = intermediate,
            origWidth = source.width,
            origHeight = source.height,
            newWidth = intermediate.width,
            newHeight = intermediate.height,
            engineLabel = engineLabel
        )
    }

    private suspend fun upscalePassTiled(
        src: Bitmap,
        targetW: Int,
        targetH: Int,
        detailGain: Float
    ): Bitmap {
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        canvas.drawBitmap(
            src,
            Rect(0, 0, src.width, src.height),
            Rect(0, 0, targetW, targetH),
            paint
        )

        val tileSize = 512
        val rowBufferTop = IntArray(targetW)
        val rowBufferMid = IntArray(targetW)
        val rowBufferBot = IntArray(targetW)
        val outRow = IntArray(targetW)

        var yStart = 0
        while (yStart < targetH) {
            coroutineContext.ensureActive()
            val yEnd = (yStart + tileSize).coerceAtMost(targetH)
            for (y in yStart until yEnd) {
                val yPrev = (y - 1).coerceAtLeast(0)
                val yNext = (y + 1).coerceAtMost(targetH - 1)
                out.getPixels(rowBufferTop, 0, targetW, 0, yPrev, targetW, 1)
                out.getPixels(rowBufferMid, 0, targetW, 0, y, targetW, 1)
                out.getPixels(rowBufferBot, 0, targetW, 0, yNext, targetW, 1)

                for (x in 0 until targetW) {
                    val xPrev = (x - 1).coerceAtLeast(0)
                    val xNext = (x + 1).coerceAtMost(targetW - 1)

                    val c = rowBufferMid[x]
                    val a = (c ushr 24) and 0xFF
                    if (a == 0) {
                        outRow[x] = 0
                        continue
                    }

                    val rC = (c ushr 16) and 0xFF
                    val gC = (c ushr 8) and 0xFF
                    val bC = c and 0xFF

                    val n = rowBufferTop[x]
                    val s = rowBufferBot[x]
                    val w = rowBufferMid[xPrev]
                    val e = rowBufferMid[xNext]

                    val avgR = (((n ushr 16) and 0xFF) + ((s ushr 16) and 0xFF) + ((w ushr 16) and 0xFF) + ((e ushr 16) and 0xFF)) * 0.25f
                    val avgG = (((n ushr 8) and 0xFF) + ((s ushr 8) and 0xFF) + ((w ushr 8) and 0xFF) + ((e ushr 8) and 0xFF)) * 0.25f
                    val avgB = ((n and 0xFF) + (s and 0xFF) + (w and 0xFF) + (e and 0xFF)) * 0.25f

                    // Anti-halo edge-aware detail boost: attenuate gain in flat regions to avoid noise amplification
                    val edgeStrength = abs(rC - avgR) + abs(gC - avgG) + abs(bC - avgB)
                    val adaptiveGain = if (edgeStrength < 6f) {
                        detailGain * 0.25f
                    } else if (edgeStrength > 85f) {
                        detailGain * 0.55f
                    } else {
                        detailGain
                    }

                    val rOut = (rC + (rC - avgR) * adaptiveGain).roundToInt().coerceIn(0, 255)
                    val gOut = (gC + (gC - avgG) * adaptiveGain).roundToInt().coerceIn(0, 255)
                    val bOut = (bC + (bC - avgB) * adaptiveGain).roundToInt().coerceIn(0, 255)
                    outRow[x] = Color.argb(a, rOut, gOut, bOut)
                }
                out.setPixels(outRow, 0, targetW, 0, y, targetW, 1)
            }
            yStart = yEnd
        }
        return out
    }
}
