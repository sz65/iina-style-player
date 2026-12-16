package com.iinastyle.player.subtitle

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iinastyle.player.ui.theme.IinaAccent

/**
 * 对应桌面端 mpv 的 sub-text / secondary-sub-text 双轨显示：
 * 原文在上、译文在下，译文未就绪时只显示原文，不用占位符闪烁。
 */
@Composable
fun SubtitleOverlay(
    cue: SubtitleCue?,
    translated: String?,
    showOriginal: Boolean,
    showTranslation: Boolean,
    fontSizeSp: Int,
    bottomPadding: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = bottomPadding),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = cue != null,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
        ) {
            Surface(
                color = Color(0xD9111815),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (showOriginal && !cue?.text.isNullOrBlank()) {
                        Text(
                            text = cue!!.text,
                            color = Color.White,
                            fontSize = fontSizeSp.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = (fontSizeSp * 1.35f).sp,
                        )
                    }
                    if (showTranslation && !translated.isNullOrBlank()) {
                        Text(
                            text = translated,
                            color = if (showOriginal) IinaAccent else Color.White,
                            fontSize = fontSizeSp.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = (fontSizeSp * 1.35f).sp,
                            modifier = Modifier.padding(top = if (showOriginal) 2.dp else 0.dp),
                        )
                    }
                }
            }
        }
    }
}
