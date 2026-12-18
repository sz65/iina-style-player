package com.iinastyle.player.download

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** 用 1 字节 Range 请求验证 URL、请求头和服务器响应，不下载完整文件。 */
class HttpDownloadProbe(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build(),
) {
    suspend fun probe(task: DownloadTask): Long = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(task.url).header("Range", "bytes=0-0")
        task.headers.forEach { (key, value) -> builder.header(key, value) }
        val request = builder.build()
        val host = runCatching { java.net.URI(task.url).host }.getOrNull()
        Log.i(TAG, "probe start host=$host")
        client.newCall(request).execute().use { response ->
            Log.i(TAG, "probe response host=$host code=${response.code}")
            if (!response.isSuccessful) {
                val body = response.body?.string()?.take(200).orEmpty()
                error("HTTP ${response.code}: $body")
            }
            DownloadWorker.parseTotalBytes(
                response.header("Content-Range"),
                response.body?.contentLength() ?: -1,
                0,
            )
        }
    }

    private companion object {
        const val TAG = "DownloadProbe"
    }
}
