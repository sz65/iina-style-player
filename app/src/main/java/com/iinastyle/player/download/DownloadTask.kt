package com.iinastyle.player.download

import kotlinx.serialization.Serializable

@Serializable
enum class DownloadStatus { QUEUED, DOWNLOADING, PAUSED, CONVERTING, COMPLETED, FAILED, CANCELED }

@Serializable
data class DownloadTask(
    val id: String,
    val url: String,
    val fileName: String,
    val filePath: String,
    val totalBytes: Long = 0,
    val downloadedBytes: Long = 0,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val bytesPerSecond: Long = 0,
    val error: String? = null,
    val protocol: String = "http",
    val engineTaskId: String? = null,
    val conversionState: String = "none",
    val headers: Map<String, String> = emptyMap(),
    val stage: String = "queued",
    val workState: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis(),
) {
    val progress: Float
        get() = if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
    val isActive: Boolean get() = status == DownloadStatus.QUEUED || status == DownloadStatus.DOWNLOADING
    val isBt: Boolean get() = protocol == "bt"
    val isHls: Boolean get() = protocol == "hls"
    val usesGopeed: Boolean get() = isBt || isHls
}

object DownloadNames {
    fun fromUrl(rawUrl: String): String {
        if (isMagnet(rawUrl)) return fromMagnet(rawUrl)
        val path = runCatching { java.net.URI(rawUrl.trim()).path }.getOrNull().orEmpty()
        val candidate = path.substringAfterLast('/').substringBefore('?').ifBlank { "video_${System.currentTimeMillis()}.mp4" }
        return sanitize(candidate.ifBlank { "video_${System.currentTimeMillis()}.mp4" })
    }

    fun isSupportedUrl(rawUrl: String): Boolean {
        if (isMagnet(rawUrl)) return rawUrl.contains("xt=", ignoreCase = true)
        val uri = runCatching { java.net.URI(rawUrl.trim()) }.getOrNull() ?: return false
        return (uri.scheme == "http" || uri.scheme == "https") && !uri.host.isNullOrBlank()
    }

    fun isMagnet(rawUrl: String): Boolean = rawUrl.trim().startsWith("magnet:", ignoreCase = true)

    fun isHlsUrl(rawUrl: String): Boolean {
        val path = runCatching { java.net.URI(rawUrl.trim()).path }.getOrNull().orEmpty()
        return path.endsWith(".m3u8", ignoreCase = true)
    }

    fun mp4Name(fileName: String): String {
        val base = fileName.substringBeforeLast('.').ifBlank { fileName }
        return "$base.mp4"
    }

    fun fromMagnet(rawUrl: String): String {
        val displayName = rawUrl.substringAfter('?', "").split('&')
            .firstOrNull { it.startsWith("dn=", ignoreCase = true) }
            ?.substringAfter('=')
            ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull() }
        return sanitize(displayName?.ifBlank { null } ?: "BT_${System.currentTimeMillis()}.task")
    }

    private fun sanitize(value: String): String =
        value.replace(Regex("""[\\/:*?"<>|\p{Cc}]"""), "_").take(120).ifBlank { "video.task" }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = -1
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        return String.format(java.util.Locale.US, if (value >= 100) "%.0f %s" else "%.1f %s", value, units[unit])
    }
}
