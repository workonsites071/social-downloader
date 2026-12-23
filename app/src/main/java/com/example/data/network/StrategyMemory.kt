package com.example.data.network

import android.content.Context
import android.content.SharedPreferences
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

enum class ExtractionStrategy {
    DIRECT_MEDIA,
    META_JSON,
    HIDDEN_WEBVIEW
}

/**
 * Remembers on-device which layout-independent extraction strategy worked
 * most recently for each domain so PulseDL adapts automatically when sites
 * change their page layout—with zero servers and zero remote code loading.
 */
object StrategyMemory {
    private const val PREFS_NAME = "pulsedl_strategy_memory"
    private var prefs: SharedPreferences? = null
    private val inMemoryCache = ConcurrentHashMap<String, ExtractionStrategy>()

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    fun extractDomainKey(url: String): String {
        val host = runCatching { URI(url.trim()).host?.lowercase(Locale.ROOT) ?: "" }.getOrDefault("")
        if (host.isBlank()) return "unknown"
        val stripped = host.removePrefix("www.").removePrefix("m.").removePrefix("vt.").removePrefix("vm.")
        val parts = stripped.split('.').filter { it.isNotBlank() }
        return if (parts.size >= 2) {
            "${parts[parts.size - 2]}.${parts.last()}"
        } else {
            stripped
        }
    }

    fun getPreferredOrder(url: String): List<ExtractionStrategy> {
        val key = extractDomainKey(url)
        val remembered = getRemembered(key)
        val defaults = listOf(
            ExtractionStrategy.DIRECT_MEDIA,
            ExtractionStrategy.META_JSON,
            ExtractionStrategy.HIDDEN_WEBVIEW
        )
        return if (remembered != null) {
            listOf(remembered) + defaults.filter { it != remembered }
        } else {
            defaults
        }
    }

    fun recordSuccess(url: String, strategy: ExtractionStrategy) {
        val key = extractDomainKey(url)
        inMemoryCache[key] = strategy
        prefs?.edit()?.putString("win_$key", strategy.name)?.apply()
    }

    fun recordFailure(url: String, strategy: ExtractionStrategy) {
        val key = extractDomainKey(url)
        val current = getRemembered(key)
        if (current == strategy) {
            inMemoryCache.remove(key)
            prefs?.edit()?.remove("win_$key")?.apply()
        }
    }

    fun prefersHiddenWebViewFirst(url: String): Boolean {
        return getRemembered(extractDomainKey(url)) == ExtractionStrategy.HIDDEN_WEBVIEW
    }

    private fun getRemembered(domainKey: String): ExtractionStrategy? {
        inMemoryCache[domainKey]?.let { return it }
        val saved = prefs?.getString("win_$domainKey", null) ?: return null
        return runCatching { ExtractionStrategy.valueOf(saved) }.getOrNull()?.also {
            inMemoryCache[domainKey] = it
        }
    }
}
