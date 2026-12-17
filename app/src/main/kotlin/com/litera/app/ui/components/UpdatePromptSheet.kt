package com.litera.app.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.litera.app.BuildConfig
import com.litera.app.R
import com.litera.app.data.remote.drive.AppUpdateManager
import com.litera.app.data.remote.drive.UpdateUiState
import com.litera.app.ui.i18n.formatFileSizeLocalized
import com.litera.app.ui.theme.LocalLiteraDisplayFont
import java.io.File
import java.util.Locale

@Composable
fun UpdatePromptSheet(
    appUpdateManager: AppUpdateManager
) {
    val state by appUpdateManager.updateState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var needsUnknownSourcePermission by remember { mutableStateOf(false) }
    var lastLaunchedFile by remember { mutableStateOf<String?>(null) }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val current = appUpdateManager.updateState.value
        if (current is UpdateUiState.ReadyToInstall && appUpdateManager.canRequestPackageInstalls()) {
            needsUnknownSourcePermission = false
            lastLaunchedFile = current.apkFile.absolutePath
            runCatching {
                context.startActivity(appUpdateManager.buildInstallIntent(current.apkFile))
            }
        }
    }

    LaunchedEffect(state) {
        if (state is UpdateUiState.ReadyToInstall) {
            val ready = state as UpdateUiState.ReadyToInstall
            if (appUpdateManager.canRequestPackageInstalls()) {
                needsUnknownSourcePermission = false
                if (lastLaunchedFile != ready.apkFile.absolutePath) {
                    lastLaunchedFile = ready.apkFile.absolutePath
                    runCatching {
                        context.startActivity(appUpdateManager.buildInstallIntent(ready.apkFile))
                    }
                }
            } else {
                needsUnknownSourcePermission = true
            }
        } else {
            needsUnknownSourcePermission = false
            if (state is UpdateUiState.Idle) {
                lastLaunchedFile = null
            }
        }
    }

    when (val s = state) {
        is UpdateUiState.Available -> {
            AlertDialog(
                onDismissRequest = { appUpdateManager.postponeUpdate(s.version) },
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(30.dp)
                    )
                },
                title = {
                    Text(
                        text = stringResource(R.string.update_dialog_title, s.version),
                        style = MaterialTheme.typography.headlineSmall,
                        fontFamily = LocalLiteraDisplayFont.current
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val sizeText = formatFileSizeLocalized(s.sizeBytes, context)
                        Text(
                            text = stringResource(
                                R.string.update_version_transition,
                                BuildConfig.VERSION_NAME,
                                s.version
                            ) + if (sizeText.isNotEmpty()) " ($sizeText)" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val notes = s.changelog.ifBlank {
                            stringResource(R.string.update_default_notes)
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.update_whats_new_label),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = notes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { appUpdateManager.startDownload(s) },
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(stringResource(R.string.action_update_now))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { appUpdateManager.postponeUpdate(s.version) }) {
                        Text(stringResource(R.string.action_later))
                    }
                }
            )
        }

        is UpdateUiState.Downloading -> {
            AlertDialog(
                onDismissRequest = {},
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                title = {
                    Text(
                        text = stringResource(R.string.update_downloading_title, s.version),
                        style = MaterialTheme.typography.titleLarge,
                        fontFamily = LocalLiteraDisplayFont.current
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (s.totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { s.progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(50))
                            )
                            val pct = (s.progress * 100).toInt()
                            Text(
                                text = stringResource(
                                    R.string.update_downloading_pct,
                                    pct,
                                    formatFileSizeLocalized(s.downloadedBytes, context),
                                    formatFileSizeLocalized(s.totalBytes, context)
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(50))
                            )
                            Text(
                                text = stringResource(
                                    R.string.update_downloading_bytes,
                                    formatFileSizeLocalized(s.downloadedBytes, context)
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    OutlinedButton(
                        onClick = appUpdateManager::cancelDownload,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        is UpdateUiState.ReadyToInstall -> {
            AlertDialog(
                onDismissRequest = appUpdateManager::dismiss,
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.InstallMobile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(30.dp)
                    )
                },
                title = {
                    Text(
                        text = if (needsUnknownSourcePermission) {
                            stringResource(R.string.update_perm_title)
                        } else {
                            stringResource(R.string.update_ready_title, s.version)
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontFamily = LocalLiteraDisplayFont.current
                    )
                },
                text = {
                    Text(
                        text = if (needsUnknownSourcePermission) {
                            stringResource(R.string.update_perm_body)
                        } else {
                            stringResource(
                                R.string.update_ready_body,
                                formatFileSizeLocalized(s.apkFile.length(), context)
                            )
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (needsUnknownSourcePermission) {
                                runCatching {
                                    unknownSourcesLauncher.launch(appUpdateManager.buildManageUnknownSourcesIntent())
                                }
                            } else {
                                runCatching {
                                    context.startActivity(appUpdateManager.buildInstallIntent(s.apkFile))
                                }
                            }
                        },
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            stringResource(
                                if (needsUnknownSourcePermission) R.string.action_allow else R.string.action_install
                            )
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = appUpdateManager::dismiss) {
                        Text(stringResource(R.string.action_close))
                    }
                }
            )
        }

        else -> Unit
    }
}
