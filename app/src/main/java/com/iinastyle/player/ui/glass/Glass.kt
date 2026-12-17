package com.iinastyle.player.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.iinastyle.player.ui.theme.IinaAccent
import com.iinastyle.player.ui.theme.IinaDeepGreen
import com.iinastyle.player.ui.theme.IinaOnSurface

private val GlassHighlight = Color(0x38FFFFFF)
private val GlassHighlightSoft = Color(0x16FFFFFF)
private val GlassTint = Color(0x2E24332D)
private val GlassTintDark = Color(0x5C101714)

/**
 * 跨 Android 版本可用的玻璃近似：半透明渐变、折射描边、局部高光与柔和阴影。
 * 真正的背景实时模糊在 API 31 以下没有统一的 View 级能力，因此不使用无效 blur 充当效果。
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = androidx.compose.material3.MaterialTheme.shapes.medium,
    elevation: Dp = 18.dp,
    strong: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val fill = if (strong) {
        Brush.linearGradient(
            listOf(Color(0xA633403A), Color(0x8A18231F), GlassTintDark),
        )
    } else {
        Brush.linearGradient(
            listOf(Color(0x4DFFFFFF), GlassTint, Color(0x38101814)),
        )
    }
    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                clip = false,
                ambientColor = Color(0x52000000),
                spotColor = Color(0x66000000),
            )
            .clip(shape)
            .background(fill)
            .border(
                width = 0.8.dp,
                brush = Brush.verticalGradient(
                    listOf(GlassHighlight, GlassHighlightSoft, Color(0x14FF7961)),
                ),
                shape = shape,
            )
            .drawBehind {
                // 左上角环境光模拟玻璃表面的反射，而非均匀铺一层灰色。
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x24FFFFFF), Color.Transparent),
                        center = Offset(size.width * 0.12f, 0f),
                        radius = size.width.coerceAtLeast(size.height) * 0.75f,
                    ),
                )
            },
        content = content,
    )
}

/** 页面底层的环境光：珊瑚橙与墨绿从两侧渗入，让上层玻璃有颜色可折射。 */
@Composable
fun AmbientBackground(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF08100E))
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(IinaAccent.copy(alpha = 0.18f), Color.Transparent),
                        center = Offset(size.width * 0.92f, size.height * 0.04f),
                        radius = size.width * 0.85f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(IinaDeepGreen.copy(alpha = 0.75f), Color.Transparent),
                        center = Offset(size.width * 0.05f, size.height * 0.82f),
                        radius = size.width * 1.15f,
                    ),
                )
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, IinaOnSurface.copy(alpha = 0.025f), Color.Transparent),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height),
                    ),
                )
            },
    )
}
