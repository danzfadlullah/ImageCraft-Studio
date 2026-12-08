package com.example.engine.image

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.RectF
import com.example.model.AspectRatioOption
import com.example.model.CurveAdjustments
import com.example.model.EditorLayer
import com.example.model.FilterPreset
import com.example.model.LayerBlendMode
import com.example.model.ProjectDocumentState
import com.example.model.ToneAdjustments
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

object LayerCompositor {

    fun compose(
        document: ProjectDocumentState,
        layerBitmaps: Map<String, Bitmap>,
        maskBitmaps: Map<String, Bitmap>,
        maxOutputDimension: Int? = 1440,
        bypassAdjustments: Boolean = false
    ): Bitmap {
        val baseW = document.canvasWidth.coerceAtLeast(1)
        val baseH = document.canvasHeight.coerceAtLeast(1)
        val scale = if (maxOutputDimension != null && maxOf(baseW, baseH) > maxOutputDimension) {
            maxOutputDimension.toFloat() / maxOf(baseW, baseH).toFloat()
        } else {
            1f
        }
        val targetW = (baseW * scale).roundToInt().coerceAtLeast(1)
        val targetH = (baseH * scale).roundToInt().coerceAtLeast(1)

        val accumPixels = IntArray(targetW * targetH)
        val layerCanvasBitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val layerCanvas = Canvas(layerCanvasBitmap)
        val layerPixels = IntArray(targetW * targetH)
        val maskScaledBitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val maskCanvas = Canvas(maskScaledBitmap)
        val maskPixels = IntArray(targetW * targetH)

        for (layer in document.layers) {
            if (!layer.visible || layer.opacity <= 0.005f) continue

            layerCanvasBitmap.eraseColor(0)
            val srcBitmap = layerBitmaps[layer.id]
            if (srcBitmap != null && !srcBitmap.isRecycled) {
                drawCenterCrop(layerCanvas, srcBitmap, targetW, targetH)
            } else if (layer.solidColorArgb != null) {
                layerCanvasBitmap.eraseColor(layer.solidColorArgb)
            } else {
                continue
            }

            layerCanvasBitmap.getPixels(layerPixels, 0, targetW, 0, 0, targetW, targetH)

            val maskBitmap = maskBitmaps[layer.id]
            val hasMask = maskBitmap != null && !maskBitmap.isRecycled
            if (hasMask && maskBitmap != null) {
                maskScaledBitmap.eraseColor(0xFFFFFFFF.toInt())
                drawCenterCrop(maskCanvas, maskBitmap, targetW, targetH)
                maskScaledBitmap.getPixels(maskPixels, 0, targetW, 0, 0, targetW, targetH)
            }

            blendLayerPixels(
                dst = accumPixels,
                src = layerPixels,
                mask = if (hasMask) maskPixels else null,
                maskInverted = layer.maskInverted,
                opacity = layer.opacity.coerceIn(0f, 1f),
                blendMode = layer.blendMode
            )
        }

        layerCanvasBitmap.recycle()
        maskScaledBitmap.recycle()

        if (!bypassAdjustments) {
            applyToneFilterAndCurves(
                pixels = accumPixels,
                width = targetW,
                height = targetH,
                tone = document.tone,
                curves = document.curves
            )
        }

        val composed = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        composed.setPixels(accumPixels, 0, targetW, 0, 0, targetW, targetH)

        return applyTransformAndCrop(
            source = composed,
            rotationDegrees = document.rotationDegrees,
            flipH = document.flipHorizontal,
            flipV = document.flipVertical,
            cropRatio = document.cropRatio
        )
    }

    private fun drawCenterCrop(canvas: Canvas, src: Bitmap, dstW: Int, dstH: Int) {
        val srcW = src.width.toFloat().coerceAtLeast(1f)
        val srcH = src.height.toFloat().coerceAtLeast(1f)
        val scale = max(dstW / srcW, dstH / srcH)
        val drawW = srcW * scale
        val drawH = srcH * scale
        val left = (dstW - drawW) * 0.5f
        val top = (dstH - drawH) * 0.5f
        canvas.drawBitmap(src, null, RectF(left, top, left + drawW, top + drawH), null)
    }

