package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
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

    val lastUpdateCheckMs: Flow<Long> = context.studioDataStore.data.map { prefs ->
        prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L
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
