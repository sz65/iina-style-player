package com.iinastyle.player.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

private val IinaDarkColors = darkColorScheme(
    primary = IinaAccent,
    onPrimary = Color.White,
    background = IinaBackground,
    onBackground = IinaOnSurface,
    surface = IinaSurface,
    onSurface = IinaOnSurface,
    surfaceVariant = IinaSurfaceVariant,
    onSurfaceVariant = IinaOnSurfaceMuted,
    outline = IinaDivider,
)

val IinaShapes = Shapes(
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
)

@Composable
fun IinaTheme(content: @Composable () -> Unit) {
    // IINA 只有暗色观感，这里忽略系统浅色，保持与桌面端一致。
    MaterialTheme(
        colorScheme = IinaDarkColors,
        shapes = IinaShapes,
        typography = IinaTypography,
        content = content,
    )
}
