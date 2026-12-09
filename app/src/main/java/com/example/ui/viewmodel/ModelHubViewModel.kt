package com.example.ui.viewmodel

import android.app.Activity
import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.PreferencesStore
import com.example.engine.ai.AuthSessionManager
import com.example.engine.ai.DeviceProfiler
import com.example.engine.ai.DownloadProgress
import com.example.engine.ai.ModelHubRepository
import com.example.model.CloudGeminiPath
import com.example.model.DeviceCapabilityProfile
import com.example.model.GoogleAccountSession
import com.example.model.HfModelSummary
import com.example.model.HfRepoFile
import com.example.model.ImageModelSpec
import com.example.model.InstalledAiModel
import com.example.model.ModelFormat
import com.example.model.RecommendedModelSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ModelHubUiState(
    val deviceProfile: DeviceCapabilityProfile,
    val recommendations: List<RecommendedModelSpec>,
    val imageModels: List<ImageModelSpec> = emptyList(),
    val searchQuery: String = "litert",
    val isSearching: Boolean = false,
    val searchResults: List<HfModelSummary> = emptyList(),
    val selectedRepoId: String? = null,
    val isLoadingRepoFiles: Boolean = false,
    val repoFiles: List<HfRepoFile> = emptyList(),
    val activeTransferLabel: String? = null,
    val transferProgress: DownloadProgress? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class ModelHubViewModel(
    private val appContext: Context,
    private val modelHubRepository: ModelHubRepository,
    private val preferencesStore: PreferencesStore,
    private val authSessionManager: AuthSessionManager
) : ViewModel() {

    private val initialProfile = DeviceProfiler.inspectDevice(appContext)

    private val _uiState = MutableStateFlow(
        ModelHubUiState(
            deviceProfile = initialProfile,
            recommendations = DeviceProfiler.curatedRecommendations(initialProfile),
            imageModels = DeviceProfiler.curatedImageModels(initialProfile)
        )
    )
    val uiState: StateFlow<ModelHubUiState> = _uiState.asStateFlow()

    val installedModels: StateFlow<List<InstalledAiModel>> = modelHubRepository.observeInstalledModels()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val hfAccessToken: StateFlow<String> = preferencesStore.hfAccessToken
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val googleSession: StateFlow<GoogleAccountSession> = authSessionManager.sessionFlow

    val personalApiKey: StateFlow<String> = authSessionManager.observePersonalApiKeyFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    private var transferJob: Job? = null

    fun refreshProfile() {
        val profile = DeviceProfiler.inspectDevice(appContext)
        _uiState.update {
            it.copy(
                deviceProfile = profile,
                recommendations = DeviceProfiler.curatedRecommendations(profile),
                imageModels = DeviceProfiler.curatedImageModels(profile)
            )
        }
    }

    fun signInWithGoogle(activity: Activity) {
        viewModelScope.launch {
            val res = authSessionManager.signInInteractive(activity)
            res.onSuccess { session ->
                _uiState.update {
                    it.copy(
                        statusMessage = "Signed in as ${session.email.ifBlank { session.displayName }}",
                        errorMessage = null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = err.localizedMessage ?: "Google Sign-In cancelled or failed.")
                }
            }
        }
    }

    fun signOutGoogle() {
        viewModelScope.launch {
            authSessionManager.signOut()
            _uiState.update { it.copy(statusMessage = "Signed out of Google Cloud AI.") }
        }
    }

    fun savePersonalGeminiKey(apiKey: String) {
        viewModelScope.launch {
            authSessionManager.savePersonalApiKey(apiKey)
            _uiState.update {
                it.copy(
                    statusMessage = if (apiKey.isBlank()) "Personal Gemini API Key cleared." else "Personal Gemini API Key saved for this Google account."
                )
            }
        }
    }

    fun selectCloudGeminiPath(path: CloudGeminiPath) {
        viewModelScope.launch {
            authSessionManager.selectCloudPath(path)
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun saveHfToken(token: String) {
        viewModelScope.launch {
            preferencesStore.saveHfAccessToken(token)
            _uiState.update { it.copy(statusMessage = "Hugging Face token saved locally.") }
        }
    }

    fun searchHuggingFace(queryOverride: String? = null) {
        val query = queryOverride ?: _uiState.value.searchQuery
        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, errorMessage = null, searchQuery = query) }
            val result = modelHubRepository.searchHuggingFaceModels(query, hfAccessToken.value)
            result.onSuccess { list ->
                _uiState.update { it.copy(isSearching = false, searchResults = list) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        errorMessage = err.localizedMessage ?: "Hugging Face search failed."
                    )
                }
            }
        }
    }

    fun inspectRepoFiles(repoId: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedRepoId = repoId,
                    isLoadingRepoFiles = true,
                    repoFiles = emptyList(),
                    errorMessage = null
                )
            }
            val res = modelHubRepository.listRepoModelFiles(
                repoId = repoId,
                profile = _uiState.value.deviceProfile,
                hfToken = hfAccessToken.value
            )
            res.onSuccess { files ->
                _uiState.update { it.copy(isLoadingRepoFiles = false, repoFiles = files) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingRepoFiles = false,
                        errorMessage = err.localizedMessage ?: "Could not inspect repo files."
                    )
                }
            }
        }
    }

    fun closeRepoFiles() {
        _uiState.update { it.copy(selectedRepoId = null, repoFiles = emptyList()) }
    }

    fun downloadRecommended(spec: RecommendedModelSpec) {
        startDownload(
            repoId = spec.repoId,
            filePath = spec.fileName,
            displayName = spec.displayName,
            minRamGb = spec.minRamGb
        )
    }

    fun downloadImageModel(spec: ImageModelSpec) {
        transferJob?.cancel()
        transferJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeTransferLabel = spec.displayName,
                    transferProgress = DownloadProgress(0L, -1L),
                    errorMessage = null,
                    statusMessage = null
                )
            }
            try {
                val res = modelHubRepository.downloadImageModelSet(spec, hfAccessToken.value) { progress ->
                    _uiState.update { it.copy(transferProgress = progress) }
                }
                res.onSuccess { model ->
                    _uiState.update {
                        it.copy(
                            activeTransferLabel = null,
                            transferProgress = null,
                            statusMessage = "${model.displayName} ready"
                        )
                    }
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            activeTransferLabel = null,
                            transferProgress = null,
                            errorMessage = err.localizedMessage ?: "Download failed."
                        )
                    }
                }
            } catch (e: CancellationException) {
                _uiState.update {
                    it.copy(activeTransferLabel = null, transferProgress = null)
                }
                throw e
            }
        }
    }

    fun downloadRepoFile(repoId: String, file: HfRepoFile) {
        val estRam = ((file.sizeBytes / (1024.0 * 1024.0 * 1024.0)) * 1.65 + 1.2).coerceAtLeast(1.5)
        startDownload(
            repoId = repoId,
            filePath = file.path,
            displayName = "${repoId.substringAfter("/")} (${file.path.substringAfterLast("/")})",
            minRamGb = estRam
        )
    }

    private fun startDownload(
        repoId: String,
        filePath: String,
        displayName: String,
        minRamGb: Double
    ) {
        transferJob?.cancel()
        transferJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeTransferLabel = displayName,
                    transferProgress = DownloadProgress(0L, -1L),
                    errorMessage = null,
                    statusMessage = null
                )
            }
            try {
                val res = modelHubRepository.downloadFromHuggingFace(
                    repoId = repoId,
                    filePath = filePath,
                    displayName = displayName,
                    minRamGb = minRamGb,
                    hfToken = hfAccessToken.value
                ) { progress ->
                    _uiState.update { it.copy(transferProgress = progress) }
                }
                res.onSuccess { model ->
                    _uiState.update {
                        it.copy(
                            activeTransferLabel = null,
                            transferProgress = null,
                            selectedRepoId = null,
                            statusMessage = "${model.displayName} active"
                        )
                    }
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            activeTransferLabel = null,
                            transferProgress = null,
                            errorMessage = err.localizedMessage ?: "Download failed."
                        )
                    }
                }
            } catch (e: CancellationException) {
                _uiState.update {
                    it.copy(activeTransferLabel = null, transferProgress = null)
                }
                throw e
            }
        }
    }

    fun importLocalModel(uri: Uri) {
        transferJob?.cancel()
        transferJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeTransferLabel = "Local Model Import",
                    transferProgress = DownloadProgress(0L, -1L),
                    errorMessage = null
                )
            }
            val res = modelHubRepository.importLocalModelUri(uri) { progress ->
                _uiState.update { it.copy(transferProgress = progress) }
            }
            res.onSuccess { model ->
                _uiState.update {
                    it.copy(
                        activeTransferLabel = null,
                        transferProgress = null,
                        statusMessage = "${model.displayName} imported & active"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        activeTransferLabel = null,
                        transferProgress = null,
                        errorMessage = err.localizedMessage ?: "Import failed."
                    )
                }
            }
        }
    }

    fun importCustomUrl(url: String, displayName: String) {
        transferJob?.cancel()
        transferJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeTransferLabel = displayName.ifBlank { url },
                    transferProgress = DownloadProgress(0L, -1L),
                    errorMessage = null
                )
            }
            val res = modelHubRepository.importFromCustomUrl(url, displayName) { progress ->
                _uiState.update { it.copy(transferProgress = progress) }
            }
            res.onSuccess { model ->
                _uiState.update {
                    it.copy(
                        activeTransferLabel = null,
                        transferProgress = null,
                        statusMessage = "${model.displayName} active"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        activeTransferLabel = null,
                        transferProgress = null,
                        errorMessage = err.localizedMessage ?: "URL download failed."
                    )
                }
            }
        }
    }

    fun registerExternalEndpoint(
        displayName: String,
        endpointUrl: String,
        modelId: String,
        format: ModelFormat = ModelFormat.OPENAI_ENDPOINT
    ) {
        viewModelScope.launch {
            val res = modelHubRepository.registerExternalEndpoint(displayName, endpointUrl, modelId, format)
            res.onSuccess { model ->
                _uiState.update {
                    it.copy(statusMessage = "${model.displayName} connected", errorMessage = null)
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = err.localizedMessage ?: "Invalid endpoint URL.")
                }
            }
        }
    }

    fun cancelActiveTransfer() {
        transferJob?.cancel()
        _uiState.update {
            it.copy(activeTransferLabel = null, transferProgress = null, statusMessage = "Transfer cancelled.")
        }
    }

    fun activateModel(modelId: String) {
        viewModelScope.launch {
            modelHubRepository.setActiveModel(modelId)
        }
    }

    fun deactivateModels() {
        viewModelScope.launch {
            modelHubRepository.deactivateAllModels()
        }
    }

    fun deleteModel(model: InstalledAiModel) {
        viewModelScope.launch {
            modelHubRepository.deleteModel(model)
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }
}
