package com.example.ui.components

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.engine.ai.AppLogger
import com.example.engine.ai.HudPosition
import com.example.engine.ai.HudPreset
import com.example.engine.ai.HudVisibility
import com.example.engine.ai.GenerationBackend
import com.example.engine.ai.GenerationConfig
import com.example.engine.ai.GenerationPreset
import com.example.engine.ai.TelemetryMonitor
import com.example.engine.update.UPDATE_CHECK_FAILED
import com.example.engine.update.UPDATE_UP_TO_DATE
import com.example.model.CloudGeminiPath
import com.example.model.GoogleAccountSession
import com.example.model.StudioThemeStyle
import com.example.model.ThemeBrightnessMode
import com.example.ui.screens.findActivity
import com.example.ui.theme.LocalStudioUiConfig

@Composable
fun StudioSettingsDialog(
    selectedLanguageTag: String,
    themeStyle: StudioThemeStyle,
    brightnessMode: ThemeBrightnessMode,
    googleSession: GoogleAccountSession,
    personalApiKey: String,
    onChangeLanguage: (String) -> Unit,
    onChangeThemeStyle: (StudioThemeStyle) -> Unit,
    onChangeBrightnessMode: (ThemeBrightnessMode) -> Unit,
    onSignInGoogle: (Activity) -> Unit,
    onSignOutGoogle: () -> Unit,
    onSavePersonalKey: (String) -> Unit,
    onSelectCloudPath: (CloudGeminiPath) -> Unit,
    onReplayWizard: () -> Unit,
    onHudPresetChange: (HudPreset) -> Unit,
    onHudMetricToggle: (String, Boolean) -> Unit,
    onHudPositionChange: (HudPosition) -> Unit,
    onHudVisibilityChange: (HudVisibility) -> Unit,
    generationConfig: GenerationConfig,
    onGenerationConfigChange: (GenerationConfig) -> Unit,
    onGenerationPresetChange: (GenerationPreset) -> Unit,
    updateCheckMessage: String?,
    onCheckForUpdates: () -> Unit,
    onClearUpdateMessage: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val uiConfig = LocalStudioUiConfig.current
    var apiKeyDraft by remember(personalApiKey) { mutableStateOf(personalApiKey) }

    val langOptions = remember {
        listOf(
            "" to R.string.lang_system_default,
            "in" to R.string.lang_indonesian,
            "en" to R.string.lang_english,
            "zh-CN" to R.string.lang_chinese,
            "ja" to R.string.lang_japanese,
            "ru" to R.string.lang_russian,
            "es" to R.string.lang_spanish
        )
    }

    Dialog(
        onDismissRequest = {
            onClearUpdateMessage()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.studio_settings_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(
                        onClick = {
                            onClearUpdateMessage()
                            onDismiss()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.action_close)
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                // Theme Style
                item {
                    Text(
                        text = stringResource(R.string.theme_style_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val styles = listOf(
                        StudioThemeStyle.DARKROOM_STUDIO to R.string.theme_darkroom,
                        StudioThemeStyle.MATERIAL_DESIGN_3 to R.string.theme_material3,
                        StudioThemeStyle.MINIMALIST_MONO to R.string.theme_minimalist,
                        StudioThemeStyle.CLASSIC_WARM to R.string.theme_classic_warm
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        styles.chunked(2).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                rowItems.forEach { (style, labelRes) ->
                                    FilterChip(
                                        selected = themeStyle == style,
                                        onClick = { onChangeThemeStyle(style) },
                                        label = {
                                            Text(
                                                text = stringResource(labelRes),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("settings_theme_${style.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }
                }

                // Brightness Mode
                item {
                    Text(
                        text = stringResource(R.string.brightness_mode_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            ThemeBrightnessMode.SYSTEM to R.string.mode_system,
                            ThemeBrightnessMode.DARK to R.string.mode_dark,
                            ThemeBrightnessMode.LIGHT to R.string.mode_light
                        ).forEach { (mode, res) ->
                            FilterChip(
                                selected = brightnessMode == mode,
                                onClick = { onChangeBrightnessMode(mode) },
                                label = { Text(stringResource(res), maxLines = 1) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_brightness_${mode.name.lowercase()}")
                            )
                        }
                    }
                }

                item { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }

                // Language
                item {
                    Text(
                        text = stringResource(R.string.language_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        langOptions.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                pair.forEach { (tag, res) ->
                                    FilterChip(
                                        selected = selectedLanguageTag == tag,
                                        onClick = { onChangeLanguage(tag) },
                                        label = { Text(stringResource(res), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }

                item { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }

                // Google Account & Personal Gemini API Key
                item {
                    Text(
                        text = stringResource(R.string.google_cloud_section_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!googleSession.isSignedIn) {
                                Button(
                                    onClick = { context.findActivity()?.let(onSignInGoogle) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("settings_google_signin_button")
                                ) {
                                    Icon(Icons.Default.AccountCircle, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.action_sign_in_google))
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = uiConfig.successColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = googleSession.email.ifBlank { googleSession.displayName },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    TextButton(onClick = onSignOutGoogle) {
                                        Text(stringResource(R.string.action_sign_out))
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(
                                        selected = googleSession.selectedPath == CloudGeminiPath.FIREBASE_AI_LOGIC,
                                        onClick = { onSelectCloudPath(CloudGeminiPath.FIREBASE_AI_LOGIC) },
                                        label = { Text(stringResource(R.string.cloud_path_firebase), maxLines = 1) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    FilterChip(
                                        selected = googleSession.selectedPath == CloudGeminiPath.PERSONAL_API_KEY,
                                        onClick = { onSelectCloudPath(CloudGeminiPath.PERSONAL_API_KEY) },
                                        label = { Text(stringResource(R.string.cloud_path_personal_key), maxLines = 1) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                OutlinedTextField(
                                    value = apiKeyDraft,
                                    onValueChange = { apiKeyDraft = it },
                                    label = { Text(stringResource(R.string.personal_gemini_key_label)) },
                                    leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedButton(
                                    onClick = { onSavePersonalKey(apiKeyDraft) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(stringResource(R.string.action_save_personal_key))
                                }
                            }
                        }
                    }
                }

                // App Updates
                item {
                    Text(
                        text = stringResource(R.string.updater_section_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = onCheckForUpdates,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_check_updates_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.updater_check_button))
                    }
                    when (updateCheckMessage) {
                        UPDATE_UP_TO_DATE -> {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.updater_up_to_date_format, BuildConfig.VERSION_NAME),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        UPDATE_CHECK_FAILED -> {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.updater_check_failed),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                item { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }

                // Image generation optimization
                item {
                    GenerationSettingsPanel(
                        config = generationConfig,
                        onConfigChange = onGenerationConfigChange,
                        onPresetChange = onGenerationPresetChange
                    )
                }

                item { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }

                // Live device telemetry + last generation stats
                item {
                    TelemetrySummaryPanel(
                        onPresetChange = onHudPresetChange,
                        onMetricToggle = onHudMetricToggle,
                        onPositionChange = onHudPositionChange,
                        onVisibilityChange = onHudVisibilityChange
                    )
                }

                item { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }

                // Developer logs (embedded SD server, auth, updates)
                item {
                    AppLogPanel()
                }

                item {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onReplayWizard()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("replay_wizard_button")
                    ) {
                        Icon(Icons.Default.Replay, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.action_replay_wizard))
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun AppLogPanel() {
    val lines by AppLogger.lines.collectAsState()
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.section_developer_logs),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            TextButton(onClick = { AppLogger.clear() }) {
                Text(stringResource(R.string.logs_clear))
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .padding(10.dp)
                    .testTag("settings_log_panel")
            ) {
                if (lines.isEmpty()) {
                    Text(
                        text = stringResource(R.string.logs_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        itemsIndexed(lines.asReversed(), key = { index, _ -> index }) { _, line ->
                            Text(
                                text = "${AppLogger.formatTime(line.timeMillis)} ${line.level}/${line.tag}: ${line.message}",
                                style = MaterialTheme.typography.labelSmall,
                                color = when (line.level) {
                                    "E" -> MaterialTheme.colorScheme.error
                                    "W" -> MaterialTheme.colorScheme.secondary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetrySummaryPanel(
    onPresetChange: (HudPreset) -> Unit,
    onMetricToggle: (String, Boolean) -> Unit,
    onPositionChange: (HudPosition) -> Unit,
    onVisibilityChange: (HudVisibility) -> Unit
) {
    val snapshot by TelemetryMonitor.snapshot.collectAsState()
    val lastGeneration by TelemetryMonitor.lastGeneration.collectAsState()
    val hudConfig by TelemetryMonitor.hudConfig.collectAsState()
    Column {
        Text(
            text = stringResource(R.string.section_telemetry),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(
                        R.string.telemetry_cpu_format,
                        String.format(java.util.Locale.US, "%.0f", snapshot.cpuPercent),
                        snapshot.cores
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(
                        R.string.telemetry_ram_format,
                        String.format(java.util.Locale.US, "%.0f", snapshot.rssMb),
                        String.format(java.util.Locale.US, "%.1f", snapshot.freeRamMb / 1024.0),
                        String.format(java.util.Locale.US, "%.1f", snapshot.totalRamMb / 1024.0)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.telemetry_gpu_format, snapshot.gpuInfo),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.telemetry_thermal_format, snapshot.thermalStatus),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val last = lastGeneration
                if (last == null) {
                    Text(
                        text = stringResource(R.string.telemetry_no_gen),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = stringResource(
                            R.string.telemetry_last_gen_format,
                            String.format(java.util.Locale.US, "%.2f", last.stepsPerSecond),
                            last.steps,
                            String.format(java.util.Locale.US, "%.1f", last.durationMs / 1000f),
                            String.format(java.util.Locale.US, "%.0f", last.peakRssMb)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.hud_preset_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        HudPreset.FULL to R.string.hud_preset_full,
                        HudPreset.COMPACT to R.string.hud_preset_compact,
                        HudPreset.MINIMAL to R.string.hud_preset_minimal,
                        HudPreset.OFF to R.string.hud_preset_off
                    ).forEach { (preset, labelRes) ->
                        FilterChip(
                            selected = hudConfig.preset == preset,
                            onClick = { onPresetChange(preset) },
                            label = { Text(stringResource(labelRes), maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.hud_visibility_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        HudVisibility.ALWAYS to R.string.hud_visibility_always,
                        HudVisibility.GENERATION_ONLY to R.string.hud_visibility_generation,
                        HudVisibility.OFF to R.string.hud_visibility_off
                    ).forEach { (visibility, labelRes) ->
                        FilterChip(
                            selected = hudConfig.visibility == visibility,
                            onClick = { onVisibilityChange(visibility) },
                            label = { Text(stringResource(labelRes), maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                HudMetricRow("progress", stringResource(R.string.hud_show_progress), hudConfig.showProgress, onMetricToggle)
                HudMetricRow("steps", stringResource(R.string.hud_show_steps), hudConfig.showSteps, onMetricToggle)
                HudMetricRow("speed", stringResource(R.string.hud_show_speed), hudConfig.showSpeed, onMetricToggle)
                HudMetricRow("cpu", stringResource(R.string.hud_show_cpu), hudConfig.showCpu, onMetricToggle)
                HudMetricRow("ram", stringResource(R.string.hud_show_ram), hudConfig.showRam, onMetricToggle)
                HudMetricRow("gpuThermal", stringResource(R.string.hud_show_gpu_thermal), hudConfig.showGpuThermal, onMetricToggle)
                HudMetricRow("elapsed", stringResource(R.string.hud_show_elapsed), hudConfig.showElapsed, onMetricToggle)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.hud_position_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        HudPosition.TOP_START to R.string.hud_pos_tl,
                        HudPosition.TOP_END to R.string.hud_pos_tr,
                        HudPosition.BOTTOM_START to R.string.hud_pos_bl,
                        HudPosition.BOTTOM_END to R.string.hud_pos_br
                    ).chunked(2).forEach { rowItems ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            rowItems.forEach { (position, labelRes) ->
                                FilterChip(
                                    selected = hudConfig.position == position,
                                    onClick = { onPositionChange(position) },
                                    label = { Text(stringResource(labelRes), maxLines = 1) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HudMetricRow(
    metric: String,
    label: String,
    checked: Boolean,
    onToggle: (String, Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Switch(
            checked = checked,
            onCheckedChange = { onToggle(metric, it) },
            modifier = Modifier.testTag("hud_toggle_$metric")
        )
    }
}

@Composable
private fun GenerationSettingsPanel(
    config: GenerationConfig,
    onConfigChange: (GenerationConfig) -> Unit,
    onPresetChange: (GenerationPreset) -> Unit
) {
    var stepsDraft by remember(config.steps) { mutableFloatStateOf(config.steps.toFloat()) }
    var guidanceDraft by remember(config.guidanceScale) { mutableFloatStateOf(config.guidanceScale) }
    Column {
        Text(
            text = stringResource(R.string.gen_section_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Presets for non-technical users; manual changes switch to Custom.
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        GenerationPreset.FAST to R.string.gen_preset_fast,
                        GenerationPreset.BALANCED to R.string.gen_preset_balanced,
                        GenerationPreset.QUALITY to R.string.gen_preset_quality
                    ).forEach { (preset, labelRes) ->
                        FilterChip(
                            selected = config.preset == preset,
                            onClick = { onPresetChange(preset) },
                            label = { Text(stringResource(labelRes), maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (config.preset == GenerationPreset.CUSTOM) {
                    Text(
                        text = stringResource(R.string.gen_preset_custom),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = stringResource(R.string.gen_backend_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        GenerationBackend.AUTO to R.string.gen_backend_auto,
                        GenerationBackend.GPU to R.string.gen_backend_gpu,
                        GenerationBackend.NPU to R.string.gen_backend_npu,
                        GenerationBackend.CPU to R.string.gen_backend_cpu
                    ).forEach { (backend, labelRes) ->
                        FilterChip(
                            selected = config.backend == backend,
                            onClick = { onConfigChange(config.copy(backend = backend)) },
                            label = { Text(stringResource(labelRes), maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.gen_threads_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0, 2, 4, 6, 8).forEach { threads ->
                        FilterChip(
                            selected = config.threads == threads,
                            onClick = { onConfigChange(config.copy(threads = threads)) },
                            label = {
                                Text(
                                    text = if (threads == 0) stringResource(R.string.gen_threads_auto) else threads.toString(),
                                    maxLines = 1
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.gen_steps_format, stepsDraft.toInt()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = stepsDraft,
                    onValueChange = { stepsDraft = it },
                    onValueChangeFinished = {
                        onConfigChange(config.copy(steps = stepsDraft.toInt().coerceIn(8, 30)))
                    },
                    valueRange = 8f..30f,
                    steps = 21,
                    modifier = Modifier.testTag("settings_gen_steps_slider")
                )
                Text(
                    text = stringResource(
                        R.string.gen_guidance_format,
                        String.format(java.util.Locale.US, "%.1f", guidanceDraft)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = guidanceDraft,
                    onValueChange = { guidanceDraft = it },
                    onValueChangeFinished = {
                        onConfigChange(config.copy(guidanceScale = guidanceDraft))
                    },
                    valueRange = 1f..15f,
                    steps = 27,
                    modifier = Modifier.testTag("settings_gen_guidance_slider")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.gen_fp16),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Switch(
                        checked = config.allowFp16,
                        onCheckedChange = { onConfigChange(config.copy(allowFp16 = it)) },
                        modifier = Modifier.testTag("settings_gen_fp16_toggle")
                    )
                }
                Text(
                    text = stringResource(R.string.gen_experimental_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.gen_experimental_fixed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Switch(
                        checked = config.experimentalFixedBatch,
                        onCheckedChange = { onConfigChange(config.copy(experimentalFixedBatch = it)) },
                        modifier = Modifier.testTag("settings_gen_experimental_toggle")
                    )
                }
                OutlinedButton(
                    onClick = { onPresetChange(GenerationPreset.BALANCED) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("settings_gen_reset_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.gen_reset_button))
                }
            }
        }
    }
}
