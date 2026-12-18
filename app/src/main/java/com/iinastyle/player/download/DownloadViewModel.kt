package com.iinastyle.player.download

import android.app.Application
import android.net.Uri
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

class DownloadViewModel(application: Application) : AndroidViewModel(application) {
    private val store = DownloadTaskStore(application)
    private val workManager = WorkManager.getInstance(application)
    private val engine = GopeedEngine(application)
    val tasks: StateFlow<List<DownloadTask>> = store.tasks

    init {
        viewModelScope.launch {
            store.initialize()
            // 进程重建后重新挂接 BT 进度 Worker，Gopeed 自身恢复未完成任务。
            store.tasks.value.filter { it.usesGopeed && it.isActive }.forEach { enqueue(it.id) }
        }
    }

    /** 返回校验错误；合法任务会立即进入队列。 */
    fun add(rawUrl: String, headers: Map<String, String> = emptyMap()): String? {
        if (!DownloadNames.isSupportedUrl(rawUrl)) return "请输入有效的 HTTP、HTTPS 或 magnet 链接"
        val id = UUID.randomUUID().toString()
        val name = DownloadNames.fromUrl(rawUrl)
        val directory = File(
            getApplication<Application>().getExternalFilesDir(Environment.DIRECTORY_MOVIES)
                ?: getApplication<Application>().filesDir,
            "downloads",
        )
        val isBt = DownloadNames.isMagnet(rawUrl)
        val isHls = !isBt && DownloadNames.isHlsUrl(rawUrl)
        val task = DownloadTask(
            id = id,
            url = rawUrl.trim(),
            fileName = name,
            filePath = if (isBt || isHls) File(directory, "$id.pending").path else File(directory, "${id.take(8)}-$name").path,
            protocol = if (isBt) "bt" else if (isHls) "hls" else "http",
            headers = headers,
        )
        viewModelScope.launch {
            store.upsert(task)
            if (isBt || isHls) {
                    runCatching { engine.createTask(task.url, task.headers) }
                    .onSuccess { engineId ->
                        store.update(id) { it.copy(engineTaskId = engineId) }
                        enqueue(id)
                    }
                    .onFailure { error ->
                        store.update(id) { it.copy(status = DownloadStatus.FAILED, error = error.message) }
                    }
            } else {
                enqueue(id)
            }
        }
        return null
    }

    fun pause(id: String) = viewModelScope.launch {
        val task = store.tasks.value.firstOrNull { it.id == id }
        store.update(id) { it.copy(status = DownloadStatus.PAUSED, bytesPerSecond = 0) }
        if (task?.usesGopeed == true) task.engineTaskId?.let { runCatching { engine.pause(it) } }
        workManager.cancelUniqueWork(workName(id))
    }

    fun resume(id: String) = viewModelScope.launch {
        val task = store.tasks.value.firstOrNull { it.id == id }
        store.update(id) { it.copy(status = DownloadStatus.QUEUED, error = null) }
        if (task?.usesGopeed == true && task.conversionState == "none") {
            task.engineTaskId?.let { runCatching { engine.resume(it) } }
        }
        enqueue(id)
    }

    fun cancel(id: String) = viewModelScope.launch {
        val task = store.tasks.value.firstOrNull { it.id == id }
        store.update(id) { it.copy(status = DownloadStatus.CANCELED, bytesPerSecond = 0) }
        if (task?.usesGopeed == true) task.engineTaskId?.let { runCatching { engine.pause(it) } }
        workManager.cancelUniqueWork(workName(id))
    }

    fun delete(task: DownloadTask, deleteFile: Boolean = true) = viewModelScope.launch {
        if (task.isBt || task.isHls) task.engineTaskId?.let { runCatching { engine.delete(it) } }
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
        val task = store.tasks.value.firstOrNull { it.id == id } ?: return
        val workerClass = if (task.usesGopeed) BtTaskWorker::class.java else DownloadWorker::class.java
        val request = androidx.work.OneTimeWorkRequest.Builder(workerClass)
            .setInputData(workDataOf(DownloadWorker.KEY_TASK_ID to id))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag("video-download")
            .build()
        workManager.enqueueUniqueWork(workName(id), ExistingWorkPolicy.REPLACE, request)
    }

    private fun workName(id: String) = "video-download-$id"
}
