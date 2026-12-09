package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.engine.ai.GenerationBackend
import com.example.engine.ai.GenerationConfig
import com.example.engine.ai.GenerationPreset
import com.example.engine.ai.HudPosition
import com.example.engine.ai.HudPreset
import com.example.engine.ai.HudVisibility
import com.example.engine.ai.TelemetryHudConfig
import com.example.model.AiExecutionMode
import com.example.model.CloudGeminiPath
import com.example.model.StudioThemeStyle
import com.example.model.ThemeBrightnessMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.studioDataStore by preferencesDataStore(name = "imagecraft_prefs")

class PreferencesStore(private val context: Context) {
    private object Keys {
        val HF_ACCESS_TOKEN = stringPreferencesKey("hf_access_token")
        val SELECTED_LANGUAGE_TAG = stringPreferencesKey("selected_language_tag")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val THEME_STYLE = stringPreferencesKey("theme_style")
        val BRIGHTNESS_MODE = stringPreferencesKey("brightness_mode")
        val AI_EXECUTION_MODE = stringPreferencesKey("ai_execution_mode")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val HUD_PRESET = stringPreferencesKey("telemetry_hud_preset")
        val HUD_POSITION = stringPreferencesKey("telemetry_hud_position")
        val HUD_VISIBILITY = stringPreferencesKey("telemetry_hud_visibility")
        val HUD_SHOW_PROGRESS = booleanPreferencesKey("telemetry_hud_show_progress")
        val HUD_SHOW_STEPS = booleanPreferencesKey("telemetry_hud_show_steps")
        val HUD_SHOW_SPEED = booleanPreferencesKey("telemetry_hud_show_speed")
        val HUD_SHOW_CPU = booleanPreferencesKey("telemetry_hud_show_cpu")
        val HUD_SHOW_RAM = booleanPreferencesKey("telemetry_hud_show_ram")
        val HUD_SHOW_GPU_THERMAL = booleanPreferencesKey("telemetry_hud_show_gpu_thermal")
        val HUD_SHOW_ELAPSED = booleanPreferencesKey("telemetry_hud_show_elapsed")
        val GEN_PRESET = stringPreferencesKey("generation_preset")
        val GEN_BACKEND = stringPreferencesKey("generation_backend")
        val GEN_THREADS = intPreferencesKey("generation_threads")
        val GEN_STEPS = intPreferencesKey("generation_steps")
        val GEN_GUIDANCE = floatPreferencesKey("generation_guidance")
        val GEN_FP16 = booleanPreferencesKey("generation_allow_fp16")
        val GEN_EXPERIMENTAL_FIXED = booleanPreferencesKey("generation_experimental_fixed")
    }

    private fun personalGeminiKeyFor(uid: String) = stringPreferencesKey("gemini_api_key_$uid")
    private fun cloudPathFor(uid: String) = stringPreferencesKey("gemini_cloud_path_$uid")

    val hfAccessToken: Flow<String> = context.studioDataStore.data.map { prefs ->
        prefs[Keys.HF_ACCESS_TOKEN].orEmpty()
    }

    val selectedLanguageTag: Flow<String> = context.studioDataStore.data.map { prefs ->
        prefs[Keys.SELECTED_LANGUAGE_TAG].orEmpty()
    }

    val hasCompletedOnboarding: Flow<Boolean> = context.studioDataStore.data.map { prefs ->
        prefs[Keys.ONBOARDING_COMPLETED] ?: false
    }

    val themeStyle: Flow<StudioThemeStyle> = context.studioDataStore.data.map { prefs ->
        runCatching {
            StudioThemeStyle.valueOf(prefs[Keys.THEME_STYLE].orEmpty())
        }.getOrDefault(StudioThemeStyle.DARKROOM_STUDIO)
    }

    val brightnessMode: Flow<ThemeBrightnessMode> = context.studioDataStore.data.map { prefs ->
        runCatching {
            ThemeBrightnessMode.valueOf(prefs[Keys.BRIGHTNESS_MODE].orEmpty())
        }.getOrDefault(ThemeBrightnessMode.SYSTEM)
    }

    val generationConfig: Flow<GenerationConfig> = context.studioDataStore.data.map { prefs ->
        val preset = runCatching {
            GenerationPreset.valueOf(prefs[Keys.GEN_PRESET].orEmpty())
        }.getOrDefault(GenerationPreset.BALANCED)
        val backend = runCatching {
            GenerationBackend.valueOf(prefs[Keys.GEN_BACKEND].orEmpty())
        }.getOrDefault(GenerationBackend.AUTO)
        GenerationConfig(
            backend = backend,
            threads = prefs[Keys.GEN_THREADS] ?: 0,
            steps = (prefs[Keys.GEN_STEPS] ?: 16).coerceIn(4, 40),
            guidanceScale = (prefs[Keys.GEN_GUIDANCE] ?: 7.5f).coerceIn(1f, 20f),
            allowFp16 = prefs[Keys.GEN_FP16] ?: true,
            preset = preset,
            experimentalFixedBatch = prefs[Keys.GEN_EXPERIMENTAL_FIXED] ?: false
        )
    }

