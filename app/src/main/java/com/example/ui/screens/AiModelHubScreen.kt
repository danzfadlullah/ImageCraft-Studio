package com.example.ui.screens

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.ai.AUTH_REAUTH_FAILED
import com.example.engine.ai.DeviceProfiler
import com.example.engine.ai.FIREBASE_NOT_CONFIGURED
import com.example.model.CloudGeminiPath
import com.example.model.CompatibilityRating
import com.example.model.DeviceCapabilityProfile
import com.example.model.GoogleAccountSession
import com.example.model.HfModelSummary
import com.example.model.HfRepoFile
import com.example.model.InstalledAiModel
import com.example.model.ImageModelSpec
import com.example.model.ModelFormat
import com.example.model.RecommendedModelSpec
import com.example.ui.theme.LocalStudioUiConfig
import com.example.ui.viewmodel.ModelHubUiState

@Composable
fun AiModelHubScreen(
    uiState: ModelHubUiState,
    installedModels: List<InstalledAiModel>,
    hfToken: String,
    googleSession: GoogleAccountSession,
    personalApiKey: String,
    onBack: () -> Unit,
    onSearchHf: (String) -> Unit,
    onUpdateQuery: (String) -> Unit,
    onSaveHfToken: (String) -> Unit,
    onInspectRepo: (String) -> Unit,
    onCloseRepoFiles: () -> Unit,
    onDownloadRecommended: (RecommendedModelSpec) -> Unit,
    onDownloadImageModel: (ImageModelSpec) -> Unit,
    onDownloadRepoFile: (String, HfRepoFile) -> Unit,
    onImportLocalUri: (android.net.Uri) -> Unit,
    onImportCustomUrl: (String, String) -> Unit,
    onRegisterEndpoint: (String, String, String, ModelFormat) -> Unit,
    onCancelTransfer: () -> Unit,
    onActivateModel: (String) -> Unit,
    onDeactivateModels: () -> Unit,
    onDeleteModel: (InstalledAiModel) -> Unit,
    onSignInGoogle: (Activity) -> Unit,
    onSignOutGoogle: () -> Unit,
    onSavePersonalKey: (String) -> Unit,
    onSelectCloudPath: (CloudGeminiPath) -> Unit,
    onClearMessages: () -> Unit
) {
    BackHandler { onBack() }

    val uiConfig = LocalStudioUiConfig.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var showTokenDialog by remember { mutableStateOf(false) }
    var showCustomUrlDialog by remember { mutableStateOf(false) }
    var endpointDialogFormat by remember { mutableStateOf<ModelFormat?>(null) }
    var showPersonalKeyDialog by remember { mutableStateOf(false) }

    val modelFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                onImportLocalUri(uri)
            }
        }
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .widthIn(max = 880.dp)
                .align(Alignment.TopCenter)
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("model_hub_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Text(
                        text = stringResource(R.string.ai_model_hub_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                IconButton(
                    onClick = { showTokenDialog = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("hf_token_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Key,
                        contentDescription = stringResource(R.string.hf_token_title),
                        tint = if (hfToken.isNotBlank()) uiConfig.accentGold else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Device Capability Profile + Optional Google Cloud Gemini Card
            DeviceProfileCard(
                profile = uiState.deviceProfile,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            CloudGeminiAccountCard(
                profile = uiState.deviceProfile,
                session = googleSession,
                onSignIn = onSignInGoogle,
                onSignOut = onSignOutGoogle,
                onSelectCloudPath = onSelectCloudPath,
                onEditPersonalKey = { showPersonalKeyDialog = true },
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            // Active Transfer Progress Bar
            if (uiState.activeTransferLabel != null) {
                val prog = uiState.transferProgress
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = uiState.activeTransferLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onCancelTransfer,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            }
                        }
                        if (prog != null && prog.totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { prog.fraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "${prog.bytesRead / (1024 * 1024)} MB / ${prog.totalBytes / (1024 * 1024)} MB",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // Feedback Banner
            if (uiState.errorMessage != null || uiState.statusMessage != null) {
                val isError = uiState.errorMessage != null
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = when {
                                uiState.errorMessage == FIREBASE_NOT_CONFIGURED ->
                                    stringResource(R.string.firebase_not_configured_message)
                                uiState.errorMessage == AUTH_REAUTH_FAILED ||
                                    uiState.errorMessage?.contains("reauth", ignoreCase = true) == true ->
                                    stringResource(R.string.auth_reauth_failed_message)
                                else -> uiState.errorMessage ?: uiState.statusMessage.orEmpty()
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearMessages) {
                            Text(stringResource(R.string.action_close))
                        }
                    }
                }
            }

            // Tabs: Recommended | Hugging Face | External & Installed
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(stringResource(R.string.tab_recommended), maxLines = 1) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = {
                        selectedTab = 1
                        if (uiState.searchResults.isEmpty() && !uiState.isSearching) {
                            onSearchHf(uiState.searchQuery)
                        }
                    },
                    text = { Text(stringResource(R.string.tab_huggingface), maxLines = 1) }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text(stringResource(R.string.tab_external_installed), maxLines = 1) }
                )
                Tab(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    text = { Text(stringResource(R.string.tab_image), maxLines = 1) }
                )
            }

            when (selectedTab) {
                0 -> RecommendedModelsTab(
                    profile = uiState.deviceProfile,
                    recommendations = uiState.recommendations,
                    installedModels = installedModels,
                    onDownload = onDownloadRecommended
                )
                1 -> HuggingFaceBrowserTab(
                    uiState = uiState,
                    onQueryChange = onUpdateQuery,
                    onSearch = { onSearchHf(uiState.searchQuery) },
                    onInspectRepo = onInspectRepo
                )
                2 -> ExternalAndInstalledTab(
                    installedModels = installedModels,
                    onPickLocalFile = {
                        modelFilePicker.launch(arrayOf("*/*"))
                    },
                    onOpenCustomUrlDialog = { showCustomUrlDialog = true },
                    onOpenEndpointDialog = { endpointDialogFormat = ModelFormat.OPENAI_ENDPOINT },
                    onOpenDiffusionDialog = { endpointDialogFormat = ModelFormat.A1111_SERVER },
                    onActivateModel = onActivateModel,
                    onDeactivateModels = onDeactivateModels,
                    onDeleteModel = onDeleteModel
                )
                3 -> ImageModelsTab(
                    profile = uiState.deviceProfile,
                    imageModels = uiState.imageModels,
                    installedModels = installedModels,
                    onDownload = onDownloadImageModel
                )
            }
        }
    }

    if (uiState.selectedRepoId != null) {
        RepoFilesDialog(
            repoId = uiState.selectedRepoId,
            isLoading = uiState.isLoadingRepoFiles,
            files = uiState.repoFiles,
            onDismiss = onCloseRepoFiles,
            onDownloadFile = { file -> onDownloadRepoFile(uiState.selectedRepoId, file) }
        )
    }

    if (showTokenDialog) {
        HfTokenDialog(
            initialToken = hfToken,
            onDismiss = { showTokenDialog = false },
            onSave = {
                showTokenDialog = false
                onSaveHfToken(it)
            }
        )
    }

    if (showPersonalKeyDialog) {
        PersonalGeminiKeyDialog(
            initialKey = personalApiKey,
            onDismiss = { showPersonalKeyDialog = false },
            onSave = {
                showPersonalKeyDialog = false
                onSavePersonalKey(it)
            }
        )
    }

    if (showCustomUrlDialog) {
        CustomUrlImportDialog(
            onDismiss = { showCustomUrlDialog = false },
            onConfirm = { url, name ->
                showCustomUrlDialog = false
                onImportCustomUrl(url, name)
            }
        )
    }

    endpointDialogFormat?.let { initialFormat ->
        LocalEndpointDialog(
            initialFormat = initialFormat,
            onDismiss = { endpointDialogFormat = null },
            onConfirm = { name, url, model, format ->
                endpointDialogFormat = null
                onRegisterEndpoint(name, url, model, format)
            }
        )
    }
}

