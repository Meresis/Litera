package com.litera.app.ui.screens.settings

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
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.Info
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.litera.app.BuildConfig
import com.litera.app.data.remote.drive.UpdateUiState
import com.litera.app.domain.model.AppColorTheme
import com.litera.app.domain.model.AppFontStyle
import com.litera.app.domain.model.AudiobookshelfConfig
import com.litera.app.domain.model.AudiobookshelfSyncState
import com.litera.app.domain.model.BackupStatusInfo
import com.litera.app.domain.model.DriveBackupFileInfo
import com.litera.app.domain.model.KindleSyncConfig
import com.litera.app.domain.model.ThemeMode
import com.litera.app.ui.components.LiteraSectionTopBar
import com.litera.app.ui.components.findActivity
import com.litera.app.ui.theme.fontPairFor
import com.litera.app.ui.theme.previewSwatchesFor
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val StatusConnectedGreen = Color(0xFF2E7D32)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenKindleSync: () -> Unit = {},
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

    val context = LocalContext.current
    val activity = context.findActivity()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val shortDateFormat = remember { SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE) }
    val dayDateFormat = remember { SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE) }
    val fullDateFormat = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE) }

    var showDriveSheet by remember { mutableStateOf(false) }
    var showAbsSheet by remember { mutableStateOf(false) }
    var showKindleSheet by remember { mutableStateOf(false) }
    var showImportExportSheet by remember { mutableStateOf(false) }
    var showColorThemeSheet by remember { mutableStateOf(false) }
    var showFontStyleSheet by remember { mutableStateOf(false) }
    var showChangelogDialog by remember { mutableStateOf(false) }
    var showDiagnosticDialog by remember { mutableStateOf(false) }
    var advancedConnectorsExpanded by remember { mutableStateOf(false) }
    var versionTapCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(updateState) {
        when (val u = updateState) {
            is UpdateUiState.UpToDate -> {
                snackbarHostState.showSnackbar("Litera v${u.currentVersion} est déjà à jour.")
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
            scope.launch { snackbarHostState.showSnackbar("Impossible d'ouvrir le lien.") }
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
    ) { uri -> uri?.let(viewModel::importZipFromUri) }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            LiteraSectionTopBar(
                title = "Réglages",
                subtitle = "Comptes, préférences & à propos",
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
            SettingsGroupHeader("Comptes & Synchronisations")
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val driveSubtitle = if (backupStatus.isDriveConnected) {
                        val time = backupStatus.lastDriveBackupAt?.let { shortDateFormat.format(Date(it)) }
                        if (time != null) "Connecté • Dernière synchro : $time" else "Connecté • ${backupStatus.connectedEmail ?: "Drive"}"
                    } else {
                        "Non connecté • Sauvegarde hors-ligne uniquement"
                    }
                    SettingsAccountRow(
                        icon = if (backupStatus.isDriveConnected) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                        title = "Google Drive (Sauvegarde auto)",
                        subtitle = driveSubtitle,
                        isConnected = backupStatus.isDriveConnected,
                        onClick = { showDriveSheet = true }
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    val kindleConnected = kindleConfig.lastSyncAt != null
                    val kindleSubtitle = buildKindleSubtitle(kindleConfig, dayDateFormat)
                    SettingsAccountRow(
                        icon = Icons.Rounded.AutoStories,
                        title = "Kindle (Amazon)",
                        subtitle = kindleSubtitle,
                        isConnected = kindleConnected,
                        onClick = { showKindleSheet = true }
                    )
                }
            }

            // GROUPE 2 — Bibliothèque & Données
            SettingsGroupHeader("Bibliothèque & Données")
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsActionRow(
                        icon = Icons.Rounded.ImportExport,
                        title = "Import / Export manuel",
                        subtitle = "JSON complet, CSV (Excel) et archive ZIP",
                        onClick = { showImportExportSheet = true }
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    SettingsActionRow(
                        icon = Icons.Rounded.Refresh,
                        title = "Recalculer les estimations de revente",
                        subtitle = if (isRecalculatingResale) {
                            "Recalcul du barème en cours..."
                        } else {
                            "Mettre à jour la valeur d'occasion de votre bibliothèque"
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
            SettingsGroupHeader("Apparence & Préférences")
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
                            Text("Mode d'affichage", style = MaterialTheme.typography.titleSmall)
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                ThemeMode.entries.forEachIndexed { idx, mode ->
                                    SegmentedButton(
                                        selected = themeMode == mode,
                                        onClick = { viewModel.setThemeMode(mode) },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = idx,
                                            count = ThemeMode.entries.size
                                        )
                                    ) {
                                        Text(mode.label, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    val activeSwatches = previewSwatchesFor(colorTheme)
                    SettingsActionRow(
                        icon = Icons.Rounded.Palette,
                        title = "Thème de couleurs",
                        subtitle = "${colorTheme.label} • ${colorTheme.subtitle}",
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
                        title = "Police d'écriture",
                        subtitle = "${fontStyle.label} • ${fontStyle.subtitle}",
                        onClick = { showFontStyleSheet = true }
                    )
                }
            }

            // Sous-section Connecteurs avancés (Auto-hébergement)
            SettingsGroupHeader("Connecteurs avancés (Auto-hébergement)")
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val isAbsConfigured = absConfig.hasApiKey && absConfig.serverUrl.isNotBlank()
                    SettingsActionRow(
                        icon = Icons.Rounded.Headphones,
                        title = "Serveurs auto-hébergés",
                        subtitle = if (isAbsConfigured) "Audiobookshelf connecté" else "Optionnel (Audiobookshelf)",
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
                            val absSubtitle = when {
                                absSyncState.isSyncing -> absSyncState.progressMessage ?: "Synchronisation en cours..."
                                isAbsConfigured && !absConfig.lastSyncSummary.isNullOrBlank() ->
                                    "Connecté • ${absConfig.lastSyncSummary}"
                                isAbsConfigured && !absConfig.connectedUsername.isNullOrBlank() ->
                                    "Connecté (${absConfig.connectedUsername})"
                                isAbsConfigured -> "Configuré"
                                else -> "Non configuré"
                            }
                            SettingsAccountRow(
                                icon = Icons.Rounded.Headphones,
                                title = "Audiobookshelf",
                                subtitle = absSubtitle,
                                isConnected = isAbsConfigured,
                                onClick = { showAbsSheet = true }
                            )
                        }
                    }
                }
            }

            // GROUPE 4 — Application & À propos (Play Store)
            SettingsGroupHeader("Application & À propos")
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsActionRow(
                        icon = Icons.Rounded.PrivacyTip,
                        title = "Politique de confidentialité",
                        subtitle = "Gestion de vos données et accès Google Drive",
                        onClick = { openExternalUrl("https://litera-app.fr/privacy") }
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    SettingsActionRow(
                        icon = Icons.Rounded.Description,
                        title = "Conditions d'utilisation",
                        subtitle = "Conditions générales de Litera",
                        onClick = { openExternalUrl("https://litera-app.fr/terms") }
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    SettingsActionRow(
                        icon = Icons.Rounded.BugReport,
                        title = "Contacter le support / Signaler un bug",
                        subtitle = "Envoyer un e-mail avec les infos de l'appareil",
                        onClick = {
                            val body = buildString {
                                appendLine("Bonjour l'équipe Litera,")
                                appendLine()
                                appendLine("Décrivez votre question ou le problème rencontré :")
                                appendLine()
                                appendLine("---")
                                appendLine("Appareil : ${Build.MANUFACTURER} ${Build.MODEL}")
                                appendLine("Android : ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                                appendLine("Application : Litera v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                            }
                            val emailIntent = Intent(Intent.ACTION_SENDTO).apply {
                                data = Uri.parse("mailto:support@litera-app.fr")
                                putExtra(Intent.EXTRA_SUBJECT, "[Litera v${BuildConfig.VERSION_NAME}] Support / Signalement")
                                putExtra(Intent.EXTRA_TEXT, body)
                            }
                            val launched = runCatching { context.startActivity(emailIntent) }.isSuccess
                            if (!launched) {
                                scope.launch { snackbarHostState.showSnackbar("Aucune application de messagerie trouvée.") }
                            }
                        }
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    SettingsActionRow(
                        icon = Icons.Rounded.StarRate,
                        title = "Noter Litera sur le Play Store",
                        subtitle = "Soutenir le développement par une note",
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
                        title = "Nouveautés (Changelog)",
                        subtitle = "Historique des évolutions de Litera",
                        onClick = { showChangelogDialog = true }
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    // Mises à jour OTA (Google Drive) + Easter Egg 7 appuis rapides pour Diagnostic
                    val displayVersion = if (BuildConfig.VERSION_NAME.count { it == '.' } == 1) {
                        "${BuildConfig.VERSION_NAME}.0"
                    } else {
                        BuildConfig.VERSION_NAME
                    }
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
                                    Text("Mises à jour", style = MaterialTheme.typography.titleSmall)
                                    if (!availableUpdateVersion.isNullOrBlank()) {
                                        Badge(containerColor = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Text(
                                    text = if (!availableUpdateVersion.isNullOrBlank()) {
                                        "Version $displayVersion • v$availableUpdateVersion disponible"
                                    } else {
                                        "Version $displayVersion"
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
                            enabled = updateState !is UpdateUiState.Checking && updateState !is UpdateUiState.Downloading,
                            shape = RoundedCornerShape(50)
                        ) {
                            if (updateState is UpdateUiState.Checking) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Vérif...")
                            } else {
                                Text("Vérifier")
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
            dateFormat = fullDateFormat,
            onConnect = { viewModel.connectGoogleDrive(activity) },
            onDisconnect = viewModel::disconnectGoogleDrive,
            onBackupNow = viewModel::backupNow,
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
            dateFormat = fullDateFormat,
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
            dateFormat = fullDateFormat,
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

    availableDriveBackups?.let { backups ->
        val masterEmpty = backups.firstOrNull { it.isMaster }?.isLikelyEmpty == true
        AlertDialog(
            onDismissRequest = viewModel::dismissDriveRestorePicker,
            title = { Text("Choisir une sauvegarde Drive") },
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
                            text = "La sauvegarde principale actuelle est vide (0 livre). Sélectionnez une sauvegarde historique non vide ci-dessous pour récupérer vos livres.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    backups.forEach { backup ->
                        val title = formatBackupLabel(backup)
                        val sizeText = formatFileSizeFr(backup.sizeBytes)
                        val subtitle = buildString {
                            append(sizeText)
                            if (backup.isLikelyEmpty) {
                                append(" • Vide (0 livre)")
                            } else if (backup.isMaster) {
                                append(" • État le plus récent")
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
                                        mod.clickable { viewModel.restoreFromDriveBackup(backup.id) }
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
                    Text("Annuler")
                }
            }
        )
    }

    if (showChangelogDialog) {
        AlertDialog(
            onDismissRequest = { showChangelogDialog = false },
            title = { Text("Nouveautés de Litera") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    viewModel.changelog.forEach { entry ->
                        Text(
                            text = "${entry.version} (${entry.date})",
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
                    Text("Fermer")
                }
            }
        )
    }

    if (showDiagnosticDialog) {
        AlertDialog(
            onDismissRequest = { showDiagnosticDialog = false },
            title = { Text("Diagnostic & Infos techniques") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Dossier personnel Drive : /Litera (ID : ${backupStatus.userDriveFolderId ?: "créé à la 1re synchro"})",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Source mises à jour (APK) : GitHub Releases (Meresis/Litera)",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Package Android : ${BuildConfig.APPLICATION_ID}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Empreinte SHA-1 (release) : ${BuildConfig.SIGNING_SHA1}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Build : v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showDiagnosticDialog = false }) {
                    Text("Fermer")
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
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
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
    dateFormat: SimpleDateFormat,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onBackupNow: () -> Unit,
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
                Text("Google Drive & Sauvegarde Auto", style = MaterialTheme.typography.titleMedium)
            }

            Text(
                text = backupStatus.lastStatusMessage,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            backupStatus.lastLocalBackupAt?.let {
                Text(
                    text = "Dernière sauvegarde locale : ${dateFormat.format(Date(it))}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            backupStatus.lastDriveBackupAt?.let {
                Text(
                    text = "Dernière synchro Drive : ${dateFormat.format(Date(it))}",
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
                            Text("Connexion...")
                        } else {
                            Text("Se connecter avec Google")
                        }
                    }
                } else {
                    OutlinedButton(onClick = onDisconnect) {
                        Text("Déconnecter (${backupStatus.connectedEmail ?: "Drive"})")
                    }
                }
                OutlinedButton(onClick = onBackupNow) {
                    Icon(Icons.Rounded.Backup, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sauvegarder maintenant")
                }
                OutlinedButton(
                    onClick = onOpenRestorePicker,
                    enabled = !isLoadingDriveBackups && !isRestoringFromDrive
                ) {
                    if (isLoadingDriveBackups || isRestoringFromDrive) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isRestoringFromDrive) "Restauration..." else "Recherche...")
                    } else {
                        Icon(Icons.Rounded.CloudDownload, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Restaurer depuis Drive")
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
    dateFormat: SimpleDateFormat,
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
                    val subtitle = config.connectedUsername?.let { "Connecté : $it" }
                        ?: "Configuration de la synchronisation audio"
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
                label = { Text("URL du serveur") },
                placeholder = { Text("https://abs.monserveur.com") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = apiKey,
                onValueChange = onApiKeyChange,
                label = { Text("Clé API (Token Bearer)") },
                placeholder = { Text("Collez votre token Audiobookshelf") },
                singleLine = true,
                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showApiKey = !showApiKey }) {
                        Icon(
                            imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (showApiKey) "Masquer la clé API" else "Afficher la clé API"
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
                        Text("Test...")
                    } else {
                        Text("Tester la connexion")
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
                            Text("Synchro...")
                        } else {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Synchroniser maintenant")
                        }
                    }
                }
            }

            connectionFeedback?.let { (ok, message) ->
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
                        text = syncState.progressMessage.orEmpty().ifBlank { "Synchronisation en cours..." },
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
                Text("Bibliothèques audio à synchroniser", style = MaterialTheme.typography.titleSmall)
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
                    Text("Synchroniser automatiquement à l'ouverture", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "Actualise vos livres et progressions en arrière-plan",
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
                            text = "Dernière synchro ABS : ${dateFormat.format(Date(at))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (config.hasApiKey) {
                TextButton(onClick = onDisconnect) {
                    Text("Effacer la clé API et réinitialiser", color = MaterialTheme.colorScheme.error)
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
    dateFormat: SimpleDateFormat,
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
            Text("Kindle (Amazon)", style = MaterialTheme.typography.titleMedium)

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
                            text = "Dernière synchro Kindle : ${dateFormat.format(Date(at))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Text(
                    text = "Synchronisation manuelle via votre session Amazon Kindle.",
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
                    Text("Livres achetés (Kindle Store)", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "Ebooks achetés ou empruntés sur Amazon",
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
                    Text("Documents personnels (Cloud / Send to Kindle)", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "EPUB envoyés par mail @kindle.com ou Send to Kindle",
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
                    text = "Activez au moins une source pour lancer la synchronisation.",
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
                Text("Synchroniser mes livres Kindle")
            }

            TextButton(onClick = onDisconnect) {
                Text(
                    text = "Déconnecter le compte Amazon / vider les cookies",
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
            Text("Import & Export manuel", style = MaterialTheme.typography.titleMedium)
            ExportImportRow(
                label = "JSON complet",
                onExport = onExportJson,
                onImport = onImportJson
            )
            HorizontalDivider()
            ExportImportRow(
                label = "CSV (Excel / Sheets)",
                onExport = onExportCsv,
                onImport = onImportCsv
            )
            HorizontalDivider()
            ExportImportRow(
                label = "Archive ZIP (+ couvertures)",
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
    onSelect: (AppColorTheme) -> Unit,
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
            Text("Thème de couleurs", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Personnalisez la palette de Litera. Le thème Anthracite privilégie un fond sombre avec des accents jaune orangé.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AppColorTheme.entries.forEach { option ->
                val isSelected = option == selected
                val swatches = previewSwatchesFor(option)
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
                        Row(horizontalArrangement = Arrangement.spacedBy((-4).dp)) {
                            swatches.forEach { color ->
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                        .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = option.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Sélectionné",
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
            Text("Police d'écriture", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Choisissez la typographie appliquée aux titres et aux fiches de lecture.",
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
                                text = option.label,
                                style = MaterialTheme.typography.titleMedium,
                                fontFamily = displayFamily,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = option.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = bodyFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Sélectionnée",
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
                Text("Exporter")
            }
            TextButton(onClick = onImport) {
                Icon(Icons.Rounded.FileDownload, contentDescription = null)
                Spacer(modifier = Modifier.width(4.dp))
                Text("Importer")
            }
        }
    }
}

private fun buildKindleSubtitle(config: KindleSyncConfig, dateFormat: SimpleDateFormat): String {
    val sourcesLabel = when {
        config.syncStoreBooks && config.syncPersonalDocs -> "Store + Cloud"
        config.syncStoreBooks -> "Store"
        config.syncPersonalDocs -> "Cloud"
        else -> "Aucune source"
    }
    val at = config.lastSyncAt ?: return "Jamais synchronisé • $sourcesLabel"
    val formatted = dateFormat.format(Date(at))
    return if (config.lastBookCount > 0) {
        "${config.lastBookCount} titres • $sourcesLabel • $formatted"
    } else {
        "$sourcesLabel • $formatted"
    }
}

private fun formatBackupLabel(backup: DriveBackupFileInfo): String {
    if (backup.isMaster) {
        val formattedTime = backup.modifiedTime?.let { formatIsoTimestampFr(it) }
        return if (formattedTime != null) {
            "Sauvegarde principale ($formattedTime)"
        } else {
            "Sauvegarde principale"
        }
    }
    val match = Regex("""litera_inc_(\d{4})(\d{2})(\d{2})_(\d{2})(\d{2})(\d{2})\.json""", RegexOption.IGNORE_CASE)
        .find(backup.name)
    if (match != null) {
        val (year, month, day, hour, minute, second) = match.destructured
        return "Sauvegarde du $day/$month/$year à $hour:$minute:$second"
    }
    return backup.modifiedTime?.let { "Sauvegarde (${formatIsoTimestampFr(it)})" } ?: backup.name
}

private fun formatIsoTimestampFr(iso: String): String? {
    return runCatching {
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val cleaned = iso.substringBefore(".").removeSuffix("Z")
        val date = parser.parse(cleaned) ?: return@runCatching null
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(date)
    }.getOrNull()
}

private fun formatFileSizeFr(bytes: Long): String {
    if (bytes <= 0L) return "Taille inconnue"
    if (bytes < 1024L) return "$bytes o"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.FRANCE, "%.1f Ko", kb)
    val mb = kb / 1024.0
    return String.format(Locale.FRANCE, "%.1f Mo", mb)
}
