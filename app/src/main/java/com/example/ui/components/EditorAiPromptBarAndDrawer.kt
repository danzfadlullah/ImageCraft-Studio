package com.example.ui.components

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AiExecutionMode
import com.example.model.DeviceCapabilityProfile
import com.example.model.EditorChatMessage
import com.example.model.GoogleAccountSession
import com.example.ui.screens.findActivity
import com.example.ui.theme.LocalStudioUiConfig

@Composable
fun FloatingAiPromptBar(
    promptText: String,
    onPromptChange: (String) -> Unit,
    aiExecutionMode: AiExecutionMode,
    googleSession: GoogleAccountSession,
    deviceProfile: DeviceCapabilityProfile,
    isAiTargetBrushActive: Boolean,
    hasTargetMask: Boolean,
    chatCount: Int,
    onSelectMode: (AiExecutionMode) -> Unit,
    onSignInGoogle: (Activity) -> Unit,
    onToggleTargetBrush: () -> Unit,
    onClearTargetMask: () -> Unit,
    onSendPrompt: () -> Unit,
    onOpenChatDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiConfig = LocalStudioUiConfig.current
    var showModeMenu by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Target Brush Status / Low-Spec Cloud Nudge Row
        if (hasTargetMask || isAiTargetBrushActive || (deviceProfile.isLowSpecForLocalLlm && !googleSession.isSignedIn)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isAiTargetBrushActive || hasTargetMask) {
                    Surface(
                        color = uiConfig.accentGoldContainer,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, uiConfig.accentGold)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Brush,
                                contentDescription = null,
                                tint = uiConfig.accentGold,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (isAiTargetBrushActive) {
                                    stringResource(R.string.ai_brush_painting_hint)
                                } else {
                                    stringResource(R.string.ai_brush_area_selected)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (hasTargetMask) {
                                IconButton(
                                    onClick = onClearTargetMask,
                                    modifier = Modifier.size(18.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(R.string.mask_clear),
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (deviceProfile.isLowSpecForLocalLlm && !googleSession.isSignedIn) {
                    AssistChip(
                        onClick = { context.findActivity()?.let(onSignInGoogle) },
                        leadingIcon = {
                            Icon(Icons.Default.Cloud, contentDescription = null, modifier = Modifier.size(14.dp))
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.low_spec_prompt_nudge),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier.testTag("low_spec_cloud_chip")
                    )
                }
            }
        }

        // Main Floating Prompt Bar
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            shadowElevation = 4.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Mode Switcher Badge + Dropdown
                Box {
                    FilterChip(
                        selected = aiExecutionMode != AiExecutionMode.ON_DEVICE,
                        onClick = { showModeMenu = true },
                        leadingIcon = {
                            Icon(
                                imageVector = when (aiExecutionMode) {
                                    AiExecutionMode.CLOUD_FIREBASE_AI,
                                    AiExecutionMode.CLOUD_PERSONAL_GEMINI_KEY -> Icons.Default.Cloud
                                    else -> Icons.Default.Memory
                                },
                                contentDescription = stringResource(R.string.ai_mode_switcher_cd),
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        label = {
                            Text(
                                text = when (aiExecutionMode) {
                                    AiExecutionMode.ON_DEVICE -> stringResource(R.string.mode_short_ondevice)
                                    AiExecutionMode.CLOUD_FIREBASE_AI -> stringResource(R.string.mode_short_cloud)
                                    AiExecutionMode.CLOUD_PERSONAL_GEMINI_KEY -> stringResource(R.string.mode_short_my_key)
                                    AiExecutionMode.LOCAL_DIFFUSION_SERVER -> "SD"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1
                            )
                        },
                        modifier = Modifier.testTag("prompt_bar_mode_chip")
                    )

                    DropdownMenu(
                        expanded = showModeMenu,
                        onDismissRequest = { showModeMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.ai_mode_on_device)) },
                            leadingIcon = { Icon(Icons.Default.Memory, contentDescription = null) },
                            onClick = {
                                showModeMenu = false
                                onSelectMode(AiExecutionMode.ON_DEVICE)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.ai_mode_local_diffusion)) },
                            leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
                            onClick = {
                                showModeMenu = false
                                onSelectMode(AiExecutionMode.LOCAL_DIFFUSION_SERVER)
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (googleSession.isSignedIn) {
                                        stringResource(R.string.ai_mode_cloud_firebase)
                                    } else {
                                        stringResource(R.string.action_sign_in_google)
                                    }
                                )
                            },
                            leadingIcon = { Icon(Icons.Default.Cloud, contentDescription = null) },
                            onClick = {
                                showModeMenu = false
                                if (googleSession.isSignedIn) {
                                    onSelectMode(AiExecutionMode.CLOUD_FIREBASE_AI)
                                } else {
                                    context.findActivity()?.let(onSignInGoogle)
                                }
                            }
                        )
                        if (googleSession.isSignedIn && googleSession.hasPersonalApiKey) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.ai_mode_cloud_personal_key)) },
                                leadingIcon = { Icon(Icons.Default.AccountCircle, contentDescription = null) },
                                onClick = {
                                    showModeMenu = false
                                    onSelectMode(AiExecutionMode.CLOUD_PERSONAL_GEMINI_KEY)
                                }
                            )
                        }
                    }
                }

                // AI Target Brush Toggle
                IconButton(
                    onClick = onToggleTargetBrush,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (isAiTargetBrushActive) uiConfig.accentGoldContainer else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .testTag("ai_target_brush_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Brush,
                        contentDescription = stringResource(R.string.ai_target_brush_cd),
                        tint = if (isAiTargetBrushActive) uiConfig.accentGold else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Compact Prompt Input Field
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (promptText.isEmpty()) {
                        Text(
                            text = stringResource(R.string.ai_prompt_bar_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = promptText,
                        onValueChange = onPromptChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("floating_ai_prompt_input")
                    )
                }

                // Multi-Turn Chat Drawer Toggle
                IconButton(
                    onClick = onOpenChatDrawer,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("open_ai_chat_drawer_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Chat,
                        contentDescription = stringResource(R.string.ai_copilot_drawer_title),
                        tint = if (chatCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Send Prompt Button
                IconButton(
                    onClick = onSendPrompt,
                    enabled = promptText.isNotBlank(),
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (promptText.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .testTag("floating_ai_prompt_send")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = stringResource(R.string.action_apply),
                        tint = if (promptText.isNotBlank()) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiCoPilotDrawerSheet(
    messages: List<EditorChatMessage>,
    promptText: String,
    onPromptChange: (String) -> Unit,
    aiExecutionMode: AiExecutionMode,
    googleSession: GoogleAccountSession,
    onSelectMode: (AiExecutionMode) -> Unit,
    onSignInGoogle: (Activity) -> Unit,
    onSendPrompt: (String) -> Unit,
    onUndoLast: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val uiConfig = LocalStudioUiConfig.current

    val quickChips = listOf(
        stringResource(R.string.chip_tidy_clothes),
        stringResource(R.string.chip_style_hair),
        stringResource(R.string.chip_remove_bg),
        stringResource(R.string.chip_upscale_2x),
        stringResource(R.string.chip_cinematic_curve)
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.ai_copilot_drawer_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (googleSession.isSignedIn &&
                            (aiExecutionMode == AiExecutionMode.CLOUD_FIREBASE_AI || aiExecutionMode == AiExecutionMode.CLOUD_PERSONAL_GEMINI_KEY)
                        ) {
                            "${stringResource(R.string.mode_short_cloud)} · ${googleSession.email}"
                        } else {
                            stringResource(R.string.ai_copilot_subtitle_ondevice)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!googleSession.isSignedIn) {
                    TextButton(onClick = { context.findActivity()?.let(onSignInGoogle) }) {
                        Text(stringResource(R.string.action_sign_in_google))
                    }
                }
            }

            // Quick Mode Chips
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    FilterChip(
                        selected = aiExecutionMode == AiExecutionMode.ON_DEVICE,
                        onClick = { onSelectMode(AiExecutionMode.ON_DEVICE) },
                        label = { Text(stringResource(R.string.ai_mode_on_device)) }
                    )
                }
                item {
                    FilterChip(
                        selected = aiExecutionMode == AiExecutionMode.LOCAL_DIFFUSION_SERVER,
                        onClick = { onSelectMode(AiExecutionMode.LOCAL_DIFFUSION_SERVER) },
                        label = { Text("ComfyUI / SD") }
                    )
                }
                if (googleSession.isSignedIn) {
                    item {
                        FilterChip(
                            selected = aiExecutionMode == AiExecutionMode.CLOUD_FIREBASE_AI,
                            onClick = { onSelectMode(AiExecutionMode.CLOUD_FIREBASE_AI) },
                            label = { Text(stringResource(R.string.cloud_path_firebase)) }
                        )
                    }
                    if (googleSession.hasPersonalApiKey) {
                        item {
                            FilterChip(
                                selected = aiExecutionMode == AiExecutionMode.CLOUD_PERSONAL_GEMINI_KEY,
                                onClick = { onSelectMode(AiExecutionMode.CLOUD_PERSONAL_GEMINI_KEY) },
                                label = { Text(stringResource(R.string.cloud_path_personal_key)) }
                            )
                        }
                    }
                }
            }

            // Conversation History
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 270.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (messages.isEmpty()) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Text(
                                text = stringResource(R.string.ai_copilot_empty_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                } else {
                    items(messages, key = { it.id }) { msg ->
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = if (msg.isUser) Alignment.End else Alignment.Start
                        ) {
                            Surface(
                                color = when {
                                    msg.isError -> MaterialTheme.colorScheme.errorContainer
                                    msg.isUser -> MaterialTheme.colorScheme.primaryContainer
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                },
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (msg.engineBadge.isNotBlank() && !msg.isUser) {
                                        Text(
                                            text = msg.engineBadge,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = msg.text,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (msg.isError) {
                                            MaterialTheme.colorScheme.onErrorContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                    if (msg.actionTags.isNotEmpty() || msg.canUndoAction) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            msg.actionTags.forEach { tag ->
                                                Surface(
                                                    color = MaterialTheme.colorScheme.surface,
                                                    shape = RoundedCornerShape(6.dp)
                                                ) {
                                                    Text(
                                                        text = tag,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = uiConfig.accentGold,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            if (msg.canUndoAction) {
                                                TextButton(
                                                    onClick = onUndoLast,
                                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                                    modifier = Modifier.height(24.dp)
                                                ) {
                                                    Icon(
                                                        Icons.AutoMirrored.Filled.Undo,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(3.dp))
                                                    Text(
                                                        text = stringResource(R.string.action_undo),
                                                        style = MaterialTheme.typography.labelSmall
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Quick Prompt Suggestion Chips
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(quickChips) { chip ->
                    AssistChip(
                        onClick = { onSendPrompt(chip) },
                        label = { Text(chip, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            // Input Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = promptText,
                    onValueChange = onPromptChange,
                    placeholder = { Text(stringResource(R.string.ai_prompt_bar_hint)) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_drawer_prompt_input")
                )
                IconButton(
                    onClick = { onSendPrompt(promptText) },
                    enabled = promptText.isNotBlank(),
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .testTag("chat_drawer_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = stringResource(R.string.action_apply),
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }
    }
}
