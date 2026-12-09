package com.example.engine.ai

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.example.model.CompatibilityRating
import com.example.model.DeviceCapabilityProfile
import com.example.model.DeviceTier
import com.example.model.ModelFormat
import kotlin.math.roundToInt

object DeviceProfiler {

    fun inspectDevice(context: Context): DeviceCapabilityProfile {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val totalRamGb = memInfo.totalMem.toDouble() / (1024.0 * 1024.0 * 1024.0)
        val availRamGb = memInfo.availMem.toDouble() / (1024.0 * 1024.0 * 1024.0)
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val primaryAbi = abis.firstOrNull() ?: "unknown"
        val vulkanSupported = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)
        } else {
            false
        }
        val glEsVersion = am.deviceConfigurationInfo.glEsVersion ?: "2.0"

        val tier = when {
            totalRamGb >= 7.5 -> DeviceTier.HIGH_PERFORMANCE
            totalRamGb >= 3.8 -> DeviceTier.BALANCED
            else -> DeviceTier.ENTRY
        }

        val maxModelMb = when (tier) {
            DeviceTier.HIGH_PERFORMANCE -> 2800L
            DeviceTier.BALANCED -> 1300L
            DeviceTier.ENTRY -> 650L
        }

        val is64Bit = abis.any { it.contains("64") }
        val isLowSpec = tier == DeviceTier.ENTRY || !is64Bit

        val label = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
        return DeviceCapabilityProfile(
            totalRamGb = (totalRamGb * 10.0).roundToInt() / 10.0,
            availableRamGb = (availRamGb * 10.0).roundToInt() / 10.0,
            cpuCores = cores,
            primaryAbi = primaryAbi,
            supportedAbis = abis,
            vulkanSupported = vulkanSupported,
            glEsVersion = glEsVersion,
            deviceLabel = label,
            tier = tier,
            maxRecommendedModelSizeMb = maxModelMb,
            isLowSpecForLocalLlm = isLowSpec
        )
    }

    fun rateCompatibility(
        profile: DeviceCapabilityProfile,
        sizeBytes: Long,
        minRamGb: Double? = null
    ): CompatibilityRating {
        val is64Bit = profile.supportedAbis.any { it.contains("64") }
        if (!is64Bit) return CompatibilityRating.UNSUPPORTED_ABI

        val sizeMb = sizeBytes / (1024L * 1024L)
        val estimatedRequiredRam = minRamGb ?: ((sizeMb / 1024.0) * 1.65 + 1.2)
        return when {
            estimatedRequiredRam <= profile.totalRamGb * 0.45 && sizeMb <= profile.maxRecommendedModelSizeMb ->
                CompatibilityRating.OPTIMAL
            estimatedRequiredRam <= profile.totalRamGb * 0.68 ->
                CompatibilityRating.RECOMMENDED
            else -> CompatibilityRating.HEAVY
        }
    }

    /**
     * Curated on-device text-to-image model sets (TFLite, dynamic shapes),
     * sorted by fit for the current device. Users can also pick any other
     * model freely through the Hugging Face browser tab.
     */
    fun curatedImageModels(profile: DeviceCapabilityProfile): List<com.example.model.ImageModelSpec> {
        val catalog = listOf(
            com.example.model.ImageModelSpec(
                id = "sd15-tflite-dynamic",
                displayName = "Stable Diffusion 1.5 (On-Device TFLite)",
                repoId = "freedomtw/stable_diffusion_tflite",
                files = listOf(
                    "sd_text_encoder_dynamic.tflite",
                    "sd_diffusion_model_dynamic.tflite",
                    "sd_decoder_dynamic.tflite"
                ),
                sizeMb = 1037L,
                minRamGb = 6.0,
                summary = "Full neural text-to-image running locally in the app. About 1 GB download; generation is slow on low-end phones."
            ),
            com.example.model.ImageModelSpec(
                id = "sd15-tflite-fixed-experimental",
                displayName = "Stable Diffusion 1.5 Fixed-Batch (Experimental)",
                repoId = "freedomtw/stable_diffusion_tflite",
                files = listOf(
                    "sd_text_encoder_fixed_batch.tflite",
                    "sd_diffusion_model_first_fixed_batch.tflite",
                    "sd_diffusion_model_second_fixed_batch.tflite",
                    "sd_decoder_fixed_batch.tflite"
                ),
                sizeMb = 4244L,
                minRamGb = 8.0,
                summary = "Experimental static-shape set (~4.2 GB) that can compile on GPU/NPU where dynamic models cannot. Enable the experimental flag in Settings after downloading."
            )
        )
        return catalog.sortedBy { spec ->
            val rating = rateCompatibility(profile, spec.sizeMb * 1024L * 1024L, spec.minRamGb)
            when (rating) {
                CompatibilityRating.OPTIMAL -> 0
                CompatibilityRating.RECOMMENDED -> 1
                CompatibilityRating.HEAVY -> 2
                CompatibilityRating.UNSUPPORTED_ABI -> 3
            }
        }
    }
}
