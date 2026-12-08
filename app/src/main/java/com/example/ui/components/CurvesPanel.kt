package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.image.CurveLutEngine
import com.example.model.CurveAdjustments
import com.example.model.CurveChannel
import com.example.model.CurvePoint
import com.example.model.HistogramData
import com.example.ui.theme.ChannelBlueColor
import com.example.ui.theme.ChannelGreenColor
import com.example.ui.theme.ChannelRedColor
import kotlin.math.hypot

@Composable
fun CurvesPanel(
    curves: CurveAdjustments,
    activeChannel: CurveChannel,
    histogram: HistogramData,
    onSelectChannel: (CurveChannel) -> Unit,
    onUpdateChannelPoints: (CurveChannel, List<CurvePoint>, Boolean) -> Unit,
    onApplyPreset: (List<CurvePoint>) -> Unit,
    onResetAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentPoints by rememberUpdatedState(curves.pointsFor(activeChannel))
    val currentChannel by rememberUpdatedState(activeChannel)
    var draggingIndex by remember { mutableIntStateOf(-1) }

    val masterColor = MaterialTheme.colorScheme.onSurface
    val borderColor = MaterialTheme.colorScheme.outline
    val graphBg = MaterialTheme.colorScheme.surfaceContainerLowest

    val channelColor = when (activeChannel) {
        CurveChannel.MASTER -> masterColor
        CurveChannel.RED -> ChannelRedColor
        CurveChannel.GREEN -> ChannelGreenColor
        CurveChannel.BLUE -> ChannelBlueColor
    }

    val histValues = when (activeChannel) {
        CurveChannel.MASTER -> histogram.master
        CurveChannel.RED -> histogram.red
        CurveChannel.GREEN -> histogram.green
        CurveChannel.BLUE -> histogram.blue
    }

    val lut = remember(curves, activeChannel) {
        CurveLutEngine.buildLut(curves.pointsFor(activeChannel))
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CurveChannel.entries.forEach { ch ->
                    val chColor = when (ch) {
                        CurveChannel.MASTER -> masterColor
                        CurveChannel.RED -> ChannelRedColor
                        CurveChannel.GREEN -> ChannelGreenColor
                        CurveChannel.BLUE -> ChannelBlueColor
                    }
                    FilterChip(
                        selected = activeChannel == ch,
                        onClick = { onSelectChannel(ch) },
                        label = {
                            Text(
                                text = when (ch) {
                                    CurveChannel.MASTER -> "RGB"
                                    CurveChannel.RED -> "R"
                                    CurveChannel.GREEN -> "G"
                                    CurveChannel.BLUE -> "B"
                                },
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = chColor.copy(alpha = 0.22f),
                            selectedLabelColor = chColor
                        ),
                        modifier = Modifier.testTag("curve_channel_${ch.name.lowercase()}")
                    )
                }
            }
            TextButton(
                onClick = onResetAll,
                modifier = Modifier.testTag("curve_reset_button")
            ) {
                Text(stringResource(R.string.action_reset), color = MaterialTheme.colorScheme.primary)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(175.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(graphBg)
                .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                .pointerInput(activeChannel) {
                    detectTapGestures(
                        onTap = { tapOffset ->
                            val nx = (tapOffset.x / size.width).coerceIn(0.02f, 0.98f)
                            val ny = (1f - tapOffset.y / size.height).coerceIn(0f, 1f)
                            val nearIdx = currentPoints.indexOfFirst {
                                hypot((it.x - nx).toDouble(), (it.y - ny).toDouble()) < 0.08
                            }
                            if (nearIdx < 0) {
                                val next = (currentPoints + CurvePoint(nx, ny)).sortedBy { it.x }
                                onUpdateChannelPoints(currentChannel, next, true)
                            }
                        },
                        onDoubleTap = { tapOffset ->
                            val nx = (tapOffset.x / size.width).coerceIn(0f, 1f)
                            val ny = (1f - tapOffset.y / size.height).coerceIn(0f, 1f)
                            if (currentPoints.size > 2) {
                                val nearIdx = currentPoints.indexOfFirst { idxPt ->
                                    val idx = currentPoints.indexOf(idxPt)
                                    idx > 0 && idx < currentPoints.lastIndex &&
                                        hypot((idxPt.x - nx).toDouble(), (idxPt.y - ny).toDouble()) < 0.1
                                }
                                if (nearIdx > 0) {
                                    val next = currentPoints.toMutableList().apply { removeAt(nearIdx) }
                                    onUpdateChannelPoints(currentChannel, next, true)
                                }
                            }
                        }
                    )
                }
                .pointerInput(activeChannel) {
                    detectDragGestures(
                        onDragStart = { startOffset ->
                            val nx = (startOffset.x / size.width).coerceIn(0f, 1f)
                            val ny = (1f - startOffset.y / size.height).coerceIn(0f, 1f)
                            var bestIdx = -1
                            var bestDist = 0.14f
                            currentPoints.forEachIndexed { idx, pt ->
                                val d = hypot((pt.x - nx).toDouble(), (pt.y - ny).toDouble()).toFloat()
                                if (d < bestDist) {
                                    bestDist = d
                                    bestIdx = idx
                                }
                            }
                            if (bestIdx == -1) {
                                val inserted = (currentPoints + CurvePoint(nx, ny)).sortedBy { it.x }
                                bestIdx = inserted.indexOfFirst { it.x == nx && it.y == ny }
                                onUpdateChannelPoints(currentChannel, inserted, true)
                            } else {
                                onUpdateChannelPoints(currentChannel, currentPoints, true)
                            }
                            draggingIndex = bestIdx
                        },
                        onDragEnd = { draggingIndex = -1 },
                        onDragCancel = { draggingIndex = -1 },
                        onDrag = { change, _ ->
                            change.consume()
                            val idx = draggingIndex
                            val pts = currentPoints
                            if (idx in pts.indices) {
                                val nxRaw = (change.position.x / size.width).coerceIn(0f, 1f)
                                val ny = (1f - change.position.y / size.height).coerceIn(0f, 1f)
                                val minX = if (idx == 0) 0f else pts[idx - 1].x + 0.02f
                                val maxX = if (idx == pts.lastIndex) 1f else pts[idx + 1].x - 0.02f
                                val clampedX = if (idx == 0) 0f else if (idx == pts.lastIndex) 1f else nxRaw.coerceIn(minX, maxX)
                                val next = pts.toMutableList().apply {
                                    this[idx] = CurvePoint(clampedX, ny)
                                }
                                onUpdateChannelPoints(currentChannel, next, false)
                            }
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                for (i in 1..3) {
                    val x = w * i / 4f
                    val y = h * i / 4f
                    drawLine(borderColor.copy(alpha = 0.55f), Offset(x, 0f), Offset(x, h), 1f)
                    drawLine(borderColor.copy(alpha = 0.55f), Offset(0f, y), Offset(w, y), 1f)
                }

                drawLine(
                    color = borderColor,
                    start = Offset(0f, h),
                    end = Offset(w, 0f),
                    strokeWidth = 1.2f
                )

                val maxHist = (histValues.maxOrNull() ?: 1).coerceAtLeast(1).toFloat()
                val histPath = Path().apply {
                    moveTo(0f, h)
                    for (i in 0..255) {
                        val x = (i / 255f) * w
                        val barH = (histValues[i] / maxHist).coerceIn(0f, 1f) * h * 0.88f
                        lineTo(x, h - barH)
                    }
                    lineTo(w, h)
                    close()
                }
                drawPath(histPath, color = channelColor.copy(alpha = 0.22f))

                val curvePath = Path().apply {
                    for (i in 0..255) {
                        val x = (i / 255f) * w
                        val y = h - (lut[i] / 255f) * h
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                }
                drawPath(
                    path = curvePath,
                    color = channelColor,
                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
                )

                currentPoints.forEach { pt ->
                    val cx = pt.x * w
                    val cy = (1f - pt.y) * h
                    drawCircle(color = graphBg, radius = 6.dp.toPx(), center = Offset(cx, cy))
                    drawCircle(
                        color = channelColor,
                        radius = 6.dp.toPx(),
                        center = Offset(cx, cy),
                        style = Stroke(width = 2.2.dp.toPx())
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(
                    listOf(
                        R.string.curve_preset_scurve to listOf(
                            CurvePoint(0f, 0f),
                            CurvePoint(0.25f, 0.19f),
                            CurvePoint(0.75f, 0.82f),
                            CurvePoint(1f, 1f)
                        ),
                        R.string.curve_preset_matte to listOf(
                            CurvePoint(0f, 0.10f),
                            CurvePoint(0.28f, 0.27f),
                            CurvePoint(0.75f, 0.78f),
                            CurvePoint(1f, 0.94f)
                        ),
                        R.string.curve_preset_highkey to listOf(
                            CurvePoint(0f, 0.04f),
                            CurvePoint(0.42f, 0.56f),
                            CurvePoint(1f, 1f)
                        )
                    )
                ) { (labelRes, pts) ->
                    FilterChip(
                        selected = false,
                        onClick = { onApplyPreset(pts) },
                        label = {
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    )
                }
            }
        }
        Text(
            text = stringResource(R.string.curve_gesture_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
