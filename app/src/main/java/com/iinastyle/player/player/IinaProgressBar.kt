package com.iinastyle.player.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.iinastyle.player.ui.theme.IinaAccent

/**
 * IINA 的三层进度条：2dp 轨道、6dp 半透明缓冲、3dp 播放进度。
 * 点击与拖动都按宽度比例换算时间，不依赖 Slider 的默认外观。
 */
@Composable
fun IinaProgressBar(
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var width by remember { mutableStateOf(0) }
    val duration = durationMs.coerceAtLeast(1L)

    fun positionAt(x: Float): Long =
        ((x / width.coerceAtLeast(1)).coerceIn(0f, 1f) * duration).toLong()

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(20.dp)
            .onSizeChanged { width = it.width }
            .pointerInput(durationMs) {
                detectTapGestures { offset -> onSeek(positionAt(offset.x)) }
            }
            .pointerInput(durationMs) {
                detectDragGestures { change, _ ->
                    change.consume()
                    onSeek(positionAt(change.position.x))
                }
            },
    ) {
        val centerY = size.height / 2
        fun bar(fraction: Float, height: Float, color: Color, dy: Float = 0f) {
            val w = size.width * fraction.coerceIn(0f, 1f)
            if (w <= 0f) return
            drawRoundRect(
                color = color,
                topLeft = Offset(0f, centerY - height / 2 + dy),
                size = Size(w, height),
                cornerRadius = CornerRadius(height / 2),
            )
        }
        bar(1f, 2.dp.toPx(), Color.White.copy(alpha = 0.18f))
        bar(bufferedMs.toFloat() / duration, 6.dp.toPx(), Color.White.copy(alpha = 0.22f))
        bar(positionMs.toFloat() / duration, 3.dp.toPx(), IinaAccent)
        val knobX = size.width * (positionMs.toFloat() / duration).coerceIn(0f, 1f)
        drawCircle(
            color = Color.White,
            radius = 4.dp.toPx(),
            center = Offset(knobX, centerY),
        )
    }
}
