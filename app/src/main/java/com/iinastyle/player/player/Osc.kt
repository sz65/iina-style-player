package com.iinastyle.player.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicNone
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.iinastyle.player.subtitle.SubtitleParser
import com.iinastyle.player.ui.theme.IinaAccent
import com.iinastyle.player.ui.theme.IinaOscScrim

@Composable
fun Osc(
    visible: Boolean,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
    speed: Float,
    subtitlesEnabled: Boolean,
    translationEnabled: Boolean,
    liveTranscribing: Boolean,
    onToggleLiveTranscription: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onSpeedClick: () -> Unit,
    onToggleSubtitles: () -> Unit,
    onToggleTranslation: () -> Unit,
    onOpenSidebar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 3 },
        exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { it / 3 },
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            shape = MaterialTheme.shapes.large,
            color = IinaOscScrim,
            tonalElevation = 0.dp,
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${SubtitleParser.formatTime(positionMs)} / ${SubtitleParser.formatTime(durationMs)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.75f),
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(onClick = onSpeedClick) {
                        Text(
                            text = "${speed}x",
                            style = MaterialTheme.typography.labelMedium,
                            color = IinaAccent,
                        )
                    }
                }
                IinaProgressBar(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    bufferedMs = bufferedMs,
                    onSeek = onSeek,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    IconButton(onClick = onTogglePlay) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "暂停" else "播放",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    IconButton(onClick = onToggleLiveTranscription) {
                        Icon(
                            if (liveTranscribing) Icons.Default.Mic else Icons.Default.MicNone,
                            contentDescription = if (liveTranscribing) "停止语音识别" else "语音识别字幕",
                            tint = if (liveTranscribing) IinaAccent else Color.White,
                        )
                    }
                    IconButton(onClick = onToggleSubtitles) {
                        Icon(
                            Icons.Default.ClosedCaption,
                            contentDescription = "字幕",
                            tint = if (subtitlesEnabled) IinaAccent else Color.White.copy(alpha = 0.5f),
                        )
                    }
                    IconButton(onClick = onToggleTranslation) {
                        Icon(
                            Icons.Default.Translate,
                            contentDescription = "翻译",
                            tint = if (translationEnabled) IinaAccent else Color.White.copy(alpha = 0.5f),
                        )
                    }
                    IconButton(onClick = onOpenSidebar) {
                        Icon(Icons.Default.Menu, contentDescription = "侧边栏", tint = Color.White)
                    }
                }
            }
        }
    }
}
