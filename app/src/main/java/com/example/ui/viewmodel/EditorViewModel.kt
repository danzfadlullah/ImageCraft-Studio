package com.example.ui.viewmodel

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.ExportFormat
import com.example.data.local.PreferencesStore
import com.example.data.local.PresetEntity
import com.example.data.local.ProjectRepository
import com.example.engine.ai.AuthSessionManager
import com.example.engine.ai.CloudGeminiClient
import com.example.engine.ai.DeviceProfiler
import com.example.engine.ai.LocalDiffusionClient
import com.example.engine.ai.LocalLlmRunner
import com.example.engine.ai.ModelHubRepository
import com.example.engine.image.AiUpscalerEngine
import com.example.engine.image.AutoTargetZone
import com.example.engine.image.CurveLutEngine
import com.example.engine.image.LayerCompositor
import com.example.engine.image.LocalAiRetouchEngine
import com.example.engine.image.LocalPromptImageEngine
import com.example.engine.image.OfflineBgRemover
import com.example.engine.image.OneTapEnhancer
import com.example.engine.image.ProceduralArtStyle
import com.example.model.AiExecutionMode
import com.example.model.AspectRatioOption
import com.example.model.BrushMode
import com.example.model.CloudGeminiPath
import com.example.model.CurveAdjustments
import com.example.model.CurveChannel
import com.example.model.CurvePoint
import com.example.model.DeviceCapabilityProfile
import com.example.model.EditorChatMessage
import com.example.model.EditorLayer
import com.example.model.EditorSnapshot
import com.example.model.EditorToolMode
import com.example.model.FilterPreset
import com.example.model.GoogleAccountSession
import com.example.model.HistogramData
import com.example.model.InstalledAiModel
import com.example.model.LayerBlendMode
import com.example.model.LayerType
import com.example.model.MaskBrushConfig
import com.example.model.ModelFormat
import com.example.model.ProjectDocumentState
import com.example.model.StudioAiAction
import com.example.model.ToneAdjustments
import com.example.model.UpscalePreviewState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.roundToInt

data class EditorUiState(
    val isLoading: Boolean = true,
    val isProcessingAi: Boolean = false,
    val processingLabel: String? = null,
    val isExporting: Boolean = false,
    val document: ProjectDocumentState? = null,
    val previewBitmap: Bitmap? = null,
    val compareOriginalBitmap: Bitmap? = null,
    val isComparing: Boolean = false,
    val histogram: HistogramData = HistogramData(),
    val activeTool: EditorToolMode = EditorToolMode.LAYERS,
    val activeCurveChannel: CurveChannel = CurveChannel.MASTER,
    val maskBrush: MaskBrushConfig = MaskBrushConfig(),
    val targetMaskOverlayBitmap: Bitmap? = null,
    val hasTargetMask: Boolean = false,
    val targetMaskVersion: Int = 0,
    val chatMessages: List<EditorChatMessage> = emptyList(),
    val upscalePreview: UpscalePreviewState? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val snackbarMessage: String? = null,
    val errorMessage: String? = null
)

