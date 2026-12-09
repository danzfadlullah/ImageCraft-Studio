package com.example.ui.viewmodel

import android.app.Activity
import android.content.Context
import android.net.Uri
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.PreferencesStore
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectRepository
import com.example.engine.ai.AuthSessionManager
import com.example.engine.ai.DeviceProfiler
import com.example.engine.ai.EmbeddedDiffusionServer
import com.example.engine.ai.ModelHubRepository
import com.example.BuildConfig
import com.example.engine.update.AppUpdateChecker
import com.example.engine.update.AppUpdateState
import com.example.engine.update.AvailableUpdate
import com.example.engine.update.UPDATE_CHECK_FAILED
import com.example.engine.update.UPDATE_UP_TO_DATE
import com.example.engine.update.isNewerVersion
import com.example.model.CloudGeminiPath
import com.example.model.DeviceCapabilityProfile
import com.example.model.GoogleAccountSession
import com.example.model.InstalledAiModel
import com.example.model.StudioThemeStyle
import com.example.model.ThemeBrightnessMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HubCreationState(
    val isCreating: Boolean = false,
    val errorMessage: String? = null
)

private const val UPDATE_CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000

class StudioHubViewModel(
    private val appContext: Context,
    private val projectRepository: ProjectRepository,
    private val modelHubRepository: ModelHubRepository,
    private val preferencesStore: PreferencesStore,
    private val authSessionManager: AuthSessionManager,
    private val appUpdateChecker: AppUpdateChecker,
    private val embeddedDiffusionServer: EmbeddedDiffusionServer,
    private val cloudGeminiClient: com.example.engine.ai.CloudGeminiClient
) : ViewModel() {

    val recentProjects: StateFlow<List<ProjectEntity>> = projectRepository.observeAllProjects()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeAiModel: StateFlow<InstalledAiModel?> = modelHubRepository.observeActiveModel()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val selectedLanguageTag: StateFlow<String> = preferencesStore.selectedLanguageTag
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val hasCompletedOnboarding: StateFlow<Boolean?> = preferencesStore.hasCompletedOnboarding
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val themeStyle: StateFlow<StudioThemeStyle> = preferencesStore.themeStyle
        .stateIn(viewModelScope, SharingStarted.Eagerly, StudioThemeStyle.DARKROOM_STUDIO)

    val brightnessMode: StateFlow<ThemeBrightnessMode> = preferencesStore.brightnessMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeBrightnessMode.SYSTEM)

    val googleSession: StateFlow<GoogleAccountSession> = authSessionManager.sessionFlow

    val personalApiKey: StateFlow<String> = authSessionManager.observePersonalApiKeyFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    private val _deviceProfile = MutableStateFlow(DeviceProfiler.inspectDevice(appContext))
    val deviceProfile: StateFlow<DeviceCapabilityProfile> = _deviceProfile.asStateFlow()

    private val _creationState = MutableStateFlow(HubCreationState())
    val creationState: StateFlow<HubCreationState> = _creationState.asStateFlow()

    private var creationJob: Job? = null

    fun cancelCreation() {
        creationJob?.cancel()
        creationJob = null
        _creationState.value = HubCreationState(isCreating = false)
    }

    private val _authMessage = MutableStateFlow<String?>(null)
    val authMessage: StateFlow<String?> = _authMessage.asStateFlow()

    private val _updateState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val updateState: StateFlow<AppUpdateState> = _updateState.asStateFlow()

    private val _updateCheckMessage = MutableStateFlow<String?>(null)
    val updateCheckMessage: StateFlow<String?> = _updateCheckMessage.asStateFlow()

    val hudConfig: StateFlow<com.example.engine.ai.TelemetryHudConfig> =
        preferencesStore.hudConfig.stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            com.example.engine.ai.TelemetryHudConfig()
        )

    fun clearUpdateCheckMessage() {
        _updateCheckMessage.value = null
    }

    val generationConfig: StateFlow<com.example.engine.ai.GenerationConfig> =
        preferencesStore.generationConfig.stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            com.example.engine.ai.GenerationConfig()
        )

    fun setGenerationConfig(config: com.example.engine.ai.GenerationConfig) {
        viewModelScope.launch {
            preferencesStore.saveGenerationConfig(
                config.copy(preset = com.example.engine.ai.GenerationPreset.CUSTOM)
            )
        }
    }

    fun setGenerationPreset(preset: com.example.engine.ai.GenerationPreset) {
        viewModelScope.launch {
            preferencesStore.saveGenerationConfig(
                com.example.engine.ai.GenerationConfig.forPreset(preset)
            )
        }
    }

    fun resetGenerationConfig() {
        viewModelScope.launch {
            preferencesStore.saveGenerationConfig(com.example.engine.ai.GenerationConfig.DEFAULT)
        }
    }

    fun setHudPreset(preset: com.example.engine.ai.HudPreset) {
        viewModelScope.launch {
            preferencesStore.saveHudConfig(
                com.example.engine.ai.TelemetryHudConfig.forPreset(
                    preset,
                    hudConfig.value.position,
                    hudConfig.value.visibility
                )
            )
        }
    }

    fun setHudVisibility(visibility: com.example.engine.ai.HudVisibility) {
        viewModelScope.launch {
            preferencesStore.saveHudConfig(hudConfig.value.copy(visibility = visibility))
        }
    }

    fun setHudMetric(metric: String, enabled: Boolean) {
        viewModelScope.launch {
            val current = hudConfig.value
            val updated = when (metric) {
                "progress" -> current.copy(showProgress = enabled)
                "steps" -> current.copy(showSteps = enabled)
                "speed" -> current.copy(showSpeed = enabled)
                "cpu" -> current.copy(showCpu = enabled)
                "ram" -> current.copy(showRam = enabled)
                "gpuThermal" -> current.copy(showGpuThermal = enabled)
                "elapsed" -> current.copy(showElapsed = enabled)
                else -> current
            }
            preferencesStore.saveHudConfig(updated.copy(preset = com.example.engine.ai.HudPreset.CUSTOM))
        }
    }

    fun setHudPosition(position: com.example.engine.ai.HudPosition) {
        viewModelScope.launch {
            preferencesStore.saveHudConfig(hudConfig.value.copy(position = position))
        }
    }

    init {
        checkForUpdates()
        viewModelScope.launch {
            preferencesStore.hudConfig.collect { config ->
                com.example.engine.ai.TelemetryMonitor.setHudConfig(config)
            }
        }
        viewModelScope.launch {
            preferencesStore.generationConfig.collect { config ->
                embeddedDiffusionServer.applyGenerationConfig(config)
            }
        }
        viewModelScope.launch {
            embeddedDiffusionServer.baseUrl?.let { url ->
                runCatching { modelHubRepository.ensureEmbeddedDiffusionServer(url) }
            }
        }
    }

    fun checkForUpdates(force: Boolean = false) {
        viewModelScope.launch {
            val lastCheckMs = preferencesStore.lastUpdateCheckMs.first()
            val nowMs = System.currentTimeMillis()
            if (!force && nowMs - lastCheckMs < UPDATE_CHECK_INTERVAL_MS) return@launch
            appUpdateChecker.checkLatest()
                .onSuccess { update ->
                    // Stamp only on success so an offline launch retries next time.
                    preferencesStore.saveLastUpdateCheckMs(System.currentTimeMillis())
                    if (update != null && isNewerVersion(update.versionName, BuildConfig.VERSION_NAME)) {
                        _updateCheckMessage.value = null
                        _updateState.value = AppUpdateState.Available(update)
                    } else if (force) {
                        _updateCheckMessage.value = UPDATE_UP_TO_DATE
                    }
                }
                .onFailure {
                    if (force) _updateCheckMessage.value = UPDATE_CHECK_FAILED
                }
        }
    }

    fun downloadUpdate(update: AvailableUpdate) {
        viewModelScope.launch {
            _updateState.value = AppUpdateState.Downloading(update, fraction = 0f)
            appUpdateChecker.download(update) { fraction ->
                _updateState.value = AppUpdateState.Downloading(update, fraction = fraction)
            }.onSuccess { file ->
                _updateState.value = AppUpdateState.ReadyToInstall(update, file)
            }.onFailure {
                _updateState.value = AppUpdateState.Failed(update)
            }
        }
    }

    fun dismissUpdate() {
        if (_updateState.value !is AppUpdateState.Downloading) {
            _updateState.value = AppUpdateState.Idle
        }
    }

    fun refreshDeviceProfile() {
        _deviceProfile.value = DeviceProfiler.inspectDevice(appContext)
    }

    fun setThemeStyle(style: StudioThemeStyle) {
        viewModelScope.launch {
            preferencesStore.saveThemeStyle(style)
        }
    }

    fun setBrightnessMode(mode: ThemeBrightnessMode) {
        viewModelScope.launch {
            preferencesStore.saveBrightnessMode(mode)
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            preferencesStore.setOnboardingCompleted(true)
        }
    }

    fun replayOnboarding() {
        viewModelScope.launch {
            preferencesStore.setOnboardingCompleted(false)
        }
    }

    fun signInWithGoogle(activity: Activity) {
        viewModelScope.launch {
            val res = authSessionManager.signInInteractive(activity)
            res.onFailure { err ->
                _authMessage.value = err.localizedMessage ?: "Google Sign-In failed"
            }.onSuccess {
                _authMessage.value = null
            }
        }
    }

    fun signOutGoogle() {
        viewModelScope.launch {
            authSessionManager.signOut()
        }
    }

    fun savePersonalGeminiKey(apiKey: String) {
        viewModelScope.launch {
            authSessionManager.savePersonalApiKey(apiKey)
        }
    }

    fun selectCloudGeminiPath(path: CloudGeminiPath) {
        viewModelScope.launch {
            authSessionManager.selectCloudPath(path)
        }
    }

    fun clearAuthMessage() {
        _authMessage.value = null
    }

    fun openFromUri(uri: Uri, title: String, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            _creationState.value = HubCreationState(isCreating = true)
            val doc = projectRepository.createProjectFromUri(uri, title)
            if (doc != null) {
                _creationState.value = HubCreationState(isCreating = false)
                onCreated(doc.projectId)
            } else {
                _creationState.value = HubCreationState(
                    isCreating = false,
                    errorMessage = "Unable to decode selected image."
                )
            }
        }
    }

    fun openFromSample(drawableResId: Int, title: String, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            _creationState.value = HubCreationState(isCreating = true)
            val doc = projectRepository.createProjectFromDrawable(drawableResId, title)
            if (doc != null) {
                _creationState.value = HubCreationState(isCreating = false)
                onCreated(doc.projectId)
            } else {
                _creationState.value = HubCreationState(
                    isCreating = false,
                    errorMessage = "Failed to load sample asset."
                )
            }
        }
    }

    fun createBlankCanvas(title: String, width: Int, height: Int, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            _creationState.value = HubCreationState(isCreating = true)
            val doc = projectRepository.createBlankProject(title = title, width = width, height = height)
            _creationState.value = HubCreationState(isCreating = false)
            onCreated(doc.projectId)
        }
    }

    fun createFromPrompt(
        prompt: String,
        titlePrefix: String,
        onCreated: (String) -> Unit
    ) {
        creationJob = viewModelScope.launch {
            _creationState.value = HubCreationState(isCreating = true)
            runCatching { embeddedDiffusionServer.generateTextToImage(prompt) }
                .recoverCatching { err ->
                    if (err is CancellationException) throw err
                    // Hybrid fallback: no on-device SD model -> Cloud Gemini.
                    val session = authSessionManager.sessionFlow.value
                    if (!session.isSignedIn) throw err
                    val key = authSessionManager.getActivePersonalApiKey()
                    cloudGeminiClient.editOrGenerateImage(
                        prompt = prompt,
                        sourceBitmap = null,
                        path = session.selectedPath,
                        personalApiKey = key
                    ).getOrThrow()
                }
                .onSuccess { bitmap ->
                    val title = "$titlePrefix: ${prompt.take(18).ifBlank { "AI" }}"
                    val doc = projectRepository.createProjectFromBitmap(bitmap, title)
                    bitmap.recycle()
                    _creationState.value = HubCreationState(isCreating = false)
                    onCreated(doc.projectId)
                }
                .onFailure { err ->
                    _creationState.value = HubCreationState(
                        isCreating = false,
                        errorMessage = err.message ?: "Generation failed"
                    )
                }
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            projectRepository.deleteProject(projectId)
        }
    }

    fun setLanguageTag(tag: String) {
        viewModelScope.launch {
            preferencesStore.saveSelectedLanguageTag(tag)
            val locales = if (tag.isBlank()) {
                LocaleListCompat.getEmptyLocaleList()
            } else {
                LocaleListCompat.forLanguageTags(tag)
            }
            AppCompatDelegate.setApplicationLocales(locales)
        }
    }

    fun clearError() {
        _creationState.value = _creationState.value.copy(errorMessage = null)
    }
}
