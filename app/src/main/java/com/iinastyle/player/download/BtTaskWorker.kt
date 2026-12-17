package com.iinastyle.player.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import kotlinx.coroutines.delay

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
            setForeground(foregroundInfo(task))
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
                setForeground(foregroundInfo(store.tasks.value.first { it.id == id }))
                when (appStatus) {
                    DownloadStatus.COMPLETED -> {
                        val playable = engine.playableFile(engineId)
                        store.update(id) {
                            it.copy(filePath = playable?.absolutePath ?: it.filePath, bytesPerSecond = 0)
                        }
                        return Result.success()
                    }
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
                store.update(id) { it.copy(status = DownloadStatus.FAILED, error = error.message) }
                return Result.failure()
            }
        }
    }

    private fun foregroundInfo(task: DownloadTask): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "BT 下载", NotificationManager.IMPORTANCE_LOW))
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(task.fileName)
            .setContentText("BT ${(task.progress * 100).toInt()}% · ${DownloadNames.formatBytes(task.bytesPerSecond)}/s")
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, (task.progress * 100).toInt(), task.totalBytes <= 0)
            .build()
        return ForegroundInfo(task.id.hashCode(), notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        const val KEY_TASK_ID = "task_id"
        private const val CHANNEL_ID = "bt_downloads"
    }
}
