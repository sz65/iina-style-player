package com.iinastyle.player.download

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class DownloadTaskStore(context: Context) {
    private val file = File(context.filesDir, "downloads/tasks.json").apply { parentFile?.mkdirs() }
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mutex = Mutex()
    private val initialized = AtomicBoolean(false)
    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

    suspend fun initialize() = withContext(Dispatchers.IO) {
        if (!initialized.compareAndSet(false, true)) return@withContext
        val saved = if (file.exists()) {
            runCatching { json.decodeFromString(ListSerializer(DownloadTask.serializer()), file.readText()) }.getOrDefault(emptyList())
        } else emptyList()
        _tasks.value = saved.sortedByDescending { it.createdAt }
    }

    suspend fun upsert(task: DownloadTask) = mutex.withLock {
        val updated = task.copy(updatedAt = System.currentTimeMillis())
        val next = (_tasks.value.filterNot { it.id == updated.id } + updated).sortedByDescending { it.createdAt }
        _tasks.value = next
        persist(next)
    }

    suspend fun update(id: String, transform: (DownloadTask) -> DownloadTask) {
        val task = _tasks.value.firstOrNull { it.id == id } ?: return
        upsert(transform(task))
    }

    suspend fun remove(id: String) = mutex.withLock {
        val next = _tasks.value.filterNot { it.id == id }
        _tasks.value = next
        persist(next)
    }

    private fun persist(tasks: List<DownloadTask>) {
        runCatching {
            val temp = File(file.parentFile, "tasks.json.tmp")
            temp.writeText(json.encodeToString(ListSerializer(DownloadTask.serializer()), tasks))
            if (!temp.renameTo(file)) temp.copyTo(file, overwrite = true)
            temp.delete()
        }
    }
}
