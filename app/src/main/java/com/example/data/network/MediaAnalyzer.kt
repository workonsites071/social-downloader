package com.example.data.network

import com.example.data.model.AnalyzedMediaResult
import com.example.data.model.MediaStreamOption
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.URI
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

    // Layout-independent generic JSON field patterns (do not rely on CSS classes or fixed DOM trees)
    private val JSON_MEDIA_KEY_REGEX = Regex(
        """"(?:contentUrl|playAddr|downloadAddr|video_url|videoUrl|hd_src|hd_src_no_ratelimit|sd_src|sd_src_no_ratelimit|browser_native_hd_url|browser_native_sd_url|playable_url|playable_url_quality_hd|playbackUrl|fallback_url|media_url|mp4)"\s*:\s*"(https?(?:\\/|/)[^"]+)"""",
        RegexOption.IGNORE_CASE
    )
    private val DIRECT_MEDIA_IN_TEXT_REGEX = Regex(
        """https?(?::\\\/\\\/|://)[^\s"'<>\\]+?(?:\.(?:mp4|webm|m3u8|mov|mp3|m4a)|/video/tos/|mime_type=video_mp4)[^\s"'<>\\]*""",
        RegexOption.IGNORE_CASE
    )

    suspend fun analyze(rawUrl: String): AnalyzedMediaResult = withContext(Dispatchers.IO) {
        val initialUrl = Formatters.extractFirstUrl(rawUrl) ?: rawUrl.trim()
        require(Formatters.isValidHttpUrl(initialUrl)) { "Please enter a valid http/https URL" }

        val initialPlatform = Formatters.detectPlatform(initialUrl)
        if (initialPlatform == "YouTube") {
            return@withContext AnalyzedMediaResult(
                sourceUrl = initialUrl,
                title = "YouTube Video",
                platform = initialPlatform,
                options = emptyList(),
                note = "YouTube encrypts video streams and restricts direct downloading under its Terms of Service. You can still browse and watch normally inside PulseDL, or download direct MP4/HLS and public web videos."
            )
        }

        // Unwrap short redirect links (e.g. vt.tiktok.com, vm.tiktok.com, fb.watch, dai.ly, redd.it)
        val url = resolveFinalUrl(initialUrl)
        val platform = Formatters.detectPlatform(url).let {
            if (it == "Direct Web" && initialPlatform != "Direct Web") initialPlatform else it
        }
        if (platform == "YouTube") {
            return@withContext AnalyzedMediaResult(
                sourceUrl = url,
                title = "YouTube Video",
                platform = platform,
                options = emptyList(),
                note = "YouTube encrypts video streams and restricts direct downloading under its Terms of Service."
            )
        }

        // Strategy 1: Direct media / HLS stream probing
        val headInfo = probeHeader(url)
        val contentType = headInfo.contentType.lowercase(Locale.ROOT)
        val cleanPath = url.substringBefore('?').lowercase(Locale.ROOT)
        val isDirectHls = cleanPath.endsWith(".m3u8") ||
            url.contains(".m3u8?", ignoreCase = true) ||
            contentType.contains("mpegurl") ||
            contentType.contains("x-mpegurl")
        val isDirectMedia = contentType.startsWith("video/") ||
            contentType.startsWith("audio/") ||
            cleanPath.endsWith(".mp4") || cleanPath.endsWith(".webm") || cleanPath.endsWith(".mkv") ||
            cleanPath.endsWith(".mov") || cleanPath.endsWith(".mp3") || cleanPath.endsWith(".m4a") ||
            cleanPath.endsWith(".wav") || cleanPath.endsWith(".ogg")

        if (isDirectHls) {
            return@withContext parseHlsPlaylist(url, platform, referer = null).also {
                StrategyMemory.recordSuccess(url, ExtractionStrategy.DIRECT_MEDIA)
            }
        }

        if (isDirectMedia) {
            val isAudio = contentType.startsWith("audio/") ||
                cleanPath.endsWith(".mp3") || cleanPath.endsWith(".m4a") ||
                cleanPath.endsWith(".wav") || cleanPath.endsWith(".ogg")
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
            StrategyMemory.recordSuccess(url, ExtractionStrategy.DIRECT_MEDIA)
            return@withContext AnalyzedMediaResult(
                sourceUrl = url,
                title = guessedTitle,
                platform = platform,
                options = listOf(option),
                note = if (headInfo.supportsRange) "Multi-stream acceleration supported" else "Direct download ready"
            )
        }

        // Strategy 2: Layout-independent HTML + OpenGraph + generic JSON/script scanner
        val html = runCatching { fetchHtml(url) }.getOrDefault("")
        val title = OG_TITLE_REGEX.find(html)?.groupValues?.get(1)?.decodeHtmlEntities()
            ?: HTML_TITLE_REGEX.find(html)?.groupValues?.get(1)?.decodeHtmlEntities()
            ?: guessTitleFromUrl(url)
        val thumbnail = OG_IMAGE_REGEX.find(html)?.groupValues?.get(1)?.decodeHtmlEntities()
            ?.let { resolveUrl(url, it) }

        val candidates = linkedMapOf<String, RawCandidate>()

        fun addCandidate(raw: String, labelHint: String = "", mimeHint: String = "") {
            val cleaned = cleanEmbeddedUrl(raw)
            if (cleaned.isBlank() || cleaned.startsWith("blob:") || cleaned.startsWith("data:")) return
            val resolved = resolveUrl(url, cleaned) ?: return
            if (!Formatters.isValidHttpUrl(resolved)) return
            val lower = resolved.lowercase(Locale.ROOT)
            val pathPart = resolved.substringBefore('?').lowercase(Locale.ROOT)
            if (pathPart.endsWith(".jpg") || pathPart.endsWith(".jpeg") || pathPart.endsWith(".png") ||
                pathPart.endsWith(".webp") || pathPart.endsWith(".gif") || pathPart.endsWith(".svg") ||
                pathPart.endsWith(".ts") || pathPart.endsWith(".m4s") ||
                lower.contains("googlevideo.com") || lower.contains("doubleclick") ||
                lower.contains("googlesyndication")
            ) return
            if (!candidates.containsKey(resolved)) {
                candidates[resolved] = RawCandidate(resolved, labelHint, mimeHint)
            }
        }

        // 2a. HTML <video> / <source> tags
        SOURCE_TAG_REGEX.findAll(html).forEach { match ->
            val tag = match.value
            val src = ATTR_SRC_REGEX.find(tag)?.groupValues?.get(1) ?: return@forEach
            val type = ATTR_TYPE_REGEX.find(tag)?.groupValues?.get(1) ?: ""
            val label = ATTR_LABEL_REGEX.find(tag)?.groupValues?.get(1)
                ?: ATTR_SIZE_REGEX.find(tag)?.groupValues?.get(1)?.let { "${it}p" }
                ?: ""
            addCandidate(src, label, type)
        }

        // 2b. OpenGraph / Twitter meta video tags
        OG_VIDEO_REGEX.findAll(html).forEach { addCandidate(it.groupValues[1], "OG HD") }
        OG_VIDEO_ALT_REGEX.findAll(html).forEach { addCandidate(it.groupValues[1], "OG HD") }

        // 2c. Generic layout-independent JSON key scanner
        JSON_MEDIA_KEY_REGEX.findAll(html).take(16).forEach { match ->
            val keyMatch = match.value.lowercase(Locale.ROOT)
            val hint = when {
                keyMatch.contains("hd") -> "HD"
                keyMatch.contains("sd") -> "SD"
                else -> ""
            }
            addCandidate(match.groupValues[1], hint)
        }

        // 2d. Direct media / CDN patterns inside inline scripts
        DIRECT_MEDIA_IN_TEXT_REGEX.findAll(html).take(14).forEach {
            addCandidate(it.value)
        }

        if (candidates.isEmpty()) {
            StrategyMemory.recordFailure(url, ExtractionStrategy.META_JSON)
            return@withContext AnalyzedMediaResult(
                sourceUrl = url,
                title = title,
                platform = platform,
                thumbnailUrl = thumbnail,
                options = emptyList(),
                note = "Checking dynamic streams in background…"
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
                        val ctLower = p.contentType.lowercase(Locale.ROOT)
                        // Reject HTML/image false positives returned by generic script scans
                        if (ctLower.startsWith("text/html") || ctLower.startsWith("image/")) {
                            return@async emptyList()
                        }
                        val mime = p.contentType.ifBlank { cand.mimeHint }
                            .substringBefore(';').trim()
                            .ifBlank { if (lower.contains(".mp3") || lower.contains(".m4a")) "audio/mpeg" else "video/mp4" }
                        val isAudio = mime.startsWith("audio/") ||
                            lower.substringBefore('?').endsWith(".mp3") ||
                            lower.substringBefore('?').endsWith(".m4a")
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

        if (sortedOptions.isNotEmpty()) {
            StrategyMemory.recordSuccess(url, ExtractionStrategy.META_JSON)
        } else {
            StrategyMemory.recordFailure(url, ExtractionStrategy.META_JSON)
        }

        AnalyzedMediaResult(
            sourceUrl = url,
            title = title,
            platform = platform,
            thumbnailUrl = thumbnail,
            options = sortedOptions,
            note = if (sortedOptions.isNotEmpty()) {
                "Found ${sortedOptions.size} downloadable stream${if (sortedOptions.size == 1) "" else "s"}"
            } else {
                "Open in PulseDL Browser and play the video to save it."
            }
        )
    }

    /**
     * Probes a stream URL captured dynamically by WebView (Browser or Share Popup)
     * and converts it into a validated MediaStreamOption with real size/MIME metadata.
     */
    suspend fun buildOptionFromUrl(
        url: String,
        mimeHint: String,
        labelHint: String,
        referer: String?,
        isHlsHint: Boolean
    ): MediaStreamOption? = withContext(Dispatchers.IO) {
        if (!Formatters.isValidHttpUrl(url)) return@withContext null
        val lower = url.lowercase(Locale.ROOT)
        if (lower.contains("googlevideo.com")) return@withContext null

        if (isHlsHint || lower.contains(".m3u8")) {
            val hls = runCatching { parseHlsPlaylist(url, Formatters.detectPlatform(url), referer) }.getOrNull()
            return@withContext hls?.options?.firstOrNull()
        }

        val probe = probeHeader(url, referer = referer)
        val ctLower = probe.contentType.lowercase(Locale.ROOT)
        if (ctLower.startsWith("text/html") || ctLower.startsWith("image/")) return@withContext null

        val mime = probe.contentType.ifBlank { mimeHint }
            .substringBefore(';').trim()
            .ifBlank { if (lower.contains(".mp3") || lower.contains(".m4a")) "audio/mpeg" else "video/mp4" }
        val isAudio = mime.startsWith("audio/") ||
            lower.substringBefore('?').endsWith(".mp3") ||
            lower.substringBefore('?').endsWith(".m4a")
        val ext = Formatters.guessExtension(url, mime, false).uppercase(Locale.ROOT)
        val quality = inferQualityLabel(url, labelHint, isAudio)

        MediaStreamOption(
            id = UUID.randomUUID().toString(),
            url = url,
            qualityLabel = quality.first,
            resolution = quality.second,
            format = ext,
            mimeType = mime,
            sizeBytes = probe.contentLength,
            isHls = false,
            isAudioOnly = isAudio,
            supportsRange = probe.supportsRange,
            referer = referer
        )
    }

    /** Unwraps short redirect links (vt.tiktok.com, vm.tiktok.com, fb.watch, dai.ly, etc.). */
    suspend fun resolveFinalUrl(url: String): String = withContext(Dispatchers.IO) {
        runCatching {
            NetworkClient.client.newCall(
                NetworkClient.requestBuilder(url).head().build()
            ).execute().use { resp ->
                val finalUrl = resp.request.url.toString()
                if (Formatters.isValidHttpUrl(finalUrl)) return@withContext finalUrl
            }
        }
        runCatching {
            NetworkClient.client.newCall(
                NetworkClient.requestBuilder(url).header("Range", "bytes=0-0").get().build()
            ).execute().use { resp ->
                val finalUrl = resp.request.url.toString()
                if (Formatters.isValidHttpUrl(finalUrl)) return@withContext finalUrl
            }
        }
        url
    }

    internal fun extractMediaUrlsFromHtml(html: String): List<String> {
        val out = linkedSetOf<String>()
        SOURCE_TAG_REGEX.findAll(html).forEach { match ->
            ATTR_SRC_REGEX.find(match.value)?.groupValues?.get(1)?.let { out.add(cleanEmbeddedUrl(it)) }
        }
        OG_VIDEO_REGEX.findAll(html).forEach { out.add(cleanEmbeddedUrl(it.groupValues[1])) }
        OG_VIDEO_ALT_REGEX.findAll(html).forEach { out.add(cleanEmbeddedUrl(it.groupValues[1])) }
        JSON_MEDIA_KEY_REGEX.findAll(html).forEach { out.add(cleanEmbeddedUrl(it.groupValues[1])) }
        DIRECT_MEDIA_IN_TEXT_REGEX.findAll(html).forEach { out.add(cleanEmbeddedUrl(it.value)) }
        return out.filter { Formatters.isValidHttpUrl(it) }
    }

    private fun cleanEmbeddedUrl(raw: String): String {
        return raw
            .replace("\\/", "/")
            .replace("\\u002F", "/", ignoreCase = true)
            .replace("\\u0026", "&", ignoreCase = true)
            .replace("\\u003D", "=", ignoreCase = true)
            .replace("&amp;", "&")
            .trim()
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
            note = "Adaptive HLS playlist with automatic parallel acceleration"
        )
    }

    private fun fetchHtml(url: String): String {
        return NetworkClient.client.newCall(
            NetworkClient.requestBuilder(url)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .build()
        ).execute().use { resp ->
            val body = resp.body?.string() ?: ""
            body.take(768 * 1024)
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
        val path = runCatching { URI(url.trim()).path ?: "" }.getOrDefault("")
        val seg = path.substringAfterLast('/', "")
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
            text.contains("720") || text.contains("_hd") || text.contains("hd.") || text == "hd" -> "720p HD" to "720p"
            text.contains("480") -> "480p SD" to "480p"
            text.contains("360") -> "360p Fast" to "360p"
            text.contains("240") -> "240p Lite" to "240p"
            hint.isNotBlank() && hint != "HD Video" -> hint to "Video"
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
