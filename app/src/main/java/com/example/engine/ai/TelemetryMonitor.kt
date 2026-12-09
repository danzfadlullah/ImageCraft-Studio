package com.example.engine.ai

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

data class TelemetrySnapshot(
    val cpuPercent: Float = 0f,
    val rssMb: Double = 0.0,
    val freeRamMb: Long = 0L,
    val totalRamMb: Long = 0L,
    val cores: Int = 0,
    val thermalStatus: Int = 0,
    val gpuInfo: String = ""
)

data class GenerationStats(
    val prompt: String,
    val steps: Int,
    val durationMs: Long,
    val stepsPerSecond: Float,
    val peakRssMb: Double
)

data class LiveGeneration(
    val active: Boolean = false,
    val step: Int = 0,
    val totalSteps: Int = 0,
    val stepsPerSecond: Float = 0f,
    val elapsedMs: Long = 0L,
    val peakRssMb: Double = 0.0
)

enum class HudPreset { FULL, COMPACT, MINIMAL, OFF, CUSTOM }

enum class HudPosition { TOP_START, TOP_END, BOTTOM_START, BOTTOM_END }

enum class HudVisibility { ALWAYS, GENERATION_ONLY, OFF }

/** Which telemetry the live HUD shows; persisted via PreferencesStore. */
data class TelemetryHudConfig(
    val preset: HudPreset = HudPreset.FULL,
    val position: HudPosition = HudPosition.BOTTOM_END,
    val visibility: HudVisibility = HudVisibility.GENERATION_ONLY,
    val showProgress: Boolean = true,
    val showSteps: Boolean = true,
    val showSpeed: Boolean = true,
    val showCpu: Boolean = true,
    val showRam: Boolean = true,
    val showGpuThermal: Boolean = true,
    val showElapsed: Boolean = true
) {
    companion object {
        fun forPreset(
            preset: HudPreset,
            position: HudPosition = HudPosition.BOTTOM_END,
            visibility: HudVisibility = HudVisibility.GENERATION_ONLY
        ): TelemetryHudConfig =
            when (preset) {
                HudPreset.FULL -> TelemetryHudConfig(preset = HudPreset.FULL, position = position, visibility = visibility)
                HudPreset.COMPACT -> TelemetryHudConfig(
                    preset = HudPreset.COMPACT, position = position, visibility = visibility,
                    showCpu = false, showRam = false, showGpuThermal = false, showElapsed = false
                )
                HudPreset.MINIMAL -> TelemetryHudConfig(
                    preset = HudPreset.MINIMAL, position = position, visibility = visibility,
                    showProgress = false, showCpu = false, showRam = false,
                    showGpuThermal = false, showElapsed = false
                )
                HudPreset.OFF -> TelemetryHudConfig(
                    preset = HudPreset.OFF, position = position, visibility = visibility,
                    showProgress = false, showSteps = false, showSpeed = false, showCpu = false,
                    showRam = false, showGpuThermal = false, showElapsed = false
                )
                HudPreset.CUSTOM -> TelemetryHudConfig(preset = HudPreset.CUSTOM, position = position, visibility = visibility)
            }
    }
}

/**
 * Live device/process telemetry so it is visible whether on-device
 * diffusion is really running: CPU %, process RSS, free RAM, thermal
 * status, GPU/Vulkan info, plus stats from the last generation
 * (steps/sec and peak RSS sampled while it ran).
 */
object TelemetryMonitor {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _snapshot = MutableStateFlow(TelemetrySnapshot())
    val snapshot: StateFlow<TelemetrySnapshot> = _snapshot.asStateFlow()

    private val _lastGeneration = MutableStateFlow<GenerationStats?>(null)
    val lastGeneration: StateFlow<GenerationStats?> = _lastGeneration.asStateFlow()

    private val _liveGeneration = MutableStateFlow(LiveGeneration())
    val liveGeneration: StateFlow<LiveGeneration> = _liveGeneration.asStateFlow()

    private val _hudConfig = MutableStateFlow(TelemetryHudConfig())
    val hudConfig: StateFlow<TelemetryHudConfig> = _hudConfig.asStateFlow()

    fun setHudConfig(config: TelemetryHudConfig) {
        _hudConfig.value = config
    }

    @Volatile
    private var runningPrompt: String? = null

    @Volatile
    private var runningStartedMs: Long = 0L

    @Volatile
    private var runningSteps: Int = 0

    @Volatile
    private var runningTotalSteps: Int = 0

    @Volatile
    private var runningPeakRssMb: Double = 0.0

    @Volatile
    private var started = false

    @Synchronized
    fun start(context: Context) {
        if (started) return
        started = true
        val appContext = context.applicationContext
        val activityManager =
            appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val deviceConfig = activityManager?.deviceConfigurationInfo
        val gpuInfo = buildString {
            val glVersion = deviceConfig?.glEsVersion ?: "unknown"
            append("OpenGL ES $glVersion")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val hasVulkan = appContext.packageManager
                    .hasSystemFeature("android.hardware.vulkan.version")
                append(if (hasVulkan) " · Vulkan" else " · no Vulkan")
            }
        }
        val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val cores = Runtime.getRuntime().availableProcessors()

