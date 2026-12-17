package com.litera.app.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.litera.app.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.litera.app.data.remote.AmazonHtmlParser
import com.litera.app.data.remote.kindle.KindleWebSecurity
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.MetadataSearchCandidate
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.util.IsbnUtils
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

internal fun buildAmazonStartUrl(
    initialCodeOrQuery: String,
    preferredCategory: BookCategory? = null
): String {
    val trimmed = initialCodeOrQuery.trim()
    if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
        val candidateUrl = if (trimmed.startsWith("http://", ignoreCase = true)) {
            "https://" + trimmed.substring(7)
        } else {
            trimmed
        }
        if (KindleWebSecurity.isAllowedNavigationUrl(candidateUrl)) {
            return candidateUrl
        }
    }
    val parsed = IsbnUtils.parseIdentifier(trimmed)
    val dpCode = parsed.asin ?: parsed.isbn10
    return when {
        !dpCode.isNullOrBlank() -> "https://www.amazon.fr/dp/$dpCode"
        !parsed.isbn13.isNullOrBlank() -> "https://www.amazon.fr/s?k=${parsed.isbn13}&i=stripbooks"
        trimmed.isNotBlank() -> {
            val encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.toString())
            when (preferredCategory) {
                BookCategory.AUDIOBOOK -> "https://www.amazon.fr/s?k=$encoded&i=audible"
                BookCategory.COMIC -> "https://www.amazon.fr/s?k=$encoded+BD&i=stripbooks"
                else -> "https://www.amazon.fr/s?k=$encoded&i=stripbooks"
            }
        }
        preferredCategory == BookCategory.AUDIOBOOK -> "https://www.amazon.fr/s?i=audible"
        preferredCategory == BookCategory.COMIC -> "https://www.amazon.fr/s?k=bande+dessinee+manga&i=stripbooks"
        else -> "https://www.amazon.fr/b?node=301061"
    }
}

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AmazonWebImportDialog(
    initialCodeOrQuery: String,
    preferredCategory: BookCategory? = null,
    onCandidateImported: (MetadataSearchCandidate) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val startUrl = remember(initialCodeOrQuery, preferredCategory) {
        buildAmazonStartUrl(initialCodeOrQuery, preferredCategory)
    }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var currentWebUrl by remember(startUrl) { mutableStateOf(startUrl) }
    var isLoading by remember { mutableStateOf(true) }
    var isExtracting by remember { mutableStateOf(false) }
    val initialHint = stringResource(R.string.amazon_web_initial_hint)
    val titleNotFoundMsg = stringResource(R.string.amazon_web_title_not_found)
    var statusMessage by remember {
        mutableStateOf<String?>(initialHint)
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = true
        )
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
                        }
                    },
                    title = {
                        Text(
                            text = stringResource(
                                if (preferredCategory == BookCategory.AUDIOBOOK) {
                                    R.string.amazon_web_title_audio
                                } else {
                                    R.string.amazon_web_title
                                }
                            ),
                            style = MaterialTheme.typography.titleMedium
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                val target = webViewRef?.url?.takeIf { it.startsWith("http") } ?: currentWebUrl
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
                                }
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = stringResource(R.string.action_open_browser))
                        }
                        Button(
                            onClick = {
                                val wv = webViewRef ?: return@Button
                                if (isExtracting) return@Button
                                isExtracting = true
                                statusMessage = null
                                wv.evaluateJavascript(AmazonHtmlParser.WEBVIEW_EXTRACTION_JS) { raw ->
                                    isExtracting = false
                                    val candidate = AmazonHtmlParser.parseWebViewJson(raw.orEmpty())
                                    if (candidate != null) {
                                        val adjusted = when {
                                            preferredCategory == BookCategory.AUDIOBOOK && candidate.bookCategory != BookCategory.AUDIOBOOK -> {
                                                candidate.copy(
                                                    bookCategory = BookCategory.AUDIOBOOK,
                                                    mediaType = MediaType.DIGITAL,
                                                    digitalFormat = DigitalFormat.AUDIOBOOK,
                                                    audioSource = candidate.audioSource ?: "Audible",
                                                    platform = candidate.platform ?: "Audible"
                                                )
                                            }
                                            preferredCategory == BookCategory.COMIC && candidate.bookCategory == BookCategory.BOOK -> {
                                                candidate.copy(
                                                    bookCategory = BookCategory.COMIC,
                                                    physicalFormat = candidate.physicalFormat ?: PhysicalFormat.BD_MANGA
                                                )
                                            }
                                            else -> candidate
                                        }
                                        onCandidateImported(adjusted)
                                    } else {
                                        statusMessage = titleNotFoundMsg
                                    }
                                }
                            },
                            enabled = !isExtracting,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            if (isExtracting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.amazon_web_fetch_btn), maxLines = 1)
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                statusMessage?.let { msg ->
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.javaScriptCanOpenWindowsAutomatically = false
                                settings.setSupportMultipleWindows(false)
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                settings.loadWithOverviewMode = true
                                settings.useWideViewPort = true
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        return !KindleWebSecurity.isAllowedNavigationUrl(request?.url?.toString())
                                    }

                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        isLoading = true
                                        if (!url.isNullOrBlank()) currentWebUrl = url
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        isLoading = false
                                        if (!url.isNullOrBlank()) currentWebUrl = url
                                    }
                                }
                                webViewRef = this
                                loadUrl(startUrl)
                            }
                        }
                    )
                }
                Spacer(modifier = Modifier.height(1.dp))
            }
        }
    }
}