    suspend fun saveGenerationConfig(config: GenerationConfig) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.GEN_PRESET] = config.preset.name
            prefs[Keys.GEN_BACKEND] = config.backend.name
            prefs[Keys.GEN_THREADS] = config.threads
            prefs[Keys.GEN_STEPS] = config.steps
            prefs[Keys.GEN_GUIDANCE] = config.guidanceScale
            prefs[Keys.GEN_FP16] = config.allowFp16
            prefs[Keys.GEN_EXPERIMENTAL_FIXED] = config.experimentalFixedBatch
        }
    }

    val lastUpdateCheckMs: Flow<Long> = context.studioDataStore.data.map { prefs ->
        prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L
    }

    val hudConfig: Flow<TelemetryHudConfig> = context.studioDataStore.data.map { prefs ->
        val preset = runCatching {
            HudPreset.valueOf(prefs[Keys.HUD_PRESET].orEmpty())
        }.getOrDefault(HudPreset.FULL)
        val position = runCatching {
            HudPosition.valueOf(prefs[Keys.HUD_POSITION].orEmpty())
        }.getOrDefault(HudPosition.BOTTOM_END)
        val visibility = runCatching {
            HudVisibility.valueOf(prefs[Keys.HUD_VISIBILITY].orEmpty())
        }.getOrDefault(HudVisibility.GENERATION_ONLY)
        TelemetryHudConfig(
            preset = preset,
            position = position,
            visibility = visibility,
            showProgress = prefs[Keys.HUD_SHOW_PROGRESS] ?: true,
            showSteps = prefs[Keys.HUD_SHOW_STEPS] ?: true,
            showSpeed = prefs[Keys.HUD_SHOW_SPEED] ?: true,
            showCpu = prefs[Keys.HUD_SHOW_CPU] ?: true,
            showRam = prefs[Keys.HUD_SHOW_RAM] ?: true,
            showGpuThermal = prefs[Keys.HUD_SHOW_GPU_THERMAL] ?: true,
            showElapsed = prefs[Keys.HUD_SHOW_ELAPSED] ?: true
        )
    }

    suspend fun saveHudConfig(config: TelemetryHudConfig) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.HUD_PRESET] = config.preset.name
            prefs[Keys.HUD_POSITION] = config.position.name
            prefs[Keys.HUD_VISIBILITY] = config.visibility.name
            prefs[Keys.HUD_SHOW_PROGRESS] = config.showProgress
            prefs[Keys.HUD_SHOW_STEPS] = config.showSteps
            prefs[Keys.HUD_SHOW_SPEED] = config.showSpeed
            prefs[Keys.HUD_SHOW_CPU] = config.showCpu
            prefs[Keys.HUD_SHOW_RAM] = config.showRam
            prefs[Keys.HUD_SHOW_GPU_THERMAL] = config.showGpuThermal
            prefs[Keys.HUD_SHOW_ELAPSED] = config.showElapsed
        }
    }

    suspend fun saveLastUpdateCheckMs(valueMs: Long) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.LAST_UPDATE_CHECK_MS] = valueMs
        }
    }

    val aiExecutionMode: Flow<AiExecutionMode> = context.studioDataStore.data.map { prefs ->
        runCatching {
            AiExecutionMode.valueOf(prefs[Keys.AI_EXECUTION_MODE].orEmpty())
        }.getOrDefault(AiExecutionMode.ON_DEVICE)
    }

    fun observePersonalGeminiKey(uid: String): Flow<String> = context.studioDataStore.data.map { prefs ->
        if (uid.isBlank()) "" else prefs[personalGeminiKeyFor(uid)].orEmpty()
    }

    fun observeCloudGeminiPath(uid: String): Flow<CloudGeminiPath> = context.studioDataStore.data.map { prefs ->
        if (uid.isBlank()) {
            CloudGeminiPath.FIREBASE_AI_LOGIC
        } else {
            runCatching {
                CloudGeminiPath.valueOf(prefs[cloudPathFor(uid)].orEmpty())
            }.getOrDefault(CloudGeminiPath.FIREBASE_AI_LOGIC)
        }
    }

    suspend fun saveHfAccessToken(token: String) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.HF_ACCESS_TOKEN] = token.trim()
        }
    }

    suspend fun saveSelectedLanguageTag(tag: String) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.SELECTED_LANGUAGE_TAG] = tag
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_COMPLETED] = completed
        }
    }

    suspend fun saveThemeStyle(style: StudioThemeStyle) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.THEME_STYLE] = style.name
        }
    }

    suspend fun saveBrightnessMode(mode: ThemeBrightnessMode) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.BRIGHTNESS_MODE] = mode.name
        }
    }

    suspend fun saveAiExecutionMode(mode: AiExecutionMode) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.AI_EXECUTION_MODE] = mode.name
        }
    }

    suspend fun savePersonalGeminiKey(uid: String, apiKey: String) {
        if (uid.isBlank()) return
        context.studioDataStore.edit { prefs ->
            val trimmed = apiKey.trim()
            if (trimmed.isEmpty()) {
                prefs.remove(personalGeminiKeyFor(uid))
                prefs[cloudPathFor(uid)] = CloudGeminiPath.FIREBASE_AI_LOGIC.name
            } else {
                prefs[personalGeminiKeyFor(uid)] = trimmed
                prefs[cloudPathFor(uid)] = CloudGeminiPath.PERSONAL_API_KEY.name
            }
        }
    }

    suspend fun saveCloudGeminiPath(uid: String, path: CloudGeminiPath) {
        if (uid.isBlank()) return
        context.studioDataStore.edit { prefs ->
            prefs[cloudPathFor(uid)] = path.name
        }
    }
}
