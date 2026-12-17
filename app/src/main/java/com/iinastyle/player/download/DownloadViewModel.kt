package com.iinastyle.player.download

import android.app.Application
import android.net.Uri
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

class DownloadViewModel(application: Application) : AndroidViewModel(application) {
    private val store = DownloadTaskStore(application)
    private val workManager = WorkManager.getInstance(application)
    val tasks: StateFlow<List<DownloadTask>> = store.tasks

    init {
        viewModelScope.launch { store.initialize() }
    }

    /** 返回校验错误；合法任务会立即进入队列。 */
    fun add(rawUrl: String): String? {
        if (!DownloadNames.isSupportedUrl(rawUrl)) return "请输入有效的 HTTP 或 HTTPS 视频直链"
        val id = UUID.randomUUID().toString()
        val name = DownloadNames.fromUrl(rawUrl)
        val directory = File(
            getApplication<Application>().getExternalFilesDir(Environment.DIRECTORY_MOVIES)
                ?: getApplication<Application>().filesDir,
            "downloads",
        )
        val task = DownloadTask(
            id = id,
            url = rawUrl.trim(),
            fileName = name,
            filePath = File(directory, "${id.take(8)}-$name").path,
        )
        viewModelScope.launch {
            store.upsert(task)
            enqueue(task.id)
        }
        return null
    }

    fun pause(id: String) = viewModelScope.launch {
        store.update(id) { it.copy(status = DownloadStatus.PAUSED, bytesPerSecond = 0) }
        workManager.cancelUniqueWork(workName(id))
    }

    fun resume(id: String) = viewModelScope.launch {
        store.update(id) { it.copy(status = DownloadStatus.QUEUED, error = null) }
        enqueue(id)
    }

    fun cancel(id: String) = viewModelScope.launch {
        store.update(id) { it.copy(status = DownloadStatus.CANCELED, bytesPerSecond = 0) }
        workManager.cancelUniqueWork(workName(id))
    }

    fun delete(task: DownloadTask, deleteFile: Boolean = true) = viewModelScope.launch {
        workManager.cancelUniqueWork(workName(task.id))
        store.remove(task.id)
        if (deleteFile) runCatching { File(task.filePath).delete() }
    }

    fun play(task: DownloadTask, onOpen: (Uri, String) -> Unit) {
        if (task.status == DownloadStatus.COMPLETED && File(task.filePath).exists()) {
            onOpen(Uri.fromFile(File(task.filePath)), task.fileName)
        }
    }

    private fun enqueue(id: String) {
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_TASK_ID to id))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .addTag("video-download")
            .build()
        workManager.enqueueUniqueWork(workName(id), ExistingWorkPolicy.REPLACE, request)
    }

    private fun workName(id: String) = "video-download-$id"
}
