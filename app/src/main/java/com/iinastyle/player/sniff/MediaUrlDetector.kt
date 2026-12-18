package com.iinastyle.player.sniff

import java.net.URI

enum class SniffKind { MP4, HLS, DASH, WEBM, VIDEO }
enum class SniffSource { DOM, NETWORK }

data class SniffedMedia(
    val url: String,
    val pageUrl: String,
    val kind: SniffKind,
    val source: SniffSource,
    val title: String,
    val sizeBytes: Long? = null,
    val sizeLoading: Boolean = false,
)

object MediaUrlDetector {

    fun fromNetwork(rawUrl: String, pageUrl: String): SniffedMedia? {
        val url = resolve(rawUrl, pageUrl) ?: return null
        val kind = classify(url) ?: return null
        return SniffedMedia(url, pageUrl, kind, SniffSource.NETWORK, defaultTitle(url, kind))
    }

    fun fromDom(rawUrl: String, pageUrl: String): SniffedMedia? {
        val url = resolve(rawUrl, pageUrl) ?: return null
        val kind = classify(url) ?: SniffKind.VIDEO
        return SniffedMedia(url, pageUrl, kind, SniffSource.DOM, defaultTitle(url, kind))
    }

    fun isBlobOrData(rawUrl: String): Boolean {
        val value = rawUrl.trim().lowercase()
        return value.startsWith("blob:") || value.startsWith("data:")
    }

    fun resolve(rawUrl: String, pageUrl: String): String? {
        val raw = rawUrl.trim()
        if (raw.isBlank() || isBlobOrData(raw) || raw.startsWith("about:", true)) return null
        return runCatching {
            val base = URI(pageUrl)
            val resolved = base.resolve(raw)
            if (resolved.scheme == "http" || resolved.scheme == "https") resolved.toString() else null
        }.getOrNull()
    }

    private fun classify(rawUrl: String): SniffKind? {
        val path = runCatching { URI(rawUrl).path.orEmpty().lowercase() }.getOrElse { rawUrl.substringBefore('?').lowercase() }
        val query = runCatching { URI(rawUrl).rawQuery.orEmpty().lowercase() }.getOrDefault("")
        return when {
            path.endsWith(".m3u8") -> SniffKind.HLS
            path.endsWith(".mpd") -> SniffKind.DASH
            path.endsWith(".mp4") || path.endsWith(".m4v") || path.endsWith(".mov") -> SniffKind.MP4
            path.endsWith(".webm") -> SniffKind.WEBM
            query.contains("mime=video%2f") || query.contains("mime=video/") -> SniffKind.VIDEO
            else -> null
        }
    }

    private fun defaultTitle(url: String, kind: SniffKind): String {
        val name = runCatching { URI(url).path.orEmpty().substringAfterLast('/') }.getOrNull().orEmpty()
        return name.ifBlank { "网页视频 · ${kind.name}" }
    }
}
