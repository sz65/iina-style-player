package com.iinastyle.player.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class DownloadWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {

    private val store = DownloadTaskStore(context)
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id = inputData.getString(KEY_TASK_ID) ?: return@withContext Result.failure()
        store.initialize()
        val task = store.tasks.value.firstOrNull { it.id == id } ?: return@withContext Result.success()
        Log.i(TAG, "worker start id=$id protocol=${task.protocol}")
        val file = File(task.filePath)
        file.parentFile?.mkdirs()
        // 先更新状态并发起下载；前台通知异步设置，避免模拟器 setForeground 阻塞 Worker。
        store.update(id) { it.copy(status = DownloadStatus.DOWNLOADING, stage = "downloading", error = null) }
        notifyProgress(task)

        try {
            download(task, file)
            val completed = store.tasks.value.firstOrNull { it.id == id }
            notifyProgress(completed ?: task)
            Result.success()
        } catch (error: Exception) {
            Log.e(TAG, "worker failed id=$id", error)
            val latest = store.tasks.value.firstOrNull { it.id == id }
            if (latest?.status == DownloadStatus.PAUSED || latest?.status == DownloadStatus.CANCELED) {
                Result.success()
            } else {
                store.update(id) {
                    it.copy(status = DownloadStatus.FAILED, bytesPerSecond = 0, error = error.message ?: "下载失败")
                }
                Result.failure(workDataOf("error" to (error.message ?: "下载失败")))
            }
        }
    }

    private suspend fun download(task: DownloadTask, file: File) {
        var existing = file.length()
        val requestBuilder = Request.Builder().url(task.url)
        task.headers.forEach { (name, value) -> requestBuilder.header(name, value) }
        if (!task.headers.containsKey("User-Agent")) requestBuilder.header("User-Agent", "IinaStyle/1.0")
        // 与连接探测保持一致：部分 CDN 对裸 GET 不返回数据，统一使用 Range 并禁用压缩。
        requestBuilder.header("Range", "bytes=$existing-")
        requestBuilder.header("Accept-Encoding", "identity")
        val request = requestBuilder.build()

        client.newCall(request).execute().use { response ->
            Log.i(TAG, "response id=${task.id} code=${response.code}")
            if (response.code == 416 && existing > 0) {
                store.update(task.id) {
                    it.copy(status = DownloadStatus.COMPLETED, downloadedBytes = existing, bytesPerSecond = 0)
                }
                return
            }
            if (!response.isSuccessful) error("HTTP ${response.code}: ${response.body?.string()?.take(200).orEmpty()}")
            // 服务端忽略 Range 返回 200 时必须重写，否则会把文件内容重复拼接。
            val append = response.code == 206 && existing > 0
            if (!append) existing = 0
            val total = parseTotalBytes(response.header("Content-Range"), response.body?.contentLength() ?: -1, existing)
            store.update(task.id) {
                it.copy(totalBytes = total, downloadedBytes = existing, status = DownloadStatus.DOWNLOADING)
            }
            val body = response.body ?: error("响应没有文件内容")
            var downloaded = existing
            var lastBytes = downloaded
            var lastTime = System.currentTimeMillis()
            body.byteStream().use { input ->
                FileOutputStream(file, append).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (isStopped) throw kotlinx.coroutines.CancellationException("下载任务已停止")
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        downloaded += count
                        val now = System.currentTimeMillis()
                        if (now - lastTime >= 600) {
                            val speed = (downloaded - lastBytes) * 1000 / (now - lastTime).coerceAtLeast(1)
                            store.update(task.id) {
                                it.copy(
                                    downloadedBytes = downloaded,
                                    bytesPerSecond = speed,
                                    status = DownloadStatus.DOWNLOADING,
                                )
                            }
                            setProgress(workDataOf("downloaded" to downloaded, "total" to total))
                            notifyProgress(task.copy(totalBytes = total, downloadedBytes = downloaded))
                            lastBytes = downloaded
                            lastTime = now
                        }
                    }
                    output.flush()
                }
            }
            store.update(task.id) {
                it.copy(
                    downloadedBytes = downloaded,
                    totalBytes = if (total > 0) total else downloaded,
                    status = DownloadStatus.COMPLETED,
                    bytesPerSecond = 0,
                    error = null,
                )
            }
            Log.i(TAG, "download complete id=${task.id} bytes=$downloaded")
        }
    }

    private fun notifyProgress(task: DownloadTask) {
        runCatching {
            val future = setForegroundAsync(foreground(task))
            future.addListener(
                Runnable { runCatching { future.get() }.onFailure { Log.e(TAG, "foreground failed", it) } },
                Runnable::run,
            )
        }
    }

    private fun foreground(task: DownloadTask): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "视频下载", NotificationManager.IMPORTANCE_LOW),
            )
        }
        val text = if (task.status == DownloadStatus.COMPLETED) "${task.fileName} 已完成" else task.fileName
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(text)
            .setContentText(if (task.totalBytes > 0) "${task.progress * 100}%".substringBefore('.') + "%" else "正在下载")
            .setOngoing(task.status != DownloadStatus.COMPLETED)
            .setOnlyAlertOnce(true)
            .setProgress(100, (task.progress * 100).toInt(), task.totalBytes <= 0)
            .build()
        return ForegroundInfo(task.id.hashCode(), notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        const val KEY_TASK_ID = "task_id"
        private const val TAG = "DownloadWorker"
        private const val CHANNEL_ID = "downloads"

        internal fun parseTotalBytes(contentRange: String?, contentLength: Long, existing: Long): Long {
            val rangeTotal = contentRange?.substringAfter('/')?.toLongOrNull()
            return when {
                rangeTotal != null && rangeTotal > 0 -> rangeTotal
                contentLength >= 0 -> contentLength + existing
                else -> 0L
            }
        }
    }
}
