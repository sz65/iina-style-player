package com.iinastyle.player.download

import android.app.Application
import android.net.Uri
import android.os.Environment
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Observer
import androidx.lifecycle.viewModelScope
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

class DownloadViewModel(application: Application) : AndroidViewModel(application) {
    private val store = DownloadTaskStore(application)
    private val workManager = WorkManager.getInstance(application)
    private val engine = GopeedEngine(application)
    private val probe = HttpDownloadProbe()
    private val workObservers = mutableMapOf<String, Pair<androidx.lifecycle.LiveData<WorkInfo>, Observer<WorkInfo>>()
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
                probeAndEnqueue(id)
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
        if (task?.usesGopeed == true) enqueue(id) else probeAndEnqueue(id)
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

    private suspend fun probeAndEnqueue(id: String) {
        val task = store.tasks.value.firstOrNull { it.id == id } ?: return
        store.update(id) { it.copy(stage = "probing", status = DownloadStatus.QUEUED, error = null) }
        runCatching { probe.probe(task) }
            .onSuccess { total ->
                store.update(id) {
                    it.copy(totalBytes = total, stage = "queued", status = DownloadStatus.QUEUED, error = null)
                }
                enqueue(id)
            }
            .onFailure { error ->
                Log.e(TAG, "probe failed id=$id", error)
                store.update(id) {
                    it.copy(
                        status = DownloadStatus.FAILED,
                        stage = "failed",
                        error = "连接探测失败: ${error.message}",
                    )
                }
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
        viewModelScope.launch {
            store.update(id) { it.copy(workState = "ENQUEUED", error = null) }
        }
        observeWork(id, request)
        scheduleWatchdog(id)
    }

    private fun observeWork(id: String, request: androidx.work.OneTimeWorkRequest) {
        workObservers.remove(id)?.let { (liveData, oldObserver) -> liveData.removeObserver(oldObserver) }
        val liveData = workManager.getWorkInfoByIdLiveData(request.id)
        val observer = Observer<WorkInfo> { info ->
            if (info == null) return@Observer
            Log.i(TAG, "workState id=$id state=${info.state}")
            viewModelScope.launch {
                store.update(id) { it.copy(workState = info.state.name) }
            }
        }
        workObservers[id] = liveData to observer
        liveData.observeForever(observer)
    }

    private fun scheduleWatchdog(id: String) {
        viewModelScope.launch {
            delay(20_000)
            val queued = store.tasks.value.firstOrNull { it.id == id }
            if (queued?.status == DownloadStatus.QUEUED && queued.workState != "RUNNING") {
                store.update(id) {
                    it.copy(error = "系统调度已超过 20 秒，点击继续可重新调度")
                }
            }
            delay(40_000)
            val running = store.tasks.value.firstOrNull { it.id == id }
            if (running != null && running.workState == "RUNNING" && running.downloadedBytes == 0L &&
                (running.status == DownloadStatus.QUEUED || running.status == DownloadStatus.DOWNLOADING)
            ) {
                store.update(id) {
                    it.copy(error = "Worker 已启动，但尚未收到数据，请检查链接或网络")
                }
            }
        }
    }

    override fun onCleared() {
        for (entry in workObservers.values) {
            val liveData = entry.first
            val observer = entry.second
            runCatching { liveData.removeObserver(observer) }
        }
        workObservers.clear()
        super.onCleared()
    }

    private fun workName(id: String) = "video-download-$id"

    private companion object {
        const val TAG = "DownloadViewModel"
    }
}
