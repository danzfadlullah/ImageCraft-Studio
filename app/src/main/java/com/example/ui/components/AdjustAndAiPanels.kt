package com.example.ui.components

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PresetEntity
import com.example.model.AspectRatioOption
import com.example.model.FilterPreset
import com.example.model.ToneAdjustments
import java.util.Locale
import kotlin.math.roundToInt

private enum class ToneSliderKey(val labelRes: Int, val min: Float, val max: Float) {
    EXPOSURE(R.string.adj_exposure, -2f, 2f),
    CONTRAST(R.string.adj_contrast, -1f, 1f),
    HIGHLIGHTS(R.string.adj_highlights, -1f, 1f),
    SHADOWS(R.string.adj_shadows, -1f, 1f),
    SATURATION(R.string.adj_saturation, -1f, 1f),
    VIBRANCE(R.string.adj_vibrance, -1f, 1f),
    TEMPERATURE(R.string.adj_temperature, -1f, 1f),
    TINT(R.string.adj_tint, -1f, 1f),
    SHARPNESS(R.string.adj_sharpness, 0f, 1f),
    VIGNETTE(R.string.adj_vignette, 0f, 1f)
}

@Composable
fun AdjustAndFiltersPanel(
    tone: ToneAdjustments,
    userPresets: List<PresetEntity>,
    startOnFilters: Boolean,
    onUpdateTone: (Boolean, (ToneAdjustments) -> ToneAdjustments) -> Unit,
    onResetTone: () -> Unit,
    onSavePreset: (String) -> Unit,
    onApplyUserPreset: (PresetEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var subTab by remember(startOnFilters) { mutableIntStateOf(if (startOnFilters) 1 else 0) }
    var selectedSlider by remember { mutableStateOf(ToneSliderKey.EXPOSURE) }
    var showSavePresetDialog by remember { mutableStateOf(false) }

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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = subTab == 0,
                    onClick = { subTab = 0 },
                    label = { Text(stringResource(R.string.tool_adjust)) }
                )
                FilterChip(
                    selected = subTab == 1,
                    onClick = { subTab = 1 },
                    label = { Text(stringResource(R.string.tool_filters)) }
                )
            }
            Row {
                TextButton(onClick = { showSavePresetDialog = true }) {
                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.action_save))
                }
                TextButton(onClick = onResetTone) {
                    Text(stringResource(R.string.action_reset), color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        if (subTab == 0) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(ToneSliderKey.entries) { key ->
                    FilterChip(
                        selected = selectedSlider == key,
                        onClick = { selectedSlider = key },
                        label = { Text(stringResource(key.labelRes), style = MaterialTheme.typography.bodySmall) }
                    )
                }
            }
            val curVal = when (selectedSlider) {
                ToneSliderKey.EXPOSURE -> tone.exposure
                ToneSliderKey.CONTRAST -> tone.contrast
                ToneSliderKey.HIGHLIGHTS -> tone.highlights
                ToneSliderKey.SHADOWS -> tone.shadows
                ToneSliderKey.SATURATION -> tone.saturation
                ToneSliderKey.VIBRANCE -> tone.vibrance
                ToneSliderKey.TEMPERATURE -> tone.temperature
                ToneSliderKey.TINT -> tone.tint
                ToneSliderKey.SHARPNESS -> tone.sharpness
                ToneSliderKey.VIGNETTE -> tone.vignette
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = String.format(Locale.US, "%.2f", curVal),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Slider(
                    value = curVal,
                    onValueChange = { v ->
                        onUpdateTone(false) { cur ->
                            when (selectedSlider) {
                                ToneSliderKey.EXPOSURE -> cur.copy(exposure = v)
                                ToneSliderKey.CONTRAST -> cur.copy(contrast = v)
                                ToneSliderKey.HIGHLIGHTS -> cur.copy(highlights = v)
                                ToneSliderKey.SHADOWS -> cur.copy(shadows = v)
                                ToneSliderKey.SATURATION -> cur.copy(saturation = v)
                                ToneSliderKey.VIBRANCE -> cur.copy(vibrance = v)
                                ToneSliderKey.TEMPERATURE -> cur.copy(temperature = v)
                                ToneSliderKey.TINT -> cur.copy(tint = v)
                                ToneSliderKey.SHARPNESS -> cur.copy(sharpness = v)
                                ToneSliderKey.VIGNETTE -> cur.copy(vignette = v)
                            }
                        }
                    },
                    valueRange = selectedSlider.min..selectedSlider.max,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(FilterPreset.entries) { preset ->
                    val isSelected = tone.activeFilter == preset
                    Card(
                        onClick = { onUpdateTone(true) { it.copy(activeFilter = preset) } },
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier.width(122.dp)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = filterLabel(preset),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            if (tone.activeFilter != FilterPreset.NONE) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${stringResource(R.string.label_intensity)} ${(tone.filterIntensity * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = tone.filterIntensity,
                        onValueChange = { v -> onUpdateTone(false) { it.copy(filterIntensity = v) } },
                        valueRange = 0f..1f,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            if (userPresets.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(userPresets, key = { it.presetId }) { preset ->
                        FilterChip(
                            selected = false,
                            onClick = { onApplyUserPreset(preset) },
                            label = { Text(preset.name, style = MaterialTheme.typography.bodySmall) }
                        )
                    }
                }
            }
        }
    }

    if (showSavePresetDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.save_preset_title), color = MaterialTheme.colorScheme.onSurface) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.preset_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSavePresetDialog = false
                        onSavePreset(name)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun filterLabel(preset: FilterPreset): String = when (preset) {
    FilterPreset.NONE -> stringResource(R.string.filter_none)
    FilterPreset.CINEMATIC_TEAL_ORANGE -> "Teal & Orange"
    FilterPreset.MONOCHROME_NOIR -> "Noir B&W"
    FilterPreset.KODAK_WARM -> "Kodak Warm"
    FilterPreset.FUJI_VELVET -> "Fuji Velvet"
    FilterPreset.CYBER_NEON -> "Cyber Neon"
    FilterPreset.MATTE_EDITORIAL -> "Matte Edit"
    FilterPreset.BLEACH_BYPASS -> "Bleach Bypass"
}

@Composable
fun CropTransformPanel(
    selectedRatio: AspectRatioOption,
    onRotate90: () -> Unit,
    onFlipH: () -> Unit,
    onFlipV: () -> Unit,
    onSelectRatio: (AspectRatioOption) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onRotate90,
                modifier = Modifier.weight(1f).height(46.dp).testTag("rotate_90_button")
            ) {
                Icon(Icons.Default.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("90°")
            }
            OutlinedButton(
                onClick = onFlipH,
                modifier = Modifier.weight(1f).height(46.dp).testTag("flip_h_button")
            ) {
                Icon(Icons.Default.Flip, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.transform_flip_h))
            }
            OutlinedButton(
                onClick = onFlipV,
                modifier = Modifier.weight(1f).height(46.dp).testTag("flip_v_button")
            ) {
                Text(stringResource(R.string.transform_flip_v))
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(AspectRatioOption.entries) { ratio ->
                FilterChip(
                    selected = selectedRatio == ratio,
                    onClick = { onSelectRatio(ratio) },
                    label = {
                        Text(
                            text = when (ratio) {
                                AspectRatioOption.FREE -> stringResource(R.string.ratio_free)
                                AspectRatioOption.SQUARE -> "1:1"
                                AspectRatioOption.PORTRAIT_4_5 -> "4:5"
                                AspectRatioOption.PORTRAIT_3_4 -> "3:4"
                                AspectRatioOption.LANDSCAPE_16_9 -> "16:9"
                            }
                        )
                    }
                )
            }
        }
    }
}
