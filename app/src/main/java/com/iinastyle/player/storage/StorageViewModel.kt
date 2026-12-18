package com.iinastyle.player.storage

import android.app.Application
import android.net.Uri
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.iinastyle.player.download.DownloadTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class StorageUiState(
    val usage: StorageUsage = StorageUsage(),
    val loading: Boolean = false,
    val message: String? = null,
)

class StorageViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(StorageUiState(loading = true))
    val state: StateFlow<StorageUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val usage = withContext(Dispatchers.IO) {
                val app = getApplication<Application>()
                val normalDownloads = File(
                    app.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: app.filesDir,
                    "downloads",
                )
                val gopeedDownloads = File(app.filesDir, "gopeed-downloads")
                StorageUsage(
                    videosBytes = StorageFiles.bytesOf(normalDownloads) + StorageFiles.bytesOf(gopeedDownloads),
                    subtitleBytes = StorageFiles.bytesOf(File(app.filesDir, "subtitle_packages")),
                    translationBytes = StorageFiles.bytesOf(File(app.filesDir, "translations")),
                    engineBytes = StorageFiles.bytesOf(File(app.filesDir, "gopeed")),
                    temporaryBytes = StorageFiles.bytesOf(File(app.cacheDir, "gopeed")),
                )
            }
            _state.update { it.copy(usage = usage, loading = false) }
        }
    }

    fun clearSubtitlePackages() = clearDirectory("subtitle_packages", "离线字幕包已清理")

    fun clearTranslations() = clearDirectory("translations", "翻译缓存已清理")

    fun clearTemporary() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { StorageFiles.clearContents(File(getApplication<Application>().cacheDir, "gopeed")) }
            _state.update { it.copy(message = "Gopeed 暂存已清理") }
            refresh()
        }
    }

    private fun clearDirectory(name: String, message: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { StorageFiles.clearContents(File(getApplication<Application>().filesDir, name)) }
            _state.update { it.copy(message = message) }
            refresh()
        }
    }

    fun exportVideo(task: DownloadTask, destination: Uri) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val source = File(task.filePath)
                    if (!source.exists()) error("视频文件不存在")
                    val output = getApplication<Application>().contentResolver.openOutputStream(destination)
                        ?: error("无法打开导出位置")
                    output.use { target -> source.inputStream().use { input -> input.copyTo(target) } }
                }
            }.onSuccess {
                _state.update { it.copy(message = "视频已导出到所选位置") }
            }.onFailure { error ->
                _state.update { it.copy(message = "导出失败: ${error.message}") }
            }
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }
}
