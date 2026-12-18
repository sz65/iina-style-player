package com.iinastyle.player.sniff

import android.webkit.CookieManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class MediaSniffController {
    private val _results = MutableStateFlow<List<SniffedMedia>>(emptyList())
    val results: StateFlow<List<SniffedMedia>> = _results.asStateFlow()

    @Volatile
    var currentPageUrl: String = ""
        private set

    @Volatile
    var pageTitle: String = ""
        private set

    var userAgent: String = ""
        private set

    fun onPageStarted(url: String) {
        currentPageUrl = url
    }

    fun onPageFinished(url: String, title: String?, userAgent: String) {
        currentPageUrl = url
        pageTitle = title.orEmpty()
        this.userAgent = userAgent
    }

    fun offer(media: SniffedMedia) {
        _results.update { current ->
            if (current.any { it.url == media.url }) current else listOf(media) + current
        }
    }

    fun markSizeLoading(url: String, loading: Boolean) {
        _results.update { current ->
            current.map { if (it.url == url) it.copy(sizeLoading = loading) else it }
        }
    }

    fun updateSize(url: String, sizeBytes: Long?) {
        _results.update { current ->
            current.map { if (it.url == url) it.copy(sizeBytes = sizeBytes ?: -1, sizeLoading = false) else it }
        }
    }

    fun headersFor(media: SniffedMedia): Map<String, String> = buildMap {
        val page = media.pageUrl.ifBlank { currentPageUrl }
        if (page.isNotBlank()) put("Referer", page)
        if (userAgent.isNotBlank()) put("User-Agent", userAgent)
        runCatching { CookieManager.getInstance().getCookie(page) }
            .getOrNull()?.takeIf { it.isNotBlank() }?.let { put("Cookie", it) }
    }
}