        scope.launch {
            var previousTimes = readCpuTimes()
            var previousWallMs = System.currentTimeMillis()
            while (true) {
                delay(2000)
                val times = readCpuTimes()
                val nowMs = System.currentTimeMillis()
                val elapsedSec = ((nowMs - previousWallMs) / 1000f).coerceAtLeast(0.001f)
                val cpuTicksDelta = (times.first + times.second) - (previousTimes.first + previousTimes.second)
                val cpuPercent = (cpuTicksDelta / 100f / elapsedSec / cores.coerceAtLeast(1) * 100f)
                previousTimes = times
                previousWallMs = nowMs

                val memoryInfo = ActivityManager.MemoryInfo()
                activityManager?.getMemoryInfo(memoryInfo)
                val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    powerManager?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
                } else {
                    PowerManager.THERMAL_STATUS_NONE
                }
                val rssMb = readRssMb()
                if (runningPrompt != null && rssMb > runningPeakRssMb) {
                    runningPeakRssMb = rssMb
                }
                _snapshot.value = TelemetrySnapshot(
                    cpuPercent = cpuPercent.coerceIn(0f, 100f),
                    rssMb = rssMb,
                    freeRamMb = memoryInfo.availMem / (1024 * 1024),
                    totalRamMb = memoryInfo.totalMem / (1024 * 1024),
                    cores = cores,
                    thermalStatus = thermal,
                    gpuInfo = gpuInfo
                )
            }
        }
        AppLogger.i("Telemetry", "monitor started (cores=$cores, gpu=$gpuInfo)")
    }

    fun onGenerationStarted(prompt: String, totalSteps: Int = 20) {
        runningPrompt = prompt
        runningStartedMs = System.currentTimeMillis()
        runningSteps = 0
        runningTotalSteps = totalSteps
        runningPeakRssMb = readRssMb()
        _liveGeneration.value = LiveGeneration(
            active = true,
            step = 0,
            totalSteps = totalSteps,
            stepsPerSecond = 0f,
            elapsedMs = 0L,
            peakRssMb = runningPeakRssMb
        )
    }

    fun onGenerationStep(step: Int) {
        runningSteps = step
        val rss = readRssMb()
        if (rss > runningPeakRssMb) runningPeakRssMb = rss
        val elapsedMs = (System.currentTimeMillis() - runningStartedMs).coerceAtLeast(1L)
        _liveGeneration.value = LiveGeneration(
            active = true,
            step = step,
            totalSteps = runningTotalSteps,
            stepsPerSecond = step / (elapsedMs / 1000f),
            elapsedMs = elapsedMs,
            peakRssMb = runningPeakRssMb
        )
    }

    fun onGenerationFinished() {
        val prompt = runningPrompt ?: return
        val durationMs = (System.currentTimeMillis() - runningStartedMs).coerceAtLeast(1L)
        val steps = runningSteps
        val stepsPerSecond = steps / (durationMs / 1000f)
        _lastGeneration.value = GenerationStats(
            prompt = prompt.take(60),
            steps = steps,
            durationMs = durationMs,
            stepsPerSecond = stepsPerSecond,
            peakRssMb = runningPeakRssMb
        )
        AppLogger.i(
            "Telemetry",
            "generation done: $steps steps in ${durationMs}ms (${"%.2f".format(stepsPerSecond)} steps/s, peak RSS ${"%.0f".format(runningPeakRssMb)} MB)"
        )
        runningPrompt = null
        _liveGeneration.value = LiveGeneration(
            active = false,
            step = steps,
            totalSteps = runningTotalSteps,
            stepsPerSecond = stepsPerSecond,
            elapsedMs = durationMs,
            peakRssMb = runningPeakRssMb
        )
    }

    private fun readRssMb(): Double {
        return runCatching {
            val status = File("/proc/self/status").readLines()
            val line = status.firstOrNull { it.startsWith("VmRSS:") } ?: return 0.0
            val kb = line.substringAfter(":").trim().split(" ").firstOrNull()?.toDoubleOrNull() ?: 0.0
            kb / 1024.0
        }.getOrDefault(0.0)
    }

    private fun readCpuTimes(): Pair<Long, Long> {
        return runCatching {
            val stat = File("/proc/self/stat").readText()
            val afterComm = stat.substringAfterLast(") ").split(" ")
            // fields after comm: state is field3 overall; utime=14, stime=15 -> indices 11,12 here
            val utime = afterComm.getOrNull(11)?.toLongOrNull() ?: 0L
            val stime = afterComm.getOrNull(12)?.toLongOrNull() ?: 0L
            utime to stime
        }.getOrDefault(0L to 0L)
    }
}
