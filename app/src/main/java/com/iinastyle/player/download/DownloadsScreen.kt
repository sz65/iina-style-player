package com.iinastyle.player.download

import android.Manifest
import android.os.Build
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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iinastyle.player.ui.glass.AmbientBackground
import com.iinastyle.player.ui.glass.GlassCard
import com.iinastyle.player.ui.theme.IinaAccent
import com.iinastyle.player.ui.theme.IinaDeepGreen
import com.iinastyle.player.ui.theme.IinaOnSurface
import com.iinastyle.player.ui.theme.IinaSuccess

@Composable
fun DownloadsScreen(
    viewModel: DownloadViewModel,
    onPlay: (DownloadTask) -> Unit,
    onSniff: (String) -> Unit,
) {
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    var url by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }
    var tab by remember { mutableIntStateOf(0) }
    val active = tasks.filter { it.status != DownloadStatus.COMPLETED }
    val completed = tasks.filter { it.status == DownloadStatus.COMPLETED }
    val visibleTasks = if (tab == 0) active else completed

    Surface(color = Color.Transparent, contentColor = IinaOnSurface, modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            AmbientBackground()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp),
            ) {
                Text(
                    "下载",
                    style = MaterialTheme.typography.headlineLarge,
                    modifier = Modifier.padding(top = 18.dp),
                )
                Text(
                    "HTTP / HTTPS / magnet / m3u8 · 下载与自动转 MP4",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(20.dp))
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("新建下载任务", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(10.dp))
                        TextField(
                            value = url,
                            onValueChange = { url = it; validationError = null },
                            placeholder = { Text("粘贴视频直链、magnet 或 m3u8 地址") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color(0x8026322D),
                                unfocusedContainerColor = Color(0x66202A26),
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                cursorColor = IinaAccent,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        validationError?.let {
                            Text(it, color = IinaAccent, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                        }
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = {
                                val error = viewModel.add(url)
                                validationError = error
                                if (error == null) url = ""
                            },
                            enabled = url.isNotBlank(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = IinaAccent, contentColor = IinaDeepGreen),
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("开始下载", fontWeight = FontWeight.SemiBold)
                        }
                        TextButton(
                            onClick = { onSniff(url.trim()) },
                            enabled = DownloadNames.isSupportedUrl(url) && !DownloadNames.isMagnet(url),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("没有下载按钮？打开网页嗅探", color = IinaAccent) }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SegmentedItem("进行中 ${active.size}", tab == 0, Modifier.weight(1f)) { tab = 0 }
                    SegmentedItem("已完成 ${completed.size}", tab == 1, Modifier.weight(1f)) { tab = 1 }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (visibleTasks.isEmpty()) {
                        item { EmptyDownloads(completed = tab == 1) }
                    }
                    items(visibleTasks, key = { it.id }) { task ->
                        DownloadTaskCard(
                            task = task,
                            onPause = { viewModel.pause(task.id) },
                            onResume = { viewModel.resume(task.id) },
                            onDelete = { viewModel.delete(task) },
                            onPlay = { onPlay(task) },
                        )
                    }
                    item { Spacer(Modifier.height(20.dp)) }
                }
            }
        }
    }
}

@Composable
private fun SegmentedItem(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = if (selected) IinaDeepGreen else Color.Transparent,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier,
    ) {
        Text(
            text,
            color = if (selected) IinaAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(vertical = 10.dp),
        )
    }
}

@Composable
private fun DownloadTaskCard(
    task: DownloadTask,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDelete: () -> Unit,
    onPlay: () -> Unit,
) {
    GlassCard(modifier = Modifier.fillMaxWidth(), elevation = 12.dp) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = IinaDeepGreen, shape = RoundedCornerShape(10.dp)) {
                    Icon(
                        when {
                            task.status == DownloadStatus.COMPLETED -> Icons.Default.CheckCircle
                            task.status == DownloadStatus.FAILED -> Icons.Default.ErrorOutline
                            task.isHls -> Icons.Default.Autorenew
                            task.isBt -> Icons.Default.Link
                            else -> Icons.Default.Download
                        },
                        contentDescription = null,
                        tint = if (task.status == DownloadStatus.FAILED) IinaAccent else IinaSuccess,
                        modifier = Modifier.padding(8.dp).size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    task.fileName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                when (task.status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> IconButton(onClick = onPause) {
                        Icon(Icons.Default.Pause, contentDescription = "暂停", tint = IinaAccent)
                    }
                    DownloadStatus.COMPLETED -> IconButton(onClick = onPlay) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "播放", tint = IinaAccent)
                    }
                    DownloadStatus.CONVERTING -> IconButton(onClick = {}, enabled = false) {
                        Icon(Icons.Default.Autorenew, contentDescription = "正在转换", tint = IinaAccent)
                    }
                    else -> IconButton(onClick = onResume) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "继续", tint = IinaAccent)
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "删除", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(
                when {
                    task.isHls -> "HLS · "
                    task.isBt -> "BT · "
                    else -> ""
                } + (task.error ?: when (task.status) {
                    DownloadStatus.DOWNLOADING -> if (task.downloadedBytes == 0L) "Worker 已启动 · 等待数据" else "下载中"
                    DownloadStatus.QUEUED -> if (task.stage == "probing") {
                        "正在连接服务器…"
                    } else {
                        "系统调度中 · ${task.workState.ifBlank { "ENQUEUED" }}"
                    }
                    DownloadStatus.PAUSED -> "已暂停 · 可断点续传"
                    DownloadStatus.CONVERTING -> "正在转换为 MP4 · 无损封装"
                    DownloadStatus.COMPLETED -> if (task.isHls) "已完成 · MP4 · 点击播放" else "已完成 · 点击播放"
                    DownloadStatus.CANCELED -> "已取消"
                    DownloadStatus.FAILED -> task.error ?: "下载失败"
                }),
                style = MaterialTheme.typography.bodySmall,
                color = if (task.status == DownloadStatus.FAILED || task.error != null) IinaAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            if (task.status == DownloadStatus.CONVERTING) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(progress = task.progress, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(6.dp))
            Row {
                Text(
                    "${DownloadNames.formatBytes(task.downloadedBytes)} / ${DownloadNames.formatBytes(task.totalBytes)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                if (task.bytesPerSecond > 0) {
                    Text(
                        "${DownloadNames.formatBytes(task.bytesPerSecond)}/s",
                        style = MaterialTheme.typography.labelMedium,
                        color = IinaAccent,
                    )
                } else if (task.totalBytes > 0) {
                    Text(
                        "${(task.progress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = IinaAccent,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyDownloads(completed: Boolean) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Default.Download, contentDescription = null, tint = IinaAccent, modifier = Modifier.size(32.dp))
            Spacer(Modifier.height(12.dp))
            Text(if (completed) "还没有完成的下载" else "没有进行中的任务", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            Text(
                if (completed) "下载完成后可离线播放并生成字幕" else "粘贴一个视频直链即可开始",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
