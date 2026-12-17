package com.litera.app.ui.screens.settings

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveDone
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.litera.app.R
import com.litera.app.data.local.PreferencesManager
import com.litera.app.data.remote.AmazonHtmlParser
import com.litera.app.data.remote.kindle.KindlePortal
import com.litera.app.data.remote.kindle.KindleScraperMessages
import com.litera.app.data.remote.kindle.KindleSyncManager
import com.litera.app.data.remote.kindle.KindleSyncMapper
import com.litera.app.data.remote.kindle.KindleWebScraper
import com.litera.app.data.remote.kindle.KindleWebSecurity
import com.litera.app.domain.model.KindleReviewItem
import com.litera.app.domain.model.KindleSource
import com.litera.app.domain.model.KindleSyncConfig
import com.litera.app.domain.util.localizedContext
import com.litera.app.ui.components.BookCoverImage
import com.litera.app.ui.i18n.localizedBadgeLabel
import com.litera.app.ui.i18n.localizedLabel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import kotlin.coroutines.resume

private enum class KindleReviewFilter {
    ALL,
    STORE,
    PDOC
}

private enum class KindleStatusFilter {
    ALL,
    NEW_ONLY,
    IMPORTED_ONLY
}

@HiltViewModel
class KindleSyncViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val kindleSyncManager: KindleSyncManager,
    private val preferencesManager: PreferencesManager
) : ViewModel() {

    val kindleConfig: StateFlow<KindleSyncConfig?> = preferencesManager.kindleSyncConfig
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing

    private val _syncProgressMessage = MutableStateFlow<String?>(null)
    val syncProgressMessage: StateFlow<String?> = _syncProgressMessage

    private val _reviewItems = MutableStateFlow<List<KindleReviewItem>?>(null)
    val reviewItems: StateFlow<List<KindleReviewItem>?> = _reviewItems

    private val _removeExcludedFromLibrary = MutableStateFlow(false)
    val removeExcludedFromLibrary: StateFlow<Boolean> = _removeExcludedFromLibrary

    fun prepareReviewList(rawJson: String, onError: (String) -> Unit) {
        viewModelScope.launch {
            val result = kindleSyncManager.buildReviewList(rawJson)
            result.fold(
                onSuccess = { items -> _reviewItems.value = items },
                onFailure = { err ->
                    onError(
                        err.localizedMessage
                            ?: context.localizedContext().getString(R.string.kindle_error_none_detected)
                    )
                }
            )
        }
    }

    fun toggleExclusion(key: String) {
        var toggledItem: KindleReviewItem? = null
        var newExcludedState: Boolean? = null
        _reviewItems.update { list ->
            list?.map { item ->
                if (item.key == key) {
                    val toggled = !item.isExcluded
                    toggledItem = item
                    newExcludedState = toggled
                    item.copy(isExcluded = toggled)
                } else {
                    item
                }
            }
        }
        val persistedState = newExcludedState ?: return
        val item = toggledItem ?: return
        viewModelScope.launch {
            if (persistedState) {
                preferencesManager.setKindleBookExcluded(key, true)
            } else {
                val existing = preferencesManager.getKindleExcludedKeysOnce()
                val keysToRemove = KindleSyncMapper.allCandidateKeys(item.book) + key
                preferencesManager.setKindleExcludedKeys(existing - keysToRemove)
            }
        }
    }

    fun setBulkExclusion(itemsToUpdate: List<KindleReviewItem>, excluded: Boolean) {
        if (itemsToUpdate.isEmpty()) return
        val targetKeys = itemsToUpdate.map { it.key }.toSet()
        _reviewItems.update { list ->
            list?.map { item ->
                if (item.key in targetKeys) item.copy(isExcluded = excluded) else item
            }
        }
        viewModelScope.launch {
            val existing = preferencesManager.getKindleExcludedKeysOnce()
            val updated = if (excluded) {
                existing + targetKeys
            } else {
                val keysToRemove = itemsToUpdate.flatMap {
                    KindleSyncMapper.allCandidateKeys(it.book) + it.key
                }.toSet()
                existing - keysToRemove
            }
            preferencesManager.setKindleExcludedKeys(updated)
        }
    }

    fun setRemoveExcludedFromLibrary(enabled: Boolean) {
        _removeExcludedFromLibrary.value = enabled
    }

    fun dismissReviewList() {
        _reviewItems.value = null
    }

    fun confirmSyncSelected(onDone: (String) -> Unit) {
        val currentItems = _reviewItems.value ?: return
        if (_isSyncing.value) return
        val lCtx = context.localizedContext()
        viewModelScope.launch {
            _isSyncing.value = true
            _syncProgressMessage.value = lCtx.getString(R.string.kindle_preparing_sync)
            try {
                val existingPersisted = preferencesManager.getKindleExcludedKeysOnce()
                val allCandidateKeys = currentItems.flatMap {
                    KindleSyncMapper.allCandidateKeys(it.book) + it.key
                }.toSet()
                val currentExcludedKeys = currentItems.filter { it.isExcluded }.map { it.key }.toSet()
                val mergedExcludedKeys = (existingPersisted - allCandidateKeys) + currentExcludedKeys

                val result = kindleSyncManager.syncSelectedBooks(
                    scrapedBooks = currentItems.map { it.book },
                    excludedKeys = mergedExcludedKeys,
                    removeExcludedFromLibrary = _removeExcludedFromLibrary.value,
                    enrichmentScope = viewModelScope,
                    onProgress = { msg -> _syncProgressMessage.value = msg }
                )
                result.fold(
                    onSuccess = {
                        _reviewItems.value = null
                        onDone(it.summaryText)
                    },
                    onFailure = { err ->
                        onDone(err.localizedMessage ?: lCtx.getString(R.string.kindle_error_generic))
                    }
                )
            } finally {
                _syncProgressMessage.value = null
                _isSyncing.value = false
            }
        }
    }

    fun clearSyncState() {
        viewModelScope.launch {
            preferencesManager.clearKindleSyncState()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KindleSyncScreen(
    onBack: () -> Unit,
    viewModel: KindleSyncViewModel = hiltViewModel()
) {
    val loadedConfig by viewModel.kindleConfig.collectAsStateWithLifecycle()
    val config = loadedConfig
    if (config == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                        }
                    },
                    title = { Text(stringResource(R.string.kindle_title), style = MaterialTheme.typography.titleMedium) }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        }
        return
    }

    KindleSyncScreenContent(
        kindleConfig = config,
        onBack = onBack,
        viewModel = viewModel
    )
}

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KindleSyncScreenContent(
    kindleConfig: KindleSyncConfig,
    onBack: () -> Unit,
    viewModel: KindleSyncViewModel
) {
    val isSyncingRoom by viewModel.isSyncing.collectAsStateWithLifecycle()
    val syncProgressMessage by viewModel.syncProgressMessage.collectAsStateWithLifecycle()
    val reviewItems by viewModel.reviewItems.collectAsStateWithLifecycle()
    val removeExcludedFromLibrary by viewModel.removeExcludedFromLibrary.collectAsStateWithLifecycle()

    val visiblePortals = remember(kindleConfig.syncStoreBooks, kindleConfig.syncPersonalDocs) {
        KindleWebScraper.visiblePortals(
            includeStore = kindleConfig.syncStoreBooks,
            includePdocs = kindleConfig.syncPersonalDocs
        )
    }
    val defaultPortal = visiblePortals.firstOrNull() ?: KindlePortal.KINDLE_CLOUD
    val initialUrl = remember(visiblePortals) {
        KindleWebScraper.initialUrlFor(defaultPortal)
    }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var activePortal by remember(visiblePortals) { mutableStateOf(defaultPortal) }
    var currentUrl by remember(visiblePortals) { mutableStateOf(initialUrl) }
    var isPageLoading by remember { mutableStateOf(true) }
    var isExtractingJs by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }

    val isAuthPage = remember(currentUrl) { KindleWebScraper.isAmazonAuthUrl(currentUrl) }
    val isComDomain = remember(currentUrl) {
        currentUrl.contains("read.amazon.com", ignoreCase = true) ||
            currentUrl.contains("amazon.com", ignoreCase = true)
    }
    val hasActiveSource = visiblePortals.isNotEmpty()
    val isBusy = isExtractingJs || isSyncingRoom
    val isReviewMode = reviewItems != null

    val context = LocalContext.current
    val lCtx = remember(context) { context.localizedContext() }
    val startScanExtraction: () -> Unit = {
        val wv = webViewRef
        if (!hasActiveSource) {
            statusText = lCtx.getString(R.string.kindle_no_source_error)
        } else if (isAuthPage) {
            statusText = lCtx.getString(R.string.kindle_js_session_expired)
        } else if (wv != null && !isBusy) {
            isExtractingJs = true
            statusText = lCtx.getString(
                if (activePortal == KindlePortal.AMAZON_PDOCS) {
                    R.string.kindle_scanning_pdocs
                } else {
                    R.string.kindle_scanning_cloud
                }
            )
            val msgs = KindleScraperMessages.fromContext(context)
            val js = when (activePortal) {
                KindlePortal.KINDLE_CLOUD -> KindleWebScraper.buildExtractionJs(
                    includeStore = true,
                    includePdocs = false,
                    messages = msgs
                )
                KindlePortal.AMAZON_PDOCS -> KindleWebScraper.buildExtractionJs(
                    includeStore = false,
                    includePdocs = true,
                    messages = msgs
                )
            }
            wv.evaluateJavascript(js, null)
        }
    }

    LaunchedEffect(isExtractingJs) {
        if (!isExtractingJs) return@LaunchedEffect
        var attempts = 0
        while (isExtractingJs && attempts < 400) {
            delay(220L)
            val wv = webViewRef ?: break
            val raw = suspendCancellableCoroutine<String?> { cont ->
                wv.evaluateJavascript(KindleWebScraper.POLL_SCAN_JOB_JS) { value ->
                    if (cont.isActive) cont.resume(value)
                }
            }
            val poll = KindleWebScraper.parsePollResultJson(raw)
            when (poll.status) {
                "running" -> {
                    val prog = poll.progress?.trim()
                    if (!prog.isNullOrEmpty()) statusText = prog
                }
                "error" -> {
                    isExtractingJs = false
                    statusText = poll.error ?: lCtx.getString(R.string.error_unknown)
                    break
                }
                "done" -> {
                    isExtractingJs = false
                    val payload = poll.booksJson
                    if (!KindleWebSecurity.validateBridgePayload(payload)) {
                        statusText = lCtx.getString(R.string.kindle_bridge_blocked)
                    } else {
                        statusText = null
                        viewModel.prepareReviewList(payload!!) { errMsg ->
                            statusText = errMsg
                        }
                    }
                    break
                }
            }
            attempts++
        }
        if (isExtractingJs) {
            isExtractingJs = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            isExtractingJs = false
            runCatching { CookieManager.getInstance().flush() }
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }

    if (showDeleteConfirmDialog) {
        val toDeleteCount = reviewItems?.count { it.isExcluded && it.existsInLibrary } ?: 0
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = {
                Text(pluralStringResource(R.plurals.kindle_delete_confirm_title, toDeleteCount, toDeleteCount))
            },
            text = {
                Text(stringResource(R.string.kindle_delete_confirm_body))
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirmDialog = false
                        viewModel.confirmSyncSelected { finalMsg ->
                            statusText = finalMsg
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (isReviewMode) viewModel.dismissReviewList() else onBack()
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                title = {
                    val domainLabel = when {
                        isReviewMode -> stringResource(R.string.kindle_manual_selection, activePortal.localizedLabel())
                        activePortal == KindlePortal.AMAZON_PDOCS -> stringResource(R.string.kindle_pdocs_domain)
                        isComDomain -> "read.amazon.com"
                        else -> "lire.amazon.fr"
                    }
                    Column {
                        Text(stringResource(R.string.kindle_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = domainLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (!isReviewMode) {
                        if (!isAuthPage) {
                            FilledTonalButton(
                                onClick = startScanExtraction,
                                enabled = !isBusy && !isPageLoading && hasActiveSource,
                                modifier = Modifier.padding(end = 4.dp)
                            ) {
                                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.action_scan))
                            }
                        }
                        IconButton(onClick = { webViewRef?.reload() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_refresh))
                        }
                        Box {
                            IconButton(onClick = { showOverflowMenu = true }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.kindle_options_cd))
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false }
                            ) {
                                if (KindlePortal.KINDLE_CLOUD in visiblePortals) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (activePortal == KindlePortal.KINDLE_CLOUD && isComDomain) {
                                                    "Kindle Cloud — lire.amazon.fr"
                                                } else {
                                                    "Kindle Cloud — read.amazon.com"
                                                }
                                            )
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            val targetUrl = if (activePortal == KindlePortal.KINDLE_CLOUD && isComDomain) {
                                                KindleWebScraper.KINDLE_READER_URL
                                            } else {
                                                KindleWebScraper.KINDLE_READER_COM_URL
                                            }
                                            activePortal = KindlePortal.KINDLE_CLOUD
                                            currentUrl = targetUrl
                                            webViewRef?.loadUrl(targetUrl)
                                        }
                                    )
                                }
                                if (KindlePortal.AMAZON_PDOCS in visiblePortals) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.kindle_menu_pdocs)) },
                                        onClick = {
                                            showOverflowMenu = false
                                            activePortal = KindlePortal.AMAZON_PDOCS
                                            currentUrl = KindleWebScraper.AMAZON_MYCD_PDOCS_URL
                                            webViewRef?.loadUrl(KindleWebScraper.AMAZON_MYCD_PDOCS_URL)
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.kindle_menu_disconnect)) },
                                    onClick = {
                                        showOverflowMenu = false
                                        val cm = CookieManager.getInstance()
                                        cm.removeAllCookies {
                                            cm.flush()
                                            val resetPortal = visiblePortals.firstOrNull() ?: KindlePortal.KINDLE_CLOUD
                                            val resetUrl = KindleWebScraper.initialUrlFor(resetPortal)
                                            webViewRef?.post {
                                                activePortal = resetPortal
                                                currentUrl = resetUrl
                                                statusText = lCtx.getString(R.string.kindle_session_reset)
                                                webViewRef?.loadUrl(resetUrl)
                                            }
                                            viewModel.clearSyncState()
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 4.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val displayedStatus = syncProgressMessage ?: statusText
                    displayedStatus?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    val items = reviewItems
                    if (items != null) {
                        val includedCount = items.count { !it.isExcluded }
                        val toDeleteCount = items.count { it.isExcluded && it.existsInLibrary }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = viewModel::dismissReviewList,
                                enabled = !isBusy,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(stringResource(R.string.action_back), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Button(
                                onClick = {
                                    if (removeExcludedFromLibrary && toDeleteCount > 0) {
                                        showDeleteConfirmDialog = true
                                    } else {
                                        viewModel.confirmSyncSelected { finalMsg ->
                                            statusText = finalMsg
                                        }
                                    }
                                },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .weight(1.6f)
                                    .heightIn(min = 48.dp)
                            ) {
                                if (isSyncingRoom) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.kindle_syncing_short), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Sync,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        stringResource(R.string.kindle_sync_count, includedCount),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    } else if (isAuthPage) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.kindle_signin_banner),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    } else {
                        Button(
                            onClick = startScanExtraction,
                            enabled = !isBusy && !isPageLoading && hasActiveSource,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            if (isExtractingJs) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.kindle_scanning_btn), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.kindle_scan_list_btn), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // La WebView reste montée (même en mode sélection) pour conserver l'état/scroll DOM
            Column(modifier = Modifier.fillMaxSize()) {
                if (visiblePortals.size > 1) {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        visiblePortals.forEachIndexed { idx, portal ->
                            SegmentedButton(
                                selected = activePortal == portal,
                                onClick = {
                                    if (activePortal != portal) {
                                        activePortal = portal
                                        statusText = null
                                        val target = KindleWebScraper.initialUrlFor(portal)
                                        currentUrl = target
                                        webViewRef?.loadUrl(target)
                                    }
                                },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = visiblePortals.size)
                            ) {
                                Text(portal.localizedLabel(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                val activeSourcesLabel = stringResource(
                    when {
                        kindleConfig.syncStoreBooks && kindleConfig.syncPersonalDocs -> R.string.kindle_active_both
                        kindleConfig.syncStoreBooks -> R.string.kindle_active_store
                        kindleConfig.syncPersonalDocs -> R.string.kindle_active_pdocs
                        else -> R.string.kindle_active_none
                    }
                )
                Text(
                    text = activeSourcesLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (hasActiveSource) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )

                if (isPageLoading || isBusy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                AndroidView(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)

                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.javaScriptCanOpenWindowsAutomatically = false
                            settings.setSupportMultipleWindows(false)
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.userAgentString = AmazonHtmlParser.DESKTOP_USER_AGENT

                            webChromeClient = WebChromeClient()

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    return !KindleWebSecurity.isAllowedNavigationUrl(request?.url?.toString())
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    isPageLoading = true
                                    isExtractingJs = false
                                    if (!url.isNullOrBlank()) {
                                        currentUrl = url
                                    }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isPageLoading = false
                                    if (!url.isNullOrBlank()) {
                                        currentUrl = url
                                    }
                                    runCatching { CookieManager.getInstance().flush() }
                                }
                            }

                            webViewRef = this
                            loadUrl(initialUrl)
                        }
                    }
                )
            }

            // Interface de sélection / liste d'exclusion mutualisée (Store + Cloud PDOC)
            val items = reviewItems
            if (items != null) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize()
                ) {
                    KindleExclusionReviewList(
                        items = items,
                        removeExcludedFromLibrary = removeExcludedFromLibrary,
                        onToggleExclusion = viewModel::toggleExclusion,
                        onBulkSetExclusion = viewModel::setBulkExclusion,
                        onToggleRemoveExisting = viewModel::setRemoveExcludedFromLibrary
                    )
                }
            }
        }
    }
}

