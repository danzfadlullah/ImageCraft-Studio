package com.example.engine.image

import android.graphics.Bitmap
import com.example.model.CurveAdjustments
import com.example.model.CurvePoint
import com.example.model.HistogramData
import kotlin.math.roundToInt

object CurveLutEngine {

    /**
     * Generates a 256-entry lookup table [0..255] using monotone cubic interpolation
     * so curves stay smooth without unnatural oscillations.
     */
    fun buildLut(rawPoints: List<CurvePoint>): IntArray {
        val sorted = rawPoints
            .map { CurvePoint(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) }
            .sortedBy { it.x }
            .distinctBy { (it.x * 1000f).roundToInt() }

        if (sorted.size < 2) {
            return IntArray(256) { it }
        }

        val pts = buildList {
            if (sorted.first().x > 0f) add(CurvePoint(0f, sorted.first().y))
            addAll(sorted)
            if (sorted.last().x < 1f) add(CurvePoint(1f, sorted.last().y))
        }

        val n = pts.size
        val dx = FloatArray(n - 1)
        val dy = FloatArray(n - 1)
        val slopes = FloatArray(n - 1)

        for (i in 0 until n - 1) {
            dx[i] = (pts[i + 1].x - pts[i].x).coerceAtLeast(1e-4f)
            dy[i] = pts[i + 1].y - pts[i].y
            slopes[i] = dy[i] / dx[i]
        }

        val tangents = FloatArray(n)
        tangents[0] = slopes[0]
        tangents[n - 1] = slopes[n - 2]
        for (i in 1 until n - 1) {
            if (slopes[i - 1] * slopes[i] <= 0f) {
                tangents[i] = 0f
            } else {
                val w1 = 2f * dx[i] + dx[i - 1]
                val w2 = dx[i] + 2f * dx[i - 1]
                tangents[i] = (w1 + w2) / (w1 / slopes[i - 1] + w2 / slopes[i])
            }
        }

        val lut = IntArray(256)
        var seg = 0
        for (i in 0..255) {
            val x = i / 255f
            while (seg < n - 2 && x > pts[seg + 1].x) {
                seg++
            }
            val h = dx[seg]
            val t = ((x - pts[seg].x) / h).coerceIn(0f, 1f)
            val t2 = t * t
            val t3 = t2 * t
            val h00 = 2f * t3 - 3f * t2 + 1f
            val h10 = t3 - 2f * t2 + t
            val h01 = -2f * t3 + 3f * t2
            val h11 = t3 - t2

            val y = h00 * pts[seg].y +
                h10 * h * tangents[seg] +
                h01 * pts[seg + 1].y +
                h11 * h * tangents[seg + 1]

            lut[i] = (y.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        }
        return lut
    }

    /**
     * Composes Master + per-channel LUTs into final R, G, B 256-entry LUTs.
     */
    fun buildRgbCompositeLuts(curves: CurveAdjustments): Triple<IntArray, IntArray, IntArray> {
        val masterLut = buildLut(curves.master)
        val redLut = buildLut(curves.red)
        val greenLut = buildLut(curves.green)
        val blueLut = buildLut(curves.blue)

        val finalR = IntArray(256) { i -> masterLut[redLut[i]] }
        val finalG = IntArray(256) { i -> masterLut[greenLut[i]] }
        val finalB = IntArray(256) { i -> masterLut[blueLut[i]] }
        return Triple(finalR, finalG, finalB)
    }

    fun computeHistogram(bitmap: Bitmap): HistogramData {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val master = IntArray(256)
        val red = IntArray(256)
        val green = IntArray(256)
        val blue = IntArray(256)

        val step = maxOf(1, pixels.size / 65536)
        var i = 0
        while (i < pixels.size) {
            val px = pixels[i]
            val a = (px ushr 24) and 0xFF
            if (a > 16) {
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                val lum = ((0.299f * r + 0.587f * g + 0.114f * b).roundToInt()).coerceIn(0, 255)
                master[lum]++
                red[r]++
                green[g]++
                blue[b]++
            }
            i += step
        }
        return HistogramData(master = master, red = red, green = green, blue = blue)
    }
}
