package com.iinastyle.player.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val IinaDarkColors = darkColorScheme(
    primary = IinaAccent,
    onPrimary = IinaDeepGreen,
    primaryContainer = IinaDeepGreen,
    onPrimaryContainer = IinaCream,
    background = IinaBackground,
    onBackground = IinaOnSurface,
    surface = IinaSurface,
    onSurface = IinaOnSurface,
    surfaceVariant = IinaSurfaceVariant,
    onSurfaceVariant = IinaOnSurfaceMuted,
    outline = IinaDivider,
)

/** iOS Inset Grouped 的连续弧度：分组 18dp，输入与按钮 14dp，浮层 24dp。 */
val IinaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun IinaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = IinaDarkColors,
        shapes = IinaShapes,
        typography = IinaTypography,
        content = content,
    )
}