@Composable
private fun KindleExclusionReviewList(
    items: List<KindleReviewItem>,
    removeExcludedFromLibrary: Boolean,
    onToggleExclusion: (String) -> Unit,
    onBulkSetExclusion: (List<KindleReviewItem>, Boolean) -> Unit,
    onToggleRemoveExisting: (Boolean) -> Unit
) {
    var selectedSourceFilter by remember { mutableStateOf(KindleReviewFilter.ALL) }
    var selectedStatusFilter by remember { mutableStateOf(KindleStatusFilter.ALL) }

    val totalCount = items.size
    val storeCount = items.count { it.book.source == KindleSource.KINDLE_STORE }
    val pdocCount = items.count { it.book.source == KindleSource.KINDLE_PDOC }
    val showSourceFilters = storeCount > 0 && pdocCount > 0

    val sourceFiltered = remember(items, selectedSourceFilter) {
        when (selectedSourceFilter) {
            KindleReviewFilter.ALL -> items
            KindleReviewFilter.STORE -> items.filter { it.book.source == KindleSource.KINDLE_STORE }
            KindleReviewFilter.PDOC -> items.filter { it.book.source == KindleSource.KINDLE_PDOC }
        }
    }

    val newInSourceCount = sourceFiltered.count { !it.existsInLibrary }
    val importedInSourceCount = sourceFiltered.count { it.existsInLibrary }

    val filteredItems = remember(sourceFiltered, selectedStatusFilter) {
        when (selectedStatusFilter) {
            KindleStatusFilter.ALL -> sourceFiltered
            KindleStatusFilter.NEW_ONLY -> sourceFiltered.filter { !it.existsInLibrary }
            KindleStatusFilter.IMPORTED_ONLY -> sourceFiltered.filter { it.existsInLibrary }
        }
    }

    val includedCount = items.count { !it.isExcluded }
    val excludedCount = items.count { it.isExcluded }
    val excludedExistingCount = items.count { it.isExcluded && it.existsInLibrary }
    val allVisibleSelected = filteredItems.isNotEmpty() && filteredItems.all { it.isExcluded }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Block,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.kindle_review_banner_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = stringResource(
                            R.string.kindle_review_banner_sub,
                            includedCount,
                            pluralStringResource(R.plurals.kindle_excluded_count, excludedCount, excludedCount)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        if (showSourceFilters) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedSourceFilter == KindleReviewFilter.ALL,
                        onClick = { selectedSourceFilter = KindleReviewFilter.ALL },
                        label = { Text(stringResource(R.string.kindle_filter_all, totalCount), maxLines = 1) }
                    )
                }
                item {
                    FilterChip(
                        selected = selectedSourceFilter == KindleReviewFilter.STORE,
                        onClick = { selectedSourceFilter = KindleReviewFilter.STORE },
                        label = { Text(stringResource(R.string.kindle_filter_store, storeCount), maxLines = 1) }
                    )
                }
                item {
                    FilterChip(
                        selected = selectedSourceFilter == KindleReviewFilter.PDOC,
                        onClick = { selectedSourceFilter = KindleReviewFilter.PDOC },
                        label = { Text(stringResource(R.string.kindle_filter_cloud, pdocCount), maxLines = 1) }
                    )
                }
            }
        }

        // Filtres d'état (Nouveaux vs Déjà importés) + bouton Tout sélectionner / Tout désélectionner sur la vue active
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = selectedStatusFilter == KindleStatusFilter.ALL,
                    onClick = { selectedStatusFilter = KindleStatusFilter.ALL },
                    label = { Text(stringResource(R.string.kindle_filter_all, sourceFiltered.size), maxLines = 1) }
                )
            }
            item {
                FilterChip(
                    selected = selectedStatusFilter == KindleStatusFilter.NEW_ONLY,
                    onClick = { selectedStatusFilter = KindleStatusFilter.NEW_ONLY },
                    label = { Text(stringResource(R.string.kindle_filter_new, newInSourceCount), maxLines = 1) }
                )
            }
            item {
                FilterChip(
                    selected = selectedStatusFilter == KindleStatusFilter.IMPORTED_ONLY,
                    onClick = { selectedStatusFilter = KindleStatusFilter.IMPORTED_ONLY },
                    label = { Text(stringResource(R.string.kindle_filter_imported, importedInSourceCount), maxLines = 1) }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = pluralStringResource(R.plurals.kindle_displayed_count, filteredItems.size, filteredItems.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(
                onClick = { onBulkSetExclusion(filteredItems, !allVisibleSelected) },
                enabled = filteredItems.isNotEmpty()
            ) {
                Icon(
                    imageVector = if (allVisibleSelected) Icons.Rounded.RemoveDone else Icons.Rounded.DoneAll,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(if (allVisibleSelected) R.string.kindle_deselect_all else R.string.kindle_select_all))
            }
        }

        if (excludedExistingCount > 0) {
            HorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleRemoveExisting(!removeExcludedFromLibrary) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.kindle_remove_existing_toggle, excludedExistingCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                Switch(
                    checked = removeExcludedFromLibrary,
                    onCheckedChange = onToggleRemoveExisting
                )
            }
            HorizontalDivider()
        }

        if (filteredItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                val emptyMessage = stringResource(
                    when {
                        selectedStatusFilter == KindleStatusFilter.NEW_ONLY -> R.string.kindle_empty_new_only
                        selectedStatusFilter == KindleStatusFilter.IMPORTED_ONLY -> R.string.kindle_empty_imported_only
                        selectedSourceFilter == KindleReviewFilter.STORE -> R.string.kindle_empty_store
                        selectedSourceFilter == KindleReviewFilter.PDOC -> R.string.kindle_empty_pdocs
                        else -> R.string.kindle_empty_generic
                    }
                )
                Text(
                    text = emptyMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredItems, key = { it.key }) { item ->
                    val isExcluded = item.isExcluded
                    val isCloud = item.book.source == KindleSource.KINDLE_PDOC
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isExcluded) {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleExclusion(item.key) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BookCoverImage(
                                title = item.book.title,
                                coverUrl = item.book.coverUrl,
                                localCoverPath = null,
                                modifier = Modifier
                                    .width(44.dp)
                                    .height(64.dp)
                                    .alpha(if (isExcluded) 0.4f else 1f),
                                cornerRadius = 8.dp
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = item.book.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    textDecoration = if (isExcluded) TextDecoration.LineThrough else TextDecoration.None,
                                    color = if (isExcluded) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (item.book.authors.isNotEmpty()) {
                                    Text(
                                        text = item.book.authors.joinToString(", "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isCloud) {
                                            MaterialTheme.colorScheme.tertiaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.primaryContainer
                                        }
                                    ) {
                                        Text(
                                            text = item.book.source.localizedBadgeLabel(),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isCloud) {
                                                MaterialTheme.colorScheme.onTertiaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            },
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    if (isExcluded) {
                                        Text(
                                            text = stringResource(R.string.kindle_status_excluded),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    } else if (item.existsInLibrary) {
                                        Text(
                                            text = stringResource(R.string.kindle_status_in_library),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            Checkbox(
                                checked = isExcluded,
                                onCheckedChange = { onToggleExclusion(item.key) }
                            )
                        }
                    }
                }
            }
        }
    }
}