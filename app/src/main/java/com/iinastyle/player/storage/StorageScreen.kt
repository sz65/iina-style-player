package com.iinastyle.player.storage

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iinastyle.player.download.DownloadNames
import com.iinastyle.player.download.DownloadStatus
import com.iinastyle.player.download.DownloadTask
import com.iinastyle.player.download.DownloadViewModel
import com.iinastyle.player.ui.glass.AmbientBackground
import com.iinastyle.player.ui.glass.GlassCard
import com.iinastyle.player.ui.theme.IinaAccent
import com.iinastyle.player.ui.theme.IinaOnSurface
import com.iinastyle.player.ui.theme.IinaSuccess
import kotlinx.coroutines.launch
import java.io.File

private data class ConfirmAction(val title: String, val text: String, val action: () -> Unit)

@Composable
fun StorageScreen(
    storageViewModel: StorageViewModel,
    downloadViewModel: DownloadViewModel,
    onDeleteTask: suspend (DownloadTask) -> Unit,
) {
    val state by storageViewModel.state.collectAsStateWithLifecycle()
    val tasks by downloadViewModel.tasks.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf<ConfirmAction?>(null) }
    var exportTask by remember { mutableStateOf<DownloadTask?>(null) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/*")) { uri ->
        val task = exportTask
        if (uri != null && task != null) storageViewModel.exportVideo(task, uri)
        exportTask = null
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            storageViewModel.consumeMessage()
        }
    }
    LaunchedEffect(Unit) { storageViewModel.refresh() }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, containerColor = Color.Transparent) { padding ->
        Surface(color = Color.Transparent, contentColor = IinaOnSurface, modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.fillMaxSize()) {
                AmbientBackground()
                LazyColumn(
                    modifier = Modifier.fillMaxSize().statusBarsPadding().padding(padding).padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Text("存储管理", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(top = 18.dp))
                        Text(
                            "查看视频占用、导出文件并清理独立缓存",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    item {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Storage, contentDescription = null, tint = IinaAccent)
                                Spacer(Modifier.height(4.dp))
                                Column(modifier = Modifier.padding(start = 12.dp)) {
                                    Text("总占用", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(DownloadNames.formatBytes(state.usage.totalBytes), style = MaterialTheme.typography.titleLarge)
                                }
                            }
                        }
                    }
                    item {
                        CategoryCard(
                            title = "离线字幕包",
                            bytes = state.usage.subtitleBytes,
                            actionText = "清理",
                            onAction = {
                                confirm = ConfirmAction("清理离线字幕包？", "不会影响视频文件，下次播放将重新生成字幕。") {
                                    storageViewModel.clearSubtitlePackages()
                                }
                            },
                        )
                    }
                    item {
                        CategoryCard(
                            title = "翻译缓存",
                            bytes = state.usage.translationBytes,
                            actionText = "清理",
                            onAction = {
                                confirm = ConfirmAction("清理翻译缓存？", "保留 ASR 原文和字幕包，后续翻译会重新调用接口。") {
                                    storageViewModel.clearTranslations()
                                }
                            },
                        )
                    }
                    item {
                        CategoryCard(
                            title = "Gopeed 暂存",
                            bytes = state.usage.temporaryBytes,
                            actionText = "清理",
                            onAction = {
                                confirm = ConfirmAction("清理 Gopeed 暂存？", "不会删除引擎任务数据库；进行中的下载可能重新创建暂存文件。") {
                                    storageViewModel.clearTemporary()
                                }
                            },
                        )
                    }
                    item {
                        CategoryCard(title = "Gopeed 引擎数据", bytes = state.usage.engineBytes, actionText = "由任务管理", onAction = null)
                    }
                    item {
                        Text(
                            "视频文件 ${tasks.size}",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
                        )
                    }
                    items(tasks, key = { it.id }) { task ->
                        GlassCard(modifier = Modifier.fillMaxWidth(), elevation = 10.dp) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Folder, contentDescription = null, tint = IinaSuccess)
                                    Text(
                                        task.fileName,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(start = 12.dp),
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        "${DownloadNames.formatBytes(File(task.filePath).takeIf { it.exists() }?.length() ?: task.downloadedBytes)} · ${task.status.name}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (task.status == DownloadStatus.COMPLETED) {
                                        CompactStorageAction("导出", Icons.Default.Download) {
                                            exportTask = task
                                            exporter.launch(task.fileName)
                                        }
                                    }
                                    CompactStorageAction("删除", Icons.Default.DeleteOutline) {
                                        confirm = ConfirmAction("删除这个视频？", "将同时删除下载任务和当前播放文件，此操作不可撤销。") {
                                            scope.launch { onDeleteTask(task) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(20.dp)) }
                }
            }
        }
    }

    confirm?.let { action ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(action.title) },
            text = { Text(action.text) },
            confirmButton = {
                TextButton(onClick = {
                    action.action()
                    confirm = null
                }) { Text("确认", color = IinaAccent) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun CompactStorageAction(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = text, tint = IinaAccent, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(3.dp))
        Text(text, color = IinaAccent, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun CategoryCard(title: String, bytes: Long, actionText: String, onAction: (() -> Unit)?) {
    GlassCard(modifier = Modifier.fillMaxWidth(), elevation = 10.dp) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(DownloadNames.formatBytes(bytes), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (onAction != null) {
                TextButton(onClick = onAction) { Text(actionText, color = IinaAccent) }
            } else {
                Text(actionText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
