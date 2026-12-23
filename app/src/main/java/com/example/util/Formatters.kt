package com.example.util

import com.example.data.model.MediaCategory
import com.example.data.model.SocialPortal
import java.net.URI
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

object Formatters {
    private val URL_REGEX = Regex("""https?://[^\s<>"'\)]+""", RegexOption.IGNORE_CASE)

    fun extractFirstUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val match = URL_REGEX.find(text.trim()) ?: return null
        return match.value.trimEnd('.', ',', ';', ')', ']')
    }

    fun isValidHttpUrl(url: String): Boolean {
        return try {
            val uri = URI(url.trim())
            val scheme = uri.scheme?.lowercase(Locale.ROOT)
            (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "—"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (ln(bytes.toDouble()) / ln(1024.0)).toInt().coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        return if (digitGroups == 0) {
            "${bytes} B"
        } else {
            String.format(Locale.US, "%.1f %s", value, units[digitGroups])
        }
    }

    fun formatSpeed(bytesPerSecond: Long): String {
        if (bytesPerSecond <= 0L) return "0 KB/s"
        return "${formatBytes(bytesPerSecond)}/s"
    }

    fun formatEta(seconds: Long): String {
        if (seconds < 0L) return "—"
        if (seconds < 60L) return "${seconds}s"
        val mins = seconds / 60L
        val secs = seconds % 60L
        if (mins < 60L) return String.format(Locale.US, "%02d:%02d", mins, secs)
        val hrs = mins / 60L
        val remMins = mins % 60L
        return String.format(Locale.US, "%dh %02dm", hrs, remMins)
    }

    fun formatDurationMs(ms: Long): String {
        if (ms <= 0L) return "00:00"
        val totalSeconds = ms / 1000L
        val mins = totalSeconds / 60L
        val secs = totalSeconds % 60L
        val hrs = mins / 60L
        return if (hrs > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins % 60L, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    fun detectPlatform(url: String): String {
        val host = runCatching { URI(url.trim()).host?.lowercase(Locale.ROOT) ?: "" }.getOrDefault("")
        return when {
            host.contains("youtube") || host.contains("youtu.be") -> "YouTube"
            host.contains("instagram") || host.contains("cdninstagram") -> "Instagram"
            host.contains("tiktok") || host.contains("musical.ly") || host.contains("byteoversea") -> "TikTok"
            host.contains("facebook") || host.contains("fb.watch") || host.contains("fbcdn") -> "Facebook"
            host.contains("twitter.com") || host.contains("x.com") || host.contains("twimg") -> "X / Twitter"
            host.contains("reddit") || host.contains("redd.it") -> "Reddit"
            host.contains("vimeo") -> "Vimeo"
            host.contains("dailymotion") || host.contains("dai.ly") -> "Dailymotion"
            host.contains("pinterest") || host.contains("pinimg") -> "Pinterest"
            host.contains("twitch") -> "Twitch"
            host.contains("pexels") -> "Pexels"
            host.contains("archive.org") -> "Archive"
            host.contains("wikimedia") -> "Wikimedia"
            url.contains(".m3u8", ignoreCase = true) -> "HLS Stream"
            else -> "Direct Web"
        }
    }

    fun sanitizeFileName(raw: String, extension: String): String {
        val cleaned = raw
            .replace(Regex("""[\\/:*?"<>|\r\n]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(64)
            .ifBlank { "pulsedl_${System.currentTimeMillis()}" }
        val ext = extension.trimStart('.').lowercase(Locale.ROOT).ifBlank { "mp4" }
        return if (cleaned.lowercase(Locale.ROOT).endsWith(".$ext")) {
            cleaned
        } else {
            "$cleaned.$ext"
        }
    }

    fun guessExtension(url: String, mimeType: String, isHls: Boolean): String {
        if (isHls) return "ts"
        val lowerMime = mimeType.lowercase(Locale.ROOT)
        when {
            lowerMime.contains("webm") -> return "webm"
            lowerMime.contains("quicktime") || lowerMime.contains("mov") -> return "mov"
            lowerMime.contains("matroska") || lowerMime.contains("mkv") -> return "mkv"
            lowerMime.contains("mpeg") && lowerMime.contains("audio") -> return "mp3"
            lowerMime.contains("mp4") && lowerMime.contains("audio") -> return "m4a"
            lowerMime.contains("ogg") -> return "ogg"
            lowerMime.contains("wav") -> return "wav"
            lowerMime.contains("mp4") -> return "mp4"
        }
        val path = runCatching { URI(url.trim()).path ?: "" }.getOrDefault("")
        val dotExt = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (dotExt in setOf("mp4", "webm", "mkv", "mov", "m4v", "mp3", "m4a", "aac", "wav", "ogg", "ts")) {
            return dotExt
        }
        return "mp4"
    }

    fun detectCategory(mimeType: String, fileName: String): MediaCategory {
        val m = mimeType.lowercase(Locale.ROOT)
        val f = fileName.lowercase(Locale.ROOT)
        return when {
            m.startsWith("audio/") || f.endsWith(".mp3") || f.endsWith(".m4a") || f.endsWith(".aac") || f.endsWith(".wav") || f.endsWith(".ogg") -> MediaCategory.AUDIO
            m.startsWith("video/") || m.contains("mpegurl") || f.endsWith(".mp4") || f.endsWith(".webm") || f.endsWith(".mkv") || f.endsWith(".mov") || f.endsWith(".ts") -> MediaCategory.VIDEO
            else -> MediaCategory.OTHER
        }
    }

    fun defaultPortals(): List<SocialPortal> = listOf(
        SocialPortal(
            id = "youtube",
            name = "YouTube",
            shortCode = "YT",
            url = "https://m.youtube.com",
            accentHex = 0xFFFF0033,
            tagline = "Watch & browse"
        ),
        SocialPortal(
            id = "instagram",
            name = "Instagram",
            shortCode = "IG",
            url = "https://www.instagram.com",
            accentHex = 0xFFE1306C,
            tagline = "Reels & stories"
        ),
        SocialPortal(
            id = "tiktok",
            name = "TikTok",
            shortCode = "TT",
            url = "https://www.tiktok.com",
            accentHex = 0xFF00F2EA,
            tagline = "Short video trends"
        ),
        SocialPortal(
            id = "facebook",
            name = "Facebook",
            shortCode = "FB",
            url = "https://m.facebook.com",
            accentHex = 0xFF1877F2,
            tagline = "Reels & watch"
        ),
        SocialPortal(
            id = "x",
            name = "X",
            shortCode = "X",
            url = "https://x.com",
            accentHex = 0xFF94A3B8,
            tagline = "Social video feed"
        ),
        SocialPortal(
            id = "reddit",
            name = "Reddit",
            shortCode = "RD",
            url = "https://www.reddit.com/r/videos/",
            accentHex = 0xFFFF4500,
            tagline = "Community clips"
        ),
        SocialPortal(
            id = "dailymotion",
            name = "Dailymotion",
            shortCode = "DM",
            url = "https://www.dailymotion.com",
            accentHex = 0xFF0066DC,
            tagline = "Trending videos"
        ),
        SocialPortal(
            id = "pinterest",
            name = "Pinterest",
            shortCode = "PT",
            url = "https://www.pinterest.com",
            accentHex = 0xFFE60023,
            tagline = "Idea pins & clips"
        )
    )
}
