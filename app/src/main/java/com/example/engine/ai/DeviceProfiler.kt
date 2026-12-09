package com.example.engine.ai

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.example.model.CompatibilityRating
import com.example.model.DeviceCapabilityProfile
import com.example.model.DeviceTier
import com.example.model.ModelFormat
import com.example.model.RecommendedModelSpec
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
     * Curated Hugging Face repositories tailored to mobile RAM/ABI tiers,
     * sorted so the best fit for the current device appears first.
     */
    fun curatedRecommendations(profile: DeviceCapabilityProfile): List<RecommendedModelSpec> {
        val catalog = listOf(
            RecommendedModelSpec(
                id = "litert-gemma3-270m",
                displayName = "Gemma 3 270M IT (LiteRT-LM)",
                repoId = "litert-community/gemma-3-270m-it",
                fileName = "gemma3-270m-it-q8.litertlm",
                family = "Gemma 3",
                parameterCount = "270M",
                quantization = "INT8",
                format = ModelFormat.LITERTLM,
                sizeMb = 310L,
                minRamGb = 2.0,
                gatedRepo = false,
                summaryKey = "ultra_light_gemma"
            ),
            RecommendedModelSpec(
                id = "litert-qwen25-05b",
                displayName = "Qwen 2.5 0.5B Instruct (LiteRT-LM)",
                repoId = "litert-community/Qwen2.5-0.5B-Instruct",
                fileName = "Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
                family = "Qwen 2.5",
                parameterCount = "0.5B",
                quantization = "INT8",
                format = ModelFormat.MEDIAPIPE_TASK,
                sizeMb = 540L,
                minRamGb = 3.0,
                gatedRepo = false,
                summaryKey = "fast_qwen_mobile"
            ),
            RecommendedModelSpec(
                id = "litert-gemma3-1b",
                displayName = "Gemma 3 1B IT (LiteRT-LM)",
                repoId = "litert-community/Gemma3-1B-IT",
                fileName = "Gemma3-1B-IT_multi-prefill-seq_q4_ekv2048.litertlm",
                family = "Gemma 3",
                parameterCount = "1B",
                quantization = "INT4",
                format = ModelFormat.LITERTLM,
                sizeMb = 680L,
                minRamGb = 4.0,
                gatedRepo = true,
                summaryKey = "balanced_gemma_studio"
            ),
            RecommendedModelSpec(
                id = "litert-qwen25-15b",
                displayName = "Qwen 2.5 1.5B Instruct (LiteRT-LM)",
                repoId = "litert-community/Qwen2.5-1.5B-Instruct",
                fileName = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
                family = "Qwen 2.5",
                parameterCount = "1.5B",
                quantization = "INT8",
                format = ModelFormat.MEDIAPIPE_TASK,
                sizeMb = 1580L,
                minRamGb = 6.0,
                gatedRepo = false,
                summaryKey = "pro_qwen_multilingual"
            ),
            RecommendedModelSpec(
                id = "gguf-smolvlm2-500m",
                displayName = "SmolLM2 360M Instruct (GGUF)",
                repoId = "HuggingFaceTB/SmolLM2-360M-Instruct-GGUF",
                fileName = "smollm2-360m-instruct-q8_0.gguf",
                family = "SmolLM2",
                parameterCount = "360M",
                quantization = "Q8_0",
                format = ModelFormat.GGUF,
                sizeMb = 385L,
                minRamGb = 2.5,
                gatedRepo = false,
                summaryKey = "compact_gguf"
            ),
            RecommendedModelSpec(
                id = "gguf-qwen3-17b",
                displayName = "Qwen 3 1.7B Instruct (GGUF)",
                repoId = "Qwen/Qwen3-1.7B-GGUF",
                fileName = "Qwen3-1.7B-Q4_K_M.gguf",
                family = "Qwen 3",
                parameterCount = "1.7B",
                quantization = "Q4_K_M",
                format = ModelFormat.GGUF,
                sizeMb = 1180L,
                minRamGb = 6.0,
                gatedRepo = false,
                summaryKey = "flagship_qwen3"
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
