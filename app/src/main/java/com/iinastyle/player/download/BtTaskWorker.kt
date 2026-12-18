package com.iinastyle.player.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import kotlinx.coroutines.delay
import java.io.File

/** BT 的进度由 Gopeed 引擎提供，Worker 负责前台保活和同步到统一任务中心。 */
class BtTaskWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    private val store = DownloadTaskStore(context)
    private val engine = GopeedEngine(context)

    override suspend fun doWork(): Result {
        val id = inputData.getString(KEY_TASK_ID) ?: return Result.failure()
        store.initialize()
        val task = store.tasks.value.firstOrNull { it.id == id } ?: return Result.success()
        val engineId = task.engineTaskId ?: return Result.failure()
        try {
            store.update(id) { it.copy(stage = "worker_started", error = null) }
            notifyProgress(task)
            while (true) {
                val status = engine.status(engineId)
                val appStatus = when (status.status) {
                    "running" -> DownloadStatus.DOWNLOADING
                    "pause" -> DownloadStatus.PAUSED
                    "done" -> DownloadStatus.COMPLETED
                    "error" -> DownloadStatus.FAILED
                    else -> DownloadStatus.QUEUED
                }
                store.update(id) {
                    it.copy(
                        downloadedBytes = status.downloaded,
                        totalBytes = status.total,
                        bytesPerSecond = status.speed,
                        status = appStatus,
                    )
                }
                notifyProgress(store.tasks.value.first { it.id == id })
                when (appStatus) {
                    DownloadStatus.COMPLETED -> return completeEngineTask(id)
                    DownloadStatus.FAILED -> return Result.failure()
                    DownloadStatus.PAUSED, DownloadStatus.CANCELED -> return Result.success()
                    else -> delay(1000)
                }
            }
        } catch (error: Exception) {
            val latest = store.tasks.value.firstOrNull { it.id == id }
            if (latest?.status == DownloadStatus.PAUSED || latest?.status == DownloadStatus.CANCELED) {
                return Result.success()
            } else {
                store.update(id) {
                    it.copy(status = DownloadStatus.FAILED, error = error.message, conversionState = if (it.isHls) "failed" else it.conversionState)
                }
                return Result.failure()
            }
        }
    }

    private suspend fun completeEngineTask(id: String): Result {
        val task = store.tasks.value.firstOrNull { it.id == id } ?: return Result.success()
        val engineId = task.engineTaskId ?: return Result.failure()
        val source = engine.playableFile(engineId) ?: error("下载完成，但没有找到可播放的视频文件")
        store.update(id) { it.copy(filePath = source.absolutePath, bytesPerSecond = 0) }

        var output = source
        if (task.isHls && task.conversionState != "done") {
            output = File(source.parentFile, DownloadNames.mp4Name(source.name))
            if (!output.exists() || output.length() == 0L) {
                store.update(id) {
                    it.copy(status = DownloadStatus.CONVERTING, conversionState = "converting", bytesPerSecond = 0)
                }
                notifyProgress(store.tasks.value.first { it.id == id })
                engine.convertToMp4(source, output)
            }
        }

        val latest = store.tasks.value.firstOrNull { it.id == id } ?: return Result.success()
        // 原生转换不可中途挂起；若用户已暂停，只保存产物，不擅自改成完成。
        if (latest.status == DownloadStatus.PAUSED || latest.status == DownloadStatus.CANCELED) {
            store.update(id) {
                it.copy(filePath = output.absolutePath, conversionState = if (it.isHls) "done" else it.conversionState)
            }
            return Result.success()
        }
        store.update(id) {
            it.copy(
                filePath = output.absolutePath,
                fileName = if (it.isHls) DownloadNames.mp4Name(it.fileName) else it.fileName,
                downloadedBytes = output.length(),
                totalBytes = output.length(),
                bytesPerSecond = 0,
                status = DownloadStatus.COMPLETED,
                conversionState = if (it.isHls) "done" else it.conversionState,
                error = null,
            )
        }
        return Result.success()
    }

    private fun notifyProgress(task: DownloadTask) {
        runCatching {
            val future = setForegroundAsync(foregroundInfo(task))
            future.addListener(
                Runnable { runCatching { future.get() }.onFailure { Log.e(TAG, "foreground failed", it) } },
                Runnable::run,
            )
        }
    }

    private fun foregroundInfo(task: DownloadTask): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "BT / HLS 下载", NotificationManager.IMPORTANCE_LOW))
        val statusText = when (task.status) {
            DownloadStatus.CONVERTING -> "正在无损转换为 MP4"
            else -> "${if (task.isHls) "HLS" else "BT"} ${(task.progress * 100).toInt()}% · ${DownloadNames.formatBytes(task.bytesPerSecond)}/s"
        }
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(task.fileName)
            .setContentText(statusText)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, (task.progress * 100).toInt(), task.status == DownloadStatus.CONVERTING || task.totalBytes <= 0)
            .build()
        return ForegroundInfo(task.id.hashCode(), notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        const val KEY_TASK_ID = "task_id"
        private const val TAG = "BtTaskWorker"
        private const val CHANNEL_ID = "bt_downloads"
    }
}
