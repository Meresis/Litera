package com.litera.app.ui.screens.onboarding

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.litera.app.BuildConfig
import com.litera.app.R
import com.litera.app.domain.model.AppColorTheme
import com.litera.app.domain.model.ThemeMode
import com.litera.app.ui.theme.usesDarkColors
import com.litera.app.ui.theme.colorSchemeFor
import androidx.compose.ui.platform.LocalDensity
import com.litera.app.domain.model.BookCategory
import com.litera.app.ui.i18n.localizedLabel
import com.litera.app.ui.i18n.localizedShortLabel
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.litera.app.ui.components.findActivity
import com.litera.app.ui.theme.LocalLiteraDisplayFont
import com.litera.app.ui.theme.previewSwatchesFor

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    onScanFirstIsbn: () -> Unit = onFinished,
    viewModel: OnboardingViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val selectedTheme by viewModel.colorTheme.collectAsStateWithLifecycle()
    val preferredCategories by viewModel.preferredCategories.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context.findActivity()

    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onGoogleConsentResult(
            activity = activity,
            resultCode = result.resultCode,
            data = result.data,
            onCompleteWithoutRestore = onFinished
        )
    }

    val csvImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.importCsvFromUri(it, onFinished) }
    }

    LaunchedEffect(state.pendingConsentIntent) {
        val pi = state.pendingConsentIntent ?: return@LaunchedEffect
        viewModel.consumePendingConsentIntent()
        try {
            consentLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
        } catch (t: Throwable) {
            viewModel.onConsentLaunchFailed(t)
        }
    }

    Scaffold(
        bottomBar = {
            if (state.initResult?.hasExistingBackup != true) {
                TextButton(
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
                    onClick = { viewModel.finishOnboarding(onFinished) },
                    enabled = !state.isConnecting && !state.isRestoring
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_skip_to_library),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.surface
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // En-tête de bienvenue
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.litera_logo),
                    contentDescription = stringResource(R.string.onboarding_logo_cd),
                    modifier = Modifier
                        .size(96.dp)
                        .clip(RoundedCornerShape(24.dp))
                )
                Text(
                    text = stringResource(R.string.app_name),
                    fontFamily = LocalLiteraDisplayFont.current,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.headlineLarge
                )
                Text(
                    text = stringResource(R.string.onboarding_tagline),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            // Personnalisation rapide (Formats lus + Thème)
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(stringResource(R.string.onboarding_formats_title), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BookCategory.entries.forEach { category ->
                            val selected = category.name in preferredCategories
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.toggleCategory(category) },
                                leadingIcon = if (selected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                label = { Text(category.localizedShortLabel()) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                ),
                                border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            )
                        }
                    }

                    Text(stringResource(R.string.onboarding_theme_title), style = MaterialTheme.typography.titleSmall)
                    val systemDark = isSystemInDarkTheme()
                    FlowRow(
                        modifier = Modifier.selectableGroup(),
                        maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.25f) 1 else 2,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AppColorTheme.entries.forEach { theme ->
                            val isSelected = selectedTheme == theme
                            val dark = theme.usesDarkColors(ThemeMode.SYSTEM, systemDark)
                            val preview = colorSchemeFor(theme, dark)
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) preview.secondaryContainer else preview.surface,
                                border = if (isSelected) {
                                    BorderStroke(1.5.dp, preview.primary)
                                } else BorderStroke(1.dp, preview.outlineVariant),
                                modifier = Modifier.weight(1f).selectable(isSelected, role = Role.RadioButton) {
                                    viewModel.selectColorTheme(theme)
                                }
                            ) {
                                Row(
                                    modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (isSelected) {
                                        Icon(Icons.Rounded.Check, null, Modifier.size(20.dp),
                                            tint = preview.onSecondaryContainer)
                                    } else Row(horizontalArrangement = Arrangement.spacedBy((-4).dp)) {
                                        previewSwatchesFor(theme, dark).take(2).forEach { swatch ->
                                            Box(
                                                modifier = Modifier
                                                    .size(14.dp)
                                                    .clip(CircleShape)
                                                    .background(swatch)
                                                    .border(1.dp, preview.surface, CircleShape)
                                            )
                                        }
                                    }
                                    Text(
                                        text = theme.localizedLabel(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isSelected) preview.onSecondaryContainer else preview.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            state.statusMessage?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center
                )
            }

            state.errorMessage?.let { err ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (state.initResult?.hasExistingBackup == true) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudDone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = stringResource(R.string.onboarding_drive_backup_found),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Button(
                            onClick = { viewModel.restoreFromDrive(onFinished) },
                            enabled = !state.isRestoring,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            if (state.isRestoring) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.onboarding_restoring))
                            } else {
                                Icon(Icons.Rounded.CloudDownload, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.onboarding_restore_cta), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        OutlinedButton(
                            onClick = { viewModel.finishOnboarding(onFinished) },
                            enabled = !state.isRestoring,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.onboarding_start_empty), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            } else {
                // Premier ajout ou restauration Drive
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(stringResource(R.string.onboarding_start_library), style = MaterialTheme.typography.titleSmall)
                        OnboardingButtons { buttonModifier ->
                            OutlinedButton(
                                onClick = { viewModel.finishOnboarding(onScanFirstIsbn) },
                                enabled = !state.isConnecting && !state.isRestoring,
                                modifier = buttonModifier
                            ) {
                                Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.onboarding_scan_isbn), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = { csvImportLauncher.launch(arrayOf("text/*", "application/*")) },
                                enabled = !state.isConnecting && !state.isRestoring,
                                modifier = buttonModifier
                            ) {
                                Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.onboarding_import_csv), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        Button(
                            onClick = { viewModel.signInWithGoogle(activity, onFinished) },
                            enabled = !state.isConnecting && !state.isRestoring,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            if (state.isConnecting || state.isRestoring) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    stringResource(
                                        if (state.isRestoring) R.string.onboarding_importing else R.string.onboarding_connecting
                                    )
                                )
                            } else {
                                Text(
                                    stringResource(R.string.onboarding_connect_drive),
                                    textAlign = TextAlign.Center, maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }


            }
        }
    }
}

@Composable
private fun OnboardingButtons(content: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 400.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                content(Modifier.fillMaxWidth().heightIn(min = 48.dp))
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                content(Modifier.weight(1f).heightIn(min = 48.dp))
            }
        }
    }
}
