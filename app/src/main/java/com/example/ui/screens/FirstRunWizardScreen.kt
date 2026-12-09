package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.ai.AUTH_NO_CREDENTIALS
import com.example.engine.ai.AUTH_REAUTH_FAILED
import com.example.engine.ai.FIREBASE_NOT_CONFIGURED
import com.example.model.CloudGeminiPath
import com.example.model.DeviceCapabilityProfile
import com.example.model.GoogleAccountSession
import com.example.model.StudioThemeStyle
import com.example.model.ThemeBrightnessMode
import com.example.ui.theme.LocalStudioUiConfig

private data class WizardLanguageOption(val tag: String, val labelRes: Int)

@Composable
fun FirstRunWizardScreen(
    selectedLanguageTag: String,
    themeStyle: StudioThemeStyle,
    brightnessMode: ThemeBrightnessMode,
    deviceProfile: DeviceCapabilityProfile,
    googleSession: GoogleAccountSession,
    personalApiKey: String,
    authErrorMessage: String?,
    onSelectLanguage: (String) -> Unit,
    onSelectThemeStyle: (StudioThemeStyle) -> Unit,
    onSelectBrightnessMode: (ThemeBrightnessMode) -> Unit,
    onSignInGoogle: (Activity) -> Unit,
    onSignOutGoogle: () -> Unit,
    onSavePersonalKey: (String) -> Unit,
    onSelectCloudPath: (CloudGeminiPath) -> Unit,
    onFinishWizard: () -> Unit
) {
    var step by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val uiConfig = LocalStudioUiConfig.current

    BackHandler(enabled = step > 0) {
        step -= 1
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .widthIn(max = 720.dp)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Progress & Skip
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_imagecraft_logo),
                            contentDescription = stringResource(R.string.app_name),
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.wizard_welcome_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = stringResource(R.string.wizard_step_counter, step + 1, 3),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    TextButton(
                        onClick = onFinishWizard,
                        modifier = Modifier.testTag("wizard_skip_button")
                    ) {
                        Text(stringResource(R.string.wizard_skip))
                    }
                }

                LinearProgressIndicator(
                    progress = { (step + 1) / 3f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }

            // Step Body
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (step) {
                    0 -> {
                        item {
                            WizardStepHeader(
                                icon = Icons.Default.Translate,
                                title = stringResource(R.string.wizard_lang_title),
                                subtitle = stringResource(R.string.wizard_lang_desc)
                            )
                        }
                        val languages = listOf(
                            WizardLanguageOption("", R.string.lang_system_default),
                            WizardLanguageOption("in", R.string.lang_indonesian),
                            WizardLanguageOption("en", R.string.lang_english),
                            WizardLanguageOption("zh-CN", R.string.lang_chinese),
                            WizardLanguageOption("ja", R.string.lang_japanese),
                            WizardLanguageOption("ko", R.string.lang_english), // keep exact 6 supported + system
                            WizardLanguageOption("ru", R.string.lang_russian),
                            WizardLanguageOption("es", R.string.lang_spanish)
                        ).filterNot { it.tag == "ko" }

                        items(languages.size) { idx ->
                            val opt = languages[idx]
                            val selected = selectedLanguageTag == opt.tag
                            Card(
                                onClick = { onSelectLanguage(opt.tag) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("wizard_lang_${opt.tag.ifBlank { "system" }}"),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    }
                                ),
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else uiConfig.cardBorderWidth,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = selected,
                                        onClick = { onSelectLanguage(opt.tag) }
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(opt.labelRes),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                }
                            }
                        }
                    }

                    1 -> {
                        item {
                            WizardStepHeader(
                                icon = Icons.Default.Palette,
                                title = stringResource(R.string.wizard_theme_title),
                                subtitle = stringResource(R.string.wizard_theme_desc)
                            )
                        }

                        // Brightness Mode Switcher (Dark / Light / System)
                        item {
                            Text(
                                text = stringResource(R.string.brightness_mode_label),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val modes = listOf(
                                    Triple(ThemeBrightnessMode.SYSTEM, R.string.mode_system, Icons.Default.SettingsBrightness),
                                    Triple(ThemeBrightnessMode.DARK, R.string.mode_dark, Icons.Default.DarkMode),
                                    Triple(ThemeBrightnessMode.LIGHT, R.string.mode_light, Icons.Default.LightMode)
                                )
                                modes.forEach { (mode, labelRes, icon) ->
                                    FilterChip(
                                        selected = brightnessMode == mode,
                                        onClick = { onSelectBrightnessMode(mode) },
                                        leadingIcon = {
                                            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                                        },
                                        label = {
                                            Text(
                                                text = stringResource(labelRes),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("wizard_brightness_${mode.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        // Visual Theme Styles
                        item {
                            Text(
                                text = stringResource(R.string.theme_style_label),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            val styles = listOf(
                                Triple(StudioThemeStyle.DARKROOM_STUDIO, R.string.theme_darkroom, R.string.theme_darkroom_desc),
                                Triple(StudioThemeStyle.MATERIAL_DESIGN_3, R.string.theme_material3, R.string.theme_material3_desc),
                                Triple(StudioThemeStyle.MINIMALIST_MONO, R.string.theme_minimalist, R.string.theme_minimalist_desc),
                                Triple(StudioThemeStyle.CLASSIC_WARM, R.string.theme_classic_warm, R.string.theme_classic_warm_desc)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                styles.forEach { (style, titleRes, descRes) ->
                                    val selected = themeStyle == style
                                    Card(
                                        onClick = { onSelectThemeStyle(style) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("wizard_theme_${style.name.lowercase()}"),
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (selected) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surface
                                            }
                                        ),
                                        border = BorderStroke(
                                            width = if (selected) 1.5.dp else uiConfig.cardBorderWidth,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            RadioButton(
                                                selected = selected,
                                                onClick = { onSelectThemeStyle(style) }
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = stringResource(titleRes),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = if (selected) {
                                                        MaterialTheme.colorScheme.onPrimaryContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurface
                                                    }
                                                )
                                                Text(
                                                    text = stringResource(descRes),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Live Mini Studio Preview Card reflecting current Theme + Brightness immediately
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Palette,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.wizard_live_preview_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = stringResource(R.string.wizard_live_preview_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        item {
                            WizardStepHeader(
                                icon = Icons.Default.CloudQueue,
                                title = stringResource(R.string.wizard_cloud_title),
                                subtitle = stringResource(R.string.wizard_cloud_desc)
                            )
                        }

                        // Device Readiness + Low-spec Nudge
                        item {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = if (deviceProfile.isLowSpecForLocalLlm) {
                                        uiConfig.accentGoldContainer
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    }
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    if (deviceProfile.isLowSpecForLocalLlm) uiConfig.accentGold else MaterialTheme.colorScheme.outline
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Memory,
                                            contentDescription = null,
                                            tint = if (deviceProfile.isLowSpecForLocalLlm) uiConfig.accentGold else MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = deviceProfile.deviceLabel,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Text(
                                        text = stringResource(
                                            R.string.device_specs_line,
                                            deviceProfile.totalRamGb.toString(),
                                            deviceProfile.availableRamGb.toString(),
                                            deviceProfile.cpuCores,
                                            deviceProfile.primaryAbi
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (deviceProfile.isLowSpecForLocalLlm) {
                                        Text(
                                            text = stringResource(R.string.low_spec_cloud_suggestion),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        // Google Sign-In & Dual Cloud Gemini Options
                        item {
                            var keyInput by remember(personalApiKey) { mutableStateOf(personalApiKey) }
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (!googleSession.isSignedIn) {
                                        Text(
                                            text = stringResource(R.string.google_signin_benefits),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Button(
                                            onClick = {
                                                context.findActivity()?.let(onSignInGoogle)
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .testTag("wizard_google_signin_button")
                                        ) {
                                            Icon(Icons.Default.AccountCircle, contentDescription = null)
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(stringResource(R.string.action_sign_in_google))
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(
                                                    Icons.Default.CheckCircle,
                                                    contentDescription = null,
                                                    tint = uiConfig.successColor
                                                )
                                                Column {
                                                    Text(
                                                        text = googleSession.displayName.ifBlank { googleSession.email },
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = googleSession.email,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            TextButton(onClick = onSignOutGoogle) {
                                                Text(stringResource(R.string.action_sign_out))
                                            }
                                        }

                                        Text(
                                            text = stringResource(R.string.cloud_gemini_path_label),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            FilterChip(
                                                selected = googleSession.selectedPath == CloudGeminiPath.FIREBASE_AI_LOGIC,
                                                onClick = { onSelectCloudPath(CloudGeminiPath.FIREBASE_AI_LOGIC) },
                                                label = { Text(stringResource(R.string.cloud_path_firebase)) },
                                                modifier = Modifier.weight(1f)
                                            )
                                            FilterChip(
                                                selected = googleSession.selectedPath == CloudGeminiPath.PERSONAL_API_KEY,
                                                onClick = { onSelectCloudPath(CloudGeminiPath.PERSONAL_API_KEY) },
                                                label = { Text(stringResource(R.string.cloud_path_personal_key)) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }

                                        OutlinedTextField(
                                            value = keyInput,
                                            onValueChange = { keyInput = it },
                                            label = { Text(stringResource(R.string.personal_gemini_key_label)) },
                                            placeholder = { Text("AIza...") },
                                            leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                                            singleLine = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("wizard_personal_gemini_key_input")
                                        )
                                        OutlinedButton(
                                            onClick = { onSavePersonalKey(keyInput) },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(stringResource(R.string.action_save_personal_key))
                                        }
                                    }

                                    if (!authErrorMessage.isNullOrBlank()) {
                                        Text(
                                            text = when {
                                                authErrorMessage == FIREBASE_NOT_CONFIGURED ->
                                                    stringResource(R.string.firebase_not_configured_message)
                                                authErrorMessage == AUTH_REAUTH_FAILED ||
                                                    authErrorMessage.contains("reauth", ignoreCase = true) ->
                                                    stringResource(R.string.auth_reauth_failed_message)
                                                authErrorMessage == AUTH_NO_CREDENTIALS ||
                                                    authErrorMessage.contains("No credentials", ignoreCase = true) ->
                                                    stringResource(R.string.auth_no_credentials_message)
                                                else -> authErrorMessage
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Wizard Navigation Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (step > 0) {
                    OutlinedButton(
                        onClick = { step -= 1 },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("wizard_prev_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_back))
                    }
                }
                Button(
                    onClick = {
                        if (step < 2) step += 1 else onFinishWizard()
                    },
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp)
                        .testTag("wizard_next_or_finish_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(
                        text = when {
                            step < 2 -> stringResource(R.string.wizard_next)
                            googleSession.isSignedIn -> stringResource(R.string.wizard_start_studio)
                            else -> stringResource(R.string.wizard_skip_start_offline)
                        }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                }
            }
        }
    }
}

@Composable
private fun WizardStepHeader(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
