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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.ExportFormat
import com.example.data.local.PresetEntity
import com.example.model.EditorToolMode
import com.example.ui.components.AdjustAndFiltersPanel
import com.example.ui.components.AllInOneAiFab
import com.example.ui.components.AllInOneAiPromptSheet
import com.example.ui.components.CropTransformPanel
import com.example.ui.components.CurvesPanel
import com.example.ui.components.InteractiveCanvas
import com.example.ui.components.LayersPanel
import com.example.ui.components.MaskBrushPanel
import com.example.ui.components.TelemetryLiveCard
import com.example.engine.ai.TelemetryMonitor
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
    userPresets: List<PresetEntity>,
    viewModel: EditorViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val uiConfig = LocalStudioUiConfig.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showExportDialog by remember { mutableStateOf(false) }
    var showAiSheet by remember { mutableStateOf(false) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var promptDraft by remember { mutableStateOf("") }

    val aiExecutionMode by viewModel.aiExecutionMode.collectAsStateWithLifecycle()
    val googleSession by viewModel.googleSession.collectAsStateWithLifecycle()
    val hudConfig by TelemetryMonitor.hudConfig.collectAsState()
    var hudOffset by remember { mutableStateOf(IntOffset.Zero) }
    var hudCardSize by remember { mutableStateOf(IntSize.Zero) }
    var hudContainerSize by remember { mutableStateOf(IntSize.Zero) }

    val promptRunningLabel = stringResource(R.string.status_ai_prompt_running)
    val offlineGuidanceFormat = stringResource(R.string.ai_offline_object_guidance_format)
    val exportOkLabel = stringResource(R.string.export_success)
    val exportFailLabel = stringResource(R.string.export_failed)

    LaunchedEffect(uiState.pendingOnlineRetryPrompt) {
        if (uiState.pendingOnlineRetryPrompt != null) {
            showAiSheet = true
        }
    }

    LaunchedEffect(uiState.isProcessingAi) {
        if (uiState.isProcessingAi) {
            showAiSheet = false
        }
    }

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
            DockTabItem(EditorToolMode.CROP_TRANSFORM, R.string.tool_crop, Icons.Default.Crop)
        )
    }

    val selectedDockTab = when (uiState.activeTool) {
        EditorToolMode.MASK_BRUSH -> EditorToolMode.LAYERS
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
                        modifier = Modifier.size(48.dp).testTag("undo_button")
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
                        modifier = Modifier.size(48.dp).testTag("redo_button")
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
                            .size(48.dp)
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
                        modifier = Modifier.height(42.dp).testTag("export_button"),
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
                .onSizeChanged { hudContainerSize = it }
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
                            maskBrushConfig = uiState.maskBrush,
                            onBeginMaskStroke = { viewModel.beginMaskStroke() },
                            onPaintMaskStroke = { x, y -> viewModel.paintMaskStroke(x, y) },
                            onEndMaskStroke = { viewModel.endMaskStroke() },
                            onZoomChanged = { zoomScale = it }
                        )

                        AllInOneAiFab(
                            onClick = { showAiSheet = true },
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(16.dp)
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.width(350.dp).fillMaxHeight()
                    ) {
                        ToolDockContent(
                            uiState = uiState,
                            userPresets = userPresets,
                            viewModel = viewModel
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
                            maskBrushConfig = uiState.maskBrush,
                            onBeginMaskStroke = { viewModel.beginMaskStroke() },
                            onPaintMaskStroke = { x, y -> viewModel.paintMaskStroke(x, y) },
                            onEndMaskStroke = { viewModel.endMaskStroke() },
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

                        AllInOneAiFab(
                            onClick = { showAiSheet = true },
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(14.dp)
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
                                userPresets = userPresets,
                                viewModel = viewModel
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
                            TextButton(onClick = { viewModel.cancelAiGeneration() }) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        }
                    }
                }
            }
            TelemetryLiveCard(
                modifier = Modifier
                    .align(
                        when (hudConfig.position) {
                            com.example.engine.ai.HudPosition.TOP_START -> Alignment.TopStart
                            com.example.engine.ai.HudPosition.TOP_END -> Alignment.TopEnd
                            com.example.engine.ai.HudPosition.BOTTOM_START -> Alignment.BottomStart
                            com.example.engine.ai.HudPosition.BOTTOM_END -> Alignment.BottomEnd
                        }
                    )
                    .offset { hudOffset }
                    .onSizeChanged { hudCardSize = it }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDrag = { change, dragAmount ->
                                change.consume()
                                hudOffset += IntOffset(dragAmount.x.roundToInt(), dragAmount.y.roundToInt())
                            },
                            onDragEnd = {
                                val container = hudContainerSize
                                val card = hudCardSize
                                if (container.width > 0 && card.width > 0) {
                                    val originX = when (hudConfig.position) {
                                        com.example.engine.ai.HudPosition.TOP_START,
                                        com.example.engine.ai.HudPosition.BOTTOM_START -> 0
                                        com.example.engine.ai.HudPosition.TOP_END,
                                        com.example.engine.ai.HudPosition.BOTTOM_END -> container.width - card.width
                                    }
                                    val originY = when (hudConfig.position) {
                                        com.example.engine.ai.HudPosition.TOP_START,
                                        com.example.engine.ai.HudPosition.TOP_END -> 0
                                        com.example.engine.ai.HudPosition.BOTTOM_START,
                                        com.example.engine.ai.HudPosition.BOTTOM_END -> container.height - card.height
                                    }
                                    val centerX = originX + hudOffset.x + card.width / 2
                                    val centerY = originY + hudOffset.y + card.height / 2
                                    val corner = when {
                                        centerY < container.height / 2 ->
                                            if (centerX < container.width / 2) {
                                                com.example.engine.ai.HudPosition.TOP_START
                                            } else {
                                                com.example.engine.ai.HudPosition.TOP_END
                                            }
                                        else ->
                                            if (centerX < container.width / 2) {
                                                com.example.engine.ai.HudPosition.BOTTOM_START
                                            } else {
                                                com.example.engine.ai.HudPosition.BOTTOM_END
                                            }
                                    }
                                    viewModel.setHudPosition(corner)
                                }
                                hudOffset = IntOffset.Zero
                            },
                            onDragCancel = { hudOffset = IntOffset.Zero }
                        )
                    }
                    .padding(16.dp)
                    .widthIn(max = 320.dp)
            )
        }
    }

    if (showAiSheet) {
        AllInOneAiPromptSheet(
            messages = uiState.chatMessages,
            promptText = promptDraft,
            onPromptChange = { promptDraft = it },
            isOnlineMode = aiExecutionMode.isOnline,
            pendingOnlineRetryPrompt = uiState.pendingOnlineRetryPrompt,
            googleSession = googleSession,
            onToggleOnline = { online -> viewModel.setOnlineAiEnabled(online) },
            onSignInGoogle = { act ->
                viewModel.signInWithGoogle(
                    activity = act,
                    switchToCloudAfter = true,
                    processingStatusLabel = promptRunningLabel,
                    offlineRequiresOnlineFormat = offlineGuidanceFormat
                )
            },
            onSwitchToOnlineAndRetry = {
                viewModel.switchToOnlineAndRetryPendingPrompt(
                    processingStatusLabel = promptRunningLabel,
                    offlineRequiresOnlineFormat = offlineGuidanceFormat
                )
            },
            onDismissOnlineGuidance = { viewModel.dismissPendingOnlineRetry() },
            onSendPrompt = { txt ->
                promptDraft = ""
                showAiSheet = false
                viewModel.submitAllInOnePrompt(
                    prompt = txt,
                    processingStatusLabel = promptRunningLabel,
                    offlineRequiresOnlineFormat = offlineGuidanceFormat
                )
            },
            onUndoLast = { viewModel.undoLastAiAction() },
            onDismiss = { showAiSheet = false }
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
    userPresets: List<PresetEntity>,
    viewModel: EditorViewModel
) {
    val doc = uiState.document ?: return
    val activeLayer = doc.layers.find { it.id == doc.activeLayerId }
    val uiConfig = LocalStudioUiConfig.current

    AnimatedContent(targetState = uiState.activeTool, label = "tool_dock") { tool ->
        when (tool) {
            EditorToolMode.LAYERS -> LayersPanel(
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
