package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.PulseDLApp
import com.example.data.download.DownloadService
import com.example.data.local.DownloadEntity
import com.example.data.model.AnalyzedMediaResult
import com.example.data.model.DownloadStatus
import com.example.data.model.EngineSettings
import com.example.data.model.MediaStreamOption
import com.example.data.model.SniffedMediaItem
import com.example.data.network.MediaAnalyzer
import com.example.util.Formatters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

enum class PulseTab {
    HOME,
    DOWNLOADS,
    SETTINGS
}

sealed interface AnalyzerUiState {
    data object Idle : AnalyzerUiState
    data class Loading(val url: String) : AnalyzerUiState
    data class Ready(val result: AnalyzedMediaResult) : AnalyzerUiState
    data class Error(val message: String) : AnalyzerUiState
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PulseDLApp
    private val repo = app.downloadRepository
    private val settingsRepo = app.settingsRepository
    private val engine = app.downloadEngine

    val downloads: StateFlow<List<DownloadEntity>> = repo.allDownloads
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<EngineSettings> = settingsRepo.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), EngineSettings())

    val totalSpeedBps: StateFlow<Long> = engine.totalSpeedBps
    val speedHistory: StateFlow<List<Float>> = engine.speedHistory
    val activeEngineCount: StateFlow<Int> = engine.activeCount

    private val _selectedTab = MutableStateFlow(PulseTab.HOME)
    val selectedTab: StateFlow<PulseTab> = _selectedTab.asStateFlow()

    private val _urlInput = MutableStateFlow("")
    val urlInput: StateFlow<String> = _urlInput.asStateFlow()

    private val _analyzerState = MutableStateFlow<AnalyzerUiState>(AnalyzerUiState.Idle)
    val analyzerState: StateFlow<AnalyzerUiState> = _analyzerState.asStateFlow()

    private val _browserTargetUrl = MutableStateFlow<String?>(null)
    val browserTargetUrl: StateFlow<String?> = _browserTargetUrl.asStateFlow()

    private val _isBrowserOpen = MutableStateFlow(false)
    val isBrowserOpen: StateFlow<Boolean> = _isBrowserOpen.asStateFlow()

    private val _sniffedItems = MutableStateFlow<List<SniffedMediaItem>>(emptyList())
    val sniffedItems: StateFlow<List<SniffedMediaItem>> = _sniffedItems.asStateFlow()

    private val _clipboardSuggestion = MutableStateFlow<String?>(null)
    val clipboardSuggestion: StateFlow<String?> = _clipboardSuggestion.asStateFlow()

    private val _playingItem = MutableStateFlow<DownloadEntity?>(null)
    val playingItem: StateFlow<DownloadEntity?> = _playingItem.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private var lastClipboardSeen: String? = null

    fun selectTab(tab: PulseTab) {
        _selectedTab.value = tab
    }

    fun updateUrlInput(value: String) {
        _urlInput.value = value
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    fun setShowSettings(show: Boolean) {
        if (show) _selectedTab.value = PulseTab.SETTINGS
    }

    fun openPlayer(entity: DownloadEntity) {
        _playingItem.value = entity
    }

    fun closePlayer() {
        _playingItem.value = null
    }

    fun checkClipboardUrl(rawClip: String?) {
        if (!settings.value.autoDetectClipboard) return
        val extracted = Formatters.extractFirstUrl(rawClip) ?: return
        if (!Formatters.isValidHttpUrl(extracted)) return
        if (extracted == lastClipboardSeen) return
        lastClipboardSeen = extracted
        if (extracted != _urlInput.value.trim()) {
            _clipboardSuggestion.value = extracted
        }
    }

    fun dismissClipboardSuggestion() {
        _clipboardSuggestion.value = null
    }

    fun acceptClipboardSuggestion() {
        val url = _clipboardSuggestion.value ?: return
        _clipboardSuggestion.value = null
        _urlInput.value = url
        analyzeUrl(url)
    }

    fun handleIncomingShare(text: String?) {
        val url = Formatters.extractFirstUrl(text) ?: return
        if (!Formatters.isValidHttpUrl(url)) return
        _urlInput.value = url
        _selectedTab.value = PulseTab.HOME
        analyzeUrl(url)
    }

    fun analyzeUrl(raw: String = _urlInput.value) {
        val extracted = Formatters.extractFirstUrl(raw) ?: raw.trim()
        if (!Formatters.isValidHttpUrl(extracted)) {
            _analyzerState.value = AnalyzerUiState.Error("Enter a valid https:// or http:// video link")
            return
        }
        _urlInput.value = extracted
        _analyzerState.value = AnalyzerUiState.Loading(extracted)

        viewModelScope.launch {
            runCatching { MediaAnalyzer.analyze(extracted) }
                .onSuccess { result ->
                    val currentSettings = settings.value
                    if (currentSettings.instantDownloadStart && result.options.isNotEmpty()) {
                        val preferred = pickPreferredOption(result.options, currentSettings.preferredQuality)
                        startDownload(
                            option = preferred,
                            title = result.title,
                            platform = result.platform,
                            thumbnailUrl = result.thumbnailUrl
                        )
                    } else {
                        _analyzerState.value = AnalyzerUiState.Ready(result)
                    }
                }
                .onFailure { err ->
                    _analyzerState.value = AnalyzerUiState.Error(
                        err.message?.take(120) ?: "Could not inspect link"
                    )
                }
        }
    }

    private fun pickPreferredOption(
        options: List<MediaStreamOption>,
        preferredQuality: String
    ): MediaStreamOption {
        val pref = preferredQuality.lowercase()
        return when {
            pref == "audio" -> options.firstOrNull { it.isAudioOnly } ?: options.first()
            pref == "best" -> options.firstOrNull { !it.isAudioOnly } ?: options.first()
            else -> options.firstOrNull {
                !it.isAudioOnly && (it.qualityLabel.lowercase().contains(pref) || it.resolution.lowercase().contains(pref))
            } ?: options.firstOrNull { !it.isAudioOnly } ?: options.first()
        }
    }

    fun dismissAnalyzer() {
        _analyzerState.value = AnalyzerUiState.Idle
    }

    fun openInSnifferBrowser(url: String) {
        _analyzerState.value = AnalyzerUiState.Idle
        _sniffedItems.value = emptyList()
        _browserTargetUrl.value = url
        _isBrowserOpen.value = true
    }

    fun closeBrowserOverlay() {
        _isBrowserOpen.value = false
        _browserTargetUrl.value = null
        _sniffedItems.value = emptyList()
    }

    fun consumeBrowserTargetUrl() {
        _browserTargetUrl.value = null
    }

    fun clearSniffedItems() {
        _sniffedItems.value = emptyList()
    }

    fun reportSniffedMedia(item: SniffedMediaItem) {
        val current = _sniffedItems.value
        if (current.any { it.url == item.url }) return
        _sniffedItems.value = listOf(item) + current.take(29)
    }

    fun openSniffedPicker(pageTitle: String, pageUrl: String) {
        val items = _sniffedItems.value
        if (items.isEmpty()) {
            _toastMessage.value = "Play a video on the page to capture streams"
            return
        }
        val options = items.map { sniffed ->
            MediaStreamOption(
                id = UUID.randomUUID().toString(),
                url = sniffed.url,
                qualityLabel = sniffed.qualityHint,
                resolution = if (sniffed.isAudioOnly) "Audio" else if (sniffed.isHls) "HLS" else "Stream",
                format = sniffed.format.uppercase(),
                mimeType = sniffed.mimeType,
                sizeBytes = sniffed.sizeBytes,
                isHls = sniffed.isHls,
                isAudioOnly = sniffed.isAudioOnly,
                supportsRange = true,
                referer = sniffed.referer ?: pageUrl
            )
        }
        val result = AnalyzedMediaResult(
            sourceUrl = pageUrl,
            title = pageTitle.ifBlank { "Captured Web Video" },
            platform = Formatters.detectPlatform(pageUrl),
            options = options,
            note = "Captured ${options.size} live media stream${if (options.size == 1) "" else "s"} from browser"
        )
        _analyzerState.value = AnalyzerUiState.Ready(result)
    }

    fun startDownload(
        option: MediaStreamOption,
        title: String,
        platform: String,
        thumbnailUrl: String?
    ) {
        _analyzerState.value = AnalyzerUiState.Idle
        _isBrowserOpen.value = false
        viewModelScope.launch {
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
                threads = 0, // Automatically tuned by engine
                supportsRange = option.supportsRange,
                referer = option.referer,
                isHls = option.isHls,
                thumbnailUrl = thumbnailUrl
            )
            val taskId = repo.insert(entity)
            DownloadService.startTask(app, taskId)
            _selectedTab.value = PulseTab.DOWNLOADS
            _toastMessage.value = "Started ${option.qualityLabel} download"
        }
    }

    fun pauseDownload(id: Long) {
        DownloadService.pauseTask(app, id)
    }

    fun resumeDownload(id: Long) {
        DownloadService.startTask(app, id)
    }

    fun retryDownload(id: Long) {
        viewModelScope.launch {
            repo.updateStatus(id, DownloadStatus.QUEUED, null)
            DownloadService.startTask(app, id)
        }
    }

    fun pauseAll() {
        DownloadService.pauseAll(app)
    }

    fun resumeAll() {
        viewModelScope.launch {
            val list = downloads.value.filter {
                it.statusEnum == DownloadStatus.PAUSED || it.statusEnum == DownloadStatus.FAILED
            }
            if (list.isEmpty()) return@launch
            list.forEach {
                repo.updateStatus(it.id, DownloadStatus.QUEUED, null)
                DownloadService.startTask(app, it.id)
            }
        }
    }

    fun deleteDownload(id: Long) {
        engine.cancelAndCleanup(id)
    }

    fun shareCompleted(entity: DownloadEntity) {
        val uriStr = entity.outputUri ?: return
        runCatching {
            val uri = Uri.parse(uriStr)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = entity.mimeType.ifBlank { "video/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, "Share ${entity.title}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(chooser)
        }.onFailure {
            _toastMessage.value = "Unable to share this file"
        }
    }

    // Settings updates
    fun updateThreads(count: Int) = viewModelScope.launch { settingsRepo.updateThreads(count) }
    fun updateMaxConcurrent(count: Int) = viewModelScope.launch { settingsRepo.updateMaxConcurrent(count) }
    fun updateSpeedLimit(mbps: Int) = viewModelScope.launch { settingsRepo.updateSpeedLimitMbps(mbps) }
    fun updateWifiOnly(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateWifiOnly(enabled) }
    fun updateAutoClipboard(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateAutoClipboard(enabled) }
    fun updateInstantDownloadStart(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateInstantDownloadStart(enabled) }
    fun updateNotifyOnComplete(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateNotifyOnComplete(enabled) }
    fun updatePreferredQuality(q: String) = viewModelScope.launch { settingsRepo.updatePreferredQuality(q) }
    fun updateDarkMode(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateDarkMode(enabled) }
    fun updateCustomDownloadFolder(uri: String, label: String) = viewModelScope.launch {
        settingsRepo.updateCustomDownloadFolder(uri, label)
        _toastMessage.value = "Save path updated: $label"
    }
    fun resetDownloadFolder() = viewModelScope.launch {
        settingsRepo.resetDownloadFolder()
        _toastMessage.value = "Reset to default Movies/PulseDL path"
    }
    fun clearCompleted() = viewModelScope.launch {
        repo.clearCompleted()
        _toastMessage.value = "Cleared completed history"
    }
    fun clearFailed() = viewModelScope.launch {
        repo.clearFailed()
        _toastMessage.value = "Cleared failed items"
    }
}
