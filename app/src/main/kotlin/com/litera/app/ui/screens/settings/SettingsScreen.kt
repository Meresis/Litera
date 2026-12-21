package com.litera.app.ui.screens.settings

import com.litera.app.domain.model.BackupStatusCode
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.webkit.CookieManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.compose.runtime.SideEffect
import androidx.compose.material3.RadioButton
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.StarRate
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.litera.app.BuildConfig
import com.litera.app.R
import com.litera.app.data.remote.drive.UpdateUiState
import com.litera.app.domain.model.AppColorTheme
import com.litera.app.domain.model.AppFontStyle
import com.litera.app.domain.model.AudiobookshelfConfig
import com.litera.app.domain.model.AudiobookshelfSyncState
import com.litera.app.domain.model.BackupStatusInfo
import com.litera.app.domain.model.DriveBackupFileInfo
import com.litera.app.domain.model.KindleSyncConfig
import com.litera.app.domain.model.ThemeMode
import com.litera.app.domain.util.LocaleFormatter
import com.litera.app.ui.components.LiteraSectionTopBar
import com.litera.app.ui.components.findActivity
import com.litera.app.ui.i18n.AppLanguage
import com.litera.app.ui.i18n.formatFileSizeLocalized
import com.litera.app.ui.i18n.localizedChangelogEntries
import com.litera.app.ui.i18n.localizedLabel
import com.litera.app.ui.i18n.localizedSubtitle
import com.litera.app.ui.theme.fontPairFor
import com.litera.app.ui.theme.previewSwatchesFor
import com.litera.app.ui.theme.colorSchemeFor
import com.litera.app.ui.theme.usesDarkColors
import kotlinx.coroutines.launch
import java.util.Locale

