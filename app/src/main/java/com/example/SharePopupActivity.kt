package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.data.download.DownloadService
import com.example.data.local.DownloadEntity
import com.example.data.model.AnalyzedMediaResult
import com.example.data.model.DownloadStatus
import com.example.data.model.MediaStreamOption
import com.example.data.model.SniffedMediaItem
import com.example.data.network.ExtractionStrategy
import com.example.data.network.MediaAnalyzer
import com.example.data.network.StrategyMemory
import com.example.ui.components.WebMediaCapture
import com.example.ui.theme.PulseAmber
import com.example.ui.theme.PulseDLTheme
import com.example.ui.theme.PulseEmerald
import com.example.ui.theme.PulseRose
import com.example.util.Formatters
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

class SharePopupActivity : ComponentActivity() {
    private var hiddenWebView: WebView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val sharedText = intent?.getStringExtra(Intent.EXTRA_TEXT)
        val extractedUrl = Formatters.extractFirstUrl(sharedText)

        if (extractedUrl == null || !Formatters.isValidHttpUrl(extractedUrl)) {
            Toast.makeText(this, "No valid video link found", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val app = application as PulseDLApp

        setContent {
            var isAnalyzing by remember { mutableStateOf(true) }
            var statusText by remember { mutableStateOf("Finding available resolutions…") }
            var errorMsg by remember { mutableStateOf<String?>(null) }
            var result by remember { mutableStateOf<AnalyzedMediaResult?>(null) }
            var darkMode by remember { mutableStateOf(true) }

            val context = LocalContext.current
            val notifLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { /* continue regardless */ }

            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }

            LaunchedEffect(extractedUrl) {
                val settings = runCatching { app.settingsRepository.settings.first() }.getOrNull()
                if (settings != null) {
                    darkMode = settings.darkMode
                }

                val platformGuess = Formatters.detectPlatform(extractedUrl)
                val finalResult = runCatching {
                    // Step 1: Fast direct / redirect / generic JSON & meta analysis
                    val primary = MediaAnalyzer.analyze(extractedUrl)

                    // Step 2: 100% On-Device hidden WebView capture for JS-loaded pages (non-YouTube)
                    if (primary.options.isEmpty() && primary.platform != "YouTube" && platformGuess != "YouTube") {
                        statusText = "Detecting video stream…"
                        val targetUrl = primary.sourceUrl.ifBlank { extractedUrl }
                        val captured = captureStreamsWithHiddenWebView(
                            targetUrl = targetUrl,
                            fallbackTitle = primary.title,
                            timeoutMs = 10_000L
                        )
                        if (captured.isNotEmpty()) {
                            statusText = "Checking video quality…"
                            val validatedOptions = validateCapturedStreams(captured)
                            if (validatedOptions.isNotEmpty()) {
                                StrategyMemory.recordSuccess(targetUrl, ExtractionStrategy.HIDDEN_WEBVIEW)
                                primary.copy(
                                    options = validatedOptions,
                                    note = "Ready for instant background download"
                                )
                            } else {
                                StrategyMemory.recordFailure(targetUrl, ExtractionStrategy.HIDDEN_WEBVIEW)
                                primary.copy(
                                    note = "Could not capture a direct stream automatically. Open in PulseDL Browser and tap play."
                                )
                            }
                        } else {
                            StrategyMemory.recordFailure(targetUrl, ExtractionStrategy.HIDDEN_WEBVIEW)
                            primary.copy(
                                note = "This post may need login or manual play. Open in PulseDL Browser to watch and download."
                            )
                        }
                    } else {
                        primary
                    }
                }

                finalResult
                    .onSuccess { analyzed ->
                        result = analyzed
                        isAnalyzing = false
                        if (settings?.instantDownloadStart == true && analyzed.options.isNotEmpty()) {
                            val opt = pickPreferred(analyzed.options, settings.preferredQuality)
                            queueBackgroundAndClose(
                                app = app,
                                option = opt,
                                title = analyzed.title,
                                platform = analyzed.platform,
                                thumbnailUrl = analyzed.thumbnailUrl
                            )
                        }
                    }
                    .onFailure { err ->
                        errorMsg = err.message?.take(120) ?: "Unable to analyze shared link"
                        isAnalyzing = false
                    }
            }

            PulseDLTheme(darkTheme = darkMode) {
                SharePopupContent(
                    sourceUrl = extractedUrl,
                    isAnalyzing = isAnalyzing,
                    statusText = statusText,
                    errorMsg = errorMsg,
                    result = result,
                    onDismiss = { finish() },
                    onStartBackgroundDownload = { opt, title, platform, thumb ->
                        queueBackgroundAndClose(app, opt, title, platform, thumb)
                    },
                    onOpenInBrowser = { targetUrl ->
                        val mainIntent = Intent(this, MainActivity::class.java).apply {
                            putExtra(MainActivity.EXTRA_OPEN_BROWSER_URL, targetUrl)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        }
                        startActivity(mainIntent)
                        finish()
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        destroyHiddenWebView()
        super.onDestroy()
    }

    private fun destroyHiddenWebView() {
        hiddenWebView?.let { wv ->
            runCatching {
                wv.stopLoading()
                wv.removeJavascriptInterface("PulseMedia")
                wv.loadUrl("about:blank")
                (wv.parent as? android.view.ViewGroup)?.removeView(wv)
                wv.destroy()
            }
        }
        hiddenWebView = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun captureStreamsWithHiddenWebView(
        targetUrl: String,
        fallbackTitle: String,
        timeoutMs: Long
    ): List<SniffedMediaItem> = suspendCancellableCoroutine { cont ->
        val found = ConcurrentHashMap<String, SniffedMediaItem>()
        val finished = AtomicBoolean(false)
        var capturedTitle = fallbackTitle
        var graceScheduled = false

        var timeoutRunnable: Runnable? = null
        var graceRunnable: Runnable? = null

        fun completeNow() {
            if (finished.compareAndSet(false, true)) {
                runOnUiThread {
                    timeoutRunnable?.let { hiddenWebView?.removeCallbacks(it) }
                    graceRunnable?.let { hiddenWebView?.removeCallbacks(it) }
                    destroyHiddenWebView()
                    if (cont.isActive) {
                        cont.resume(found.values.toList())
                    }
                }
            }
        }

        val timeoutTask = Runnable { completeNow() }.also { timeoutRunnable = it }
        val graceTask = Runnable { completeNow() }.also { graceRunnable = it }

        runOnUiThread {
            if (isFinishing || isDestroyed || !cont.isActive) {
                completeNow()
                return@runOnUiThread
            }
            val wv = WebView(this)
            hiddenWebView = wv
            wv.alpha = 0f
            wv.isClickable = false
            wv.isFocusable = false
            runCatching {
                val root = window.decorView as? android.view.ViewGroup
                root?.addView(wv, android.view.ViewGroup.LayoutParams(1, 1))
            }
            WebMediaCapture.configurePlaybackWebView(wv, muteMedia = true)

            fun recordStream(item: SniffedMediaItem) {
                if (found.putIfAbsent(item.url, item) == null && !graceScheduled) {
                    graceScheduled = true
                    // Give 1.4s extra so multiple resolutions (HD/SD/Audio) can be captured too
                    wv.postDelayed(graceTask, 1400L)
                }
            }

            wv.addJavascriptInterface(
                HiddenCaptureBridge { url, mime ->
                    WebMediaCapture.inspectAndReportMediaUrl(
                        url = url,
                        mimeHint = mime,
                        pageTitle = capturedTitle,
                        referer = targetUrl,
                        onFound = ::recordStream
                    )
                },
                "PulseMedia"
            )
            wv.webChromeClient = object : WebChromeClient() {
                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank()) capturedTitle = title
                }
            }
            wv.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val scheme = request?.url?.scheme?.lowercase() ?: return false
                    return scheme != "http" && scheme != "https"
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    view?.evaluateJavascript(WebMediaCapture.buildMediaObserverJs(muteAutoPlay = true), null)
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val reqUrl = request?.url?.toString()
                    if (!reqUrl.isNullOrBlank()) {
                        val accept = request.requestHeaders["Accept"] ?: ""
                        WebMediaCapture.inspectAndReportMediaUrl(
                            url = reqUrl,
                            mimeHint = accept,
                            pageTitle = capturedTitle,
                            referer = targetUrl,
                            onFound = ::recordStream
                        )
                    }
                    return super.shouldInterceptRequest(view, request)
                }
            }

            wv.postDelayed(timeoutTask, timeoutMs)
            wv.loadUrl(targetUrl)

            cont.invokeOnCancellation {
                wv.removeCallbacks(timeoutTask)
                wv.removeCallbacks(graceTask)
                runOnUiThread { destroyHiddenWebView() }
            }
        }
    }

    private suspend fun validateCapturedStreams(items: List<SniffedMediaItem>): List<MediaStreamOption> = coroutineScope {
        val options = items.take(8).map { item ->
            async {
                MediaAnalyzer.buildOptionFromUrl(
                    url = item.url,
                    mimeHint = item.mimeType,
                    labelHint = item.qualityHint,
                    referer = item.referer,
                    isHlsHint = item.isHls
                )
            }
        }.awaitAll().filterNotNull()

        delay(10)
        options.distinctBy { it.url }
            .sortedWith(
                compareBy<MediaStreamOption> { it.isAudioOnly }
                    .thenByDescending { it.sizeBytes }
            )
    }

    private fun pickPreferred(options: List<MediaStreamOption>, pref: String): MediaStreamOption {
        val p = pref.lowercase()
        return when {
            p == "audio" -> options.firstOrNull { it.isAudioOnly } ?: options.first()
            p == "best" -> options.firstOrNull { !it.isAudioOnly } ?: options.first()
            else -> options.firstOrNull {
                !it.isAudioOnly && (it.qualityLabel.lowercase().contains(p) || it.resolution.lowercase().contains(p))
            } ?: options.firstOrNull { !it.isAudioOnly } ?: options.first()
        }
    }

    private fun queueBackgroundAndClose(
        app: PulseDLApp,
        option: MediaStreamOption,
        title: String,
        platform: String,
        thumbnailUrl: String?
    ) {
        lifecycleScope.launch {
            val ext = Formatters.guessExtension(option.url, option.mimeType, option.isHls)
            val fileName = Formatters.sanitizeFileName(title, ext)
            val category = Formatters.detectCategory(option.mimeType, fileName)
            val entity = DownloadEntity(
                url = option.url,
                title = title.ifBlank { fileName.substringBeforeLast('.') },
                fileName = fileName,
                platform = platform,
                mimeType = option.mimeType,
                category = category.name,
                qualityLabel = option.qualityLabel,
                resolution = option.resolution,
                totalBytes = option.sizeBytes,
                status = DownloadStatus.QUEUED.name,
                threads = 0, // Auto-tuned by engine
                supportsRange = option.supportsRange,
                referer = option.referer,
                isHls = option.isHls,
                thumbnailUrl = thumbnailUrl
            )
            val taskId = app.downloadRepository.insert(entity)
            DownloadService.startTask(app, taskId)
            Toast.makeText(
                this@SharePopupActivity,
                "Downloading ${option.qualityLabel} in background",
                Toast.LENGTH_SHORT
            ).show()
            finish()
        }
    }
}

private class HiddenCaptureBridge(private val onMedia: (url: String, mime: String) -> Unit) {
    @JavascriptInterface
    fun onVideoDetected(url: String?, mime: String?) {
        if (!url.isNullOrBlank()) {
            onMedia(url, mime ?: "")
        }
    }
}

@Composable
private fun SharePopupContent(
    sourceUrl: String,
    isAnalyzing: Boolean,
    statusText: String,
    errorMsg: String?,
    result: AnalyzedMediaResult?,
    onDismiss: () -> Unit,
    onStartBackgroundDownload: (MediaStreamOption, String, String, String?) -> Unit,
    onOpenInBrowser: (String) -> Unit
) {
    var selectedId by remember(result) { mutableStateOf(result?.options?.firstOrNull()?.id) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { /* absorb inside taps */ }
                )
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                    RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                )
                .testTag("share_popup_sheet")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                // Drag handle
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(40.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.outline)
                )
                Spacer(Modifier.height(14.dp))

                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = result?.platform ?: Formatters.detectPlatform(sourceUrl),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = result?.title ?: "PulseDL Quick Download",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("share_popup_close")) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }

                Spacer(Modifier.height(14.dp))

                when {
                    isAnalyzing -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    errorMsg != null -> {
                        Surface(
                            color = PulseRose.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = PulseRose)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = errorMsg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        OutlinedButton(
                            onClick = { onOpenInBrowser(sourceUrl) },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Open in PulseDL Browser")
                        }
                    }

                    result != null && result.options.isEmpty() -> {
                        Text(
                            text = result.note ?: "Open in PulseDL Browser and play the video to save it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = { onOpenInBrowser(sourceUrl) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Open in PulseDL Browser")
                        }
                    }

                    result != null -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 230.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(vertical = 2.dp)
                        ) {
                            items(result.options, key = { it.id }) { opt ->
                                val selected = opt.id == selectedId
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                            else MaterialTheme.colorScheme.surfaceContainerHigh
                                        )
                                        .border(
                                            1.2.dp,
                                            if (selected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                                            RoundedCornerShape(14.dp)
                                        )
                                        .clickable { selectedId = opt.id }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (opt.isAudioOnly) PulseAmber.copy(alpha = 0.16f)
                                                else MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (opt.isAudioOnly) Icons.Rounded.Audiotrack else Icons.Rounded.Videocam,
                                            contentDescription = null,
                                            tint = if (opt.isAudioOnly) PulseAmber else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${opt.qualityLabel}  •  ${opt.format}",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        val sizeText = when {
                                            opt.sizeBytes > 0L -> Formatters.formatBytes(opt.sizeBytes)
                                            opt.bitrateBps > 0L -> "${opt.bitrateBps / 1000} kbps"
                                            else -> "Auto size"
                                        }
                                        Text(
                                            text = "$sizeText • ${opt.resolution}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (selected) {
                                        Icon(
                                            Icons.Rounded.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        val chosen = result.options.firstOrNull { it.id == selectedId } ?: result.options.first()
                        Button(
                            onClick = {
                                onStartBackgroundDownload(
                                    chosen,
                                    result.title,
                                    result.platform,
                                    result.thumbnailUrl
                                )
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("share_popup_download_button")
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Download in Background • ${chosen.qualityLabel}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Closes automatically — progress stays in notification bar",
                            style = MaterialTheme.typography.labelSmall,
                            color = PulseEmerald,
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        )
                    }
                }
            }
        }
    }
}
