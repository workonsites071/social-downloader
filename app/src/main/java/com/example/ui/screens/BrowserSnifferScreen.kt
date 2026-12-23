package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.data.model.SniffedMediaItem
import com.example.data.network.NetworkClient
import com.example.ui.components.PlatformLogo
import com.example.util.Formatters
import java.util.Locale

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserSnifferScreen(
    pendingUrl: String?,
    sniffedItems: List<SniffedMediaItem>,
    onConsumePendingUrl: () -> Unit,
    onMediaSniffed: (SniffedMediaItem) -> Unit,
    onClearSniffed: () -> Unit,
    onOpenPicker: (pageTitle: String, pageUrl: String) -> Unit,
    onClose: () -> Unit
) {
    var activeUrl by remember { mutableStateOf<String?>(null) }
    var addressText by remember { mutableStateOf("") }
    var pageTitle by remember { mutableStateOf("") }
    var loadProgress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }
    var pageFavicon by remember { mutableStateOf<Bitmap?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val portals = remember { Formatters.defaultPortals() }

    val latestTitle by rememberUpdatedState(pageTitle)
    val latestUrl by rememberUpdatedState(activeUrl ?: "")
    val latestOnSniff by rememberUpdatedState(onMediaSniffed)

    LaunchedEffect(pendingUrl) {
        if (!pendingUrl.isNullOrBlank()) {
            onClearSniffed()
            activeUrl = pendingUrl
            addressText = pendingUrl
            webViewRef?.loadUrl(pendingUrl)
            onConsumePendingUrl()
        }
    }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onClearSniffed()
            onClose()
        }
    }

    fun navigateTo(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return
        val dest = when {
            trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.contains(".") && !trimmed.contains(" ") -> "https://$trimmed"
            else -> "https://duckduckgo.com/?q=${android.net.Uri.encode(trimmed)}"
        }
        onClearSniffed()
        activeUrl = dest
        addressText = dest
        webViewRef?.loadUrl(dest)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top browser toolbar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                onClearSniffed()
                                onClose()
                            },
                            modifier = Modifier.testTag("browser_close_button")
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Close browser",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        OutlinedTextField(
                            value = addressText,
                            onValueChange = { addressText = it },
                            placeholder = {
                                Text(
                                    "Enter site URL or search…",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { navigateTo(addressText) }),
                            leadingIcon = {
                                val iconBmp = pageFavicon
                                if (iconBmp != null && activeUrl != null) {
                                    Image(
                                        bitmap = iconBmp.asImageBitmap(),
                                        contentDescription = "Site favicon",
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    )
                                } else {
                                    Icon(
                                        Icons.Rounded.Public,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("browser_address_input")
                        )

                        IconButton(
                            onClick = {
                                if (activeUrl != null) webViewRef?.reload()
                                else if (addressText.isNotBlank()) navigateTo(addressText)
                            },
                            modifier = Modifier.testTag("browser_reload_button")
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.content_desc_reload),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (isLoading && loadProgress in 1..99) {
                        LinearProgressIndicator(
                            progress = { loadProgress / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.5.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }

                    // Sniffer status strip
                    if (activeUrl != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Radar,
                                contentDescription = null,
                                tint = if (sniffedItems.isNotEmpty()) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (sniffedItems.isEmpty()) {
                                    "Media sniffer armed — press play on any video"
                                } else {
                                    "${sniffedItems.size} downloadable stream${if (sniffedItems.size == 1) "" else "s"} captured!"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (sniffedItems.isNotEmpty()) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { webViewRef?.goBack() },
                                modifier = Modifier.testTag("browser_back_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.content_desc_back), modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { webViewRef?.goForward() },
                                modifier = Modifier.testTag("browser_forward_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = stringResource(R.string.content_desc_forward), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            if (activeUrl == null) {
                // Quick-Launch Portals Start Page
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = "Built-in Media Sniffer",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Browse any social or video site and play a clip. PulseDL captures MP4, WebM, HLS, and audio streams live.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))

                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 148.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(portals, key = { it.id }) { portal ->
                            val accent = Color(portal.accentHex)
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
                                    .clickable { navigateTo(portal.url) }
                                    .testTag("browser_portal_${portal.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    PlatformLogo(portalId = portal.id, size = 40.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            portal.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1
                                        )
                                        Text(
                                            portal.tagline,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.userAgentString = NetworkClient.DEFAULT_USER_AGENT
                            addJavascriptInterface(
                                SnifferBridge { url, mime ->
                                    inspectAndReportMediaUrl(
                                        url = url,
                                        mimeHint = mime,
                                        pageTitle = latestTitle,
                                        referer = latestUrl,
                                        onFound = latestOnSniff
                                    )
                                },
                                "PulseSniffer"
                            )
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    loadProgress = newProgress
                                }

                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    if (!title.isNullOrBlank()) pageTitle = title
                                }

                                override fun onReceivedIcon(view: WebView?, icon: Bitmap?) {
                                    pageFavicon = icon
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    isLoading = true
                                    if (!url.isNullOrBlank()) addressText = url
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isLoading = false
                                    if (!url.isNullOrBlank()) {
                                        activeUrl = url
                                        addressText = url
                                    }
                                    injectMediaObserver(view)
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val reqUrl = request?.url?.toString()
                                    if (!reqUrl.isNullOrBlank()) {
                                        val accept = request.requestHeaders["Accept"] ?: ""
                                        inspectAndReportMediaUrl(
                                            url = reqUrl,
                                            mimeHint = accept,
                                            pageTitle = latestTitle,
                                            referer = latestUrl,
                                            onFound = latestOnSniff
                                        )
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }
                            }
                            webViewRef = this
                            activeUrl?.let { loadUrl(it) }
                        }
                    },
                    update = { webViewRef = it },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Snaptube-style floating Download button when streams are captured!
        AnimatedVisibility(
            visible = activeUrl != null && sniffedItems.isNotEmpty(),
            enter = scaleIn(),
            exit = scaleOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 18.dp)
        ) {
            ExtendedFloatingActionButton(
                onClick = { onOpenPicker(pageTitle, activeUrl ?: "") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.testTag("sniffer_download_fab"),
                icon = {
                    BadgedBox(
                        badge = {
                            Badge(
                                containerColor = Color(0xFFFFB020),
                                contentColor = Color(0xFF1A1200)
                            ) {
                                Text(sniffedItems.size.toString())
                            }
                        }
                    ) {
                        Icon(
                            Icons.Rounded.Download,
                            contentDescription = stringResource(R.string.content_desc_captured)
                        )
                    }
                },
                text = { Text("Grab Video", fontWeight = FontWeight.Bold) }
            )
        }
    }
}

private class SnifferBridge(private val onMedia: (url: String, mime: String) -> Unit) {
    @JavascriptInterface
    fun onVideoDetected(url: String?, mime: String?) {
        if (!url.isNullOrBlank()) {
            onMedia(url, mime ?: "")
        }
    }
}

private fun injectMediaObserver(webView: WebView?) {
    val js = """
        (function() {
            function scan() {
                var vids = document.querySelectorAll('video, source, audio');
                for (var i = 0; i < vids.length; i++) {
                    var src = vids[i].currentSrc || vids[i].getAttribute('src');
                    var type = vids[i].getAttribute('type') || '';
                    if (src && (src.indexOf('http://') === 0 || src.indexOf('https://') === 0)) {
                        window.PulseSniffer.onVideoDetected(src, type);
                    }
                }
            }
            scan();
            setInterval(scan, 2500);
        })();
    """.trimIndent()
    webView?.evaluateJavascript(js, null)
}

private fun inspectAndReportMediaUrl(
    url: String,
    mimeHint: String,
    pageTitle: String,
    referer: String,
    onFound: (SniffedMediaItem) -> Unit
) {
    if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return
    val path = url.substringBefore('?').lowercase(Locale.ROOT)
    val lowerMime = mimeHint.lowercase(Locale.ROOT)
    val isHls = path.endsWith(".m3u8") || url.contains(".m3u8?", true)
    val isMp4 = path.endsWith(".mp4") || path.endsWith(".m4v")
    val isWebm = path.endsWith(".webm")
    val isMov = path.endsWith(".mov")
    val isAudio = path.endsWith(".mp3") || path.endsWith(".m4a") || path.endsWith(".aac") || path.endsWith(".ogg")
    val isVideoMime = lowerMime.startsWith("video/")

    if (!isHls && !isMp4 && !isWebm && !isMov && !isAudio && !isVideoMime) return
    // Ignore tiny preview/ad trackers or segment files
    if (path.endsWith(".ts") || path.endsWith(".m4s") || url.contains("doubleclick", true) || url.contains("googlesyndication", true)) return

    val format = when {
        isHls -> "HLS"
        isAudio -> path.substringAfterLast('.', "MP3").uppercase(Locale.ROOT)
        isWebm -> "WEBM"
        isMov -> "MOV"
        else -> "MP4"
    }
    val mime = when {
        isHls -> "application/vnd.apple.mpegurl"
        isAudio -> "audio/mpeg"
        isWebm -> "video/webm"
        isMov -> "video/quicktime"
        else -> "video/mp4"
    }
    val qualityHint = when {
        url.contains("2160", true) || url.contains("4k", true) -> "4K Ultra HD"
        url.contains("1080", true) -> "1080p Full HD"
        url.contains("720", true) -> "720p HD"
        url.contains("480", true) -> "480p SD"
        url.contains("360", true) -> "360p Fast"
        isHls -> "Adaptive HLS"
        isAudio -> "Audio HQ"
        else -> "Captured HD"
    }

    onFound(
        SniffedMediaItem(
            url = url,
            title = pageTitle.ifBlank { "Captured Media" },
            mimeType = mime,
            format = format,
            qualityHint = qualityHint,
            isHls = isHls,
            isAudioOnly = isAudio,
            referer = referer
        )
    )
}