    private fun blendLayerPixels(
        dst: IntArray,
        src: IntArray,
        mask: IntArray?,
        maskInverted: Boolean,
        opacity: Float,
        blendMode: LayerBlendMode
    ) {
        for (i in dst.indices) {
            val s = src[i]
            var sa = ((s ushr 24) and 0xFF) / 255f
            if (sa <= 0f) continue

            if (mask != null) {
                val m = mask[i]
                // Mask value uses luminance/alpha; white (255) = reveal, black (0) = hide
                val mAlpha = ((m ushr 24) and 0xFF) / 255f
                val mLum = (((m ushr 16) and 0xFF) * 0.299f +
                    ((m ushr 8) and 0xFF) * 0.587f +
                    (m and 0xFF) * 0.114f) / 255f
                var maskFactor = mLum * mAlpha
                if (maskInverted) maskFactor = 1f - maskFactor
                sa *= maskFactor.coerceIn(0f, 1f)
            }
            sa *= opacity
            if (sa <= 0.002f) continue

            val sr = ((s ushr 16) and 0xFF) / 255f
            val sg = ((s ushr 8) and 0xFF) / 255f
            val sb = (s and 0xFF) / 255f

            val d = dst[i]
            val da = ((d ushr 24) and 0xFF) / 255f

            if (da <= 0.002f) {
                val outA = (sa * 255f).roundToInt().coerceIn(0, 255)
                val outR = (sr * 255f).roundToInt().coerceIn(0, 255)
                val outG = (sg * 255f).roundToInt().coerceIn(0, 255)
                val outB = (sb * 255f).roundToInt().coerceIn(0, 255)
                dst[i] = (outA shl 24) or (outR shl 16) or (outG shl 8) or outB
                continue
            }

            val dr = ((d ushr 16) and 0xFF) / 255f
            val dg = ((d ushr 8) and 0xFF) / 255f
            val db = (d and 0xFF) / 255f

            val br = blendChannel(dr, sr, blendMode)
            val bg = blendChannel(dg, sg, blendMode)
            val bb = blendChannel(db, sb, blendMode)

            val outA = sa + da * (1f - sa)
            val outR = (sa * (1f - da) * sr + sa * da * br + (1f - sa) * da * dr) / outA
            val outG = (sa * (1f - da) * sg + sa * da * bg + (1f - sa) * da * dg) / outA
            val outB = (sa * (1f - da) * sb + sa * da * bb + (1f - sa) * da * db) / outA

            val ia = (outA * 255f).roundToInt().coerceIn(0, 255)
            val ir = (outR * 255f).roundToInt().coerceIn(0, 255)
            val ig = (outG * 255f).roundToInt().coerceIn(0, 255)
            val ib = (outB * 255f).roundToInt().coerceIn(0, 255)
            dst[i] = (ia shl 24) or (ir shl 16) or (ig shl 8) or ib
        }
    }

    private fun blendChannel(d: Float, s: Float, mode: LayerBlendMode): Float = when (mode) {
        LayerBlendMode.NORMAL -> s
        LayerBlendMode.MULTIPLY -> d * s
        LayerBlendMode.SCREEN -> 1f - (1f - d) * (1f - s)
        LayerBlendMode.OVERLAY -> if (d < 0.5f) 2f * d * s else 1f - 2f * (1f - d) * (1f - s)
        LayerBlendMode.SOFT_LIGHT -> {
            if (s <= 0.5f) d - (1f - 2f * s) * d * (1f - d)
            else {
                val g = if (d <= 0.25f) ((16f * d - 12f) * d + 4f) * d else sqrt(d)
                d + (2f * s - 1f) * (g - d)
            }
        }
        LayerBlendMode.DARKEN -> min(d, s)
        LayerBlendMode.LIGHTEN -> max(d, s)
    }

