package com.iinastyle.player.sidebar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iinastyle.player.AudioTrackInfo
import com.iinastyle.player.subtitle.SubtitleParser
import com.iinastyle.player.subtitle.SubtitleState
import com.iinastyle.player.ui.glass.GlassCard
import com.iinastyle.player.ui.theme.IinaAccent
import com.iinastyle.player.ui.theme.IinaDivider
import com.iinastyle.player.ui.theme.IinaSuccess

@Composable
fun SidebarDrawer(
    visible: Boolean,
    subtitleState: SubtitleState,
    audioTracks: List<AudioTrackInfo>,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    onSelectTrack: (AudioTrackInfo) -> Unit,
    onStartTranslation: () -> Unit,
    onLoadSubtitle: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleLiveTranscription: () -> Unit,
    liveTranscribing: Boolean,
    offlineSubtitleLoaded: Boolean,
    onStartPreprocess: () -> Unit,
    drawerWidth: androidx.compose.ui.unit.Dp,
    fullScreen: Boolean,
    onExportSubtitle: () -> Unit,
    onCloseVideo: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    var tab by remember { mutableIntStateOf(0) }
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(onClick = onDismiss),
        )
        GlassCard(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(drawerWidth)
                .fillMaxHeight(),
            shape = if (fullScreen) {
                androidx.compose.foundation.shape.RoundedCornerShape(0.dp)
            } else {
                androidx.compose.foundation.shape.RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
            },
            strong = true,
            elevation = 24.dp,
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.weight(1f)) {
                        TabRow(
                            selectedTabIndex = tab,
                            containerColor = Color.Transparent,
                            contentColor = IinaAccent,
                        ) {
                            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("字幕") })
                            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("音轨") })
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "关闭字幕面板", tint = IinaAccent)
                    }
                }
                HorizontalDivider(color = IinaDivider, thickness = 1.dp)
                Box(modifier = Modifier.weight(1f)) {
                    when (tab) {
                        0 -> SubtitlePane(
                            state = subtitleState,
                            positionMs = positionMs,
                            onSeek = onSeek,
                            onStartTranslation = onStartTranslation,
                        )
                        else -> AudioTrackPane(audioTracks, onSelectTrack)
                    }
                }
                HorizontalDivider(color = IinaDivider, thickness = 0.5.dp)
                if (offlineSubtitleLoaded) {
                    Text(
                        "离线字幕已启用 · 已识别区间自动跳过",
                        style = MaterialTheme.typography.bodySmall,
                        color = IinaSuccess,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    TextButton(onClick = onLoadSubtitle) { Text("加载字幕") }
                    TextButton(onClick = onToggleLiveTranscription) {
                        Text(if (liveTranscribing) "停止识别" else "语音转字幕")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    TextButton(onClick = onExportSubtitle) { Text("导出 SRT") }
                    TextButton(onClick = onOpenSettings) { Text("设置") }
                    TextButton(onClick = onCloseVideo) { Text("首页") }
                }
                TextButton(onClick = onStartPreprocess, modifier = Modifier.fillMaxWidth()) {
                    Text("生成整部字幕（推荐）")
                }
            }
        }
    }
}

@Composable
private fun SubtitlePane(
    state: SubtitleState,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    onStartTranslation: () -> Unit,
) {
    val listState = rememberLazyListState()
    val activeIndex = state.cues.indexOfLast { it.startMs <= positionMs }
    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0) listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0))
    }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (state.isTranslating) "翻译中 ${state.translatedCount}/${state.cues.size}"
                else "${state.cues.size} 条字幕",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onStartTranslation) { Text("翻译全部") }
        }
        if (state.cues.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("尚未加载字幕", color = Color.White.copy(alpha = 0.6f))
            }
            return@Column
        }
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            items(state.cues, key = { it.index }) { cue ->
                val active = cue.contains(positionMs)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (active) IinaAccent.copy(alpha = 0.18f) else Color.Transparent)
                        .clickable { onSeek(cue.startMs) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = SubtitleParser.formatTime(cue.startMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = IinaAccent,
                    )
                    Text(
                        text = cue.text,
                        color = Color.White,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    state.translations[cue.index]?.let {
                        Text(
                            text = it,
                            color = Color.White.copy(alpha = 0.65f),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioTrackPane(
    tracks: List<AudioTrackInfo>,
    onSelect: (AudioTrackInfo) -> Unit,
) {
    if (tracks.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("未检测到多音轨", color = Color.White.copy(alpha = 0.6f))
        }
        return
    }
    LazyColumn {
        items(tracks, key = { it.index }) { track ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(track) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Text(
                    text = track.label,
                    color = if (track.selected) IinaAccent else Color.White,
                    modifier = Modifier.weight(1f),
                )
                if (track.selected) Text("✓", color = IinaAccent)
            }
        }
    }
}
