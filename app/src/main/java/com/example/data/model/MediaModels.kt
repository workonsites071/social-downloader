package com.example.data.model

enum class DownloadStatus {
    QUEUED,
    ANALYZING,
    DOWNLOADING,
    MERGING,
    PAUSED,
    COMPLETED,
    FAILED
}

enum class MediaCategory {
    VIDEO,
    AUDIO,
    OTHER
}

data class MediaStreamOption(
    val id: String,
    val url: String,
    val qualityLabel: String,
    val resolution: String,
    val format: String,
    val mimeType: String,
    val sizeBytes: Long = -1L,
    val bitrateBps: Long = -1L,
    val isHls: Boolean = false,
    val isAudioOnly: Boolean = false,
    val supportsRange: Boolean = false,
    val referer: String? = null
)

data class AnalyzedMediaResult(
    val sourceUrl: String,
    val title: String,
    val platform: String,
    val thumbnailUrl: String? = null,
    val options: List<MediaStreamOption> = emptyList(),
    val note: String? = null
)

data class SniffedMediaItem(
    val url: String,
    val title: String,
    val mimeType: String,
    val format: String,
    val qualityHint: String,
    val sizeBytes: Long = -1L,
    val isHls: Boolean = false,
    val isAudioOnly: Boolean = false,
    val referer: String? = null,
    val detectedAt: Long = System.currentTimeMillis()
)

data class EngineSettings(
    val threadsPerDownload: Int = 8,
    val maxConcurrentDownloads: Int = 2,
    val wifiOnly: Boolean = false,
    val autoDetectClipboard: Boolean = true,
    val instantDownloadStart: Boolean = false,
    val notifyOnComplete: Boolean = true,
    val speedLimitMbps: Int = 0, // 0 = Unlimited
    val preferredQuality: String = "Best",
    val customDownloadUri: String = "",
    val customDownloadLabel: String = "Default (Movies/PulseDL)",
    val darkMode: Boolean = true
)

data class SocialPortal(
    val id: String,
    val name: String,
    val shortCode: String,
    val url: String,
    val accentHex: Long,
    val tagline: String
)
