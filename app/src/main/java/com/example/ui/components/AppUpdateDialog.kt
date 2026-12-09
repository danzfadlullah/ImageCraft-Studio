package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.R
import com.example.engine.update.AppUpdateState
import com.example.engine.update.AvailableUpdate
import java.io.File
import java.util.Locale

@Composable
fun AppUpdateDialog(
    state: AppUpdateState,
    onDownloadUpdate: (AvailableUpdate) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    when (state) {
        is AppUpdateState.Idle -> Unit

        is AppUpdateState.Available -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.updater_title)) },
                text = {
                    Column {
                        Text(
                            stringResource(
                                R.string.updater_message_format,
                                state.update.versionName,
                                formatSizeMb(state.update.apkSizeBytes)
                            )
                        )
                        if (state.update.releaseNotes.isNotBlank()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Box(
                                modifier = Modifier
                                    .heightIn(max = 200.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                Text(
                                    text = state.update.releaseNotes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = { onDownloadUpdate(state.update) }) {
                        Text(stringResource(R.string.updater_download))
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.updater_later))
                    }
                }
            )
        }

        is AppUpdateState.Downloading -> {
            val percent = (state.fraction.coerceIn(0f, 1f) * 100).toInt()
            AlertDialog(
                onDismissRequest = { },
                title = { Text(stringResource(R.string.updater_downloading_title)) },
                text = {
                    Column {
                        LinearProgressIndicator(progress = { state.fraction.coerceIn(0f, 1f) })
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(stringResource(R.string.updater_downloading_format, percent))
                    }
                },
                confirmButton = { }
            )
        }

        is AppUpdateState.ReadyToInstall -> {
            val canInstall = canInstallUpdates(context)
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.updater_title)) },
                text = {
                    Column {
                        Text(stringResource(R.string.updater_ready_message))
                        if (!canInstall) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.updater_install_permission_message),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        if (canInstall) launchInstaller(context, state.file)
                        else launchInstallPermissionSettings(context)
                    }) {
                        Text(stringResource(R.string.updater_install))
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.updater_later))
                    }
                }
            )
        }

        is AppUpdateState.Failed -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.updater_failed_title)) },
                text = { Text(stringResource(R.string.updater_download_failed)) },
                confirmButton = {
                    Button(onClick = { onDownloadUpdate(state.update) }) {
                        Text(stringResource(R.string.updater_retry))
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_close))
                    }
                }
            )
        }
    }
}

private fun formatSizeMb(bytes: Long): String =
    if (bytes <= 0) "—" else String.format(Locale.getDefault(), "%.0f MB", bytes / 1_000_000.0)

private fun canInstallUpdates(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

private fun launchInstallPermissionSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${context.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

private fun launchInstaller(context: Context, apkFile: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(intent)
}
