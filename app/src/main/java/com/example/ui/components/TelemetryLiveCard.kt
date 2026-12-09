package com.example.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import com.example.engine.ai.TelemetryMonitor
import java.util.Locale

/**
 * Live telemetry while on-device diffusion runs: step progress,
 * steps/sec, process CPU and peak RSS. Rendered only during generation.
 */
@Composable
fun TelemetryLiveCard(modifier: Modifier = Modifier) {
    val live by TelemetryMonitor.liveGeneration.collectAsState()
    val snapshot by TelemetryMonitor.snapshot.collectAsState()
    if (!live.active) return

    val progress = if (live.totalSteps > 0) live.step.toFloat() / live.totalSteps else 0f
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
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) })
            Spacer(modifier = Modifier.height(6.dp))
            Row {
                Text(
                    text = stringResource(
                        R.string.telemetry_live_format,
                        live.step,
                        live.totalSteps,
                        String.format(Locale.US, "%.1f", live.stepsPerSecond)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(
                        R.string.telemetry_live_resources_format,
                        String.format(Locale.US, "%.0f", snapshot.cpuPercent),
                        String.format(Locale.US, "%.0f", live.peakRssMb)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
