package com.example.engine.image

import android.graphics.Bitmap
import com.example.model.CurveAdjustments
import com.example.model.CurvePoint
import com.example.model.ToneAdjustments
import kotlin.math.roundToInt

data class EnhanceAnalysisResult(
    val tone: ToneAdjustments,
    val curves: CurveAdjustments
)

object OneTapEnhancer {

    /**
     * Analyzes dynamic range, black/white points, color cast, and detail density
     * entirely on-device to produce non-destructive tone & curve enhancements.
     */
    fun analyzeAndEnhance(bitmap: Bitmap, currentTone: ToneAdjustments): EnhanceAnalysisResult {
        val histogram = CurveLutEngine.computeHistogram(bitmap)
        val master = histogram.master
        val total = master.sum().coerceAtLeast(1)

        var accum = 0
        var p2 = 0
        var p50 = 128
        var p98 = 255
        for (i in 0..255) {
            accum += master[i]
            val ratio = accum.toFloat() / total.toFloat()
            if (ratio < 0.02f) p2 = i
            if (ratio < 0.50f) p50 = i
            if (ratio < 0.98f) p98 = i
        }

        // Compute optimal exposure & shadow/highlight balance from tonal distribution
        val targetMid = 126f
        val exposureDelta = ((targetMid - p50) / 140f).coerceIn(-0.45f, 0.55f)
        val shadowLift = if (p2 < 12) 0.24f else 0.14f
        val highlightRecover = if (p98 > 242) -0.22f else -0.08f

        // Compute white balance cast correction
        val avgR = weightedMean(histogram.red)
        val avgG = weightedMean(histogram.green)
        val avgB = weightedMean(histogram.blue)
        val tempCorrection = ((avgB - avgR) / 260f).coerceIn(-0.18f, 0.18f)
        val tintCorrection = ((avgG - (avgR + avgB) * 0.5f) / 260f).coerceIn(-0.12f, 0.12f)

        val enhancedTone = currentTone.copy(
            exposure = (currentTone.exposure + exposureDelta).coerceIn(-1.5f, 1.5f),
            contrast = maxOf(currentTone.contrast, 0.18f),
            highlights = highlightRecover,
            shadows = shadowLift,
            vibrance = maxOf(currentTone.vibrance, 0.28f),
            sharpness = maxOf(currentTone.sharpness, 0.45f),
            temperature = (currentTone.temperature + tempCorrection).coerceIn(-0.5f, 0.5f),
            tint = (currentTone.tint + tintCorrection).coerceIn(-0.4f, 0.4f)
        )

        val lowPin = (p2 / 255f * 0.4f).coerceIn(0f, 0.08f)
        val highPin = (1f - (1f - p98 / 255f) * 0.4f).coerceIn(0.92f, 1f)
        val sCurve = listOf(
            CurvePoint(lowPin, 0f),
            CurvePoint(0.25f, 0.22f),
            CurvePoint(0.75f, 0.79f),
            CurvePoint(highPin, 1f)
        )

        return EnhanceAnalysisResult(
            tone = enhancedTone,
            curves = CurveAdjustments(master = sCurve)
        )
    }

    private fun weightedMean(hist: IntArray): Float {
        var sum = 0L
        var count = 0L
        for (i in hist.indices) {
            sum += i.toLong() * hist[i].toLong()
            count += hist[i].toLong()
        }
        return if (count == 0L) 128f else sum.toFloat() / count.toFloat()
    }
}
