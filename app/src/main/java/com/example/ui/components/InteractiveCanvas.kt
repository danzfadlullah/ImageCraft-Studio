package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.model.BrushMode
import com.example.model.MaskBrushConfig
import com.example.ui.theme.LocalStudioUiConfig
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun InteractiveCanvas(
    previewBitmap: Bitmap?,
    compareOriginalBitmap: Bitmap?,
    isComparing: Boolean,
    isMaskBrushActive: Boolean,
    isAiTargetBrushActive: Boolean,
    aiTargetMaskBitmap: Bitmap?,
    targetMaskVersion: Int,
    maskBrushConfig: MaskBrushConfig,
    onBeginMaskStroke: () -> Unit,
    onPaintMaskStroke: (Float, Float) -> Unit,
    onEndMaskStroke: () -> Unit,
    onBeginAiTargetStroke: () -> Unit,
    onPaintAiTargetStroke: (Float, Float) -> Unit,
    onEndAiTargetStroke: () -> Unit,
    onZoomChanged: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var brushPointer by remember { mutableStateOf<Offset?>(null) }

    val uiConfig = LocalStudioUiConfig.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val anyBrushActive = isMaskBrushActive || isAiTargetBrushActive

    val displayedBitmap = if (isComparing && compareOriginalBitmap != null) {
        compareOriginalBitmap
    } else {
        previewBitmap
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .onSizeChanged { viewSize = it }
            .pointerInput(isMaskBrushActive, isAiTargetBrushActive, displayedBitmap?.width, displayedBitmap?.height) {
                if (anyBrushActive) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val bmp = displayedBitmap ?: return@awaitEachGesture
                        val rect = computeFitRect(viewSize, bmp.width, bmp.height, scale, panOffset)
                        var strokeStarted = false

                        fun emitStroke(pos: Offset) {
                            if (rect.width > 0f && rect.height > 0f) {
                                val nx = (pos.x - rect.left) / rect.width
                                val ny = (pos.y - rect.top) / rect.height
                                if (nx in -0.05f..1.05f && ny in -0.05f..1.05f) {
                                    if (!strokeStarted) {
                                        if (isAiTargetBrushActive) onBeginAiTargetStroke() else onBeginMaskStroke()
                                        strokeStarted = true
                                    }
                                    val cx = nx.coerceIn(0f, 1f)
                                    val cy = ny.coerceIn(0f, 1f)
                                    if (isAiTargetBrushActive) onPaintAiTargetStroke(cx, cy) else onPaintMaskStroke(cx, cy)
                                }
                            }
                        }

                        brushPointer = down.position
                        emitStroke(down.position)

                        do {
                            val event = awaitPointerEvent()
                            val active = event.changes.firstOrNull { it.pressed }
                            if (active != null) {
                                brushPointer = active.position
                                emitStroke(active.position)
                                active.consume()
                            }
                        } while (event.changes.any { it.pressed })

                        brushPointer = null
                        if (strokeStarted) {
                            if (isAiTargetBrushActive) onEndAiTargetStroke() else onEndMaskStroke()
                        }
                    }
                } else {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            if (zoomChange != 1f || panChange != Offset.Zero) {
                                val newScale = (scale * zoomChange).coerceIn(0.6f, 5f)
                                scale = newScale
                                onZoomChanged(newScale)
                                panOffset += panChange
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
            }
            .pointerInput(anyBrushActive) {
                if (!anyBrushActive) {
                    detectTapGestures(
                        onDoubleTap = {
                            scale = 1f
                            panOffset = Offset.Zero
                            onZoomChanged(1f)
                        }
                    )
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // targetMaskVersion ensures recomposition when strokes update the shared overlay bitmap
        @Suppress("UNUSED_EXPRESSION")
        targetMaskVersion

        Canvas(modifier = Modifier.fillMaxSize()) {
            val bmp = displayedBitmap ?: return@Canvas
            val rect = computeFitRect(
                IntSize(size.width.roundToInt(), size.height.roundToInt()),
                bmp.width,
                bmp.height,
                scale,
                panOffset
            )

            // Checkerboard transparency backdrop strictly under image bounds
            val cell = 14.dp.toPx()
            val cols = (rect.width / cell).toInt().coerceAtLeast(1)
            val rows = (rect.height / cell).toInt().coerceAtLeast(1)
            val checkerA = if (uiConfig.isDark) Color(0xFF1F242E) else Color(0xFFDDE2EB)
            val checkerB = if (uiConfig.isDark) Color(0xFF2B313F) else Color(0xFFCBD5E1)
            drawRect(
                color = checkerA,
                topLeft = Offset(rect.left, rect.top),
                size = Size(rect.width, rect.height)
            )
            for (r in 0..rows) {
                for (c in 0..cols) {
                    if ((r + c) % 2 == 0) {
                        val x = rect.left + c * cell
                        val y = rect.top + r * cell
                        val w = min(cell, rect.right - x)
                        val h = min(cell, rect.bottom - y)
                        if (w > 0f && h > 0f) {
                            drawRect(
                                color = checkerB,
                                topLeft = Offset(x, y),
                                size = Size(w, h)
                            )
                        }
                    }
                }
            }

            if (!bmp.isRecycled) {
                drawImage(
                    image = bmp.asImageBitmap(),
                    dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
                    dstSize = IntSize(rect.width.roundToInt().coerceAtLeast(1), rect.height.roundToInt().coerceAtLeast(1))
                )
            }

            // AI Target Selection Mask Overlay
            if (aiTargetMaskBitmap != null && !aiTargetMaskBitmap.isRecycled && !isComparing) {
                drawImage(
                    image = aiTargetMaskBitmap.asImageBitmap(),
                    dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
                    dstSize = IntSize(rect.width.roundToInt().coerceAtLeast(1), rect.height.roundToInt().coerceAtLeast(1)),
                    alpha = 0.72f
                )
            }

            // Brush cursor preview during Mask or AI Target Painting
            val pointer = brushPointer
            if (anyBrushActive && pointer != null) {
                val radiusPx = if (isAiTargetBrushActive) {
                    min(rect.width, rect.height) * 0.055f
                } else {
                    min(rect.width, rect.height) * maskBrushConfig.radiusNormalized
                }
                val cursorColor = when {
                    isAiTargetBrushActive -> uiConfig.accentGold
                    maskBrushConfig.mode == BrushMode.HIDE -> uiConfig.accentGold
                    else -> primaryColor
                }
                drawCircle(
                    color = cursorColor.copy(alpha = 0.22f),
                    radius = radiusPx,
                    center = pointer
                )
                drawCircle(
                    color = cursorColor,
                    radius = radiusPx,
                    center = pointer,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }
    }
}

private data class FitRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

private fun computeFitRect(
    container: IntSize,
    imgW: Int,
    imgH: Int,
    scale: Float,
    pan: Offset
): FitRect {
    if (container.width <= 0 || container.height <= 0 || imgW <= 0 || imgH <= 0) {
        return FitRect(0f, 0f, 0f, 0f)
    }
    val padding = 28f
    val availW = (container.width - padding * 2f).coerceAtLeast(1f)
    val availH = (container.height - padding * 2f).coerceAtLeast(1f)
    val baseScale = min(availW / imgW.toFloat(), availH / imgH.toFloat()) * scale
    val drawW = imgW * baseScale
    val drawH = imgH * baseScale
    val left = (container.width - drawW) * 0.5f + pan.x
    val top = (container.height - drawH) * 0.5f + pan.y
    return FitRect(left, top, drawW, drawH)
}