private val StatusConnectedGreen = Color(0xFF2E7D32)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenKindleSync: () -> Unit = {},
    onOpenLibraryHealth: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val colorTheme by viewModel.colorTheme.collectAsStateWithLifecycle()
    val fontStyle by viewModel.fontStyle.collectAsStateWithLifecycle()
    val backupStatus by viewModel.backupStatus.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val availableUpdateVersion by viewModel.availableUpdateVersion.collectAsStateWithLifecycle()
    val pendingIntent by viewModel.pendingConsentIntent.collectAsStateWithLifecycle()
    val isConnectingDrive by viewModel.isConnectingDrive.collectAsStateWithLifecycle()
    val driveAuthError by viewModel.driveAuthError.collectAsStateWithLifecycle()
    val isLoadingDriveBackups by viewModel.isLoadingDriveBackups.collectAsStateWithLifecycle()
    val isRestoringFromDrive by viewModel.isRestoringFromDrive.collectAsStateWithLifecycle()
    val availableDriveBackups by viewModel.availableDriveBackups.collectAsStateWithLifecycle()

    val absConfig by viewModel.absConfig.collectAsStateWithLifecycle()
    val absSyncState by viewModel.absSyncState.collectAsStateWithLifecycle()
    val absServerUrlInput by viewModel.absServerUrlInput.collectAsStateWithLifecycle()
    val absApiKeyInput by viewModel.absApiKeyInput.collectAsStateWithLifecycle()
    val isTestingAbsConnection by viewModel.isTestingAbsConnection.collectAsStateWithLifecycle()
    val absConnectionFeedback by viewModel.absConnectionFeedback.collectAsStateWithLifecycle()

    val kindleConfig by viewModel.kindleConfig.collectAsStateWithLifecycle()
    val isRecalculatingResale by viewModel.isRecalculatingResale.collectAsStateWithLifecycle()
    val restorePreviewState by viewModel.restorePreviewState.collectAsStateWithLifecycle()
    val isPreparingRestorePreview by viewModel.isPreparingRestorePreview.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val activity = context.findActivity()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val activeLocale = LocaleFormatter.activeLocale(context)

    var showDriveSheet by remember { mutableStateOf(false) }
    var showAbsSheet by remember { mutableStateOf(false) }
    var showKindleSheet by remember { mutableStateOf(false) }
    var showImportExportSheet by remember { mutableStateOf(false) }
    var showColorThemeSheet by remember { mutableStateOf(false) }
    var showFontStyleSheet by remember { mutableStateOf(false) }
    var showLanguageSheet by remember { mutableStateOf(false) }
    var showChangelogDialog by remember { mutableStateOf(false) }
    var showDiagnosticDialog by remember { mutableStateOf(false) }
    var advancedConnectorsExpanded by remember { mutableStateOf(false) }
    var versionTapCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(updateState) {
        when (val u = updateState) {
            is UpdateUiState.UpToDate -> {
                snackbarHostState.showSnackbar(
                    context.getString(R.string.settings_already_up_to_date, u.currentVersion)
                )
                viewModel.acknowledgeUpdateFeedback()
            }
            is UpdateUiState.Error -> {
                snackbarHostState.showSnackbar(u.message)
                viewModel.acknowledgeUpdateFeedback()
            }
            else -> Unit
        }
    }

    fun openExternalUrl(url: String) {
        val opened = runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.isSuccess
        if (!opened) {
            scope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.settings_open_link_failed))
            }
        }
    }

    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onGoogleConsentResult(
            activity = activity,
            resultCode = result.resultCode,
            data = result.data
        )
    }

    LaunchedEffect(pendingIntent) {
        val pi = pendingIntent ?: return@LaunchedEffect
        viewModel.consumePendingConsentIntent()
        try {
            consentLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
        } catch (t: Throwable) {
            viewModel.onConsentLaunchFailed(t)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.feedbackMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let(viewModel::exportJsonToUri) }

    val importJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(viewModel::importJsonFromUri) }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> uri?.let(viewModel::exportCsvToUri) }

    val importCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(viewModel::importCsvFromUri) }

    val exportZipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> uri?.let(viewModel::exportZipToUri) }

    val importZipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            viewModel.requestZipRestorePreview(it)
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            LiteraSectionTopBar(
                title = stringResource(R.string.settings_title),
                subtitle = stringResource(R.string.settings_subtitle),
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // GROUPE 1 — Comptes & Synchronisations
            SettingsGroupHeader(stringResource(R.string.settings_group_accounts))
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val driveSubtitle = if (backupStatus.isDriveConnected) {
                        val time = backupStatus.lastDriveBackupAt?.let {
                            LocaleFormatter.formatDateTime(it, activeLocale)
                        }
                        if (time != null) {
                            stringResource(R.string.settings_drive_connected_time, time)
                        } else {
                            stringResource(
                                R.string.settings_drive_connected_email,
                                backupStatus.connectedEmail ?: "Drive"
                            )
                        }
                    } else {
                        stringResource(R.string.settings_drive_disconnected)
                    }
                    SettingsAccountRow(
                        icon = if (backupStatus.isDriveConnected) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                        title = stringResource(R.string.settings_drive_title),
                        subtitle = driveSubtitle,
                        isConnected = backupStatus.isDriveConnected,
                        onClick = { showDriveSheet = true }
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    val kindleConnected = kindleConfig.lastSyncAt != null
                    val kindleSubtitle = buildKindleSubtitle(kindleConfig, context, activeLocale)
                    SettingsAccountRow(
                        icon = Icons.Rounded.AutoStories,
                        title = stringResource(R.string.kindle_title),
                        subtitle = kindleSubtitle,
                        isConnected = kindleConnected,
                        onClick = { showKindleSheet = true }
                    )
                }
            }

            // GROUPE 2 — Bibliothèque & Données
            SettingsGroupHeader(stringResource(R.string.settings_group_data))
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsActionRow(
                        icon = Icons.Rounded.ImportExport,
                        title = stringResource(R.string.settings_import_export_title),
                        subtitle = stringResource(R.string.settings_import_export_sub),
                        onClick = { showImportExportSheet = true }
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    SettingsActionRow(
                        icon = Icons.Rounded.HealthAndSafety,
                        title = stringResource(R.string.settings_library_health_title),
                        subtitle = stringResource(R.string.settings_library_health_sub),
                        onClick = onOpenLibraryHealth
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    SettingsActionRow(
                        icon = Icons.Rounded.Refresh,
                        title = stringResource(R.string.settings_recalc_title),
                        subtitle = if (isRecalculatingResale) {
                            stringResource(R.string.settings_recalc_running)
                        } else {
                            stringResource(R.string.settings_recalc_sub)
                        },
                        enabled = !isRecalculatingResale,
                        onClick = viewModel::recalculateAllResaleEstimates,
                        trailingContent = {
                            if (isRecalculatingResale) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    )
                }
            }

            // GROUPE 3 — Apparence & Préférences
            SettingsGroupHeader(stringResource(R.string.settings_group_appearance))
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Palette,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(stringResource(R.string.settings_display_mode), style = MaterialTheme.typography.titleSmall)
                            if (LocalDensity.current.fontScale > 1.2f) {
                                Column(Modifier.fillMaxWidth().selectableGroup()) {
                                    ThemeMode.entries.forEach { mode ->
                                        val selected = themeMode == mode
                                        Row(
                                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                                .selectable(selected, role = Role.RadioButton) {
                                                    viewModel.setThemeMode(mode)
                                                },
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(selected, onClick = null)
                                            Text(mode.localizedLabel(), Modifier.padding(start = 12.dp))
                                        }
                                    }
                                }
                            } else SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                ThemeMode.entries.forEachIndexed { idx, mode ->
                                    SegmentedButton(
                                        selected = themeMode == mode,
                                        onClick = { viewModel.setThemeMode(mode) },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = idx,
                                            count = ThemeMode.entries.size
                                        )
                                    ) {
                                        Text(
                                            text = mode.localizedLabel(),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    val activeSwatches = previewSwatchesFor(colorTheme, colorTheme.usesDarkColors(themeMode, isSystemInDarkTheme()))
                    SettingsActionRow(
                        icon = Icons.Rounded.Palette,
                        title = stringResource(R.string.settings_color_theme),
                        subtitle = "${colorTheme.localizedLabel()} • ${colorTheme.localizedSubtitle()}",
                        onClick = { showColorThemeSheet = true },
                        trailingContent = {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                activeSwatches.forEach { swatch ->
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(swatch)
                                            .border(
                                                width = 1.dp,
                                                color = MaterialTheme.colorScheme.outline,
                                                shape = CircleShape
                                            )
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    SettingsActionRow(
                        icon = Icons.Rounded.TextFields,
                        title = stringResource(R.string.settings_font_style),
                        subtitle = "${fontStyle.localizedLabel()} • ${fontStyle.localizedSubtitle()}",
                        onClick = { showFontStyleSheet = true }
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    val currentLanguage = remember(activeLocale) { AppLanguage.current() }
                    SettingsActionRow(
                        icon = Icons.Rounded.Language,
                        title = stringResource(R.string.settings_language),
                        subtitle = currentLanguage.displayName(),
                        onClick = { showLanguageSheet = true }
                    )
                }
            }

            // Sous-section Connecteurs avancés (Auto-hébergement)
            SettingsGroupHeader(stringResource(R.string.settings_group_connectors))
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val isAbsConfigured = absConfig.hasApiKey && absConfig.serverUrl.isNotBlank()
                    SettingsActionRow(
                        icon = Icons.Rounded.Headphones,
                        title = stringResource(R.string.settings_self_hosted_servers),
                        subtitle = if (isAbsConfigured) {
                            stringResource(R.string.settings_abs_connected_short)
                        } else {
                            stringResource(R.string.settings_abs_optional)
                        },
                        onClick = { advancedConnectorsExpanded = !advancedConnectorsExpanded },
                        trailingContent = {
                            Icon(
                                imageVector = if (advancedConnectorsExpanded) {
                                    Icons.Rounded.ExpandLess
                                } else {
                                    Icons.Rounded.ExpandMore
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    )
                    AnimatedVisibility(visible = advancedConnectorsExpanded) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            val absSubtitle = if (!isAbsConfigured) stringResource(R.string.settings_abs_not_configured)
                            else listOfNotNull(
                                absConfig.connectedUsername?.let { stringResource(R.string.abs_account_configured_user, it) }
                                    ?: stringResource(R.string.settings_abs_configured),
                                if (absSyncState.isSyncing) stringResource(R.string.settings_syncing_progress)
                                else absSyncState.lastError,
                                absConfig.lastSyncAt?.let {
                                    stringResource(R.string.abs_last_sync_at, LocaleFormatter.formatDateTime(it, activeLocale))
                                },
                                absSummary(absConfig)
                            ).joinToString("\n")
                            SettingsAccountRow(
                                icon = Icons.Rounded.Headphones,
                                title = "Audiobookshelf",
                                subtitle = absSubtitle,
                                isConnected = isAbsConfigured && absSyncState.lastError == null,
                                onClick = { showAbsSheet = true }
                            )
                        }
                    }
                }
            }

            // GROUPE 4 — Application & À propos (Play Store)
            SettingsGroupHeader(stringResource(R.string.settings_group_about))
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsActionRow(
                        icon = Icons.Rounded.PrivacyTip,
                        title = stringResource(R.string.settings_privacy_title),
                        subtitle = stringResource(R.string.settings_privacy_sub),
                        onClick = { openExternalUrl("https://litera-app.fr/privacy") }
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    SettingsActionRow(
                        icon = Icons.Rounded.Description,
                        title = stringResource(R.string.settings_terms_title),
                        subtitle = stringResource(R.string.settings_terms_sub),
                        onClick = { openExternalUrl("https://litera-app.fr/terms") }
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    SettingsActionRow(
                        icon = Icons.Rounded.BugReport,
                        title = stringResource(R.string.settings_support_title),
                        subtitle = stringResource(R.string.settings_support_sub),
                        onClick = {
                            val body = context.getString(
                                R.string.settings_support_email_body,
                                Build.MANUFACTURER,
                                Build.MODEL,
                                Build.VERSION.RELEASE,
                                Build.VERSION.SDK_INT,
                                BuildConfig.VERSION_NAME,
                                BuildConfig.VERSION_CODE
                            )
                            val emailIntent = Intent(Intent.ACTION_SENDTO).apply {
                                data = Uri.parse("mailto:support@litera-app.fr")
                                putExtra(
                                    Intent.EXTRA_SUBJECT,
                                    context.getString(R.string.settings_support_email_subject, BuildConfig.VERSION_NAME)
                                )
                                putExtra(Intent.EXTRA_TEXT, body)
                            }
                            val launched = runCatching { context.startActivity(emailIntent) }.isSuccess
                            if (!launched) {
                                scope.launch {
                                    snackbarHostState.showSnackbar(context.getString(R.string.settings_no_email_app))
                                }
                            }
                        }
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    SettingsActionRow(
                        icon = Icons.Rounded.StarRate,
                        title = stringResource(R.string.settings_rate_title),
                        subtitle = stringResource(R.string.settings_rate_sub),
                        onClick = {
                            val pkg = context.packageName
                            val marketOpened = runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
                                )
                            }.isSuccess
                            if (!marketOpened) {
                                openExternalUrl("https://play.google.com/store/apps/details?id=$pkg")
                            }
                        }
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    SettingsActionRow(
                        icon = Icons.Rounded.NewReleases,
                        title = stringResource(R.string.settings_changelog_title),
                        subtitle = stringResource(R.string.settings_changelog_sub),
                        onClick = { showChangelogDialog = true }
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    // Mises à jour OTA + Easter Egg 7 appuis rapides pour Diagnostic
                    val displayVersion = BuildConfig.VERSION_NAME
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                versionTapCount++
                                if (versionTapCount >= 7) {
                                    versionTapCount = 0
                                    showDiagnosticDialog = true
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SystemUpdate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(stringResource(R.string.settings_updates_title), style = MaterialTheme.typography.titleSmall)
                                    if (!availableUpdateVersion.isNullOrBlank()) {
                                        Badge(containerColor = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Text(
                                    text = if (!availableUpdateVersion.isNullOrBlank()) {
                                        stringResource(
                                            R.string.settings_version_update_avail,
                                            displayVersion,
                                            availableUpdateVersion!!
                                        )
                                    } else {
                                        stringResource(R.string.settings_version_label, displayVersion)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (!availableUpdateVersion.isNullOrBlank()) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = viewModel::checkForUpdatesManually,
                            enabled = updateState !is UpdateUiState.Checking,
                            shape = RoundedCornerShape(50)
                        ) {
                            if (updateState is UpdateUiState.Checking) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.settings_checking_short), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            } else {
                                Text(stringResource(R.string.settings_check_btn), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDriveSheet) {
        GoogleDriveBottomSheet(
            backupStatus = backupStatus,
            isConnectingDrive = isConnectingDrive,
            isLoadingDriveBackups = isLoadingDriveBackups,
            isRestoringFromDrive = isRestoringFromDrive,
            driveAuthError = driveAuthError,
            locale = activeLocale,
            onConnect = { viewModel.connectGoogleDrive(activity) },
            onDisconnect = viewModel::disconnectGoogleDrive,
            onBackupNow = { viewModel.backupNow(forceOverwrite = false) },
            onForceBackupNow = { viewModel.backupNow(forceOverwrite = true) },
            onOpenRestorePicker = viewModel::openDriveRestorePicker,
            onDismiss = { showDriveSheet = false }
        )
    }

    if (showAbsSheet) {
        AudiobookshelfBottomSheet(
            serverUrl = absServerUrlInput,
            apiKey = absApiKeyInput,
            config = absConfig,
            syncState = absSyncState,
            isTestingConnection = isTestingAbsConnection,
            connectionFeedback = absConnectionFeedback,
            locale = activeLocale,
            onServerUrlChange = viewModel::onAbsServerUrlChange,
            onApiKeyChange = viewModel::onAbsApiKeyChange,
            onTestConnection = viewModel::testAbsConnection,
            onToggleLibrary = viewModel::toggleAbsLibrarySelection,
            onAutoSyncChange = viewModel::setAbsAutoSyncOnLaunch,
            onSyncNow = viewModel::syncAudiobookshelfNow,
            onDisconnect = viewModel::disconnectAudiobookshelf,
            onDismiss = { showAbsSheet = false }
        )
    }

    if (showKindleSheet) {
        KindleBottomSheet(
            config = kindleConfig,
            locale = activeLocale,
            onToggleStoreBooks = viewModel::setKindleSyncStoreBooks,
            onTogglePersonalDocs = viewModel::setKindleSyncPersonalDocs,
            onOpenSync = {
                showKindleSheet = false
                onOpenKindleSync()
            },
            onDisconnect = {
                val cm = CookieManager.getInstance()
                cm.removeAllCookies {
                    cm.flush()
                    viewModel.onKindleCookiesCleared()
                }
                showKindleSheet = false
            },
            onDismiss = { showKindleSheet = false }
        )
    }

    if (showImportExportSheet) {
        ImportExportBottomSheet(
            onExportJson = {
                showImportExportSheet = false
                exportJsonLauncher.launch("litera_backup.json")
            },
            onImportJson = {
                showImportExportSheet = false
                importJsonLauncher.launch(arrayOf("application/json", "*/*"))
            },
            onExportCsv = {
                showImportExportSheet = false
                exportCsvLauncher.launch("litera_bibliotheque.csv")
            },
            onImportCsv = {
                showImportExportSheet = false
                importCsvLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "*/*"))
            },
            onExportZip = {
                showImportExportSheet = false
                exportZipLauncher.launch("litera_archive_complete.zip")
            },
            onImportZip = {
                showImportExportSheet = false
                importZipLauncher.launch(arrayOf("application/zip", "*/*"))
            },
            onDismiss = { showImportExportSheet = false }
        )
    }

    if (showColorThemeSheet) {
        ColorThemeBottomSheet(
            selected = colorTheme,
            mode = themeMode,
            onSelect = { chosen ->
                viewModel.setColorTheme(chosen)
            },
            onDismiss = { showColorThemeSheet = false }
        )
    }

    if (showFontStyleSheet) {
        FontStyleBottomSheet(
            selected = fontStyle,
            onSelect = { chosen ->
                viewModel.setFontStyle(chosen)
            },
            onDismiss = { showFontStyleSheet = false }
        )
    }

    if (showLanguageSheet) {
        LanguageBottomSheet(
            selected = AppLanguage.current(),
            onSelect = { chosen ->
                showLanguageSheet = false
                AppLanguage.apply(chosen)
            },
            onDismiss = { showLanguageSheet = false }
        )
    }

    availableDriveBackups?.let { backups ->
        val masterEmpty = backups.firstOrNull { it.isMaster }?.isLikelyEmpty == true
        AlertDialog(
            onDismissRequest = viewModel::dismissDriveRestorePicker,
            title = { Text(stringResource(R.string.drive_picker_title)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (masterEmpty) {
                        Text(
                            text = stringResource(R.string.drive_picker_master_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    backups.forEach { backup ->
                        val title = formatBackupLabel(backup, context, activeLocale)
                        val sizeText = formatFileSizeLocalized(backup.sizeBytes, context, emptyAsUnknown = true)
                        val subtitle = buildString {
                            append(sizeText)
                            if (backup.isLikelyEmpty) {
                                append(stringResource(R.string.drive_picker_empty_suffix))
                            } else if (backup.isMaster) {
                                append(stringResource(R.string.drive_picker_latest_suffix))
                            }
                        }
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (backup.isLikelyEmpty) {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .let { mod ->
                                    if (!backup.isLikelyEmpty) {
                                        mod.clickable { viewModel.requestDriveRestorePreview(backup.id) }
                                    } else {
                                        mod
                                    }
                                }
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (backup.isLikelyEmpty) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (backup.isLikelyEmpty) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = viewModel::dismissDriveRestorePicker) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (isPreparingRestorePreview) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.restore_diff_analyzing_title)) },
            text = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    Text(
                        text = stringResource(R.string.restore_diff_analyzing_body),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {}
        )
    }

    restorePreviewState?.let { state ->
        val preview = state.preview
        AlertDialog(
            onDismissRequest = viewModel::dismissRestorePreview,
            title = { Text(stringResource(R.string.restore_diff_title)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.restore_diff_source, preview.sourceLabel),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    val dateFormat = java.text.DateFormat.getDateTimeInstance(
                        java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT,
                        androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
                    )
                    val size = preview.sourceSizeBytes?.let { android.text.format.Formatter.formatFileSize(context, it) }
                    val date = preview.sourceLastModifiedAt?.let { dateFormat.format(java.util.Date(it)) }
                    if (size != null && date != null) Text(stringResource(R.string.restore_diff_file_meta, size, date))
                    else (size ?: date)?.let { Text(it) }
                    preview.archiveExportedAt?.let {
                        Text(stringResource(R.string.restore_diff_exported_at, dateFormat.format(java.util.Date(it))))
                    }
                    if (preview.isEmptyArchive) {
                        Text(stringResource(R.string.restore_diff_empty_archive_warning), color = MaterialTheme.colorScheme.error)
                    }
                    Text(
                        text = stringResource(
                            R.string.restore_diff_counts,
                            preview.currentBookCount,
                            preview.incomingBookCount
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider()
                    Text(
                        text = stringResource(R.string.restore_diff_added, preview.addedCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = StatusConnectedGreen
                    )
                    Text(
                        text = stringResource(R.string.restore_diff_updated, preview.updatedCount),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = stringResource(R.string.restore_diff_unchanged, preview.unchangedCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (preview.isReplaceMode) {
                        Text(
                            text = stringResource(R.string.restore_diff_removed, preview.removedCount),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (preview.removedCount > 0) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    if (preview.sampleAddedTitles.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                R.string.restore_diff_sample_added,
                                preview.sampleAddedTitles.joinToString(", ")
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (preview.sampleRemovedTitles.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                R.string.restore_diff_sample_removed,
                                preview.sampleRemovedTitles.joinToString(", ")
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(enabled = !preview.isEmptyArchive, onClick = viewModel::confirmPendingRestore) {
                    Text(stringResource(R.string.restore_diff_confirm_btn))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissRestorePreview) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showChangelogDialog) {
        val changelogEntries = localizedChangelogEntries()
        AlertDialog(
            onDismissRequest = { showChangelogDialog = false },
            title = { Text(stringResource(R.string.changelog_dialog_title)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (BuildConfig.DEBUG) {
                        Text(
                            text = stringResource(R.string.changelog_unreleased_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        stringArrayResource(R.array.changelog_unreleased).forEach { line ->
                            Text("• $line", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    changelogEntries.forEach { entry ->
                        Text(
                            text = stringResource(R.string.changelog_entry_header, entry.version, entry.date),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        entry.changes.forEach { line ->
                            Text("• $line", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showChangelogDialog = false }) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }

    if (showDiagnosticDialog) {
        val folderIdDisplay = backupStatus.userDriveFolderId ?: stringResource(R.string.diag_drive_folder_pending)
        AlertDialog(
            onDismissRequest = { showDiagnosticDialog = false },
            title = { Text(stringResource(R.string.diag_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.diag_drive_folder, folderIdDisplay),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = stringResource(R.string.diag_update_source),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = stringResource(R.string.diag_package, BuildConfig.APPLICATION_ID),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = stringResource(R.string.diag_sha1, BuildConfig.SIGNING_SHA1),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = stringResource(R.string.diag_build, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showDiagnosticDialog = false }) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }
}

@Composable
private fun SettingsGroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
private fun SettingsAccountRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isConnected: Boolean,
    onClick: () -> Unit,
    trailingContent: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = if (trailingContent != null) 4.dp else 12.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isConnected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            if (isConnected) StatusConnectedGreen else MaterialTheme.colorScheme.outline
                        )
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (subtitle.contains('\n')) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (trailingContent != null) {
            trailingContent()
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    trailingContent: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (trailingContent != null) {
            trailingContent()
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun GoogleDriveBottomSheet(
    backupStatus: BackupStatusInfo,
    isConnectingDrive: Boolean,
    isLoadingDriveBackups: Boolean,
    isRestoringFromDrive: Boolean,
    driveAuthError: String?,
    locale: Locale,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onBackupNow: () -> Unit,
    onForceBackupNow: () -> Unit,
    onOpenRestorePicker: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (backupStatus.isDriveConnected) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                    contentDescription = null,
                    tint = if (backupStatus.isDriveConnected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                )
                Text(stringResource(R.string.drive_sheet_title), style = MaterialTheme.typography.titleMedium)
            }

            Text(
                text = backupStatusText(backupStatus),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            backupStatus.lastLocalBackupAt?.let {
                Text(
                    text = stringResource(R.string.drive_last_local, LocaleFormatter.formatDateTime(it, locale)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            backupStatus.lastDriveBackupAt?.let {
                Text(
                    text = stringResource(R.string.drive_last_sync, LocaleFormatter.formatDateTime(it, locale)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!backupStatus.isDriveConnected) {
                    Button(
                        onClick = onConnect,
                        enabled = !isConnectingDrive
                    ) {
                        if (isConnectingDrive) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.abs_testing_short))
                        } else {
                            Text(stringResource(R.string.drive_connect_btn))
                        }
                    }
                } else {
                    OutlinedButton(onClick = onDisconnect) {
                        Text(stringResource(R.string.drive_disconnect_btn, backupStatus.connectedEmail ?: "Drive"))
                    }
                }
                OutlinedButton(onClick = onBackupNow) {
                    Icon(Icons.Rounded.Backup, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.drive_backup_now_btn))
                }
                OutlinedButton(
                    onClick = onOpenRestorePicker,
                    enabled = !isLoadingDriveBackups && !isRestoringFromDrive
                ) {
                    if (isLoadingDriveBackups || isRestoringFromDrive) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.drive_searching_short))
                    } else {
                        Icon(Icons.Rounded.CloudDownload, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.drive_restore_btn))
                    }
                }
            }

            backupStatus.driveConflictMessage?.let { conflictMsg ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (backupStatus.statusCode == BackupStatusCode.DRIVE_DROP_GUARD ||
                                backupStatus.statusCode == BackupStatusCode.DRIVE_CONFLICT_REMOTE
                            ) backupStatusText(backupStatus) else conflictMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onOpenRestorePicker) {
                                Text(stringResource(R.string.drive_restore_btn))
                            }
                            OutlinedButton(onClick = onForceBackupNow) {
                                Text(stringResource(R.string.drive_conflict_force_btn))
                            }
                        }
                    }
                }
            }

            driveAuthError?.let { err ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AudiobookshelfBottomSheet(
    serverUrl: String,
    apiKey: String,
    config: AudiobookshelfConfig,
    syncState: AudiobookshelfSyncState,
    isTestingConnection: Boolean,
    connectionFeedback: Pair<Boolean, String>?,
    locale: Locale,
    onServerUrlChange: (String) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onTestConnection: () -> Unit,
    onToggleLibrary: (String) -> Unit,
    onAutoSyncChange: (Boolean) -> Unit,
    onSyncNow: () -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showApiKey by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Headphones,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text("Audiobookshelf", style = MaterialTheme.typography.titleMedium)
                    val subtitle = config.connectedUsername?.let {
                        stringResource(R.string.abs_account_configured_user, it)
                    } ?: stringResource(R.string.abs_sheet_sub)
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (config.connectedUsername != null) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            OutlinedTextField(
                value = serverUrl,
                onValueChange = onServerUrlChange,
                label = { Text(stringResource(R.string.abs_server_url_label)) },
                placeholder = { Text(stringResource(R.string.abs_server_url_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (serverUrl.trim().startsWith("http://", ignoreCase = true)) {
                Text(
                    text = stringResource(R.string.abs_http_local_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }

            OutlinedTextField(
                value = apiKey,
                onValueChange = onApiKeyChange,
                label = { Text(stringResource(R.string.abs_api_key_label)) },
                placeholder = { Text(stringResource(R.string.abs_api_key_hint)) },
                singleLine = true,
                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showApiKey = !showApiKey }) {
                        Icon(
                            imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (showApiKey) {
                                stringResource(R.string.abs_hide_key_cd)
                            } else {
                                stringResource(R.string.abs_show_key_cd)
                            }
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onTestConnection,
                    enabled = !isTestingConnection && !syncState.isSyncing && serverUrl.isNotBlank() && (apiKey.isNotBlank() || config.hasApiKey)
                ) {
                    if (isTestingConnection) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.abs_testing_short))
                    } else {
                        Text(stringResource(R.string.abs_test_connection))
                    }
                }

                if (config.hasApiKey || !config.connectedUsername.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = onSyncNow,
                        enabled = !syncState.isSyncing && !isTestingConnection
                    ) {
                        if (syncState.isSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.settings_syncing_progress))
                        } else {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.abs_sync_now))
                        }
                    }
                }
            }

            connectionFeedback?.takeUnless { it.first && syncState.lastError != null }?.let { (ok, message) ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (ok) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        }
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ok) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        },
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (syncState.isSyncing) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (syncState.progressTotal > 0) {
                        LinearProgressIndicator(
                            progress = {
                                (syncState.progressCurrent.toFloat() / syncState.progressTotal.toFloat()).coerceIn(0f, 1f)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Text(
                        text = syncState.progressMessage.orEmpty().ifBlank { stringResource(R.string.settings_syncing_progress) },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            syncState.lastError?.let { err ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (config.availableLibraries.isNotEmpty()) {
                HorizontalDivider()
                Text(stringResource(R.string.abs_libraries_title), style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    config.availableLibraries.forEach { lib ->
                        FilterChip(
                            selected = lib.id in config.selectedLibraryIds,
                            onClick = { onToggleLibrary(lib.id) },
                            label = { Text(lib.name) }
                        )
                    }
                }
            }

            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.abs_auto_sync_title), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = stringResource(R.string.abs_auto_sync_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = config.autoSyncOnLaunch,
                    onCheckedChange = onAutoSyncChange
                )
            }

            if (config.lastSyncAt != null || !config.lastSyncSummary.isNullOrBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    absSummary(config)?.let { summary ->
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    config.lastSyncAt?.let { at ->
                        Text(
                            text = stringResource(R.string.abs_last_sync_at, LocaleFormatter.formatDateTime(at, locale)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (config.hasApiKey) {
                TextButton(onClick = onDisconnect) {
                    Text(stringResource(R.string.abs_reset_btn), color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KindleBottomSheet(
    config: KindleSyncConfig,
    locale: Locale,
    onToggleStoreBooks: (Boolean) -> Unit,
    onTogglePersonalDocs: (Boolean) -> Unit,
    onOpenSync: () -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val hasActiveSource = config.syncStoreBooks || config.syncPersonalDocs

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.kindle_title), style = MaterialTheme.typography.titleMedium)

            if (config.lastSyncAt != null || !config.lastSyncSummary.isNullOrBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    config.lastSyncSummary?.let { summary ->
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    config.lastSyncAt?.let { at ->
                        Text(
                            text = stringResource(R.string.kindle_last_sync_at, LocaleFormatter.formatDateTime(at, locale)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.kindle_sheet_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            HorizontalDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleStoreBooks(!config.syncStoreBooks) },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(stringResource(R.string.kindle_store_books_title), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = stringResource(R.string.kindle_store_books_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = config.syncStoreBooks,
                    onCheckedChange = onToggleStoreBooks
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onTogglePersonalDocs(!config.syncPersonalDocs) },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(stringResource(R.string.kindle_pdocs_title), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = stringResource(R.string.kindle_pdocs_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = config.syncPersonalDocs,
                    onCheckedChange = onTogglePersonalDocs
                )
            }

            if (!hasActiveSource) {
                Text(
                    text = stringResource(R.string.kindle_enable_source_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Button(
                onClick = onOpenSync,
                enabled = hasActiveSource,
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.kindle_sync_cta))
            }

            TextButton(onClick = onDisconnect) {
                Text(
                    text = stringResource(R.string.kindle_menu_disconnect),
                    color = MaterialTheme.colorScheme.error
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImportExportBottomSheet(
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    onExportCsv: () -> Unit,
    onImportCsv: () -> Unit,
    onExportZip: () -> Unit,
    onImportZip: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(stringResource(R.string.import_export_sheet_title), style = MaterialTheme.typography.titleMedium)
            ExportImportRow(
                label = stringResource(R.string.import_export_json),
                onExport = onExportJson,
                onImport = onImportJson
            )
            HorizontalDivider()
            ExportImportRow(
                label = stringResource(R.string.import_export_csv),
                onExport = onExportCsv,
                onImport = onImportCsv
            )
            HorizontalDivider()
            ExportImportRow(
                label = stringResource(R.string.import_export_zip),
                onExport = onExportZip,
                onImport = onImportZip
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColorThemeBottomSheet(
    selected: AppColorTheme,
    mode: ThemeMode,
    onSelect: (AppColorTheme) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        val systemDark = isSystemInDarkTheme()
        val view = LocalView.current
        val darkSheet = selected.usesDarkColors(mode, systemDark)
        SideEffect {
            val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkSheet
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .selectableGroup()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(stringResource(R.string.settings_color_theme), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(R.string.color_theme_sheet_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AppColorTheme.entries.forEach { option ->
                val isSelected = option == selected
                val dark = option.usesDarkColors(mode, systemDark)
                val preview = colorSchemeFor(option, dark)
                val swatches = previewSwatchesFor(option, dark)
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) preview.primary else preview.outlineVariant
                    ),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) preview.primaryContainer else preview.surface,
                        contentColor = if (isSelected) preview.onPrimaryContainer else preview.onSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(isSelected, role = Role.RadioButton) { onSelect(option) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy((-4).dp)) {
                            swatches.forEach { color ->
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                        .border(1.5.dp, preview.surface, CircleShape)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = option.localizedLabel(),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = option.localizedSubtitle(),
                                style = MaterialTheme.typography.bodySmall,
                                color = preview.onSurfaceVariant
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = preview.primary
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FontStyleBottomSheet(
    selected: AppFontStyle,
    onSelect: (AppFontStyle) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(stringResource(R.string.settings_font_style), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(R.string.font_style_sheet_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AppFontStyle.entries.forEach { option ->
                val isSelected = option == selected
                val (displayFamily, bodyFamily) = fontPairFor(option)
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    ),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(option) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = option.localizedLabel(),
                                style = MaterialTheme.typography.titleMedium,
                                fontFamily = displayFamily,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = option.localizedSubtitle(),
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = bodyFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = stringResource(R.string.label_selected),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LanguageBottomSheet(
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(R.string.settings_language_sheet_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AppLanguage.entries.forEach { option ->
                val isSelected = option == selected
                Card(
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(option) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = option.displayName(),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = stringResource(R.string.label_selected),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ExportImportRow(
    label: String,
    onExport: () -> Unit,
    onImport: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Row {
            TextButton(onClick = onExport) {
                Icon(Icons.Rounded.FileUpload, contentDescription = null)
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.action_export), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = onImport) {
                Icon(Icons.Rounded.FileDownload, contentDescription = null)
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.action_import), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun buildKindleSubtitle(
    config: KindleSyncConfig,
    context: Context,
    locale: Locale
): String {
    val sourcesLabel = when {
        config.syncStoreBooks && config.syncPersonalDocs ->
            context.getString(R.string.settings_kindle_sources_both)
        config.syncStoreBooks -> context.getString(R.string.kindle_badge_store)
        config.syncPersonalDocs -> context.getString(R.string.kindle_badge_cloud)
        else -> context.getString(R.string.settings_kindle_sources_none)
    }
    val at = config.lastSyncAt ?: return context.getString(R.string.settings_kindle_sub_never, sourcesLabel)
    val formatted = LocaleFormatter.formatDate(at, locale)
    return if (config.lastBookCount > 0) {
        val countLabel = context.resources.getQuantityString(
            R.plurals.kindle_title_count,
            config.lastBookCount,
            config.lastBookCount
        )
        "$countLabel • $sourcesLabel • $formatted"
    } else {
        "$sourcesLabel • $formatted"
    }
}

private fun formatBackupLabel(
    backup: DriveBackupFileInfo,
    context: Context,
    locale: Locale
): String {
    if (backup.isMaster) {
        val formattedTime = backup.modifiedTime?.let { LocaleFormatter.formatIsoTimestampLocal(it, locale) }
        return if (formattedTime != null) {
            context.getString(R.string.drive_backup_master_dated, formattedTime)
        } else {
            context.getString(R.string.drive_backup_master)
        }
    }
    val match = Regex("""litera_inc_(\d{4})(\d{2})(\d{2})_(\d{2})(\d{2})(\d{2})\.json""", RegexOption.IGNORE_CASE)
        .find(backup.name)
    if (match != null) {
        val (year, month, day, hour, minute, second) = match.destructured
        val date = "$year-$month-$day"
        val formattedDate = LocaleFormatter.formatIsoDateMedium(date, locale)
        return context.getString(R.string.drive_backup_dated, "$formattedDate $hour:$minute:$second")
    }
    return backup.modifiedTime?.let {
        val formatted = LocaleFormatter.formatIsoTimestampLocal(it, locale) ?: it
        context.getString(R.string.drive_backup_at, formatted)
    } ?: backup.name
}

@Composable
private fun absSummary(config: AudiobookshelfConfig): String? {
    val c = config.lastSyncCounts ?: return config.lastSyncSummary
    return if (c.skipped > 0) stringResource(
        R.string.abs_sync_summary_with_skipped, c.received, c.synced, c.added, c.updated, c.skipped, c.missingTitle
    ) else stringResource(R.string.abs_sync_summary_text, c.synced, c.added, c.updated)
}

internal inline fun formatBackupStatus(
    info: BackupStatusInfo,
    deletedSuffix: String,
    text: (Int, Array<out Any>) -> String
): String = when (info.statusCode) {
    null -> info.lastStatusMessage.ifBlank { text(R.string.backup_ready, emptyArray()) }
    BackupStatusCode.READY -> text(R.string.backup_ready, emptyArray())
    BackupStatusCode.RUNNING -> text(R.string.worker_backup_running, emptyArray())
    BackupStatusCode.LOCAL_ONLY -> text(R.string.worker_backup_local_only, arrayOf(info.bookCount))
    BackupStatusCode.DRIVE_OK -> text(R.string.worker_backup_drive_ok, arrayOf(info.bookCount, deletedSuffix))
    BackupStatusCode.DRIVE_CONFLICT_REMOTE -> text(R.string.worker_backup_drive_conflict, emptyArray())
    BackupStatusCode.DRIVE_DROP_GUARD ->
        text(R.string.worker_backup_drive_drop_guard, arrayOf(info.bookCount, info.lastKnownCount))
    BackupStatusCode.DRIVE_PENDING_ERROR, BackupStatusCode.DRIVE_PENDING_SESSION_EXPIRED -> {
        val detail = if (info.statusCode == BackupStatusCode.DRIVE_PENDING_SESSION_EXPIRED)
            text(R.string.drive_session_expired, emptyArray())
        else info.errorDetail ?: text(R.string.worker_backup_drive_error_fallback, emptyArray())
        text(R.string.worker_backup_drive_pending, arrayOf(info.bookCount, detail))
    }
    BackupStatusCode.WORKER_ERROR ->
        text(R.string.worker_backup_error, arrayOf(info.errorDetail ?: text(R.string.error_unknown, emptyArray())))
}

@Composable
private fun backupStatusText(info: BackupStatusInfo): String {
    val suffix = if (info.deletedCovers > 0)
        pluralStringResource(R.plurals.deleted_covers_suffix, info.deletedCovers, info.deletedCovers)
    else ""
    return formatBackupStatus(info, suffix) { id, args -> stringResource(id, *args) }
}
