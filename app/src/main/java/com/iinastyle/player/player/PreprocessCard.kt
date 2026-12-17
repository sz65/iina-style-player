package com.iinastyle.player.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.iinastyle.player.asr.PreprocessState
import com.iinastyle.player.subtitle.SubtitleParser
import com.iinastyle.player.ui.theme.IinaAccent
import com.iinastyle.player.ui.theme.IinaSuccess
import com.iinastyle.player.ui.theme.IinaSurface

@Composable
fun PreprocessCard(
    state: PreprocessState,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!state.running && !state.completed && state.error == null) return
    Card(
        modifier = modifier.fillMaxWidth().padding(20.dp),
        colors = CardDefaults.cardColors(containerColor = IinaSurface),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                when {
                    state.running -> "正在生成整部字幕"
                    state.completed -> "整部字幕已就绪"
                    else -> "生成未完成"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    state.running -> "识别完成后会自动挂载，观看时不再调用 ASR"
                    state.completed -> "原文已保存到离线字幕包，翻译进度可在字幕栏查看"
                    else -> state.error.orEmpty()
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (state.error != null) IinaAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.running) {
                Spacer(Modifier.height(14.dp))
                LinearProgressIndicator(progress = state.progress, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Text(
                    "${SubtitleParser.formatTime(state.audioPositionMs)} / ${SubtitleParser.formatTime(state.durationMs)}" +
                        " · 已识别 ${state.recognizedCount} 段",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(modifier = Modifier.align(Alignment.End)) {
                if (state.running) {
                    TextButton(onClick = onCancel) { Text("取消") }
                    Spacer(Modifier.width(8.dp))
                } else {
                    Text(
                        if (state.completed) "✓" else "",
                        color = IinaSuccess,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
            }
        }
    }
}
