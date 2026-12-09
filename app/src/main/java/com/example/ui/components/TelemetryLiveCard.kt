package com.example.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.ai.HudPreset
import com.example.engine.ai.HudVisibility
import com.example.engine.ai.TelemetryMonitor
import java.util.Locale

/**
 * Customizable telemetry HUD.
 * Visibility modes: ALWAYS (whole edit session), GENERATION_ONLY (only
 * while on-device diffusion runs), OFF. Content follows the persisted
 * preset/toggles from Settings.
 */
@Composable
fun TelemetryLiveCard(modifier: Modifier = Modifier) {
    val live by TelemetryMonitor.liveGeneration.collectAsState()
    val snapshot by TelemetryMonitor.snapshot.collectAsState()
    val config by TelemetryMonitor.hudConfig.collectAsState()
    if (config.preset == HudPreset.OFF || config.visibility == HudVisibility.OFF) return
    if (config.visibility == HudVisibility.GENERATION_ONLY && !live.active) return

    val progress = if (live.totalSteps > 0) live.step.toFloat() / live.totalSteps else 0f
    val topParts = mutableListOf<String>()
    if (live.active && config.showSteps) {
        topParts.add(stringResource(R.string.telemetry_live_steps_format, live.step, live.totalSteps))
    }
    if (live.active && config.showSpeed) {
        topParts.add(
            stringResource(
                R.string.telemetry_live_speed_format,
                String.format(Locale.US, "%.2f", live.stepsPerSecond)
            )
        )
    }
    val resourceParts = mutableListOf<String>()
    if (config.showCpu) {
        resourceParts.add(
            stringResource(
                R.string.telemetry_live_cpu_format,
                String.format(Locale.US, "%.0f", snapshot.cpuPercent)
            )
        )
    }
    if (config.showRam) {
        val ramMb = if (live.active) live.peakRssMb else snapshot.rssMb
        resourceParts.add(
            stringResource(
                R.string.telemetry_live_ram_format,
                String.format(Locale.US, "%.0f", ramMb)
            )
        )
    }
    if (live.active && config.showElapsed) {
        resourceParts.add(
            stringResource(
                R.string.telemetry_live_elapsed_format,
                String.format(Locale.US, "%.1f", live.elapsedMs / 1000f)
            )
        )
    }
    if (config.showGpuThermal) {
        resourceParts.add(
            stringResource(R.string.telemetry_live_gpu_format, snapshot.gpuInfo, snapshot.thermalStatus)
        )
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = stringResource(R.string.telemetry_live_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (live.active && config.showProgress) {
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) })
            }
            if (topParts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = topParts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (resourceParts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = resourceParts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
