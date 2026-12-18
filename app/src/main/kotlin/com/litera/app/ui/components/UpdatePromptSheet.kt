package com.litera.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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

@Composable
fun UpdatePromptSheet(
    appUpdateManager: AppUpdateManager
) {
    val state by appUpdateManager.updateState.collectAsStateWithLifecycle()
    val context = LocalContext.current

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
                        onClick = { appUpdateManager.openReleaseInBrowser(s) },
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

        else -> Unit
    }
}
