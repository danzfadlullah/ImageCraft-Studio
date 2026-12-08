package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.ExportFormat
import com.example.data.local.PresetEntity
import com.example.engine.image.ProceduralArtStyle
import com.example.model.EditorToolMode
import com.example.model.InstalledAiModel
import com.example.ui.components.AdjustAndFiltersPanel
import com.example.ui.components.AiCoPilotDrawerSheet
import com.example.ui.components.AiStudioPanel
import com.example.ui.components.CropTransformPanel
import com.example.ui.components.CurvesPanel
import com.example.ui.components.FloatingAiPromptBar
import com.example.ui.components.InteractiveCanvas
import com.example.ui.components.LayersPanel
import com.example.ui.components.MaskBrushPanel
import com.example.ui.components.UpscaleCompareDialog
import com.example.ui.theme.LocalStudioUiConfig
import com.example.ui.viewmodel.EditorUiState
import com.example.ui.viewmodel.EditorViewModel
import kotlin.math.roundToInt

private data class DockTabItem(
    val mode: EditorToolMode,
    val labelRes: Int,
    val icon: ImageVector
)

@Composable
fun EditorWorkspaceScreen(
    uiState: EditorUiState,
    activeAiModel: InstalledAiModel?,
    userPresets: List<PresetEntity>,
    viewModel: EditorViewModel,
    onBack: () -> Unit,
    onOpenModelHub: () -> Unit
) {
    BackHandler { onBack() }

    val uiConfig = LocalStudioUiConfig.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showExportDialog by remember { mutableStateOf(false) }
    var showChatDrawer by remember { mutableStateOf(false) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var promptDraft by remember { mutableStateOf("") }

    val aiExecutionMode by viewModel.aiExecutionMode.collectAsStateWithLifecycle()
    val googleSession by viewModel.googleSession.collectAsStateWithLifecycle()
    val deviceProfile by viewModel.deviceProfile.collectAsStateWithLifecycle()

    val removingBgLabel = stringResource(R.string.status_removing_bg)
    val enhancingLabel = stringResource(R.string.status_enhancing)
    val generatingArtLabel = stringResource(R.string.status_generating_art)
    val coloristLabel = stringResource(R.string.status_ai_colorist)
    val promptRunningLabel = stringResource(R.string.status_ai_prompt_running)
    val exportOkLabel = stringResource(R.string.export_success)
    val exportFailLabel = stringResource(R.string.export_failed)

    LaunchedEffect(uiState.snackbarMessage, uiState.errorMessage) {
        val msg = uiState.errorMessage ?: uiState.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearFeedback()
        }
    }

    val dockTabs = remember {
        listOf(
            DockTabItem(EditorToolMode.LAYERS, R.string.tool_layers, Icons.Default.Layers),
            DockTabItem(EditorToolMode.CURVES, R.string.tool_curves, Icons.Default.ShowChart),
            DockTabItem(EditorToolMode.ADJUST, R.string.tool_adjust, Icons.Default.Tune),
            DockTabItem(EditorToolMode.AI_STUDIO, R.string.tool_ai_studio, Icons.Default.AutoAwesome),
            DockTabItem(EditorToolMode.CROP_TRANSFORM, R.string.tool_crop, Icons.Default.Crop)
        )
    }

    val selectedDockTab = when (uiState.activeTool) {
        EditorToolMode.MASK_BRUSH, EditorToolMode.AI_TARGET_BRUSH -> EditorToolMode.LAYERS
        EditorToolMode.FILTERS -> EditorToolMode.ADJUST
        else -> uiState.activeTool
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.size(48.dp).testTag("editor_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(
                        onClick = { viewModel.undo() },
                        enabled = uiState.canUndo,
                        modifier = Modifier.size(44.dp).testTag("undo_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Undo,
                            contentDescription = stringResource(R.string.action_undo),
                            tint = if (uiState.canUndo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                    }
                    IconButton(
                        onClick = { viewModel.redo() },
                        enabled = uiState.canRedo,
                        modifier = Modifier.size(44.dp).testTag("redo_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Redo,
                            contentDescription = stringResource(R.string.action_redo),
                            tint = if (uiState.canRedo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "${(zoomScale * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onPress = {
                                        viewModel.setComparing(true)
                                        tryAwaitRelease()
                                        viewModel.setComparing(false)
                                    }
                                )
                            }
                            .testTag("compare_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Compare,
                            contentDescription = stringResource(R.string.action_compare),
                            tint = if (uiState.isComparing) uiConfig.accentGold else MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Button(
                        onClick = { showExportDialog = true },
                        modifier = Modifier.height(40.dp).testTag("export_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_export),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWide = maxWidth >= 720.dp
            val doc = uiState.document

            if (uiState.isLoading || doc == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (isWide) {
                // Expanded Tablet / Foldable Side-by-Side Canonical Layout
                Row(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        InteractiveCanvas(
                            previewBitmap = uiState.previewBitmap,
                            compareOriginalBitmap = uiState.compareOriginalBitmap,
                            isComparing = uiState.isComparing,
                            isMaskBrushActive = uiState.activeTool == EditorToolMode.MASK_BRUSH,
                            isAiTargetBrushActive = uiState.activeTool == EditorToolMode.AI_TARGET_BRUSH,
                            aiTargetMaskBitmap = uiState.targetMaskOverlayBitmap,
                            targetMaskVersion = uiState.targetMaskVersion,
                            maskBrushConfig = uiState.maskBrush,
                            onBeginMaskStroke = { viewModel.beginMaskStroke() },
                            onPaintMaskStroke = { x, y -> viewModel.paintMaskStroke(x, y) },
                            onEndMaskStroke = { viewModel.endMaskStroke() },
                            onBeginAiTargetStroke = { viewModel.beginAiTargetStroke() },
                            onPaintAiTargetStroke = { x, y -> viewModel.paintAiTargetStroke(x, y) },
                            onEndAiTargetStroke = { viewModel.endAiTargetStroke() },
                            onZoomChanged = { zoomScale = it }
                        )

                        FloatingAiPromptBar(
                            promptText = promptDraft,
                            onPromptChange = { promptDraft = it },
                            aiExecutionMode = aiExecutionMode,
                            googleSession = googleSession,
                            deviceProfile = deviceProfile,
                            isAiTargetBrushActive = uiState.activeTool == EditorToolMode.AI_TARGET_BRUSH,
                            hasTargetMask = uiState.hasTargetMask,
                            chatCount = uiState.chatMessages.size,
                            onSelectMode = { viewModel.setAiExecutionMode(it) },
                            onSignInGoogle = { act -> viewModel.signInWithGoogle(act) },
                            onToggleTargetBrush = { viewModel.toggleAiTargetBrush() },
                            onClearTargetMask = { viewModel.clearAiTargetMask() },
                            onSendPrompt = {
                                val text = promptDraft
                                promptDraft = ""
                                viewModel.submitInSessionPrompt(text, promptRunningLabel)
                            },
                            onOpenChatDrawer = { showChatDrawer = true },
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.width(350.dp).fillMaxHeight()
                    ) {
                        ToolDockContent(
                            uiState = uiState,
                            activeAiModel = activeAiModel,
                            userPresets = userPresets,
                            viewModel = viewModel,
                            removingBgLabel = removingBgLabel,
                            enhancingLabel = enhancingLabel,
                            generatingArtLabel = generatingArtLabel,
                            coloristLabel = coloristLabel,
                            onOpenModelHub = onOpenModelHub
                        )
                    }
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.background,
                        modifier = Modifier.navigationBarsPadding()
                    ) {
                        dockTabs.forEach { item ->
                            NavigationRailItem(
                                selected = selectedDockTab == item.mode,
                                onClick = { viewModel.selectTool(item.mode) },
                                icon = { Icon(item.icon, contentDescription = stringResource(item.labelRes)) },
                                label = { Text(stringResource(item.labelRes), maxLines = 1) }
                            )
                        }
                    }
                }
            } else {
                // Compact Handheld Studio Layout
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        InteractiveCanvas(
                            previewBitmap = uiState.previewBitmap,
                            compareOriginalBitmap = uiState.compareOriginalBitmap,
                            isComparing = uiState.isComparing,
                            isMaskBrushActive = uiState.activeTool == EditorToolMode.MASK_BRUSH,
                            isAiTargetBrushActive = uiState.activeTool == EditorToolMode.AI_TARGET_BRUSH,
                            aiTargetMaskBitmap = uiState.targetMaskOverlayBitmap,
                            targetMaskVersion = uiState.targetMaskVersion,
                            maskBrushConfig = uiState.maskBrush,
                            onBeginMaskStroke = { viewModel.beginMaskStroke() },
                            onPaintMaskStroke = { x, y -> viewModel.paintMaskStroke(x, y) },
                            onEndMaskStroke = { viewModel.endMaskStroke() },
                            onBeginAiTargetStroke = { viewModel.beginAiTargetStroke() },
                            onPaintAiTargetStroke = { x, y -> viewModel.paintAiTargetStroke(x, y) },
                            onEndAiTargetStroke = { viewModel.endAiTargetStroke() },
                            onZoomChanged = { zoomScale = it }
                        )

                        if (uiState.isComparing) {
                            Surface(
                                color = uiConfig.accentGold,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 10.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.badge_original_before),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        FloatingAiPromptBar(
                            promptText = promptDraft,
                            onPromptChange = { promptDraft = it },
                            aiExecutionMode = aiExecutionMode,
                            googleSession = googleSession,
                            deviceProfile = deviceProfile,
                            isAiTargetBrushActive = uiState.activeTool == EditorToolMode.AI_TARGET_BRUSH,
                            hasTargetMask = uiState.hasTargetMask,
                            chatCount = uiState.chatMessages.size,
                            onSelectMode = { viewModel.setAiExecutionMode(it) },
                            onSignInGoogle = { act -> viewModel.signInWithGoogle(act) },
                            onToggleTargetBrush = { viewModel.toggleAiTargetBrush() },
                            onClearTargetMask = { viewModel.clearAiTargetMask() },
                            onSendPrompt = {
                                val text = promptDraft
                                promptDraft = ""
                                viewModel.submitInSessionPrompt(text, promptRunningLabel)
                            },
                            onOpenChatDrawer = { showChatDrawer = true },
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            ToolDockContent(
                                uiState = uiState,
                                activeAiModel = activeAiModel,
                                userPresets = userPresets,
                                viewModel = viewModel,
                                removingBgLabel = removingBgLabel,
                                enhancingLabel = enhancingLabel,
                                generatingArtLabel = generatingArtLabel,
                                coloristLabel = coloristLabel,
                                onOpenModelHub = onOpenModelHub
                            )
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.background,
                                modifier = Modifier.navigationBarsPadding()
                            ) {
                                dockTabs.forEach { item ->
                                    NavigationBarItem(
                                        selected = selectedDockTab == item.mode,
                                        onClick = { viewModel.selectTool(item.mode) },
                                        icon = {
                                            Icon(
                                                imageVector = item.icon,
                                                contentDescription = stringResource(item.labelRes)
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = stringResource(item.labelRes),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        modifier = Modifier.testTag("dock_tab_${item.mode.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (uiState.isProcessingAi || uiState.isExporting) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = MaterialTheme.shapes.large,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            CircularProgressIndicator(
                                color = uiConfig.accentGold,
                                modifier = Modifier.size(26.dp),
                                strokeWidth = 3.dp
                            )
                            Text(
                                text = uiState.processingLabel ?: stringResource(R.string.status_exporting),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }

    if (showChatDrawer) {
        AiCoPilotDrawerSheet(
            messages = uiState.chatMessages,
            promptText = promptDraft,
            onPromptChange = { promptDraft = it },
            aiExecutionMode = aiExecutionMode,
            googleSession = googleSession,
            onSelectMode = { viewModel.setAiExecutionMode(it) },
            onSignInGoogle = { act -> viewModel.signInWithGoogle(act) },
            onSendPrompt = { txt ->
                promptDraft = ""
                viewModel.submitInSessionPrompt(txt, promptRunningLabel)
            },
            onUndoLast = { viewModel.undoLastAiChatAction() },
            onDismiss = { showChatDrawer = false }
        )
    }

    uiState.upscalePreview?.let { upscaleState ->
        UpscaleCompareDialog(
            state = upscaleState,
            onSelectFactor = { f -> viewModel.generateUpscalePreview(f) },
            onApply = { viewModel.applyUpscalePreview() },
            onDismiss = { viewModel.dismissUpscaleModal() }
        )
    }

    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.export_dialog_title), color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.export_dialog_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            showExportDialog = false
                            viewModel.exportProject(ExportFormat.PNG, exportOkLabel, exportFailLabel)
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("export_png_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text(stringResource(R.string.export_png_label))
                    }
                    OutlinedButton(
                        onClick = {
                            showExportDialog = false
                            viewModel.exportProject(ExportFormat.JPEG, exportOkLabel, exportFailLabel)
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("export_jpg_button")
                    ) {
                        Text(stringResource(R.string.export_jpg_label))
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showExportDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun ToolDockContent(
    uiState: EditorUiState,
    activeAiModel: InstalledAiModel?,
    userPresets: List<PresetEntity>,
    viewModel: EditorViewModel,
    removingBgLabel: String,
    enhancingLabel: String,
    generatingArtLabel: String,
    coloristLabel: String,
    onOpenModelHub: () -> Unit
) {
    val doc = uiState.document ?: return
    val activeLayer = doc.layers.find { it.id == doc.activeLayerId }
    val uiConfig = LocalStudioUiConfig.current

    AnimatedContent(targetState = uiState.activeTool, label = "tool_dock") { tool ->
        when (tool) {
            EditorToolMode.LAYERS, EditorToolMode.AI_TARGET_BRUSH -> LayersPanel(
                document = doc,
                onSelectLayer = { viewModel.selectLayer(it) },
                onToggleVisibility = { viewModel.toggleLayerVisibility(it) },
                onOpacityChange = { id, op -> viewModel.updateLayerOpacity(id, op) },
                onOpacityDragStart = { viewModel.commitLayerOpacityUndoBaseline(it) },
                onBlendModeChange = { id, mode -> viewModel.updateLayerBlendMode(id, mode) },
                onMoveLayer = { id, dir -> viewModel.moveLayer(id, dir) },
                onDeleteLayer = { viewModel.deleteLayer(it) },
                onAddPhotoLayer = { uri, name -> viewModel.addPhotoLayerFromUri(uri, name) },
                onAddSolidBackdrop = { color, name -> viewModel.addSolidBackdropLayer(color, name) },
                onOpenMaskBrush = { viewModel.selectTool(EditorToolMode.MASK_BRUSH) }
            )
            EditorToolMode.MASK_BRUSH -> Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.tool_mask_brush),
                        style = MaterialTheme.typography.titleSmall,
                        color = uiConfig.accentGold
                    )
                    TextButton(onClick = { viewModel.selectTool(EditorToolMode.LAYERS) }) {
                        Text(stringResource(R.string.action_done), color = MaterialTheme.colorScheme.primary)
                    }
                }
                MaskBrushPanel(
                    brushConfig = uiState.maskBrush,
                    hasMask = activeLayer?.maskFileName != null,
                    onUpdateBrush = { viewModel.updateMaskBrush(it) },
                    onInvertMask = { viewModel.invertActiveLayerMask() },
                    onClearMask = { viewModel.clearActiveLayerMask() }
                )
            }
            EditorToolMode.CURVES -> CurvesPanel(
                curves = doc.curves,
                activeChannel = uiState.activeCurveChannel,
                histogram = uiState.histogram,
                onSelectChannel = { viewModel.selectCurveChannel(it) },
                onUpdateChannelPoints = { ch, pts, push -> viewModel.updateCurvePoints(ch, pts, push) },
                onApplyPreset = { pts -> viewModel.applyCurvePreset(pts) },
                onResetAll = { viewModel.resetAllCurves() }
            )
            EditorToolMode.ADJUST, EditorToolMode.FILTERS -> AdjustAndFiltersPanel(
                tone = doc.tone,
                userPresets = userPresets,
                startOnFilters = tool == EditorToolMode.FILTERS,
                onUpdateTone = { push, tr -> viewModel.updateTone(push, tr) },
                onResetTone = { viewModel.resetToneAdjustments() },
                onSavePreset = { viewModel.saveCustomPreset(it) },
                onApplyUserPreset = { viewModel.applySavedPreset(it) }
            )
            EditorToolMode.AI_STUDIO -> AiStudioPanel(
                activeAiModel = activeAiModel,
                onAutoRemoveBackground = { viewModel.runOfflineBackgroundRemoval(removingBgLabel) },
                onOneTapEnhance = { viewModel.runOneTapDetailEnhance(enhancingLabel) },
                onOpenUpscaler = { viewModel.openUpscaleModal(2) },
                onGenerateLayerFromPrompt = { prompt, style ->
                    viewModel.generateLayerFromPrompt(prompt, style, generatingArtLabel)
                },
                onApplyAiGradingGoal = { goal ->
                    viewModel.applyAiGradingGoal(goal, coloristLabel)
                },
                onOpenModelHub = onOpenModelHub
            )
            EditorToolMode.CROP_TRANSFORM -> CropTransformPanel(
                selectedRatio = doc.cropRatio,
                onRotate90 = { viewModel.rotate90() },
                onFlipH = { viewModel.toggleFlipHorizontal() },
                onFlipV = { viewModel.toggleFlipVertical() },
                onSelectRatio = { viewModel.setCropRatio(it) }
            )
        }
    }
}
