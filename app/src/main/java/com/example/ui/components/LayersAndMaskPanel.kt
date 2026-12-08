package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.InvertColors
import androidx.compose.material.icons.filled.LayersClear
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.BrushMode
import com.example.model.LayerBlendMode
import com.example.model.MaskBrushConfig
import com.example.model.ProjectDocumentState
import com.example.ui.theme.LocalStudioUiConfig
import kotlin.math.roundToInt

@Composable
fun LayersPanel(
    document: ProjectDocumentState,
    onSelectLayer: (String) -> Unit,
    onToggleVisibility: (String) -> Unit,
    onOpacityChange: (String, Float) -> Unit,
    onOpacityDragStart: (ProjectDocumentState) -> Unit,
    onBlendModeChange: (String, LayerBlendMode) -> Unit,
    onMoveLayer: (String, Int) -> Unit,
    onDeleteLayer: (String) -> Unit,
    onAddPhotoLayer: (android.net.Uri, String) -> Unit,
    onAddSolidBackdrop: (Int, String) -> Unit,
    onOpenMaskBrush: () -> Unit,
    modifier: Modifier = Modifier
) {
    val photoLayerTitle = stringResource(R.string.layer_photo_default)
    val backdropLayerTitle = stringResource(R.string.layer_backdrop_default)
    val addPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) onAddPhotoLayer(uri, photoLayerTitle)
        }
    )

    val uiConfig = LocalStudioUiConfig.current
    val activeLayer = document.layers.find { it.id == document.activeLayerId } ?: document.layers.lastOrNull()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                OutlinedButton(
                    onClick = {
                        addPhotoLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.height(40.dp).testTag("add_photo_layer_button"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_add_photo_layer), style = MaterialTheme.typography.labelLarge)
                }
            }
            item {
                OutlinedButton(
                    onClick = { onAddSolidBackdrop(0xFF0E1014.toInt(), backdropLayerTitle) },
                    modifier = Modifier.height(40.dp).testTag("add_backdrop_layer_button")
                ) {
                    Icon(Icons.Default.Palette, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_add_backdrop), style = MaterialTheme.typography.labelLarge)
                }
            }
            item {
                Button(
                    onClick = onOpenMaskBrush,
                    modifier = Modifier.height(40.dp).testTag("open_mask_brush_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = uiConfig.accentGold,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    )
                ) {
                    Icon(Icons.Default.Brush, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.tool_mask_brush), style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        if (activeLayer != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${stringResource(R.string.label_opacity)} ${(activeLayer.opacity * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = activeLayer.opacity,
                    onValueChange = { onOpacityChange(activeLayer.id, it) },
                    onValueChangeFinished = { onOpacityDragStart(document) },
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(LayerBlendMode.entries) { mode ->
                    FilterChip(
                        selected = activeLayer.blendMode == mode,
                        onClick = { onBlendModeChange(activeLayer.id, mode) },
                        label = { Text(mode.name, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }

        val reversedLayers = document.layers.reversed()
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(reversedLayers, key = { _, l -> l.id }) { revIdx, layer ->
                val isActive = layer.id == document.activeLayerId
                Card(
                    onClick = { onSelectLayer(layer.id) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isActive) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        }
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    ),
                    shape = MaterialTheme.shapes.small
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { onToggleVisibility(layer.id) },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = if (layer.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = null,
                                tint = if (layer.visible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = layer.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val maskTag = if (layer.maskFileName != null) " • Mask" else ""
                            Text(
                                text = "${layer.blendMode.name} • ${(layer.opacity * 100).roundToInt()}%$maskTag",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { onMoveLayer(layer.id, +1) },
                            enabled = revIdx > 0,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Default.ArrowUpward, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = { onMoveLayer(layer.id, -1) },
                            enabled = revIdx < reversedLayers.lastIndex,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Default.ArrowDownward, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        if (document.layers.size > 1) {
                            IconButton(
                                onClick = { onDeleteLayer(layer.id) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MaskBrushPanel(
    brushConfig: MaskBrushConfig,
    hasMask: Boolean,
    onUpdateBrush: ((MaskBrushConfig) -> MaskBrushConfig) -> Unit,
    onInvertMask: () -> Unit,
    onClearMask: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiConfig = LocalStudioUiConfig.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = brushConfig.mode == BrushMode.HIDE,
                onClick = { onUpdateBrush { it.copy(mode = BrushMode.HIDE) } },
                label = { Text(stringResource(R.string.mask_mode_hide)) },
                modifier = Modifier.testTag("mask_hide_chip")
            )
            FilterChip(
                selected = brushConfig.mode == BrushMode.REVEAL,
                onClick = { onUpdateBrush { it.copy(mode = BrushMode.REVEAL) } },
                label = { Text(stringResource(R.string.mask_mode_reveal)) },
                modifier = Modifier.testTag("mask_reveal_chip")
            )
            Spacer(modifier = Modifier.weight(1f))
            IconButton(
                onClick = onInvertMask,
                enabled = hasMask,
                modifier = Modifier.size(44.dp).testTag("mask_invert_button")
            ) {
                Icon(Icons.Default.InvertColors, contentDescription = stringResource(R.string.mask_invert))
            }
            IconButton(
                onClick = onClearMask,
                enabled = hasMask,
                modifier = Modifier.size(44.dp).testTag("mask_clear_button")
            ) {
                Icon(Icons.Default.LayersClear, contentDescription = stringResource(R.string.mask_clear))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "${stringResource(R.string.mask_brush_size)} ${(brushConfig.radiusNormalized * 1000).roundToInt()}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Slider(
                value = brushConfig.radiusNormalized,
                onValueChange = { v -> onUpdateBrush { it.copy(radiusNormalized = v) } },
                valueRange = 0.01f..0.18f,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = uiConfig.accentGold,
                    activeTrackColor = uiConfig.accentGold
                )
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "${stringResource(R.string.mask_brush_hardness)} ${(brushConfig.hardness * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Slider(
                value = brushConfig.hardness,
                onValueChange = { v -> onUpdateBrush { it.copy(hardness = v) } },
                valueRange = 0.1f..1f,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary
                )
            )
        }

        Text(
            text = stringResource(R.string.mask_brush_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
