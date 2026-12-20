package com.litera.app.ui.screens.scanner

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TabletMac
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.litera.app.R
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.ui.components.AmazonWebImportDialog
import com.litera.app.ui.components.BookCoverImage
import com.litera.app.ui.components.QuickAddBookSheet
import com.litera.app.ui.i18n.localizedLabel
import java.util.concurrent.Executors

@Composable
fun ScannerScreen(
    onBack: () -> Unit,
    onOpenManualAdd: (MediaType) -> Unit,
    onOpenEditWithIsbn: (String) -> Unit,
    onOpenBookDetail: (String) -> Unit,
    onOpenEditWithPendingCandidate: (BookCategory, MediaType, ReadingStatus) -> Unit = { _, mediaType, _ -> onOpenManualAdd(mediaType) },
    viewModel: ScannerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var showSearchDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showAmazonWebImport by remember { mutableStateOf(false) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val activity = generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
        .filterIsInstance<android.app.Activity>().firstOrNull()
    var denied by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit, lifecycleOwner = lifecycleOwner) {
        hasCameraPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (hasCameraPermission) denied = false
        onPauseOrDispose { }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        denied = !granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission && !denied) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val toneGenerator = remember {
        runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75) }.getOrNull()
    }
    DisposableEffect(Unit) {
        onDispose { runCatching { toneGenerator?.release() } }
    }

    var camera by remember { mutableStateOf<Camera?>(null) }
    LaunchedEffect(state.isFlashOn, camera) {
        camera?.cameraControl?.enableTorch(state.isFlashOn)
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (hasCameraPermission) {
            CameraPreviewWithAnalyzer(
                onCameraBound = { camera = it },
                onIsbnDetected = { isbn, viaOcr ->
                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    runCatching { toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 110) }
                    viewModel.onCodeDetected(
                        rawIsbn = isbn,
                        viaOcr = viaOcr,
                        onNavigateToEditWithIsbn = onOpenEditWithIsbn
                    )
                },
                lifecycleOwner = lifecycleOwner
            )

            // Cadre de visée central
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(width = 280.dp, height = 175.dp)
                    .border(
                        BorderStroke(2.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.9f)),
                        shape = RoundedCornerShape(22.dp)
                    )
            )
            Text(
                text = stringResource(R.string.scanner_align_hint),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(top = 220.dp, start = 24.dp, end = 24.dp)
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 90.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.scanner_permission_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.scanner_permission_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text(stringResource(R.string.scanner_permission_cta))
                }
                if (denied && activity != null &&
                    !activity.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
                ) {
                    Button(onClick = {
                        context.startActivity(android.content.Intent(
                            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.fromParts("package", context.packageName, null)
                        ))
                    }) { Text(stringResource(R.string.scanner_open_app_settings_btn)) }
                }
                Button(onClick = { showSearchDialog = true }) {
                    Text(stringResource(R.string.scanner_no_camera_fallback_btn), textAlign = TextAlign.Center)
                }
            }
        }

        if (state.isLoadingPreview) {
            Surface(
                modifier = Modifier.align(Alignment.Center),
                color = Color.Black.copy(alpha = 0.78f),
                shape = RoundedCornerShape(50)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    Text(
                        text = state.lastFeedbackText ?: stringResource(R.string.scanner_recognizing),
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        // Barre supérieure transparente (Retour + Mode Rafale + Flash)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 12.dp, vertical = 36.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.55f),
                shape = RoundedCornerShape(50)
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = Color.White
                    )
                }
            }

            Surface(
                color = Color.Black.copy(alpha = 0.65f),
                shape = RoundedCornerShape(50)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Rounded.Layers, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.scanner_batch_mode), color = Color.White, style = MaterialTheme.typography.labelLarge)
                    Switch(
                        checked = state.isBatchMode,
                        onCheckedChange = viewModel::toggleBatchMode
                    )
                }
            }

            Surface(
                color = Color.Black.copy(alpha = 0.55f),
                shape = RoundedCornerShape(50)
            ) {
                IconButton(onClick = viewModel::toggleFlash) {
                    Icon(
                        imageVector = if (state.isFlashOn) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                        contentDescription = stringResource(R.string.scanner_flash_cd),
                        tint = if (state.isFlashOn) Color(0xFFFFD54F) else Color.White
                    )
                }
            }
        }

        // Panneau inférieur : file Rafale + 3 raccourcis directs
        if (hasCameraPermission) Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val latestBatch = state.batchEntries.firstOrNull()
            if (state.isBatchMode && latestBatch != null) {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BookCoverImage(
                            title = latestBatch.title,
                            coverUrl = latestBatch.coverUrl,
                            localCoverPath = null,
                            modifier = Modifier
                                .width(40.dp)
                                .height(58.dp),
                            cornerRadius = 8.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = latestBatch.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.scanner_batch_scanned, state.batchEntries.size) +
                                    if (state.batchInFlightCount > 0) {
                                        " • " + stringResource(R.string.scanner_batch_in_flight, state.batchInFlightCount)
                                    } else {
                                        ""
                                    },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (latestBatch.isPendingMetadata) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        }
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    ScannerShortcutButton(
                        icon = Icons.Rounded.Search,
                        label = stringResource(R.string.scanner_shortcut_search),
                        onClick = { showSearchDialog = true },
                        modifier = Modifier.weight(1f)
                    )
                    ScannerShortcutButton(
                        icon = Icons.Rounded.EditNote,
                        label = stringResource(R.string.scanner_shortcut_manual),
                        onClick = { onOpenManualAdd(MediaType.PHYSICAL) },
                        modifier = Modifier.weight(1f)
                    )
                    ScannerShortcutButton(
                        icon = Icons.Rounded.TabletMac,
                        label = stringResource(R.string.scanner_shortcut_ebook),
                        onClick = { onOpenManualAdd(MediaType.DIGITAL) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    if (showSearchDialog) {
        AlertDialog(
            onDismissRequest = {
                showSearchDialog = false
                viewModel.clearSearchResults()
            },
            title = { Text(stringResource(R.string.scanner_search_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            label = { Text(stringResource(R.string.scanner_search_label)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { viewModel.searchOnline(searchQuery) },
                            enabled = searchQuery.isNotBlank() && !state.isSearchingOnline
                        ) {
                            Text(stringResource(R.string.action_ok))
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = state.includeAmazonSearch,
                            onClick = { viewModel.toggleIncludeAmazonSearch(!state.includeAmazonSearch) },
                            label = { Text(stringResource(R.string.scanner_include_amazon)) }
                        )
                        TextButton(
                            onClick = {
                                showSearchDialog = false
                                showAmazonWebImport = true
                            }
                        ) {
                            Text(stringResource(R.string.scanner_open_amazon))
                        }
                    }
                    if (state.isSearchingOnline) {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                    } else {
                        LazyColumn(
                            modifier = Modifier.height(260.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(state.searchResults) { candidate ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            showSearchDialog = false
                                            viewModel.clearSearchResults()
                                            viewModel.selectCandidateForQuickAdd(candidate)
                                        },
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        BookCoverImage(
                                            title = candidate.title,
                                            coverUrl = candidate.coverUrl,
                                            localCoverPath = null,
                                            modifier = Modifier
                                                .width(44.dp)
                                                .height(64.dp),
                                            cornerRadius = 6.dp
                                        )
                                        Column {
                                            Text(
                                                candidate.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (candidate.authors.isNotEmpty()) {
                                                Text(
                                                    candidate.authors.joinToString(", "),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                buildString {
                                                    append(candidate.source)
                                                    candidate.publishedYear?.let { append(" • $it") }
                                                    candidate.asin?.let { append(" • ASIN $it") }
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showSearchDialog = false
                    viewModel.clearSearchResults()
                }) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }

    if (showAmazonWebImport) {
        AmazonWebImportDialog(
            initialCodeOrQuery = searchQuery,
            preferredCategory = state.preferredCategory,
            onCandidateImported = { candidate ->
                showAmazonWebImport = false
                viewModel.selectCandidateForQuickAdd(candidate)
            },
            onDismiss = { showAmazonWebImport = false }
        )
    }

    state.quickAddCandidate?.let { candidate ->
        QuickAddBookSheet(
            candidate = candidate,
            initialStatus = state.defaultReadingStatus,
            preferredCategory = state.preferredCategory,
            isSaving = state.isSavingQuickAdd,
            onConfirmQuickAdd = { choice ->
                viewModel.confirmQuickAdd(choice, onOpenBookDetail)
            },
            onEditDetails = { choice ->
                viewModel.prepareEditFromQuickAdd(choice, onOpenEditWithPendingCandidate)
            },
            onDismiss = viewModel::dismissQuickAdd
        )
    }

    state.duplicateAlertBook?.let { dup ->
        AlertDialog(
            onDismissRequest = viewModel::dismissDuplicateDialog,
            title = { Text(stringResource(R.string.add_media_dup_title)) },
            text = {
                Text(stringResource(R.string.scanner_dup_body_media, dup.title, dup.mediaType.localizedLabel()))
            },
            confirmButton = {
                Button(onClick = {
                    val id = dup.id
                    viewModel.dismissDuplicateDialog()
                    onOpenBookDetail(id)
                }) {
                    Text(stringResource(R.string.add_media_dup_open))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = {
                    if (state.pendingDuplicateCandidate != null) {
                        viewModel.forceOpenDuplicateCandidateInQuickAdd()
                    } else {
                        val isbn = state.pendingSingleIsbn
                        viewModel.dismissDuplicateDialog()
                        if (isbn != null) onOpenEditWithIsbn(isbn)
                    }
                }) {
                    Text(stringResource(R.string.add_media_dup_add_anyway))
                }
            }
        )
    }
}

@Composable
private fun ScannerShortcutButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    TextButton(
        onClick = onClick,
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun CameraPreviewWithAnalyzer(
    onCameraBound: (Camera) -> Unit,
    onIsbnDetected: (String, Boolean) -> Unit,
    lifecycleOwner: androidx.lifecycle.LifecycleOwner
) {
    val context = LocalContext.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember { BookCameraAnalyzer(onIsbnDetected) }

    DisposableEffect(Unit) {
        onDispose {
            analyzer.close()
            executor.shutdown()
        }
    }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val providerFuture = ProcessCameraProvider.getInstance(ctx)
            providerFuture.addListener({
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().apply {
                    surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .apply { setAnalyzer(executor, analyzer) }

                runCatching {
                    provider.unbindAll()
                    val cam = provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                    onCameraBound(cam)
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        },
        modifier = Modifier.fillMaxSize()
    )
}
