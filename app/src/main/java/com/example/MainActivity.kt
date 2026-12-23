package com.example

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.DownloadStatus
import com.example.ui.AnalyzerUiState
import com.example.ui.MainViewModel
import com.example.ui.PulseTab
import com.example.ui.components.ResolutionPickerSheet
import com.example.ui.screens.BrowserSnifferScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MediaPlayerOverlay
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.PulseDLTheme

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_OPEN_BROWSER_URL = "extra_open_browser_url"
    }

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleShareIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            PulseDLTheme(darkTheme = settings.darkMode) {
                PulseDLRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            val cm = getSystemService(ClipboardManager::class.java)
            val clipText = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
            viewModel.checkClipboardUrl(clipText)
        }
    }

    private fun handleShareIntent(intent: Intent?) {
        val browserUrl = intent?.getStringExtra(EXTRA_OPEN_BROWSER_URL)
        if (!browserUrl.isNullOrBlank()) {
            viewModel.openInSnifferBrowser(browserUrl)
            intent.removeExtra(EXTRA_OPEN_BROWSER_URL)
            return
        }
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            viewModel.handleIncomingShare(sharedText)
            intent.action = Intent.ACTION_MAIN
        }
    }
}

private data class NavDestination(
    val tab: PulseTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val navItems = listOf(
    NavDestination(PulseTab.HOME, R.string.nav_home, Icons.Rounded.Home, Icons.Outlined.Home, "nav_home"),
    NavDestination(PulseTab.DOWNLOADS, R.string.nav_downloads, Icons.Rounded.Download, Icons.Outlined.Download, "nav_downloads"),
    NavDestination(PulseTab.SETTINGS, R.string.nav_settings, Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings")
)

@Composable
private fun PulseDLRoot(viewModel: MainViewModel) {
    val context = LocalContext.current
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val urlInput by viewModel.urlInput.collectAsStateWithLifecycle()
    val analyzerState by viewModel.analyzerState.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val totalSpeed by viewModel.totalSpeedBps.collectAsStateWithLifecycle()
    val speedHistory by viewModel.speedHistory.collectAsStateWithLifecycle()
    val clipboardSuggestion by viewModel.clipboardSuggestion.collectAsStateWithLifecycle()
    val browserTargetUrl by viewModel.browserTargetUrl.collectAsStateWithLifecycle()
    val isBrowserOpen by viewModel.isBrowserOpen.collectAsStateWithLifecycle()
    val sniffedItems by viewModel.sniffedItems.collectAsStateWithLifecycle()
    val playingItem by viewModel.playingItem.collectAsStateWithLifecycle()
    val toastMsg by viewModel.toastMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Gracefully continue downloads regardless */ }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, flags)
            }
            val label = runCatching {
                DocumentsContract.getTreeDocumentId(uri)
                    .substringAfter(':', uri.lastPathSegment ?: "Custom Folder")
                    .ifBlank { "Custom Folder" }
            }.getOrDefault("Custom Folder")
            viewModel.updateCustomDownloadFolder(uri.toString(), label)
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(toastMsg) {
        val msg = toastMsg ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearToast()
    }

    val activeDownloadCount = downloads.count {
        it.statusEnum == DownloadStatus.DOWNLOADING ||
            it.statusEnum == DownloadStatus.ANALYZING ||
            it.statusEnum == DownloadStatus.QUEUED ||
            it.statusEnum == DownloadStatus.MERGING
    }
    val completedCount = downloads.count { it.statusEnum == DownloadStatus.COMPLETED }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail && !isBrowserOpen) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        navItems.forEach { dest ->
                            val selected = selectedTab == dest.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    val iconVec = if (selected) dest.selectedIcon else dest.unselectedIcon
                                    if (dest.tab == PulseTab.DOWNLOADS && activeDownloadCount > 0) {
                                        BadgedBox(badge = { Badge { Text(activeDownloadCount.toString()) } }) {
                                            Icon(iconVec, contentDescription = stringResource(dest.labelRes))
                                        }
                                    } else {
                                        Icon(iconVec, contentDescription = stringResource(dest.labelRes))
                                    }
                                },
                                label = { Text(stringResource(dest.labelRes), maxLines = 1) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && !isBrowserOpen) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        navItems.forEach { dest ->
                            val selected = selectedTab == dest.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    val iconVec = if (selected) dest.selectedIcon else dest.unselectedIcon
                                    if (dest.tab == PulseTab.DOWNLOADS && activeDownloadCount > 0) {
                                        BadgedBox(badge = { Badge { Text(activeDownloadCount.toString()) } }) {
                                            Icon(iconVec, contentDescription = stringResource(dest.labelRes))
                                        }
                                    } else {
                                        Icon(iconVec, contentDescription = stringResource(dest.labelRes))
                                    }
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Crossfade(targetState = selectedTab, label = "tab_crossfade", modifier = Modifier.weight(1f)) { tab ->
                    when (tab) {
                        PulseTab.HOME -> HomeScreen(
                            urlInput = urlInput,
                            analyzerState = analyzerState,
                            downloads = downloads,
                            totalSpeedBps = totalSpeed,
                            clipboardSuggestion = clipboardSuggestion,
                            onUrlChange = viewModel::updateUrlInput,
                            onFetch = viewModel::analyzeUrl,
                            onOpenPortal = viewModel::openInSnifferBrowser,
                            onAcceptClipboard = viewModel::acceptClipboardSuggestion,
                            onDismissClipboard = viewModel::dismissClipboardSuggestion,
                            onOpenSettings = { viewModel.selectTab(PulseTab.SETTINGS) },
                            onOpenDownloads = { viewModel.selectTab(PulseTab.DOWNLOADS) }
                        )

                        PulseTab.DOWNLOADS -> DownloadsScreen(
                            downloads = downloads,
                            totalSpeedBps = totalSpeed,
                            speedHistory = speedHistory,
                            onPause = viewModel::pauseDownload,
                            onResume = viewModel::resumeDownload,
                            onRetry = viewModel::retryDownload,
                            onDelete = viewModel::deleteDownload,
                            onPauseAll = viewModel::pauseAll,
                            onResumeAll = viewModel::resumeAll,
                            onPlay = viewModel::openPlayer,
                            onShare = viewModel::shareCompleted
                        )

                        PulseTab.SETTINGS -> SettingsScreen(
                            settings = settings,
                            totalCompleted = completedCount,
                            onPickFolder = { folderPickerLauncher.launch(null) },
                            onResetFolder = viewModel::resetDownloadFolder,
                            onConcurrentChange = viewModel::updateMaxConcurrent,
                            onSpeedLimitChange = viewModel::updateSpeedLimit,
                            onPreferredQualityChange = viewModel::updatePreferredQuality,
                            onInstantStartChange = viewModel::updateInstantDownloadStart,
                            onWifiOnlyChange = viewModel::updateWifiOnly,
                            onAutoClipboardChange = viewModel::updateAutoClipboard,
                            onNotifyCompleteChange = viewModel::updateNotifyOnComplete,
                            onDarkModeChange = viewModel::updateDarkMode,
                            onClearCompleted = viewModel::clearCompleted,
                            onClearFailed = viewModel::clearFailed
                        )
                    }
                }
            }
        }
    }

    // Fullscreen Built-in Browser Overlay (launched directly from Home portals)
    if (isBrowserOpen) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            BrowserSnifferScreen(
                pendingUrl = browserTargetUrl,
                sniffedItems = sniffedItems,
                onConsumePendingUrl = viewModel::consumeBrowserTargetUrl,
                onMediaSniffed = viewModel::reportSniffedMedia,
                onClearSniffed = viewModel::clearSniffedItems,
                onOpenPicker = viewModel::openSniffedPicker,
                onClose = viewModel::closeBrowserOverlay
            )
        }
    }

    // Multi-Resolution Picker Modal
    val readyState = analyzerState as? AnalyzerUiState.Ready
    if (readyState != null) {
        ResolutionPickerSheet(
            result = readyState.result,
            onDismiss = viewModel::dismissAnalyzer,
            onStartDownload = viewModel::startDownload,
            onOpenInSniffer = viewModel::openInSnifferBrowser
        )
    }

    // Fullscreen Built-in Media Player Overlay
    playingItem?.let { item ->
        MediaPlayerOverlay(
            item = item,
            onClose = viewModel::closePlayer,
            onShare = { viewModel.shareCompleted(item) }
        )
    }
}
