package com.example.data.network

import android.net.Uri
import com.example.data.model.AnalyzedMediaResult
import com.example.data.model.MediaStreamOption
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.URL
import java.util.Locale
import java.util.UUID

object MediaAnalyzer {

    private val OG_VIDEO_REGEX = Regex(
        """<meta[^>]+(?:property|name)=["'](?:og:video(?::secure_url|:url)?|twitter:player:stream)["'][^>]+content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val OG_VIDEO_ALT_REGEX = Regex(
        """<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["'](?:og:video(?::secure_url|:url)?|twitter:player:stream)["']""",
        RegexOption.IGNORE_CASE
    )
    private val OG_TITLE_REGEX = Regex(
        """<meta[^>]+(?:property|name)=["'](?:og:title|twitter:title)["'][^>]+content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val HTML_TITLE_REGEX = Regex("""<title[^>]*>([^<]+)</title>""", RegexOption.IGNORE_CASE)
    private val OG_IMAGE_REGEX = Regex(
        """<meta[^>]+(?:property|name)=["'](?:og:image|twitter:image)["'][^>]+content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val SOURCE_TAG_REGEX = Regex("""<(?:video|source)[^>]+>""", RegexOption.IGNORE_CASE)
    private val ATTR_SRC_REGEX = Regex("""src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_TYPE_REGEX = Regex("""type=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_LABEL_REGEX = Regex("""(?:label|title)=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_SIZE_REGEX = Regex("""size=["']?(\d{3,4})["']?""", RegexOption.IGNORE_CASE)
    private val JSON_CONTENT_URL_REGEX = Regex(
        """"contentUrl"\s*:\s*"(https?:[^"]+?\.(?:mp4|webm|m3u8|mov|mp3|m4a)[^"]*)"""",
        RegexOption.IGNORE_CASE
    )
    private val DIRECT_MEDIA_IN_TEXT_REGEX = Regex(
        """https?:\\/\\/[^\s"'<>\\]+?\.(?:mp4|webm|m3u8|mov|mp3|m4a)(?:\?[^\s"'<>\\]*)?|https?://[^\s"'<>]+?\.(?:mp4|webm|m3u8|mov|mp3|m4a)(?:\?[^\s"'<>]*)?""",
        RegexOption.IGNORE_CASE
    )

    suspend fun analyze(rawUrl: String): AnalyzedMediaResult = withContext(Dispatchers.IO) {
        val url = Formatters.extractFirstUrl(rawUrl) ?: rawUrl.trim()
        require(Formatters.isValidHttpUrl(url)) { "Please enter a valid http/https URL" }

        val platform = Formatters.detectPlatform(url)
        if (platform == "YouTube") {
            return@withContext AnalyzedMediaResult(
                sourceUrl = url,
                title = "YouTube Video",
                platform = platform,
                options = emptyList(),
                note = "YouTube encrypts video streams and restricts direct downloading under its Terms of Service and Google Play policy. Use YouTube's offline button, or open open-media platforms like Pexels, Archive, Wikimedia, or direct MP4/HLS links in PulseDL."
            )
        }

        // Probe headers first
        val headInfo = probeHeader(url)
        val contentType = headInfo.contentType.lowercase(Locale.ROOT)
        val isDirectHls = url.contains(".m3u8", ignoreCase = true) ||
            contentType.contains("mpegurl") ||
            contentType.contains("x-mpegurl")
        val isDirectMedia = contentType.startsWith("video/") ||
            contentType.startsWith("audio/") ||
            url.substringBefore('?').lowercase(Locale.ROOT).let { path ->
                path.endsWith(".mp4") || path.endsWith(".webm") || path.endsWith(".mkv") ||
                    path.endsWith(".mov") || path.endsWith(".mp3") || path.endsWith(".m4a") ||
                    path.endsWith(".wav") || path.endsWith(".ogg")
            }

        if (isDirectHls) {
            return@withContext parseHlsPlaylist(url, platform, referer = null)
        }

        if (isDirectMedia) {
            val isAudio = contentType.startsWith("audio/") ||
                url.substringBefore('?').lowercase(Locale.ROOT).let {
                    it.endsWith(".mp3") || it.endsWith(".m4a") || it.endsWith(".wav") || it.endsWith(".ogg")
                }
            val ext = Formatters.guessExtension(url, contentType, false).uppercase(Locale.ROOT)
            val guessedTitle = guessTitleFromUrl(url)
            val option = MediaStreamOption(
                id = UUID.randomUUID().toString(),
                url = url,
                qualityLabel = if (isAudio) "Audio HQ" else "Original",
                resolution = if (isAudio) ext else "Source",
                format = ext,
                mimeType = contentType.substringBefore(';').ifBlank { if (isAudio) "audio/mpeg" else "video/mp4" },
                sizeBytes = headInfo.contentLength,
                isHls = false,
                isAudioOnly = isAudio,
                supportsRange = headInfo.supportsRange
            )
            return@withContext AnalyzedMediaResult(
                sourceUrl = url,
                title = guessedTitle,
                platform = platform,
                options = listOf(option),
                note = if (headInfo.supportsRange) "Multi-thread Range acceleration supported" else "Single-stream direct download"
            )
        }

        // Otherwise fetch HTML and extract video/audio tags, OpenGraph, JSON-LD, and embedded media links
        val html = fetchHtml(url)
        val title = OG_TITLE_REGEX.find(html)?.groupValues?.get(1)?.decodeHtmlEntities()
            ?: HTML_TITLE_REGEX.find(html)?.groupValues?.get(1)?.decodeHtmlEntities()
            ?: guessTitleFromUrl(url)
        val thumbnail = OG_IMAGE_REGEX.find(html)?.groupValues?.get(1)?.decodeHtmlEntities()
            ?.let { resolveUrl(url, it) }

        val candidates = linkedMapOf<String, RawCandidate>()

        fun addCandidate(raw: String, labelHint: String = "", mimeHint: String = "") {
            val cleaned = raw
                .replace("\\/", "/")
                .replace("\\u0026", "&")
                .replace("&amp;", "&")
                .trim()
            if (cleaned.isBlank() || cleaned.startsWith("blob:") || cleaned.startsWith("data:")) return
            val resolved = resolveUrl(url, cleaned) ?: return
            if (!Formatters.isValidHttpUrl(resolved)) return
            if (!candidates.containsKey(resolved)) {
                candidates[resolved] = RawCandidate(resolved, labelHint, mimeHint)
            }
        }

        // 1. HTML <video> / <source> tags
        SOURCE_TAG_REGEX.findAll(html).forEach { match ->
            val tag = match.value
            val src = ATTR_SRC_REGEX.find(tag)?.groupValues?.get(1) ?: return@forEach
            val type = ATTR_TYPE_REGEX.find(tag)?.groupValues?.get(1) ?: ""
            val label = ATTR_LABEL_REGEX.find(tag)?.groupValues?.get(1)
                ?: ATTR_SIZE_REGEX.find(tag)?.groupValues?.get(1)?.let { "${it}p" }
                ?: ""
            addCandidate(src, label, type)
        }

        // 2. OpenGraph / Twitter meta video tags
        OG_VIDEO_REGEX.findAll(html).forEach { addCandidate(it.groupValues[1], "OG HD") }
        OG_VIDEO_ALT_REGEX.findAll(html).forEach { addCandidate(it.groupValues[1], "OG HD") }

        // 3. JSON-LD contentUrl
        JSON_CONTENT_URL_REGEX.findAll(html).forEach { addCandidate(it.groupValues[1], "HD") }

        // 4. Direct media URLs embedded in scripts/markup
        DIRECT_MEDIA_IN_TEXT_REGEX.findAll(html).take(12).forEach {
            addCandidate(it.value)
        }

        if (candidates.isEmpty()) {
            return@withContext AnalyzedMediaResult(
                sourceUrl = url,
                title = title,
                platform = platform,
                thumbnailUrl = thumbnail,
                options = emptyList(),
                note = "This page loads video dynamically via JavaScript. Open it in the Browser Sniffer tab and press play to capture every resolution."
            )
        }

        val resolvedOptions = coroutineScope {
            candidates.values.take(10).map { cand ->
                async(Dispatchers.IO) {
                    val lower = cand.url.lowercase(Locale.ROOT)
                    if (lower.contains(".m3u8")) {
                        val hlsResult = runCatching { parseHlsPlaylist(cand.url, platform, referer = url) }.getOrNull()
                        hlsResult?.options ?: emptyList()
                    } else {
                        val p = probeHeader(cand.url, referer = url)
                        val mime = p.contentType.ifBlank { cand.mimeHint }
                            .substringBefore(';').trim()
                            .ifBlank { if (lower.contains(".mp3") || lower.contains(".m4a")) "audio/mpeg" else "video/mp4" }
                        val isAudio = mime.startsWith("audio/") || lower.substringBefore('?').endsWith(".mp3") || lower.substringBefore('?').endsWith(".m4a")
                        val ext = Formatters.guessExtension(cand.url, mime, false).uppercase(Locale.ROOT)
                        val quality = inferQualityLabel(cand.url, cand.labelHint, isAudio)
                        listOf(
                            MediaStreamOption(
                                id = UUID.randomUUID().toString(),
                                url = cand.url,
                                qualityLabel = quality.first,
                                resolution = quality.second,
                                format = ext,
                                mimeType = mime,
                                sizeBytes = p.contentLength,
                                isHls = false,
                                isAudioOnly = isAudio,
                                supportsRange = p.supportsRange,
                                referer = url
                            )
                        )
                    }
                }
            }.awaitAll().flatten()
        }

        val sortedOptions = resolvedOptions
            .distinctBy { it.url }
            .sortedWith(
                compareBy<MediaStreamOption> { it.isAudioOnly }
                    .thenByDescending { resolutionRank(it.qualityLabel + " " + it.resolution) }
                    .thenByDescending { it.sizeBytes }
            )

        AnalyzedMediaResult(
            sourceUrl = url,
            title = title,
            platform = platform,
            thumbnailUrl = thumbnail,
            options = sortedOptions,
            note = if (sortedOptions.isNotEmpty()) {
                "Found ${sortedOptions.size} downloadable stream${if (sortedOptions.size == 1) "" else "s"}"
            } else {
                "Open in Browser Sniffer to capture dynamic streams."
            }
        )
    }

    private fun parseHlsPlaylist(url: String, platform: String, referer: String?): AnalyzedMediaResult {
        val text = NetworkClient.client.newCall(
            NetworkClient.requestBuilder(url, referer).build()
        ).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HLS HTTP ${resp.code}")
            resp.body?.string() ?: ""
        }

        val title = guessTitleFromUrl(url)
        val lines = text.lines()
        val options = mutableListOf<MediaStreamOption>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.startsWith("#EXT-X-STREAM-INF:")) {
                val bandwidth = Regex("""BANDWIDTH=(\d+)""").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: -1L
                val resolution = Regex("""RESOLUTION=(\d+x\d+)""").find(line)?.groupValues?.get(1) ?: ""
                val height = resolution.substringAfter('x', "").toIntOrNull()
                val label = when {
                    height != null && height >= 2160 -> "4K Ultra HD"
                    height != null && height >= 1440 -> "1440p 2K"
                    height != null && height >= 1080 -> "1080p Full HD"
                    height != null && height >= 720 -> "720p HD"
                    height != null && height >= 480 -> "480p SD"
                    height != null && height >= 360 -> "360p Fast"
                    height != null -> "${height}p"
                    bandwidth > 0L -> "${bandwidth / 1000} kbps"
                    else -> "HLS Stream"
                }
                val nextLine = lines.drop(i + 1).firstOrNull { it.trim().isNotEmpty() && !it.trim().startsWith("#") }?.trim()
                if (!nextLine.isNullOrBlank()) {
                    val resolved = resolveUrl(url, nextLine) ?: nextLine
                    options.add(
                        MediaStreamOption(
                            id = UUID.randomUUID().toString(),
                            url = resolved,
                            qualityLabel = label,
                            resolution = resolution.ifBlank { "Adaptive" },
                            format = "HLS/TS",
                            mimeType = "video/mp2t",
                            bitrateBps = bandwidth,
                            isHls = true,
                            supportsRange = true,
                            referer = referer
                        )
                    )
                }
            }
            i++
        }

        if (options.isEmpty()) {
            options.add(
                MediaStreamOption(
                    id = UUID.randomUUID().toString(),
                    url = url,
                    qualityLabel = "Auto HLS",
                    resolution = "Source",
                    format = "HLS/TS",
                    mimeType = "video/mp2t",
                    isHls = true,
                    supportsRange = true,
                    referer = referer
                )
            )
        }

        return AnalyzedMediaResult(
            sourceUrl = url,
            title = title,
            platform = platform,
            options = options.sortedByDescending { resolutionRank(it.qualityLabel + " " + it.resolution) }.distinctBy { it.url },
            note = "Adaptive HLS playlist with parallel segment turbo download"
        )
    }

    private fun fetchHtml(url: String): String {
        return NetworkClient.client.newCall(
            NetworkClient.requestBuilder(url)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .build()
        ).execute().use { resp ->
            val body = resp.body?.string() ?: ""
            body.take(512 * 1024)
        }
    }

    private fun probeHeader(url: String, referer: String? = null): HeaderProbe {
        return try {
            NetworkClient.client.newCall(
                NetworkClient.requestBuilder(url, referer).head().build()
            ).execute().use { resp ->
                if (resp.isSuccessful) {
                    val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                    val ct = resp.header("Content-Type") ?: ""
                    val ar = resp.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
                    return HeaderProbe(ct, len, ar)
                }
            }
            NetworkClient.client.newCall(
                NetworkClient.requestBuilder(url, referer)
                    .header("Range", "bytes=0-0")
                    .get()
                    .build()
            ).execute().use { resp ->
                val ct = resp.header("Content-Type") ?: ""
                val cr = resp.header("Content-Range")
                val total = cr?.substringAfter('/', "")?.toLongOrNull()
                    ?: resp.header("Content-Length")?.toLongOrNull() ?: -1L
                HeaderProbe(ct, total, resp.code == 206 || cr != null)
            }
        } catch (_: Exception) {
            HeaderProbe("", -1L, false)
        }
    }

    private fun resolveUrl(baseUrl: String, target: String): String? {
        return try {
            if (target.startsWith("http://", ignoreCase = true) || target.startsWith("https://", ignoreCase = true)) {
                target
            } else {
                URL(URL(baseUrl), target).toString()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun guessTitleFromUrl(url: String): String {
        val seg = runCatching { Uri.parse(url).lastPathSegment ?: "" }.getOrDefault("")
        val base = seg.substringBeforeLast('.', seg)
            .replace(Regex("""[_-]+"""), " ")
            .trim()
        return base.take(56).ifBlank { "Captured Media" }
    }

    private fun inferQualityLabel(url: String, hint: String, isAudio: Boolean): Pair<String, String> {
        if (isAudio) return "Audio HQ" to "Audio"
        val text = "$hint $url".lowercase(Locale.ROOT)
        return when {
            text.contains("2160") || text.contains("4k") || text.contains("uhd") -> "4K Ultra HD" to "2160p"
            text.contains("1440") || text.contains("2k") -> "1440p 2K" to "1440p"
            text.contains("1080") || text.contains("fhd") -> "1080p Full HD" to "1080p"
            text.contains("720") || text.contains("_hd") || text.contains("hd.") -> "720p HD" to "720p"
            text.contains("480") -> "480p SD" to "480p"
            text.contains("360") -> "360p Fast" to "360p"
            text.contains("240") -> "240p Lite" to "240p"
            hint.isNotBlank() -> hint to "Video"
            else -> "Original HD" to "Source"
        }
    }

    private fun resolutionRank(text: String): Int {
        val lower = text.lowercase(Locale.ROOT)
        return when {
            lower.contains("2160") || lower.contains("4k") -> 2160
            lower.contains("1440") || lower.contains("2k") -> 1440
            lower.contains("1080") -> 1080
            lower.contains("720") -> 720
            lower.contains("480") -> 480
            lower.contains("360") -> 360
            lower.contains("240") -> 240
            else -> 500
        }
    }

    private fun String.decodeHtmlEntities(): String {
        return this
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .trim()
    }

    private data class RawCandidate(
        val url: String,
        val labelHint: String,
        val mimeHint: String
    )

    private data class HeaderProbe(
        val contentType: String,
        val contentLength: Long,
        val supportsRange: Boolean
    )
}