    private fun applyToneFilterAndCurves(
        pixels: IntArray,
        width: Int,
        height: Int,
        tone: ToneAdjustments,
        curves: CurveAdjustments
    ) {
        val hasCurves = !curves.isIdentity()
        val (lutR, lutG, lutB) = if (hasCurves) {
            CurveLutEngine.buildRgbCompositeLuts(curves)
        } else {
            Triple(IntArray(0), IntArray(0), IntArray(0))
        }

        val exposureMult = 2f.pow(tone.exposure)
        val contrastScale = 1f + tone.contrast * 0.75f
        val satScale = 1f + tone.saturation
        val tempShift = tone.temperature * 0.16f
        val tintShift = tone.tint * 0.14f
        val cx = width * 0.5f
        val cy = height * 0.5f
        val maxDist = sqrt(cx * cx + cy * cy).coerceAtLeast(1f)
        val hasVignette = tone.vignette > 0.01f
        val hasFilter = tone.activeFilter != FilterPreset.NONE && tone.filterIntensity > 0.01f

        for (idx in pixels.indices) {
            val px = pixels[idx]
            val a = (px ushr 24) and 0xFF
            if (a == 0) continue

            var r = ((px ushr 16) and 0xFF) / 255f
            var g = ((px ushr 8) and 0xFF) / 255f
            var b = (px and 0xFF) / 255f

            // Exposure
            if (tone.exposure != 0f) {
                r *= exposureMult
                g *= exposureMult
                b *= exposureMult
            }

            // Temperature & Tint
            if (tone.temperature != 0f || tone.tint != 0f) {
                r += tempShift
                b -= tempShift
                g -= tintShift
                r += tintShift * 0.5f
                b += tintShift * 0.5f
            }

            // Highlights / Shadows / Whites / Blacks
            val lum = (0.299f * r + 0.587f * g + 0.114f * b).coerceIn(0f, 1f)
            if (tone.shadows != 0f || tone.highlights != 0f || tone.whites != 0f || tone.blacks != 0f) {
                val shadowMask = (1f - lum).pow(2.2f)
                val highlightMask = lum.pow(2.2f)
                val delta = tone.shadows * 0.38f * shadowMask +
                    tone.highlights * 0.38f * highlightMask +
                    tone.whites * 0.22f * lum +
                    tone.blacks * 0.22f * (1f - lum)
                r += delta
                g += delta
                b += delta
            }

            // Contrast
            if (tone.contrast != 0f) {
                r = (r - 0.5f) * contrastScale + 0.5f
                g = (g - 0.5f) * contrastScale + 0.5f
                b = (b - 0.5f) * contrastScale + 0.5f
            }

            // Saturation & Vibrance
            if (tone.saturation != 0f || tone.vibrance != 0f) {
                val gray = 0.299f * r + 0.587f * g + 0.114f * b
                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val curSat = (maxC - minC).coerceIn(0f, 1f)
                val vibFactor = 1f + tone.vibrance * (1f - curSat) * 0.9f
                val totalSat = (satScale * vibFactor).coerceIn(0f, 2.5f)
                r = gray + (r - gray) * totalSat
                g = gray + (g - gray) * totalSat
                b = gray + (b - gray) * totalSat
            }

            // Pro Filter Presets
            if (hasFilter) {
                val (fr, fg, fb) = applyPresetColorGrade(r, g, b, tone.activeFilter)
                val mix = tone.filterIntensity.coerceIn(0f, 1f)
                r = r + (fr - r) * mix
                g = g + (fg - g) * mix
                b = b + (fb - b) * mix
            }

            // Vignette
            if (hasVignette) {
                val py = idx / width
                val pxCoord = idx % width
                val dx = (pxCoord - cx) / maxDist
                val dy = (py - cy) / maxDist
                val distSq = (dx * dx + dy * dy).coerceIn(0f, 1.5f)
                val vig = (1f - tone.vignette * 0.72f * distSq).coerceIn(0.15f, 1f)
                r *= vig
                g *= vig
                b *= vig
            }

            var ir = (r * 255f).roundToInt().coerceIn(0, 255)
            var ig = (g * 255f).roundToInt().coerceIn(0, 255)
            var ib = (b * 255f).roundToInt().coerceIn(0, 255)

            if (hasCurves) {
                ir = lutR[ir]
                ig = lutG[ig]
                ib = lutB[ib]
            }

            pixels[idx] = (a shl 24) or (ir shl 16) or (ig shl 8) or ib
        }

        // Fast Unsharp Mask Sharpening if requested
        if (tone.sharpness > 0.02f) {
            applyUnsharpMask(pixels, width, height, tone.sharpness * 1.15f)
        }
    }