@Composable
private fun CloudGeminiAccountCard(
    profile: DeviceCapabilityProfile,
    session: GoogleAccountSession,
    onSignIn: (Activity) -> Unit,
    onSignOut: () -> Unit,
    onSelectCloudPath: (CloudGeminiPath) -> Unit,
    onEditPersonalKey: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiConfig = LocalStudioUiConfig.current

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (profile.isLowSpecForLocalLlm && !session.isSignedIn) {
                uiConfig.accentGoldContainer
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            1.dp,
            if (profile.isLowSpecForLocalLlm && !session.isSignedIn) uiConfig.accentGold else MaterialTheme.colorScheme.outline
        ),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (session.isSignedIn) Icons.Default.CheckCircle else Icons.Default.Cloud,
                        contentDescription = null,
                        tint = if (session.isSignedIn) uiConfig.successColor else MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.google_cloud_section_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = when {
                                session.isSignedIn -> session.email.ifBlank { session.displayName }
                                profile.isLowSpecForLocalLlm -> stringResource(R.string.low_spec_cloud_suggestion)
                                else -> stringResource(R.string.google_cloud_optional_hint)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (!session.isSignedIn) {
                    Button(
                        onClick = { context.findActivity()?.let(onSignIn) },
                        modifier = Modifier
                            .height(40.dp)
                            .testTag("hub_google_signin_button")
                    ) {
                        Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_sign_in_short))
                    }
                } else {
                    TextButton(onClick = onSignOut) {
                        Text(stringResource(R.string.action_sign_out))
                    }
                }
            }

            if (session.isSignedIn) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = session.selectedPath == CloudGeminiPath.FIREBASE_AI_LOGIC,
                        onClick = { onSelectCloudPath(CloudGeminiPath.FIREBASE_AI_LOGIC) },
                        label = { Text(stringResource(R.string.cloud_path_firebase), maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = session.selectedPath == CloudGeminiPath.PERSONAL_API_KEY,
                        onClick = {
                            if (session.hasPersonalApiKey) {
                                onSelectCloudPath(CloudGeminiPath.PERSONAL_API_KEY)
                            } else {
                                onEditPersonalKey()
                            }
                        },
                        label = { Text(stringResource(R.string.cloud_path_personal_key), maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onEditPersonalKey,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(Icons.Default.Key, contentDescription = stringResource(R.string.personal_gemini_key_label))
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceProfileCard(
    profile: DeviceCapabilityProfile,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = profile.deviceLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                CompatibilityPill(
                    text = profile.tier.name,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = stringResource(
                    R.string.device_specs_line,
                    profile.totalRamGb.toString(),
                    profile.availableRamGb.toString(),
                    profile.cpuCores,
                    profile.primaryAbi
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = stringResource(
                    R.string.device_gpu_limit_line,
                    if (profile.vulkanSupported) "Vulkan" else "GL ES ${profile.glEsVersion}",
                    profile.maxRecommendedModelSizeMb
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RecommendedModelsTab(
    profile: DeviceCapabilityProfile,
    recommendations: List<RecommendedModelSpec>,
    installedModels: List<InstalledAiModel>,
    onDownload: (RecommendedModelSpec) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(recommendations, key = { it.id }) { spec ->
            val rating = DeviceProfiler.rateCompatibility(
                profile = profile,
                sizeBytes = spec.sizeMb * 1024L * 1024L,
                minRamGb = spec.minRamGb
            )
            val alreadyInstalled = installedModels.any { it.repoOrOrigin == spec.repoId }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = MaterialTheme.shapes.medium
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = spec.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${spec.repoId} • ${spec.quantization} • ${spec.sizeMb} MB",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        RatingBadge(rating = rating)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.min_ram_label, spec.minRamGb.toString()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { onDownload(spec) },
                            enabled = !alreadyInstalled,
                            modifier = Modifier.testTag("download_rec_${spec.id}"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Icon(
                                imageVector = if (alreadyInstalled) Icons.Default.CheckCircle else Icons.Default.CloudDownload,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (alreadyInstalled) {
                                    stringResource(R.string.status_installed)
                                } else {
                                    stringResource(R.string.action_download)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImageModelsTab(
    profile: DeviceCapabilityProfile,
    imageModels: List<ImageModelSpec>,
    installedModels: List<InstalledAiModel>,
    onDownload: (ImageModelSpec) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.image_models_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        items(imageModels, key = { it.id }) { spec ->
            val rating = DeviceProfiler.rateCompatibility(
                profile = profile,
                sizeBytes = spec.sizeMb * 1024L * 1024L,
                minRamGb = spec.minRamGb
            )
            val alreadyInstalled = installedModels.any { it.repoOrOrigin == spec.repoId }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = MaterialTheme.shapes.medium
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = spec.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${spec.repoId} • ${spec.sizeMb} MB",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        RatingBadge(rating = rating)
                    }
                    Text(
                        text = spec.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.min_ram_label, spec.minRamGb.toString()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { onDownload(spec) },
                            enabled = !alreadyInstalled,
                            modifier = Modifier.testTag("download_image_${spec.id}"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Icon(
                                imageVector = if (alreadyInstalled) Icons.Default.CheckCircle else Icons.Default.CloudDownload,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (alreadyInstalled) {
                                    stringResource(R.string.status_installed)
                                } else {
                                    stringResource(R.string.action_download)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HuggingFaceBrowserTab(
    uiState: ModelHubUiState,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onInspectRepo: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onQueryChange,
                singleLine = true,
                label = { Text(stringResource(R.string.hf_search_hint)) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("hf_search_input")
            )
            Button(
                onClick = onSearch,
                modifier = Modifier
                    .height(54.dp)
                    .testTag("hf_search_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(Icons.Default.Search, contentDescription = stringResource(R.string.action_search))
            }
        }

        if (uiState.isSearching) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(uiState.searchResults, key = { it.id }) { repo ->
                    HfRepoCard(repo = repo, onInspect = { onInspectRepo(repo.id) })
                }
            }
        }
    }
}

@Composable
private fun HfRepoCard(
    repo: HfModelSummary,
    onInspect: () -> Unit
) {
    Card(
        onClick = onInspect,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = repo.id,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "↓ ${repo.downloads} • ♥ ${repo.likes} • ${repo.tags.take(3).joinToString(" · ")}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ExternalAndInstalledTab(
    installedModels: List<InstalledAiModel>,
    onPickLocalFile: () -> Unit,
    onOpenCustomUrlDialog: () -> Unit,
    onOpenEndpointDialog: () -> Unit,
    onOpenDiffusionDialog: () -> Unit,
    onActivateModel: (String) -> Unit,
    onDeactivateModels: () -> Unit,
    onDeleteModel: (InstalledAiModel) -> Unit
) {
    val uiConfig = LocalStudioUiConfig.current

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.section_import_external),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onPickLocalFile,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("import_local_model_button"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.action_import_local_file_upscale))
                }
                OutlinedButton(
                    onClick = onOpenCustomUrlDialog,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("import_custom_url_button"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.Default.Link, contentDescription = null, tint = uiConfig.accentGold)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.action_import_custom_url))
                }
                OutlinedButton(
                    onClick = onOpenEndpointDialog,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("connect_local_endpoint_button"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.Default.SettingsEthernet, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.action_connect_endpoint_diffusion))
                }
                OutlinedButton(
                    onClick = onOpenDiffusionDialog,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("connect_sd_server_button"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.action_connect_sd_server))
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.section_installed_models),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (installedModels.any { it.isActive }) {
                    TextButton(onClick = onDeactivateModels) {
                        Text(stringResource(R.string.action_use_builtin))
                    }
                }
            }
        }

        if (installedModels.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = stringResource(R.string.empty_models_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(installedModels, key = { it.id }) { model ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (model.isActive) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        }
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (model.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    ),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = model.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sizeStr = if (model.sizeBytes > 0L) {
                                "${model.sizeBytes / (1024 * 1024)} MB"
                            } else {
                                "Endpoint"
                            }
                            Text(
                                text = "${model.format.name} • ${model.source.name} • $sizeStr",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!model.isActive) {
                            TextButton(onClick = { onActivateModel(model.id) }) {
                                Text(stringResource(R.string.action_activate))
                            }
                        } else {
                            CompatibilityPill(
                                text = stringResource(R.string.status_active),
                                color = uiConfig.successColor
                            )
                        }
                        IconButton(
                            onClick = { onDeleteModel(model) },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RatingBadge(rating: CompatibilityRating) {
    val uiConfig = LocalStudioUiConfig.current
    val (labelRes, color) = when (rating) {
        CompatibilityRating.OPTIMAL -> R.string.compat_optimal to uiConfig.successColor
        CompatibilityRating.RECOMMENDED -> R.string.compat_recommended to MaterialTheme.colorScheme.primary
        CompatibilityRating.HEAVY -> R.string.compat_heavy to uiConfig.accentGold
        CompatibilityRating.UNSUPPORTED_ABI -> R.string.compat_unsupported to MaterialTheme.colorScheme.error
    }
    CompatibilityPill(text = stringResource(labelRes), color = color)
}

@Composable
private fun CompatibilityPill(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

@Composable
private fun RepoFilesDialog(
    repoId: String,
    isLoading: Boolean,
    files: List<HfRepoFile>,
    onDismiss: () -> Unit,
    onDownloadFile: (HfRepoFile) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = repoId,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (files.isEmpty()) {
                Text(
                    text = stringResource(R.string.no_compatible_weights),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier.height(280.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(files) { file ->
                        Card(
                            onClick = { onDownloadFile(file) },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = file.path,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${file.sizeBytes / (1024 * 1024)} MB • ${file.format?.name.orEmpty()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                RatingBadge(rating = file.compatibility)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

@Composable
private fun HfTokenDialog(
    initialToken: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var token by remember { mutableStateOf(initialToken) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.hf_token_title), color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.hf_token_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    singleLine = true,
                    placeholder = { Text("hf_...") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(token) }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun PersonalGeminiKeyDialog(
    initialKey: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var apiKey by remember { mutableStateOf(initialKey) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.personal_gemini_key_label), color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.personal_gemini_key_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    singleLine = true,
                    placeholder = { Text("AIza...") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(apiKey) }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun CustomUrlImportDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.action_import_custom_url), color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.label_model_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("https://...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(url, name) },
                enabled = url.isNotBlank()
            ) {
                Text(stringResource(R.string.action_download))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun LocalEndpointDialog(
    initialFormat: ModelFormat = ModelFormat.OPENAI_ENDPOINT,
    onDismiss: () -> Unit,
    onConfirm: (String, String, String, ModelFormat) -> Unit
) {
    var format by remember { mutableStateOf(initialFormat) }
    var name by remember {
        mutableStateOf(
            when (initialFormat) {
                ModelFormat.A1111_SERVER -> "Local SD WebUI (A1111)"
                ModelFormat.COMFYUI_SERVER -> "Local ComfyUI"
                else -> "Local Ollama / llama.cpp"
            }
        )
    }
    var url by remember {
        mutableStateOf(
            when (initialFormat) {
                ModelFormat.A1111_SERVER -> "http://127.0.0.1:7860"
                ModelFormat.COMFYUI_SERVER -> "http://127.0.0.1:8188"
                else -> "http://127.0.0.1:11434/v1"
            }
        )
    }
    var modelId by remember {
        mutableStateOf(
            when (initialFormat) {
                ModelFormat.A1111_SERVER -> "sd-inpaint"
                ModelFormat.COMFYUI_SERVER -> "comfy-workflow"
                else -> "qwen2.5:1.5b"
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.action_connect_endpoint_diffusion), color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = format == ModelFormat.OPENAI_ENDPOINT,
                        onClick = {
                            format = ModelFormat.OPENAI_ENDPOINT
                            name = "Local Ollama / llama.cpp"
                            url = "http://127.0.0.1:11434/v1"
                            modelId = "qwen2.5:1.5b"
                        },
                        label = { Text("Ollama / LLM") }
                    )
                    FilterChip(
                        selected = format == ModelFormat.A1111_SERVER,
                        onClick = {
                            format = ModelFormat.A1111_SERVER
                            name = "Local SD WebUI (A1111)"
                            url = "http://127.0.0.1:7860"
                            modelId = "sd-inpaint"
                        },
                        label = { Text("SD WebUI") }
                    )
                    FilterChip(
                        selected = format == ModelFormat.COMFYUI_SERVER,
                        onClick = {
                            format = ModelFormat.COMFYUI_SERVER
                            name = "Local ComfyUI"
                            url = "http://127.0.0.1:8188"
                            modelId = "comfy-workflow"
                        },
                        label = { Text("ComfyUI") }
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.label_model_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Base URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = modelId,
                    onValueChange = { modelId = it },
                    label = { Text("Model ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, url, modelId, format) },
                enabled = url.isNotBlank()
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
