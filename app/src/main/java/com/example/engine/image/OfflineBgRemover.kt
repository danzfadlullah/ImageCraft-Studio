package com.example.engine.image

import android.graphics.Bitmap
import android.graphics.Color
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.SegmentationMask
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class BgRemovalMethod {
    MLKIT_PORTRAIT,
    SALIENCY_OBJECT
}

data class BgRemovalResult(
    val maskBitmap: Bitmap,
    val methodUsed: BgRemovalMethod
)

object OfflineBgRemover {

    suspend fun removeBackground(source: Bitmap): BgRemovalResult = withContext(Dispatchers.Default) {
        val mlKitMask = runCatching { segmentWithMlKit(source) }.getOrNull()
        if (mlKitMask != null) {
            return@withContext BgRemovalResult(mlKitMask, BgRemovalMethod.MLKIT_PORTRAIT)
        }
        val saliencyMask = extractSaliencyObjectMask(source)
        BgRemovalResult(saliencyMask, BgRemovalMethod.SALIENCY_OBJECT)
    }

    private suspend fun segmentWithMlKit(source: Bitmap): Bitmap? {
        val options = SelfieSegmenterOptions.Builder()
            .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
            .build()
        val segmenter = Segmentation.getClient(options)
        val inputImage = InputImage.fromBitmap(source, 0)

        val segMask = suspendCancellableCoroutine<SegmentationMask?> { cont ->
            segmenter.process(inputImage)
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
        } ?: run {
            segmenter.close()
            return null
        }

        val maskW = segMask.width
        val maskH = segMask.height
        val buffer = segMask.buffer
        buffer.rewind()

        val maskPixels = IntArray(maskW * maskH)
        var foregroundCount = 0
        for (i in maskPixels.indices) {
            val confidence = buffer.float.coerceIn(0f, 1f)
            // Soft threshold ramp for natural hair/edge anti-aliasing
            val alpha = smoothStep(0.32f, 0.72f, confidence)
            if (alpha > 0.5f) foregroundCount++
            val v = (alpha * 255f).roundToInt().coerceIn(0, 255)
            maskPixels[i] = Color.argb(255, v, v, v)
        }
        segmenter.close()

        val coverage = foregroundCount.toFloat() / maskPixels.size.toFloat()
        // If portrait segmenter detects practically nothing or entire frame, fall back to object saliency
        if (coverage < 0.03f || coverage > 0.96f) {
            return null
        }

        val rawMask = Bitmap.createBitmap(maskW, maskH, Bitmap.Config.ARGB_8888)
        rawMask.setPixels(maskPixels, 0, maskW, 0, 0, maskW, maskH)
        return if (maskW != source.width || maskH != source.height) {
            val scaled = Bitmap.createScaledBitmap(rawMask, source.width, source.height, true)
            rawMask.recycle()
            scaled
        } else {
            rawMask
        }
    }

    /**
     * Border-sampled color distance + center-prior foreground cutout for non-portrait objects.
     */
    private fun extractSaliencyObjectMask(source: Bitmap): Bitmap {
        val workW = 256
        val workH = ((source.height.toFloat() / source.width.toFloat()) * workW)
            .roundToInt()
            .coerceIn(64, 384)
        val small = Bitmap.createScaledBitmap(source, workW, workH, true)
        val pixels = IntArray(workW * workH)
        small.getPixels(pixels, 0, workW, 0, 0, workW, workH)
        small.recycle()

        // Sample border pixels as background reference clusters
        var bgR = 0f
        var bgG = 0f
        var bgB = 0f
        var borderCount = 0
        for (x in 0 until workW) {
            for (y in listOf(0, 1, workH - 2, workH - 1)) {
                val p = pixels[y * workW + x]
                bgR += (p ushr 16) and 0xFF
                bgG += (p ushr 8) and 0xFF
                bgB += p and 0xFF
                borderCount++
            }
        }
        for (y in 0 until workH) {
            for (x in listOf(0, 1, workW - 2, workW - 1)) {
                val p = pixels[y * workW + x]
                bgR += (p ushr 16) and 0xFF
                bgG += (p ushr 8) and 0xFF
                bgB += p and 0xFF
                borderCount++
            }
        }
        bgR /= borderCount.coerceAtLeast(1)
        bgG /= borderCount.coerceAtLeast(1)
        bgB /= borderCount.coerceAtLeast(1)

        val outPixels = IntArray(workW * workH)
        val cx = workW * 0.5f
        val cy = workH * 0.5f

        for (y in 0 until workH) {
            for (x in 0 until workW) {
                val idx = y * workW + x
                val p = pixels[idx]
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF

                val colorDist = sqrt(
                    (r - bgR) * (r - bgR) +
                        (g - bgG) * (g - bgG) +
                        (b - bgB) * (b - bgB)
                ) / 255f

                val dx = (x - cx) / cx
                val dy = (y - cy) / cy
                val centerPrior = exp(-(dx * dx + dy * dy) * 1.15f)
                val score = colorDist * 1.55f + centerPrior * 0.42f
                val alpha = smoothStep(0.36f, 0.72f, score)
                val v = (alpha * 255f).roundToInt().coerceIn(0, 255)
                outPixels[idx] = Color.argb(255, v, v, v)
            }
        }

        val maskSmall = Bitmap.createBitmap(workW, workH, Bitmap.Config.ARGB_8888)
        maskSmall.setPixels(outPixels, 0, workW, 0, 0, workW, workH)
        val scaled = Bitmap.createScaledBitmap(maskSmall, source.width, source.height, true)
        maskSmall.recycle()
        return scaled
    }

    private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