class EditorViewModel(
    private val appContext: Context,
    private val projectRepository: ProjectRepository,
    private val modelHubRepository: ModelHubRepository,
    private val localLlmRunner: LocalLlmRunner,
    private val preferencesStore: PreferencesStore,
    private val authSessionManager: AuthSessionManager,
    private val cloudGeminiClient: CloudGeminiClient,
    private val localDiffusionClient: LocalDiffusionClient
) : ViewModel() {

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    val activeAiModel: StateFlow<InstalledAiModel?> = modelHubRepository.observeActiveModel()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val installedModels: StateFlow<List<InstalledAiModel>> = modelHubRepository.observeInstalledModels()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val userPresets: StateFlow<List<PresetEntity>> = projectRepository.observePresets()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val aiExecutionMode: StateFlow<AiExecutionMode> = preferencesStore.aiExecutionMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, AiExecutionMode.ON_DEVICE)

    val googleSession: StateFlow<GoogleAccountSession> = authSessionManager.sessionFlow

    private val _deviceProfile = MutableStateFlow(DeviceProfiler.inspectDevice(appContext))
    val deviceProfile: StateFlow<DeviceCapabilityProfile> = _deviceProfile.asStateFlow()

    private val proxyLayerBitmaps = mutableMapOf<String, Bitmap>()
    private val loadedLayerFileNames = mutableMapOf<String, String?>()
    private val proxyMaskBitmaps = mutableMapOf<String, Bitmap>()
    private val undoStack = ArrayDeque<EditorSnapshot>()
    private val redoStack = ArrayDeque<EditorSnapshot>()
    private val maskHistory = mutableMapOf<Long, Map<String, Bitmap>>()
    private var maskVersionCounter = 1L
    private var aiTargetMaskBitmap: Bitmap? = null
    private var renderJob: Job? = null
    private var loadedProjectId: String? = null

    fun loadProject(projectId: String) {
        if (loadedProjectId == projectId && _uiState.value.document != null) return
        loadedProjectId = projectId
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    chatMessages = emptyList(),
                    upscalePreview = null,
                    hasTargetMask = false,
                    targetMaskOverlayBitmap = null
                )
            }
            clearBitmaps()
            aiTargetMaskBitmap?.recycle()
            aiTargetMaskBitmap = null
            undoStack.clear()
            redoStack.clear()
            maskHistory.clear()

            val doc = projectRepository.loadDocument(projectId)
            if (doc == null) {
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = "Project not found.")
                }
                return@launch
            }

            for (layer in doc.layers) {
                layer.imageFileName?.let { fname ->
                    projectRepository.loadLayerBitmap(projectId, fname, maxDimension = 1440)?.let { bmp ->
                        proxyLayerBitmaps[layer.id] = bmp
                        loadedLayerFileNames[layer.id] = fname
                    }
                }
                layer.maskFileName?.let { mname ->
                    projectRepository.loadLayerBitmap(projectId, mname, maxDimension = 1440)?.let { bmp ->
                        proxyMaskBitmaps[layer.id] = bmp.copy(Bitmap.Config.ARGB_8888, true).also {
                            if (it !== bmp) bmp.recycle()
                        }
                    }
                }
            }

            _uiState.update {
                it.copy(
                    isLoading = false,
                    document = doc,
                    canUndo = false,
                    canRedo = false
                )
            }
            scheduleRender(debounceMs = 0L, saveAfter = false)
        }
    }

    fun selectTool(tool: EditorToolMode) {
        _uiState.update { it.copy(activeTool = tool) }
    }

    fun setComparing(comparing: Boolean) {
        _uiState.update { it.copy(isComparing = comparing) }
    }

    fun selectCurveChannel(channel: CurveChannel) {
        _uiState.update { it.copy(activeCurveChannel = channel) }
    }

    fun updateMaskBrush(transform: (MaskBrushConfig) -> MaskBrushConfig) {
        _uiState.update { it.copy(maskBrush = transform(it.maskBrush)) }
    }

    fun setAiExecutionMode(mode: AiExecutionMode) {
        viewModelScope.launch {
            preferencesStore.saveAiExecutionMode(mode)
        }
    }

    fun signInWithGoogle(activity: Activity, switchToCloudAfter: Boolean = true) {
        viewModelScope.launch {
            val res = authSessionManager.signInInteractive(activity)
            res.onSuccess { session ->
                if (switchToCloudAfter) {
                    val targetMode = if (session.selectedPath == CloudGeminiPath.PERSONAL_API_KEY && session.hasPersonalApiKey) {
                        AiExecutionMode.CLOUD_PERSONAL_GEMINI_KEY
                    } else {
                        AiExecutionMode.CLOUD_FIREBASE_AI
                    }
                    preferencesStore.saveAiExecutionMode(targetMode)
                }
                _uiState.update {
                    it.copy(snackbarMessage = "Google Cloud AI ready (${session.email.ifBlank { session.displayName }})")
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = err.localizedMessage ?: "Google Sign-In failed.")
                }
            }
        }
    }

    // --- Undo / Redo ---

    private fun pushUndoSnapshot(doc: ProjectDocumentState, snapshotMasks: Boolean = false) {
        val version = if (snapshotMasks) {
            val v = ++maskVersionCounter
            val copyMap = mutableMapOf<String, Bitmap>()
            proxyMaskBitmaps.forEach { (id, bmp) ->
                if (!bmp.isRecycled) {
                    copyMap[id] = bmp.copy(Bitmap.Config.ARGB_8888, true)
                }
            }
            maskHistory[v] = copyMap
            v
        } else {
            maskVersionCounter
        }
        undoStack.addLast(EditorSnapshot(doc, version))
        if (undoStack.size > 25) {
            undoStack.removeFirst()
        }
        redoStack.clear()
        updateHistoryFlags()
    }

    fun undo() {
        val currentDoc = _uiState.value.document ?: return
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(EditorSnapshot(currentDoc, maskVersionCounter))
        restoreSnapshot(prev)
    }

    fun redo() {
        val currentDoc = _uiState.value.document ?: return
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(EditorSnapshot(currentDoc, maskVersionCounter))
        restoreSnapshot(next)
    }

    private fun restoreSnapshot(snapshot: EditorSnapshot) {
        maskHistory[snapshot.maskVersion]?.let { savedMasks ->
            proxyMaskBitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
            proxyMaskBitmaps.clear()
            savedMasks.forEach { (id, bmp) ->
                if (!bmp.isRecycled) {
                    proxyMaskBitmaps[id] = bmp.copy(Bitmap.Config.ARGB_8888, true)
                }
            }
        }
        viewModelScope.launch {
            val doc = snapshot.state
            for (layer in doc.layers) {
                val fname = layer.imageFileName
                if (fname != null && loadedLayerFileNames[layer.id] != fname) {
                    val bmp = projectRepository.loadLayerBitmap(doc.projectId, fname, maxDimension = 1440)
                    if (bmp != null) {
                        proxyLayerBitmaps[layer.id] = bmp
                        loadedLayerFileNames[layer.id] = fname
                    }
                }
            }
            _uiState.update { it.copy(document = doc) }
            updateHistoryFlags()
            scheduleRender(debounceMs = 0L, saveAfter = true)
        }
    }

    private fun updateHistoryFlags() {
        _uiState.update {
            it.copy(canUndo = undoStack.isNotEmpty(), canRedo = redoStack.isNotEmpty())
        }
    }

    // --- Layer & Mask Actions ---

    fun selectLayer(layerId: String) {
        val doc = _uiState.value.document ?: return
        _uiState.update { it.copy(document = doc.copy(activeLayerId = layerId)) }
    }

    fun toggleLayerVisibility(layerId: String) {
        val doc = _uiState.value.document ?: return
        pushUndoSnapshot(doc)
        val updated = doc.layers.map {
            if (it.id == layerId) it.copy(visible = !it.visible) else it
        }
        commitDocument(doc.copy(layers = updated))
    }

    fun updateLayerOpacity(layerId: String, opacity: Float) {
        val doc = _uiState.value.document ?: return
        val updated = doc.layers.map {
            if (it.id == layerId) it.copy(opacity = opacity.coerceIn(0f, 1f)) else it
        }
        commitDocument(doc.copy(layers = updated), debounceMs = 16L)
    }

    fun commitLayerOpacityUndoBaseline(docBefore: ProjectDocumentState) {
        pushUndoSnapshot(docBefore)
    }

    fun updateLayerBlendMode(layerId: String, mode: LayerBlendMode) {
        val doc = _uiState.value.document ?: return
        pushUndoSnapshot(doc)
        val updated = doc.layers.map {
            if (it.id == layerId) it.copy(blendMode = mode) else it
        }
        commitDocument(doc.copy(layers = updated))
    }

    fun moveLayer(layerId: String, direction: Int) {
        val doc = _uiState.value.document ?: return
        val idx = doc.layers.indexOfFirst { it.id == layerId }
        val targetIdx = idx + direction
        if (idx < 0 || targetIdx !in doc.layers.indices) return
        pushUndoSnapshot(doc)
        val mutable = doc.layers.toMutableList()
        val item = mutable.removeAt(idx)
        mutable.add(targetIdx, item)
        commitDocument(doc.copy(layers = mutable))
    }

    fun deleteLayer(layerId: String) {
        val doc = _uiState.value.document ?: return
        if (doc.layers.size <= 1) return
        pushUndoSnapshot(doc)
        val remaining = doc.layers.filterNot { it.id == layerId }
        val nextActive = if (doc.activeLayerId == layerId) remaining.last().id else doc.activeLayerId
        commitDocument(doc.copy(layers = remaining, activeLayerId = nextActive))
    }

    fun addPhotoLayerFromUri(uri: Uri, layerName: String) {
        val doc = _uiState.value.document ?: return
        viewModelScope.launch {
            val decoded = projectRepository.decodeUriToLayerBitmap(uri, maxDimension = 2048) ?: return@launch
            pushUndoSnapshot(doc)
            val layerId = UUID.randomUUID().toString()
            val fileName = "layer_${layerId}.png"
            projectRepository.saveLayerBitmap(doc.projectId, fileName, decoded)
            val proxy = ProjectRepository.scaleDownIfNeeded(decoded, 1440)
            if (proxy !== decoded) decoded.recycle()
            proxyLayerBitmaps[layerId] = proxy
            loadedLayerFileNames[layerId] = fileName

            val newLayer = EditorLayer(
                id = layerId,
                name = layerName,
                type = LayerType.IMAGE,
                imageFileName = fileName,
                visible = true,
                opacity = 1f,
                blendMode = LayerBlendMode.NORMAL
            )
            commitDocument(doc.copy(layers = doc.layers + newLayer, activeLayerId = layerId))
        }
    }

    fun addSolidBackdropLayer(colorArgb: Int, layerName: String) {
        val doc = _uiState.value.document ?: return
        viewModelScope.launch {
            pushUndoSnapshot(doc)
            val layerId = UUID.randomUUID().toString()
            val fileName = "layer_${layerId}.png"
            val w = doc.canvasWidth.coerceAtMost(1440)
            val h = doc.canvasHeight.coerceAtMost(1440)
            val solid = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                eraseColor(colorArgb)
            }
            projectRepository.saveLayerBitmap(doc.projectId, fileName, solid)
            proxyLayerBitmaps[layerId] = solid
            loadedLayerFileNames[layerId] = fileName

            val newLayer = EditorLayer(
                id = layerId,
                name = layerName,
                type = LayerType.SOLID_COLOR,
                imageFileName = fileName,
                solidColorArgb = colorArgb,
                visible = true,
                opacity = 1f,
                blendMode = LayerBlendMode.NORMAL
            )
            commitDocument(doc.copy(layers = listOf(newLayer) + doc.layers, activeLayerId = layerId))
        }
    }

    // --- Mask Brush Painting ---

    fun beginMaskStroke() {
        val doc = _uiState.value.document ?: return
        pushUndoSnapshot(doc, snapshotMasks = true)
        val layerId = doc.activeLayerId
        if (!proxyMaskBitmaps.containsKey(layerId)) {
            val base = proxyLayerBitmaps[layerId]
            val w = base?.width ?: doc.canvasWidth.coerceAtMost(1440)
            val h = base?.height ?: doc.canvasHeight.coerceAtMost(1440)
            val fullWhite = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.WHITE)
            }
            proxyMaskBitmaps[layerId] = fullWhite
            val maskName = "mask_${layerId}.png"
            val updatedLayers = doc.layers.map {
                if (it.id == layerId) it.copy(maskFileName = maskName) else it
            }
            _uiState.update { it.copy(document = doc.copy(layers = updatedLayers)) }
        }
    }

    fun paintMaskStroke(normX: Float, normY: Float) {
        val doc = _uiState.value.document ?: return
        val mask = proxyMaskBitmaps[doc.activeLayerId] ?: return
        val cfg = _uiState.value.maskBrush
        val cx = normX.coerceIn(0f, 1f) * mask.width
        val cy = normY.coerceIn(0f, 1f) * mask.height
        val radius = (minOf(mask.width, mask.height) * cfg.radiusNormalized).coerceAtLeast(6f)
        val effectiveColor = if (cfg.mode == BrushMode.HIDE) Color.BLACK else Color.WHITE
        val alphaInt = (cfg.opacity * 255f).roundToInt().coerceIn(20, 255)
        val centerArgb = Color.argb(
            alphaInt,
            Color.red(effectiveColor),
            Color.green(effectiveColor),
            Color.blue(effectiveColor)
        )
        val edgeArgb = Color.argb(
            0,
            Color.red(effectiveColor),
            Color.green(effectiveColor),
            Color.blue(effectiveColor)
        )
        val hardStop = cfg.hardness.coerceIn(0.05f, 0.96f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx,
                cy,
                radius,
                intArrayOf(centerArgb, centerArgb, edgeArgb),
                floatArrayOf(0f, hardStop, 1f),
                Shader.TileMode.CLAMP
            )
        }
        Canvas(mask).drawCircle(cx, cy, radius, paint)
        scheduleRender(debounceMs = 24L, saveAfter = false)
    }

    fun endMaskStroke() {
        val doc = _uiState.value.document ?: return
        val layer = doc.layers.find { it.id == doc.activeLayerId } ?: return
        val mask = proxyMaskBitmaps[layer.id] ?: return
        val maskFile = layer.maskFileName ?: "mask_${layer.id}.png"
        viewModelScope.launch {
            projectRepository.saveLayerBitmap(doc.projectId, maskFile, mask)
            scheduleRender(debounceMs = 0L, saveAfter = true)
        }
    }

    fun invertActiveLayerMask() {
        val doc = _uiState.value.document ?: return
        pushUndoSnapshot(doc, snapshotMasks = true)
        val updated = doc.layers.map {
            if (it.id == doc.activeLayerId) it.copy(maskInverted = !it.maskInverted) else it
        }
        commitDocument(doc.copy(layers = updated))
    }

    fun clearActiveLayerMask() {
        val doc = _uiState.value.document ?: return
        pushUndoSnapshot(doc, snapshotMasks = true)
        proxyMaskBitmaps.remove(doc.activeLayerId)?.recycle()
        val updated = doc.layers.map {
            if (it.id == doc.activeLayerId) it.copy(maskFileName = null, maskInverted = false) else it
        }
        commitDocument(doc.copy(layers = updated))
    }

    // --- AI Target Brush Mask (for In-Session Prompts & Retouch) ---

    fun toggleAiTargetBrush() {
        val current = _uiState.value.activeTool
        val next = if (current == EditorToolMode.AI_TARGET_BRUSH) EditorToolMode.LAYERS else EditorToolMode.AI_TARGET_BRUSH
        _uiState.update { it.copy(activeTool = next) }
    }

    fun beginAiTargetStroke() {
        val doc = _uiState.value.document ?: return
        if (aiTargetMaskBitmap == null || aiTargetMaskBitmap?.isRecycled == true) {
            val preview = _uiState.value.previewBitmap
            val w = (preview?.width ?: doc.canvasWidth).coerceAtMost(960).coerceAtLeast(64)
            val h = (preview?.height ?: doc.canvasHeight).coerceAtMost(960).coerceAtLeast(64)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.TRANSPARENT)
            }
            aiTargetMaskBitmap = bmp
            _uiState.update { it.copy(targetMaskOverlayBitmap = bmp, hasTargetMask = true) }
        }
    }

    fun paintAiTargetStroke(normX: Float, normY: Float) {
        val mask = aiTargetMaskBitmap ?: return
        val cx = normX.coerceIn(0f, 1f) * mask.width
        val cy = normY.coerceIn(0f, 1f) * mask.height
        val radius = (minOf(mask.width, mask.height) * 0.055f).coerceAtLeast(10f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx,
                cy,
                radius,
                intArrayOf(
                    Color.argb(165, 245, 158, 11),
                    Color.argb(115, 245, 158, 11),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.6f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        Canvas(mask).drawCircle(cx, cy, radius, paint)
        _uiState.update {
            it.copy(
                targetMaskOverlayBitmap = mask,
                hasTargetMask = true,
                targetMaskVersion = it.targetMaskVersion + 1
            )
        }
    }

    fun endAiTargetStroke() {
        _uiState.update {
            it.copy(
                hasTargetMask = aiTargetMaskBitmap != null,
                targetMaskVersion = it.targetMaskVersion + 1
            )
        }
    }

    fun clearAiTargetMask() {
        aiTargetMaskBitmap?.recycle()
        aiTargetMaskBitmap = null
        _uiState.update {
            it.copy(
                targetMaskOverlayBitmap = null,
                hasTargetMask = false,
                targetMaskVersion = it.targetMaskVersion + 1,
                activeTool = if (it.activeTool == EditorToolMode.AI_TARGET_BRUSH) EditorToolMode.LAYERS else it.activeTool
            )
        }
    }

    // --- Curves & Adjustments ---

    fun updateCurvePoints(channel: CurveChannel, points: List<CurvePoint>, pushUndo: Boolean = false) {
        val doc = _uiState.value.document ?: return
        if (pushUndo) pushUndoSnapshot(doc)
        val updatedCurves = doc.curves.withChannelPoints(channel, points)
        commitDocument(doc.copy(curves = updatedCurves), debounceMs = 20L)
    }

    fun applyCurvePreset(points: List<CurvePoint>) {
        val doc = _uiState.value.document ?: return
        pushUndoSnapshot(doc)
        val channel = _uiState.value.activeCurveChannel
        commitDocument(doc.copy(curves = doc.curves.withChannelPoints(channel, points)))
    }

    fun resetAllCurves() {
        val doc = _uiState.value.document ?: return
        pushUndoSnapshot(doc)
        commitDocument(doc.copy(curves = CurveAdjustments()))
    }

    fun updateTone(pushUndo: Boolean = false, transform: (ToneAdjustments) -> ToneAdjustments) {
        val doc = _uiState.value.document ?: return
        if (pushUndo) pushUndoSnapshot(doc)
        commitDocument(doc.copy(tone = transform(doc.tone)), debounceMs = 20L)
    }

    fun resetToneAdjustments() {
        val doc = _uiState.value.document ?: return
        pushUndoSnapshot(doc)
        commitDocument(doc.copy(tone = ToneAdjustments()))
    }

    fun saveCustomPreset(name: String) {
        val doc = _uiState.value.document ?: return
        viewModelScope.launch {
            projectRepository.saveUserPreset(name.trim().ifBlank { "Studio Preset" }, doc.tone, doc.curves)
            _uiState.update { it.copy(snackbarMessage = "Preset saved.") }
        }
    }

    fun applySavedPreset(preset: PresetEntity) {
        val doc = _uiState.value.document ?: return
        val decoded = projectRepository.decodePreset(preset) ?: return
        pushUndoSnapshot(doc)
        commitDocument(doc.copy(tone = decoded.first, curves = decoded.second))
    }

    // --- Crop & Transform ---

    fun rotate90() {
        val doc = _uiState.value.document ?: return
        pushUndoSnapshot(doc)
        commitDocument(doc.copy(rotationDegrees = (doc.rotationDegrees + 90) % 360))
    }

    fun toggleFlipHorizontal() {
        val doc = _uiState.value.document ?: return
        pushUndoSnapshot(doc)
        commitDocument(doc.copy(flipHorizontal = !doc.flipHorizontal))
    }

    fun toggleFlipVertical() {
        val doc = _uiState.value.document ?: return
        pushUndoSnapshot(doc)
        commitDocument(doc.copy(flipVertical = !doc.flipVertical))
    }

    fun setCropRatio(ratio: AspectRatioOption) {
        val doc = _uiState.value.document ?: return
        pushUndoSnapshot(doc)
        commitDocument(doc.copy(cropRatio = ratio))
    }

    // --- AI Upscaler 2x / 4x with Before/After Split Comparison ---

    fun openUpscaleModal(factor: Int = 2) {
        generateUpscalePreview(factor)
    }

    fun generateUpscalePreview(factor: Int) {
        val doc = _uiState.value.document ?: return
        val activeLayer = doc.layers.find { it.id == doc.activeLayerId } ?: return
        val source = proxyLayerBitmaps[activeLayer.id] ?: _uiState.value.previewBitmap ?: return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    upscalePreview = UpscalePreviewState(
                        factor = factor,
                        isProcessing = true,
                        originalBitmap = source,
                        upscaledBitmap = null,
                        origWidth = source.width,
                        origHeight = source.height
                    )
                )
            }
            try {
                val res = AiUpscalerEngine.upscale(
                    source = source,
                    factor = factor,
                    deviceProfile = _deviceProfile.value,
                    activeModel = activeAiModel.value
                )
                _uiState.update {
                    it.copy(
                        upscalePreview = UpscalePreviewState(
                            factor = factor,
                            isProcessing = false,
                            originalBitmap = source,
                            upscaledBitmap = res.bitmap,
                            origWidth = res.origWidth,
                            origHeight = res.origHeight,
                            newWidth = res.newWidth,
                            newHeight = res.newHeight,
                            engineLabel = res.engineLabel
                        )
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        upscalePreview = UpscalePreviewState(
                            factor = factor,
                            isProcessing = false,
                            originalBitmap = source,
                            origWidth = source.width,
                            origHeight = source.height,
                            errorMessage = e.localizedMessage ?: "Upscale failed."
                        )
                    )
                }
            }
        }
    }

    fun applyUpscalePreview() {
        val doc = _uiState.value.document ?: return
        val state = _uiState.value.upscalePreview ?: return
        val upscaled = state.upscaledBitmap ?: return
        val activeLayer = doc.layers.find { it.id == doc.activeLayerId } ?: return

        viewModelScope.launch {
            pushUndoSnapshot(doc)
            val newFileName = "layer_${activeLayer.id}_${System.currentTimeMillis()}.png"
            projectRepository.saveLayerBitmap(doc.projectId, newFileName, upscaled)

            val proxy = ProjectRepository.scaleDownIfNeeded(upscaled, 1440)
            proxyLayerBitmaps[activeLayer.id] = proxy
            loadedLayerFileNames[activeLayer.id] = newFileName

            val updatedLayers = doc.layers.map {
                if (it.id == activeLayer.id) it.copy(imageFileName = newFileName) else it
            }
            val newCanvasW = maxOf(doc.canvasWidth, state.newWidth)
            val newCanvasH = maxOf(doc.canvasHeight, state.newHeight)

            _uiState.update {
                it.copy(
                    upscalePreview = null,
                    snackbarMessage = "${state.engineLabel} (${state.newWidth}×${state.newHeight})"
                )
            }
            commitDocument(
                doc.copy(
                    canvasWidth = newCanvasW,
                    canvasHeight = newCanvasH,
                    layers = updatedLayers
                )
            )
        }
    }

    fun dismissUpscaleModal() {
        _uiState.update { it.copy(upscalePreview = null) }
    }

    // --- In-Session Multi-Turn AI Prompting (On-Device / Cloud Gemini / ComfyUI) ---

    fun submitInSessionPrompt(prompt: String, processingStatusLabel: String) {
        val trimmed = prompt.trim()
        val doc = _uiState.value.document ?: return
        if (trimmed.isBlank()) return

        val userMsg = EditorChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = trimmed
        )
        _uiState.update { it.copy(chatMessages = it.chatMessages + userMsg) }

        val currentMode = aiExecutionMode.value
        val session = googleSession.value
        val isCloudMode = currentMode == AiExecutionMode.CLOUD_FIREBASE_AI ||
            currentMode == AiExecutionMode.CLOUD_PERSONAL_GEMINI_KEY

        if (isCloudMode && !session.isSignedIn) {
            val authErr = EditorChatMessage(
                id = UUID.randomUUID().toString(),
                isUser = false,
                text = "Sign in with Google first to use Cloud Gemini AI, or switch back to On-Device mode.",
                isError = true
            )
            _uiState.update { it.copy(chatMessages = it.chatMessages + authErr) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingAi = true, processingLabel = processingStatusLabel) }
            try {
                val hasTargetMask = aiTargetMaskBitmap != null && aiTargetMaskBitmap?.isRecycled == false
                val cloudPath = when {
                    currentMode == AiExecutionMode.CLOUD_PERSONAL_GEMINI_KEY -> CloudGeminiPath.PERSONAL_API_KEY
                    currentMode == AiExecutionMode.CLOUD_FIREBASE_AI -> CloudGeminiPath.FIREBASE_AI_LOGIC
                    else -> session.selectedPath
                }
                val personalKey = if (isCloudMode) authSessionManager.getActivePersonalApiKey() else ""

                if (currentMode == AiExecutionMode.CLOUD_PERSONAL_GEMINI_KEY && personalKey.isBlank()) {
                    throw IllegalStateException("Personal Gemini API Key is empty for ${session.email}. Add your key in Settings or switch to Firebase AI.")
                }

                val diffusionServer = findActiveOrFirstDiffusionServer()

                val plan = if (isCloudMode) {
                    cloudGeminiClient.planEditorPrompt(
                        prompt = trimmed,
                        canvasBitmap = _uiState.value.previewBitmap,
                        hasTargetMask = hasTargetMask,
                        path = cloudPath,
                        personalApiKey = personalKey
                    ).getOrThrow()
                } else {
                    localLlmRunner.planInSessionPrompt(
                        prompt = trimmed,
                        activeModel = activeAiModel.value,
                        hasLocalDiffusionServer = diffusionServer != null,
                        hasTargetMask = hasTargetMask
                    )
                }

                pushUndoSnapshot(doc, snapshotMasks = true)
                var workingDoc = doc
                val tags = mutableListOf<String>()
                var triggerUpscaleFactor: Int? = null

                for (action in plan.actions) {
                    when (action) {
                        is StudioAiAction.AdjustTone -> {
                            workingDoc = workingDoc.copy(
                                tone = workingDoc.tone.copy(
                                    exposure = action.exposure.coerceIn(-1.5f, 1.5f),
                                    contrast = action.contrast.coerceIn(-0.9f, 0.9f),
                                    highlights = action.highlights.coerceIn(-1f, 1f),
                                    shadows = action.shadows.coerceIn(-1f, 1f),
                                    saturation = action.saturation.coerceIn(-1f, 1f),
                                    vibrance = action.vibrance.coerceIn(-1f, 1f),
                                    temperature = action.temperature.coerceIn(-1f, 1f),
                                    sharpness = action.sharpness.coerceIn(0f, 1f)
                                )
                            )
                            tags += "Tone"
                        }
                        is StudioAiAction.AdjustCurves -> {
                            workingDoc = workingDoc.copy(
                                curves = workingDoc.curves.withChannelPoints(CurveChannel.MASTER, action.points)
                            )
                            tags += action.presetName
                        }
                        is StudioAiAction.ApplyFilter -> {
                            workingDoc = workingDoc.copy(
                                tone = workingDoc.tone.copy(
                                    activeFilter = action.filterPreset,
                                    filterIntensity = action.intensity
                                )
                            )
                            tags += action.filterPreset.name
                        }
                        is StudioAiAction.RemoveBackground -> {
                            workingDoc = applyOfflineBgRemovalToDoc(workingDoc)
                            tags += "BG Mask"
                        }
                        is StudioAiAction.ReplaceBackground -> {
                            workingDoc = applyOfflineBgRemovalToDoc(workingDoc)
                            val bgBitmap = LocalPromptImageEngine.generateFromPrompt(
                                prompt = action.prompt,
                                size = 1024
                            )
                            val bgLayerId = UUID.randomUUID().toString()
                            val bgFile = "layer_${bgLayerId}.png"
                            projectRepository.saveLayerBitmap(workingDoc.projectId, bgFile, bgBitmap)
                            proxyLayerBitmaps[bgLayerId] = bgBitmap
                            loadedLayerFileNames[bgLayerId] = bgFile
                            val bgLayer = EditorLayer(
                                id = bgLayerId,
                                name = "AI BG: ${action.prompt.take(14)}",
                                type = LayerType.AI_GENERATED,
                                imageFileName = bgFile,
                                visible = true,
                                opacity = 1f,
                                blendMode = LayerBlendMode.NORMAL
                            )
                            workingDoc = workingDoc.copy(layers = listOf(bgLayer) + workingDoc.layers)
                            tags += "Replace BG"
                        }
                        is StudioAiAction.RetouchClothes -> {
                            val active = workingDoc.layers.find { it.id == workingDoc.activeLayerId }
                                ?: workingDoc.layers.last()
                            val src = proxyLayerBitmaps[active.id] ?: _uiState.value.previewBitmap
                            if (src != null) {
                                val targetMask = aiTargetMaskBitmap?.takeIf { !it.isRecycled }
                                    ?: LocalAiRetouchEngine.estimateAutoZoneMask(src, AutoTargetZone.CLOTHES_TORSO)
                                val retouched = LocalAiRetouchEngine.retouchClothes(src, targetMask, action.smoothness)
                                if (targetMask !== aiTargetMaskBitmap) targetMask.recycle()
                                val newFile = "layer_${active.id}_${System.currentTimeMillis()}.png"
                                projectRepository.saveLayerBitmap(workingDoc.projectId, newFile, retouched)
                                proxyLayerBitmaps[active.id] = ProjectRepository.scaleDownIfNeeded(retouched, 1440)
                                loadedLayerFileNames[active.id] = newFile
                                workingDoc = workingDoc.copy(
                                    layers = workingDoc.layers.map {
                                        if (it.id == active.id) it.copy(imageFileName = newFile) else it
                                    }
                                )
                                tags += "Clothes Retouch"
                            }
                        }
                        is StudioAiAction.StyleHair -> {
                            val active = workingDoc.layers.find { it.id == workingDoc.activeLayerId }
                                ?: workingDoc.layers.last()
                            val src = proxyLayerBitmaps[active.id] ?: _uiState.value.previewBitmap
                            if (src != null) {
                                val targetMask = aiTargetMaskBitmap?.takeIf { !it.isRecycled }
                                    ?: LocalAiRetouchEngine.estimateAutoZoneMask(src, AutoTargetZone.HAIR_HEAD)
                                val styled = LocalAiRetouchEngine.styleHairAndGloss(
                                    src,
                                    targetMask,
                                    action.clarity,
                                    action.gloss
                                )
                                if (targetMask !== aiTargetMaskBitmap) targetMask.recycle()
                                val newFile = "layer_${active.id}_${System.currentTimeMillis()}.png"
                                projectRepository.saveLayerBitmap(workingDoc.projectId, newFile, styled)
                                proxyLayerBitmaps[active.id] = ProjectRepository.scaleDownIfNeeded(styled, 1440)
                                loadedLayerFileNames[active.id] = newFile
                                workingDoc = workingDoc.copy(
                                    layers = workingDoc.layers.map {
                                        if (it.id == active.id) it.copy(imageFileName = newFile) else it
                                    }
                                )
                                tags += "Hair Sheen"
                            }
                        }
                        is StudioAiAction.DrawOverlay -> {
                            val ref = _uiState.value.previewBitmap
                            val w = (ref?.width ?: workingDoc.canvasWidth).coerceIn(512, 1280)
                            val h = (ref?.height ?: workingDoc.canvasHeight).coerceIn(512, 1280)
                            val overlayBmp = LocalAiRetouchEngine.paintProceduralOverlayLayer(
                                width = w,
                                height = h,
                                prompt = action.prompt,
                                targetMask = aiTargetMaskBitmap
                            )
                            val newId = UUID.randomUUID().toString()
                            val fileName = "layer_${newId}.png"
                            projectRepository.saveLayerBitmap(workingDoc.projectId, fileName, overlayBmp)
                            proxyLayerBitmaps[newId] = overlayBmp
                            loadedLayerFileNames[newId] = fileName
                            val newLayer = EditorLayer(
                                id = newId,
                                name = "AI Paint: ${action.prompt.take(12)}",
                                type = LayerType.AI_GENERATED,
                                imageFileName = fileName,
                                visible = true,
                                opacity = 0.85f,
                                blendMode = LayerBlendMode.SCREEN
                            )
                            workingDoc = workingDoc.copy(
                                layers = workingDoc.layers + newLayer,
                                activeLayerId = newId
                            )
                            tags += "Paint Layer"
                        }
                        is StudioAiAction.InpaintWithLocalServer -> {
                            val server = diffusionServer
                                ?: throw IllegalStateException("No A1111 or ComfyUI server registered in AI Model Hub.")
                            val active = workingDoc.layers.find { it.id == workingDoc.activeLayerId }
                                ?: workingDoc.layers.last()
                            val src = proxyLayerBitmaps[active.id] ?: _uiState.value.previewBitmap
                                ?: throw IllegalStateException("No canvas image available for diffusion inpaint.")
                            val edited = localDiffusionClient.inpaint(
                                serverModel = server,
                                sourceBitmap = src,
                                maskBitmap = aiTargetMaskBitmap,
                                prompt = action.prompt
                            ).getOrThrow()
                            val newId = UUID.randomUUID().toString()
                            val newFile = "layer_${newId}.png"
                            projectRepository.saveLayerBitmap(workingDoc.projectId, newFile, edited)
                            proxyLayerBitmaps[newId] = ProjectRepository.scaleDownIfNeeded(edited, 1440)
                            loadedLayerFileNames[newId] = newFile
                            val newLayer = EditorLayer(
                                id = newId,
                                name = "SD: ${action.prompt.take(12)}",
                                type = LayerType.AI_GENERATED,
                                imageFileName = newFile,
                                visible = true,
                                opacity = 1f,
                                blendMode = LayerBlendMode.NORMAL
                            )
                            workingDoc = workingDoc.copy(
                                layers = workingDoc.layers + newLayer,
                                activeLayerId = newId
                            )
                            tags += server.format.name
                        }
                        is StudioAiAction.CloudGeminiImageEdit -> {
                            val active = workingDoc.layers.find { it.id == workingDoc.activeLayerId }
                            val src = (active?.let { proxyLayerBitmaps[it.id] }) ?: _uiState.value.previewBitmap
                            val edited = cloudGeminiClient.editOrGenerateImage(
                                prompt = action.prompt,
                                sourceBitmap = src,
                                targetMaskBitmap = aiTargetMaskBitmap,
                                path = cloudPath,
                                personalApiKey = personalKey
                            ).getOrThrow()
                            val newId = UUID.randomUUID().toString()
                            val newFile = "layer_${newId}.png"
                            projectRepository.saveLayerBitmap(workingDoc.projectId, newFile, edited)
                            proxyLayerBitmaps[newId] = ProjectRepository.scaleDownIfNeeded(edited, 1440)
                            loadedLayerFileNames[newId] = newFile
                            val newLayer = EditorLayer(
                                id = newId,
                                name = "Gemini: ${action.prompt.take(12)}",
                                type = LayerType.AI_GENERATED,
                                imageFileName = newFile,
                                visible = true,
                                opacity = 1f,
                                blendMode = LayerBlendMode.NORMAL
                            )
                            workingDoc = workingDoc.copy(
                                layers = workingDoc.layers + newLayer,
                                activeLayerId = newId
                            )
                            tags += "Gemini Edit"
                        }
                        is StudioAiAction.Upscale -> {
                            triggerUpscaleFactor = action.factor
                            tags += "Upscale ${action.factor}×"
                        }
                        is StudioAiAction.GenerateLayer -> {
                            val generated = LocalPromptImageEngine.generateFromPrompt(
                                prompt = action.prompt,
                                styleOverride = ProceduralArtStyle.AUTO_FROM_PROMPT,
                                size = 1024
                            )
                            val newId = UUID.randomUUID().toString()
                            val newFile = "layer_${newId}.png"
                            projectRepository.saveLayerBitmap(workingDoc.projectId, newFile, generated)
                            proxyLayerBitmaps[newId] = generated
                            loadedLayerFileNames[newId] = newFile
                            val newLayer = EditorLayer(
                                id = newId,
                                name = "AI: ${action.prompt.take(12)}",
                                type = LayerType.AI_GENERATED,
                                imageFileName = newFile,
                                visible = true,
                                opacity = 1f,
                                blendMode = LayerBlendMode.NORMAL
                            )
                            workingDoc = workingDoc.copy(
                                layers = workingDoc.layers + newLayer,
                                activeLayerId = newId
                            )
                            tags += "New Layer"
                        }
                    }
                }

                val assistantMsg = EditorChatMessage(
                    id = UUID.randomUUID().toString(),
                    isUser = false,
                    text = plan.assistantReply,
                    engineBadge = plan.engineLabel,
                    actionTags = tags.distinct(),
                    canUndoAction = undoStack.isNotEmpty()
                )
                _uiState.update {
                    it.copy(
                        isProcessingAi = false,
                        processingLabel = null,
                        chatMessages = it.chatMessages + assistantMsg,
                        snackbarMessage = plan.assistantReply
                    )
                }
                commitDocument(workingDoc)
                triggerUpscaleFactor?.let { factor ->
                    openUpscaleModal(factor)
                }
            } catch (e: Exception) {
                val errText = e.localizedMessage ?: "AI prompt execution failed."
                val errMsg = EditorChatMessage(
                    id = UUID.randomUUID().toString(),
                    isUser = false,
                    text = errText,
                    isError = true
                )
                _uiState.update {
                    it.copy(
                        isProcessingAi = false,
                        processingLabel = null,
                        chatMessages = it.chatMessages + errMsg,
                        errorMessage = errText
                    )
                }
            }
        }
    }

    fun undoLastAiChatAction() {
        undo()
    }

    private suspend fun applyOfflineBgRemovalToDoc(doc: ProjectDocumentState): ProjectDocumentState {
        val activeLayer = doc.layers.find { it.id == doc.activeLayerId } ?: return doc
        val sourceBitmap = proxyLayerBitmaps[activeLayer.id] ?: return doc
        val result = OfflineBgRemover.removeBackground(sourceBitmap)
        val mutableMask = result.maskBitmap.copy(Bitmap.Config.ARGB_8888, true)
        if (mutableMask !== result.maskBitmap) result.maskBitmap.recycle()

        proxyMaskBitmaps[activeLayer.id]?.recycle()
        proxyMaskBitmaps[activeLayer.id] = mutableMask

        val maskName = activeLayer.maskFileName ?: "mask_${activeLayer.id}.png"
        projectRepository.saveLayerBitmap(doc.projectId, maskName, mutableMask)
        return doc.copy(
            layers = doc.layers.map {
                if (it.id == activeLayer.id) it.copy(maskFileName = maskName, maskInverted = false) else it
            }
        )
    }

    private fun findActiveOrFirstDiffusionServer(): InstalledAiModel? {
        val active = activeAiModel.value
        if (active != null && (active.format == ModelFormat.A1111_SERVER || active.format == ModelFormat.COMFYUI_SERVER)) {
            return active
        }
        return installedModels.value.firstOrNull {
            it.format == ModelFormat.A1111_SERVER || it.format == ModelFormat.COMFYUI_SERVER
        }
    }

    // --- Offline AI Studio Panel Actions ---

    fun runOfflineBackgroundRemoval(statusLabel: String) {
        val doc = _uiState.value.document ?: return
        val activeLayer = doc.layers.find { it.id == doc.activeLayerId } ?: return
        val sourceBitmap = proxyLayerBitmaps[activeLayer.id] ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingAi = true, processingLabel = statusLabel) }
            try {
                pushUndoSnapshot(doc, snapshotMasks = true)
                val result = OfflineBgRemover.removeBackground(sourceBitmap)
                val mutableMask = result.maskBitmap.copy(Bitmap.Config.ARGB_8888, true)
                if (mutableMask !== result.maskBitmap) result.maskBitmap.recycle()

                proxyMaskBitmaps[activeLayer.id]?.recycle()
                proxyMaskBitmaps[activeLayer.id] = mutableMask

                val maskName = activeLayer.maskFileName ?: "mask_${activeLayer.id}.png"
                projectRepository.saveLayerBitmap(doc.projectId, maskName, mutableMask)

                val updatedLayers = doc.layers.map {
                    if (it.id == activeLayer.id) it.copy(maskFileName = maskName, maskInverted = false) else it
                }
                _uiState.update {
                    it.copy(
                        isProcessingAi = false,
                        processingLabel = null,
                        snackbarMessage = "Mask ready (${result.methodUsed.name})"
                    )
                }
                commitDocument(doc.copy(layers = updatedLayers))
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isProcessingAi = false,
                        processingLabel = null,
                        errorMessage = e.localizedMessage ?: "Background removal failed."
                    )
                }
            }
        }
    }

    fun runOneTapDetailEnhance(statusLabel: String) {
        val doc = _uiState.value.document ?: return
        val basePreview = _uiState.value.previewBitmap ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingAi = true, processingLabel = statusLabel) }
            val result = withContext(Dispatchers.Default) {
                OneTapEnhancer.analyzeAndEnhance(basePreview, doc.tone)
            }
            pushUndoSnapshot(doc)
            _uiState.update {
                it.copy(
                    isProcessingAi = false,
                    processingLabel = null,
                    snackbarMessage = "1-Tap AI Enhance applied"
                )
            }
            commitDocument(doc.copy(tone = result.tone, curves = result.curves))
        }
    }

    fun generateLayerFromPrompt(
        prompt: String,
        style: ProceduralArtStyle,
        statusLabel: String
    ) {
        val doc = _uiState.value.document ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingAi = true, processingLabel = statusLabel) }
            try {
                val activeModel = activeAiModel.value
                val finalPrompt = if (activeModel != null) {
                    localLlmRunner.generateStudioRecipe(prompt, activeModel).recipe.enhancedPrompt
                } else {
                    prompt
                }
                val generated = LocalPromptImageEngine.generateFromPrompt(
                    prompt = finalPrompt,
                    styleOverride = style,
                    size = 1024
                )
                pushUndoSnapshot(doc)
                val layerId = UUID.randomUUID().toString()
                val fileName = "layer_${layerId}.png"
                projectRepository.saveLayerBitmap(doc.projectId, fileName, generated)
                proxyLayerBitmaps[layerId] = generated
                loadedLayerFileNames[layerId] = fileName

                val newLayer = EditorLayer(
                    id = layerId,
                    name = "AI: ${prompt.take(16).ifBlank { "Art" }}",
                    type = LayerType.AI_GENERATED,
                    imageFileName = fileName,
                    visible = true,
                    opacity = 1f,
                    blendMode = LayerBlendMode.NORMAL
                )
                _uiState.update {
                    it.copy(
                        isProcessingAi = false,
                        processingLabel = null,
                        snackbarMessage = "AI layer added"
                    )
                }
                commitDocument(doc.copy(layers = doc.layers + newLayer, activeLayerId = layerId))
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isProcessingAi = false,
                        processingLabel = null,
                        errorMessage = e.localizedMessage ?: "Prompt generation failed."
                    )
                }
            }
        }
    }

    fun applyAiGradingGoal(goal: String, statusLabel: String) {
        val doc = _uiState.value.document ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingAi = true, processingLabel = statusLabel) }
            try {
                val output = localLlmRunner.generateStudioRecipe(goal, activeAiModel.value)
                val recipe = output.recipe
                val filterPreset = runCatching {
                    FilterPreset.valueOf(recipe.filterPreset)
                }.getOrDefault(FilterPreset.NONE)

                pushUndoSnapshot(doc)
                val updatedTone = doc.tone.copy(
                    exposure = recipe.exposure.coerceIn(-1.5f, 1.5f),
                    contrast = recipe.contrast.coerceIn(-0.9f, 0.9f),
                    highlights = recipe.highlights.coerceIn(-1f, 1f),
                    shadows = recipe.shadows.coerceIn(-1f, 1f),
                    saturation = recipe.saturation.coerceIn(-1f, 1f),
                    vibrance = recipe.vibrance.coerceIn(-1f, 1f),
                    temperature = recipe.temperature.coerceIn(-1f, 1f),
                    sharpness = recipe.sharpness.coerceIn(0f, 1f),
                    activeFilter = filterPreset,
                    filterIntensity = 0.85f
                )
                _uiState.update {
                    it.copy(
                        isProcessingAi = false,
                        processingLabel = null,
                        snackbarMessage = "${output.engineLabel}: ${recipe.summary}"
                    )
                }
                commitDocument(doc.copy(tone = updatedTone))
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isProcessingAi = false,
                        processingLabel = null,
                        errorMessage = e.localizedMessage ?: "AI grading failed."
                    )
                }
            }
        }
    }

    // --- Export ---

    fun exportProject(format: ExportFormat, successLabel: String, failLabel: String) {
        val doc = _uiState.value.document ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            val exportedUri = withContext(Dispatchers.Default) {
                val fullLayers = mutableMapOf<String, Bitmap>()
                val fullMasks = mutableMapOf<String, Bitmap>()
                for (layer in doc.layers) {
                    if (!layer.visible) continue
                    layer.imageFileName?.let { fname ->
                        projectRepository.loadLayerBitmap(doc.projectId, fname, maxDimension = null)
                            ?.let { fullLayers[layer.id] = it }
                    }
                    layer.maskFileName?.let { mname ->
                        projectRepository.loadLayerBitmap(doc.projectId, mname, maxDimension = null)
                            ?.let { fullMasks[layer.id] = it }
                    }
                }
                val finalBitmap = LayerCompositor.compose(
                    document = doc,
                    layerBitmaps = fullLayers,
                    maskBitmaps = fullMasks,
                    maxOutputDimension = 3200,
                    bypassAdjustments = false
                )
                fullLayers.values.forEach { if (!it.isRecycled) it.recycle() }
                fullMasks.values.forEach { if (!it.isRecycled) it.recycle() }
                val uri = projectRepository.exportToGallery(finalBitmap, doc.title, format)
                finalBitmap.recycle()
                uri
            }
            _uiState.update {
                it.copy(
                    isExporting = false,
                    snackbarMessage = if (exportedUri != null) successLabel else null,
                    errorMessage = if (exportedUri == null) failLabel else null
                )
            }
        }
    }

    private fun commitDocument(newDoc: ProjectDocumentState, debounceMs: Long = 0L) {
        _uiState.update { it.copy(document = newDoc) }
        scheduleRender(debounceMs = debounceMs, saveAfter = true)
    }

    private fun scheduleRender(debounceMs: Long, saveAfter: Boolean) {
        renderJob?.cancel()
        renderJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            val doc = _uiState.value.document ?: return@launch
            val (rendered, original, hist) = withContext(Dispatchers.Default) {
                val layersCopy = proxyLayerBitmaps.toMap()
                val masksCopy = proxyMaskBitmaps.toMap()
                val composed = LayerCompositor.compose(
                    document = doc,
                    layerBitmaps = layersCopy,
                    maskBitmaps = masksCopy,
                    maxOutputDimension = 1280,
                    bypassAdjustments = false
                )
                val baseOnly = LayerCompositor.compose(
                    document = doc,
                    layerBitmaps = layersCopy,
                    maskBitmaps = emptyMap(),
                    maxOutputDimension = 1280,
                    bypassAdjustments = true
                )
                val histogram = CurveLutEngine.computeHistogram(composed)
                Triple(composed, baseOnly, histogram)
            }
            _uiState.update {
                it.copy(
                    previewBitmap = rendered,
                    compareOriginalBitmap = original,
                    histogram = hist
                )
            }
            if (saveAfter) {
                projectRepository.saveProject(doc, rendered)
            }
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(snackbarMessage = null, errorMessage = null) }
    }

    private fun clearBitmaps() {
        proxyLayerBitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
        proxyLayerBitmaps.clear()
        loadedLayerFileNames.clear()
        proxyMaskBitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
        proxyMaskBitmaps.clear()
        maskHistory.values.forEach { map ->
            map.values.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    override fun onCleared() {
        super.onCleared()
        clearBitmaps()
        aiTargetMaskBitmap?.recycle()
        aiTargetMaskBitmap = null
        localLlmRunner.release()
    }
}