    private fun applyPresetColorGrade(
        rIn: Float,
        gIn: Float,
        bIn: Float,
        preset: FilterPreset
    ): Triple<Float, Float, Float> {
        val r = rIn.coerceIn(0f, 1f)
        val g = gIn.coerceIn(0f, 1f)
        val b = bIn.coerceIn(0f, 1f)
        val lum = 0.299f * r + 0.587f * g + 0.114f * b

        return when (preset) {
            FilterPreset.NONE -> Triple(r, g, b)
            FilterPreset.CINEMATIC_TEAL_ORANGE -> {
                // Shadows shifted to deep teal, highlights warmed to amber-orange
                val shadowW = (1f - lum)
                val highW = lum
                val nr = (r + highW * 0.14f - shadowW * 0.08f) * 1.05f
                val ng = (g + shadowW * 0.04f + highW * 0.02f)
                val nb = (b + shadowW * 0.14f - highW * 0.10f)
                Triple(nr, ng, nb)
            }
            FilterPreset.MONOCHROME_NOIR -> {
                val bw = ((lum - 0.5f) * 1.28f + 0.5f).coerceIn(0f, 1f)
                Triple(bw * 0.99f, bw * 0.99f, bw * 1.02f)
            }
            FilterPreset.KODAK_WARM -> {
                val nr = (r * 1.08f + 0.03f)
                val ng = (g * 1.02f + 0.01f)
                val nb = (b * 0.88f + 0.03f)
                Triple(nr, ng, nb)
            }
            FilterPreset.FUJI_VELVET -> {
                val nr = r * 0.96f + 0.02f
                val ng = g * 1.04f + 0.03f
                val nb = b * 1.06f + 0.02f
                Triple(nr, ng, nb)
            }
            FilterPreset.CYBER_NEON -> {
                val nr = r * 1.08f + (1f - lum) * 0.07f
                val ng = g * 0.96f + lum * 0.06f
                val nb = b * 1.18f + 0.05f
                Triple(nr, ng, nb)
            }
            FilterPreset.MATTE_EDITORIAL -> {
                val lift = 0.06f
                val nr = lift + r * 0.90f
                val ng = lift + g * 0.89f
                val nb = lift + b * 0.86f
                Triple(nr, ng, nb)
            }
            FilterPreset.BLEACH_BYPASS -> {
                val desatR = lum * 0.55f + r * 0.45f
                val desatG = lum * 0.55f + g * 0.45f
                val desatB = lum * 0.55f + b * 0.45f
                val c = 1.28f
                Triple(
                    (desatR - 0.5f) * c + 0.5f,
                    (desatG - 0.5f) * c + 0.5f,
                    (desatB - 0.5f) * c + 0.5f
                )
            }
        }
    }

    fun applyUnsharpMask(pixels: IntArray, width: Int, height: Int, amount: Float) {
        if (width < 3 || height < 3) return
        val copy = pixels.copyOf()
        for (y in 1 until height - 1) {
            val rowOffset = y * width
            for (x in 1 until width - 1) {
                val idx = rowOffset + x
                val c = copy[idx]
                val a = (c ushr 24) and 0xFF
                if (a == 0) continue

                val n = copy[idx - width]
                val s = copy[idx + width]
                val w = copy[idx - 1]
                val e = copy[idx + 1]

                val cr = (c ushr 16) and 0xFF
                val cg = (c ushr 8) and 0xFF
                val cb = c and 0xFF

                val blurR = (((n ushr 16) and 0xFF) + ((s ushr 16) and 0xFF) +
                    ((w ushr 16) and 0xFF) + ((e ushr 16) and 0xFF)) * 0.25f
                val blurG = (((n ushr 8) and 0xFF) + ((s ushr 8) and 0xFF) +
                    ((w ushr 8) and 0xFF) + ((e ushr 8) and 0xFF)) * 0.25f
                val blurB = ((n and 0xFF) + (s and 0xFF) + (w and 0xFF) + (e and 0xFF)) * 0.25f

                val nr = (cr + (cr - blurR) * amount).roundToInt().coerceIn(0, 255)
                val ng = (cg + (cg - blurG) * amount).roundToInt().coerceIn(0, 255)
                val nb = (cb + (cb - blurB) * amount).roundToInt().coerceIn(0, 255)

                pixels[idx] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }
    }

    private fun applyTransformAndCrop(
        source: Bitmap,
        rotationDegrees: Int,
        flipH: Boolean,
        flipV: Boolean,
        cropRatio: AspectRatioOption
    ): Bitmap {
        val normRot = ((rotationDegrees % 360) + 360) % 360
        val needsMatrix = normRot != 0 || flipH || flipV
        val transformed = if (needsMatrix) {
            val matrix = Matrix().apply {
                if (normRot != 0) postRotate(normRot.toFloat())
                postScale(if (flipH) -1f else 1f, if (flipV) -1f else 1f)
            }
            val res = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
            if (res !== source) source.recycle()
            res
        } else {
            source
        }

        val targetRatio = cropRatio.ratio ?: return transformed
        val w = transformed.width
        val h = transformed.height
        val currentRatio = w.toFloat() / h.toFloat()
        if (abs(currentRatio - targetRatio) < 0.01f) return transformed

        val cropW: Int
        val cropH: Int
        if (currentRatio > targetRatio) {
            cropH = h
            cropW = (h * targetRatio).roundToInt().coerceIn(1, w)
        } else {
            cropW = w
            cropH = (w / targetRatio).roundToInt().coerceIn(1, h)
        }
        val startX = ((w - cropW) / 2).coerceAtLeast(0)
        val startY = ((h - cropH) / 2).coerceAtLeast(0)
        val cropped = Bitmap.createBitmap(transformed, startX, startY, cropW, cropH)
        if (cropped !== transformed) transformed.recycle()
        return cropped
    }
}
