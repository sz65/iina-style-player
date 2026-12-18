package com.iinastyle.player.sniff

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class MediaSizeProbe(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
) {
    suspend fun probe(url: String, headers: Map<String, String>): Long? = withContext(Dispatchers.IO) {
        val head = request(url, "HEAD", headers)
        runCatching {
            client.newCall(head).execute().use { response ->
                if (response.isSuccessful) {
                    val total = parseTotalSize(response.body?.contentLength(), response.header("Content-Range"))
                    if (total != null) return@withContext total
                }
            }
        }
        runCatching {
            client.newCall(request(url, "GET", headers, "bytes=0-0")).execute().use { response ->
                if (response.isSuccessful) {
                    parseTotalSize(response.body?.contentLength(), response.header("Content-Range"))
                } else null
            }
        }.getOrNull()
    }

    private fun request(url: String, method: String, headers: Map<String, String>, range: String? = null): Request {
        return Request.Builder().url(url)
            .method(method, null)
            .header("Accept-Encoding", "identity")
            .apply {
                headers.forEach { (key, value) -> header(key, value) }
                if (range != null) header("Range", range)
            }
            .build()
    }

    companion object {
        fun parseTotalSize(contentLength: Long?, contentRange: String?): Long? {
            val fromRange = contentRange?.substringAfter('/')?.toLongOrNull()
            return when {
                fromRange != null && fromRange > 0 -> fromRange
                contentLength != null && contentLength > 0 -> contentLength
                else -> null
            }
        }
    }
}
