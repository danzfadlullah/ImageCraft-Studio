package com.example.ui.screens

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.ProjectEntity
import com.example.model.CloudGeminiPath
import com.example.model.DeviceCapabilityProfile
import com.example.model.GoogleAccountSession
import com.example.model.InstalledAiModel
import com.example.model.StudioThemeStyle
import com.example.model.ThemeBrightnessMode
import com.example.ui.components.StudioSettingsDialog
import com.example.ui.components.TelemetryLiveCard
import com.example.ui.theme.LocalStudioUiConfig
import com.example.ui.viewmodel.HubCreationState
import java.io.File
import java.text.DateFormat
import java.util.Date

private data class SamplePhotoItem(
    val resId: Int,
    val titleResId: Int
)

@Composable
fun StudioHubScreen(
    projects: List<ProjectEntity>,
    deviceProfile: DeviceCapabilityProfile,
    activeAiModel: InstalledAiModel?,
    selectedLanguageTag: String,
    themeStyle: StudioThemeStyle,
    brightnessMode: ThemeBrightnessMode,
    googleSession: GoogleAccountSession,
    personalApiKey: String,
    creationState: HubCreationState,
    onOpenProject: (String) -> Unit,
    onOpenUri: (android.net.Uri, String) -> Unit,
    onOpenSample: (Int, String) -> Unit,
    onCreateBlank: (String, Int, Int) -> Unit,
    onCreateFromPrompt: (String, String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onNavigateModelHub: () -> Unit,
    onChangeLanguage: (String) -> Unit,
    onChangeThemeStyle: (StudioThemeStyle) -> Unit,
    onChangeBrightnessMode: (ThemeBrightnessMode) -> Unit,
    onSignInGoogle: (Activity) -> Unit,
    onSignOutGoogle: () -> Unit,
    onSavePersonalKey: (String) -> Unit,
    onSelectCloudPath: (CloudGeminiPath) -> Unit,
    onReplayWizard: () -> Unit,
    updateCheckMessage: String?,
    onCheckForUpdates: () -> Unit,
    onHudPresetChange: (com.example.engine.ai.HudPreset) -> Unit,
    onHudMetricToggle: (String, Boolean) -> Unit,
    onHudPositionChange: (com.example.engine.ai.HudPosition) -> Unit,
    onHudVisibilityChange: (com.example.engine.ai.HudVisibility) -> Unit,
    generationConfig: com.example.engine.ai.GenerationConfig,
    onGenerationConfigChange: (com.example.engine.ai.GenerationConfig) -> Unit,
    onGenerationPresetChange: (com.example.engine.ai.GenerationPreset) -> Unit,
    onClearUpdateMessage: () -> Unit,
    onCancelCreation: () -> Unit
) {
    var showPromptDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    val uiConfig = LocalStudioUiConfig.current
    val defaultImportTitle = stringResource(R.string.default_photo_title)
    val blankTitle = stringResource(R.string.blank_canvas_title)
    val aiTitlePrefix = stringResource(R.string.ai_art_prefix)

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                onOpenUri(uri, defaultImportTitle)
            }
        }
    )

    val samples = remember {
        listOf(
            SamplePhotoItem(R.drawable.img_sample_portrait, R.string.sample_portrait),
            SamplePhotoItem(R.drawable.img_sample_landscape, R.string.sample_landscape),
            SamplePhotoItem(R.drawable.img_sample_neon, R.string.sample_neon)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .widthIn(max = 880.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Top Studio Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_imagecraft_logo),
                            contentDescription = stringResource(R.string.app_name),
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.studio_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (googleSession.isSignedIn) {
                            Icon(
                                imageVector = Icons.Default.CloudDone,
                                contentDescription = googleSession.email,
                                tint = uiConfig.successColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = { showSettingsDialog = true },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface)
                                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                .testTag("studio_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = stringResource(R.string.studio_settings_title),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // On-Device AI & Cloud Status Banner
            item {
                Card(
                    onClick = onNavigateModelHub,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_model_hub_card"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(uiConfig.cardBorderWidth, MaterialTheme.colorScheme.outline),
                    elevation = CardDefaults.cardElevation(defaultElevation = uiConfig.cardElevation),
                    shape = MaterialTheme.shapes.large
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(uiConfig.accentGoldContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Memory,
                                contentDescription = stringResource(R.string.ai_model_hub_title),
                                tint = uiConfig.accentGold
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.ai_model_hub_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = when {
                                    activeAiModel != null -> stringResource(
                                        R.string.hub_active_model_status,
                                        activeAiModel.displayName,
                                        deviceProfile.totalRamGb.toString()
                                    )
                                    deviceProfile.isLowSpecForLocalLlm && !googleSession.isSignedIn -> stringResource(
                                        R.string.low_spec_cloud_suggestion
                                    )
                                    else -> stringResource(
                                        R.string.hub_builtin_status,
                                        deviceProfile.totalRamGb.toString(),
                                        deviceProfile.primaryAbi
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Friendly greeting before the creation actions
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.hub_greeting_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.hub_greeting_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (creationState.errorMessage != null) {
                        Text(
                            text = creationState.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // Primary Creation Actions
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        QuickActionCard(
                            title = stringResource(R.string.action_open_photo),
                            subtitle = stringResource(R.string.action_open_photo_desc),
                            icon = Icons.Default.PhotoLibrary,
                            accent = MaterialTheme.colorScheme.primary,
                            container = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("open_photo_button"),
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        )
                        QuickActionCard(
                            title = stringResource(R.string.action_text_to_image),
                            subtitle = stringResource(R.string.action_text_to_image_desc),
                            icon = Icons.Default.AutoAwesome,
                            accent = uiConfig.accentGold,
                            container = uiConfig.accentGoldContainer,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("prompt_to_image_button"),
                            onClick = { showPromptDialog = true }
                        )
                    }
                    OutlinedButton(
                        onClick = { onCreateBlank(blankTitle, 1080, 1350) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("blank_canvas_button"),
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.AddPhotoAlternate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = stringResource(R.string.action_blank_canvas))
                    }
                }
            }

            // Bundled Studio Samples
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.section_studio_samples),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(samples) { sample ->
                            val sampleTitle = stringResource(sample.titleResId)
                            Card(
                                onClick = { onOpenSample(sample.resId, sampleTitle) },
                                modifier = Modifier
                                    .width(148.dp)
                                    .testTag("sample_card_${sample.resId}"),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(uiConfig.cardBorderWidth, MaterialTheme.colorScheme.outline),
                                elevation = CardDefaults.cardElevation(defaultElevation = uiConfig.cardElevation),
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Column {
                                    Image(
                                        painter = painterResource(id = sample.resId),
                                        contentDescription = sampleTitle,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(112.dp),
                                        contentScale = ContentScale.Crop
                                    )
                                    Text(
                                        text = sampleTitle,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Recent Projects Section
            item {
                Text(
                    text = stringResource(R.string.section_recent_projects),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            if (projects.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(uiConfig.cardBorderWidth, MaterialTheme.colorScheme.outline),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Layers,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(34.dp)
                            )
                            Text(
                                text = stringResource(R.string.empty_projects_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.empty_projects_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(projects, key = { it.projectId }) { project ->
                    ProjectRowCard(
                        project = project,
                        onOpen = { onOpenProject(project.projectId) },
                        onDelete = { onDeleteProject(project.projectId) }
                    )
                }
            }
        }

        if (creationState.isCreating) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column {
                        Row(
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp),
                                strokeWidth = 3.dp
                            )
                            Text(
                                text = stringResource(R.string.status_preparing_studio),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        TelemetryLiveCard(
                            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp)
                        )
                        TextButton(onClick = onCancelCreation) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    }
                }
            }
        }
    }

    if (showPromptDialog) {
        PromptGenerateDialog(
            onDismiss = { showPromptDialog = false },
            onConfirm = { prompt ->
                showPromptDialog = false
                onCreateFromPrompt(prompt, aiTitlePrefix)
            }
        )
    }

    if (showSettingsDialog) {
        StudioSettingsDialog(
            selectedLanguageTag = selectedLanguageTag,
            themeStyle = themeStyle,
            brightnessMode = brightnessMode,
            googleSession = googleSession,
            personalApiKey = personalApiKey,
            onChangeLanguage = onChangeLanguage,
            onChangeThemeStyle = onChangeThemeStyle,
            onChangeBrightnessMode = onChangeBrightnessMode,
            onSignInGoogle = onSignInGoogle,
            onSignOutGoogle = onSignOutGoogle,
            onSavePersonalKey = onSavePersonalKey,
            onSelectCloudPath = onSelectCloudPath,
            onReplayWizard = onReplayWizard,
            updateCheckMessage = updateCheckMessage,
            onCheckForUpdates = onCheckForUpdates,
            onClearUpdateMessage = onClearUpdateMessage,
            onHudPresetChange = onHudPresetChange,
            onHudMetricToggle = onHudMetricToggle,
            onHudPositionChange = onHudPositionChange,
            onHudVisibilityChange = onHudVisibilityChange,
            generationConfig = generationConfig,
            onGenerationConfigChange = onGenerationConfigChange,
            onGenerationPresetChange = onGenerationPresetChange,
            onDismiss = { showSettingsDialog = false }
        )
    }
}

@Composable
private fun QuickActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    container: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val uiConfig = LocalStudioUiConfig.current
    Card(
        onClick = onClick,
        modifier = modifier.height(126.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(uiConfig.cardBorderWidth, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = uiConfig.cardElevation),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(container),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = title, tint = accent)
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ProjectRowCard(
    project: ProjectEntity,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val uiConfig = LocalStudioUiConfig.current
    val dateLabel = remember(project.updatedAtMillis) {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            .format(Date(project.updatedAtMillis))
    }
    Card(
        onClick = onOpen,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("project_item_${project.projectId}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(uiConfig.cardBorderWidth, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = uiConfig.cardElevation),
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val thumbFile = project.thumbnailPath?.let { File(it) }
            if (thumbFile != null && thumbFile.exists()) {
                AsyncImage(
                    model = thumbFile,
                    contentDescription = project.title,
                    modifier = Modifier
                        .size(62.dp)
                        .clip(RoundedCornerShape(10.dp)),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Layers, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = project.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(
                        R.string.project_meta_format,
                        project.canvasWidth,
                        project.canvasHeight,
                        project.layerCount
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = dateLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("delete_project_${project.projectId}")
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = stringResource(R.string.action_delete),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun PromptGenerateDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var prompt by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = { Text(text = stringResource(R.string.prompt_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text(stringResource(R.string.prompt_input_label)) },
                    placeholder = { Text(stringResource(R.string.prompt_input_hint)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("prompt_text_field"),
                    minLines = 2,
                    maxLines = 4
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(prompt.ifBlank { "Golden mountain sunset" }) },
                modifier = Modifier.testTag("confirm_prompt_generate"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(stringResource(R.string.action_generate))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
