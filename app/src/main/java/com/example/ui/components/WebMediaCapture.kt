package com.example.ui.components

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import com.example.data.model.SniffedMediaItem
import com.example.data.network.NetworkClient
import java.util.Locale

/**
 * Shared WebView configuration and layout-independent media stream detector
 * used by both the fullscreen Browser and the hidden Share Popup capture.
 */
object WebMediaCapture {

    @SuppressLint("SetJavaScriptEnabled")
    fun configurePlaybackWebView(webView: WebView, muteMedia: Boolean = false) {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            cacheMode = WebSettings.LOAD_DEFAULT
            userAgentString = NetworkClient.DEFAULT_USER_AGENT
        }
        runCatching {
            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(webView, true)
        }
        if (muteMedia) {
            // Keep hidden background capture completely silent
            webView.evaluateJavascript(
                "(function(){try{document.querySelectorAll('video,audio').forEach(function(m){m.muted=true;});}catch(e){}})();",
                null
            )
        }
    }

    /**
     * Layout-independent JS observer that monitors:
     * 1) <video>, <source>, <audio> elements
     * 2) HTMLMediaElement.play() calls
     * 3) fetch() and XMLHttpRequest responses carrying video/audio/HLS Content-Type headers
     *    (captures CDN URLs even when they have no .mp4 extension!)
     */
    fun buildMediaObserverJs(muteAutoPlay: Boolean = false): String {
        val muteJs = if (muteAutoPlay) "el.muted = true; el.volume = 0;" else ""
        return """
            (function() {
                if (window.__pulseObserverInstalled) { return; }
                window.__pulseObserverInstalled = true;
                var seen = {};
                function report(url, mime) {
                    if (!url || typeof url !== 'string') return;
                    if (url.indexOf('http://') !== 0 && url.indexOf('https://') !== 0) return;
                    if (seen[url]) return;
                    seen[url] = true;
                    try {
                        if (window.PulseMedia && window.PulseMedia.onVideoDetected) {
                            window.PulseMedia.onVideoDetected(url, mime || '');
                        }
                    } catch (e) {}
                }
                function scanDom() {
                    var els = document.querySelectorAll('video, source, audio');
                    for (var i = 0; i < els.length; i++) {
                        var el = els[i];
                        $muteJs
                        var src = el.currentSrc || el.getAttribute('src') || el.getAttribute('data-src');
                        var type = el.getAttribute('type') || '';
                        if (src) report(src, type);
                    }
                    // Also scan public JSON script tags for direct media CDN links
                    var scripts = document.querySelectorAll('script[type="application/json"], script[type="application/ld+json"], script#__UNIVERSAL_DATA_FOR_REHYDRATION__, script#SIGI_STATE');
                    for (var j = 0; j < scripts.length; j++) {
                        var txt = scripts[j].textContent || '';
                        if (txt.length > 0 && txt.length < 400000) {
                            var re = /https?:(?:\\\/\\\/|\/\/)[^"'\s<>\\]+?(?:\.(?:mp4|m3u8|webm|mov|mp3|m4a)|\/video\/tos\/|mime_type=video_mp4)[^"'\s<>\\]*/gi;
                            var m;
                            var hits = 0;
                            while ((m = re.exec(txt)) !== null && hits < 8) {
                                var clean = m[0].replace(/\\\//g, '/').replace(/\\u0026/g, '&').replace(/&amp;/g, '&');
                                report(clean, 'video/mp4');
                                hits++;
                            }
                        }
                    }
                }
                try {
                    var origPlay = HTMLMediaElement.prototype.play;
                    HTMLMediaElement.prototype.play = function() {
                        $muteJs
                        var src = this.currentSrc || this.getAttribute('src');
                        if (src) report(src, this.getAttribute('type') || 'video/mp4');
                        return origPlay.apply(this, arguments);
                    };
                } catch (e) {}
                try {
                    var origFetch = window.fetch;
                    if (origFetch) {
                        window.fetch = function() {
                            return origFetch.apply(this, arguments).then(function(resp) {
                                try {
                                    var ct = (resp.headers && resp.headers.get('content-type')) || '';
                                    var low = ct.toLowerCase();
                                    if (low.indexOf('video/') === 0 || low.indexOf('audio/') === 0 || low.indexOf('mpegurl') !== -1) {
                                        report(resp.url, ct);
                                    }
                                } catch (e) {}
                                return resp;
                            });
                        };
                    }
                } catch (e) {}
                try {
                    var origOpen = XMLHttpRequest.prototype.open;
                    var origSend = XMLHttpRequest.prototype.send;
                    XMLHttpRequest.prototype.open = function(method, url) {
                        this.__pulseUrl = url;
                        return origOpen.apply(this, arguments);
                    };
                    XMLHttpRequest.prototype.send = function() {
                        this.addEventListener('readystatechange', function() {
                            if (this.readyState >= 2) {
                                try {
                                    var ct = this.getResponseHeader('content-type') || '';
                                    var low = ct.toLowerCase();
                                    var target = this.responseURL || this.__pulseUrl;
                                    if (target && (low.indexOf('video/') === 0 || low.indexOf('audio/') === 0 || low.indexOf('mpegurl') !== -1)) {
                                        report(target, ct);
                                    }
                                } catch (e) {}
                            }
                        });
                        return origSend.apply(this, arguments);
                    };
                } catch (e) {}
                scanDom();
                setInterval(scanDom, 2000);
            })();
        """.trimIndent()
    }

    /**
     * Evaluates both classic file extensions and modern CDN query/MIME signals
     * so streams without an explicit .mp4 suffix are still captured reliably.
     */
    fun inspectAndReportMediaUrl(
        url: String,
        mimeHint: String,
        pageTitle: String,
        referer: String,
        onFound: (SniffedMediaItem) -> Unit
    ) {
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return
        val lowerUrl = url.lowercase(Locale.ROOT)
        val path = url.substringBefore('?').lowercase(Locale.ROOT)
        val lowerMime = mimeHint.lowercase(Locale.ROOT)

        // Filter out ads, trackers, images, fonts, and individual streaming chunks
        if (path.endsWith(".ts") ||
            path.endsWith(".m4s") ||
            path.endsWith(".jpg") ||
            path.endsWith(".jpeg") ||
            path.endsWith(".png") ||
            path.endsWith(".webp") ||
            path.endsWith(".gif") ||
            path.endsWith(".svg") ||
            path.endsWith(".css") ||
            path.endsWith(".js") ||
            path.endsWith(".woff2") ||
            lowerUrl.contains("doubleclick") ||
            lowerUrl.contains("googlesyndication") ||
            lowerUrl.contains("google-analytics") ||
            lowerUrl.contains("favicon") ||
            lowerUrl.contains("avatar") ||
            lowerUrl.contains("poster") ||
            lowerUrl.contains("storyboard")
        ) {
            return
        }

        val isHls = path.endsWith(".m3u8") ||
            lowerUrl.contains(".m3u8?") ||
            lowerMime.contains("mpegurl")
        val isMp4 = path.endsWith(".mp4") ||
            path.endsWith(".m4v") ||
            lowerUrl.contains("mime_type=video_mp4") ||
            lowerUrl.contains("mime=video%2fmp4") ||
            lowerUrl.contains("/video/tos/") ||
            (lowerUrl.contains("video_mp4") && lowerUrl.contains("http"))
        val isWebm = path.endsWith(".webm") || lowerMime.contains("webm")
        val isMov = path.endsWith(".mov") || lowerMime.contains("quicktime")
        val isAudio = path.endsWith(".mp3") ||
            path.endsWith(".m4a") ||
            path.endsWith(".aac") ||
            path.endsWith(".ogg") ||
            lowerMime.startsWith("audio/")
        val isVideoMime = lowerMime.startsWith("video/")

        if (!isHls && !isMp4 && !isWebm && !isMov && !isAudio && !isVideoMime) return

        // Avoid capturing YouTube encrypted playback segments as downloadable files
        if (referer.contains("youtube.com", true) ||
            referer.contains("youtu.be", true) ||
            lowerUrl.contains("googlevideo.com")
        ) {
            return
        }

        val format = when {
            isHls -> "HLS"
            isAudio -> {
                val ext = path.substringAfterLast('.', "")
                if (ext in setOf("mp3", "m4a", "aac", "ogg")) ext.uppercase(Locale.ROOT) else "MP3"
            }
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
            lowerUrl.contains("2160") || lowerUrl.contains("4k") -> "4K Ultra HD"
            lowerUrl.contains("1440") -> "1440p 2K"
            lowerUrl.contains("1080") -> "1080p Full HD"
            lowerUrl.contains("720") || lowerUrl.contains("_hd") -> "720p HD"
            lowerUrl.contains("480") -> "480p SD"
            lowerUrl.contains("360") -> "360p Fast"
            isHls -> "Adaptive HLS"
            isAudio -> "Audio HQ"
            else -> "HD Video"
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
}
