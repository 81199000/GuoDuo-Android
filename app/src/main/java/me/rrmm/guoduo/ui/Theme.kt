package me.rrmm.guoduo.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** 冷炭底 + 单一红色强调，数值与 iOS 版 HGTheme 的夜晚外观一致。页面里不写死颜色。 */
object GD {
    val bg = Color(0xFF0F0F12)
    val surface = Color(0xFF1C1C1F)
    val surfaceHigh = Color(0xFF29292E)
    val accent = Color(0xFFED3B45)
    val text = Color(0xFFF5F5F5)
    val text2 = Color(0xFF9E9E9E)
    val text3 = Color(0xFF6B6B6B)
    val scrim = Color(0x99000000)
    val radius = 10.dp
    val radiusSmall = 6.dp
}

@Composable
fun GuoDuoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = GD.accent,
            onPrimary = Color.White,
            secondary = GD.accent,
            background = GD.bg,
            onBackground = GD.text,
            surface = GD.bg,
            onSurface = GD.text,
            surfaceVariant = GD.surfaceHigh,
            onSurfaceVariant = GD.text2,
            surfaceContainer = GD.surface,
            surfaceContainerHigh = GD.surfaceHigh,
            surfaceContainerLow = GD.surface,
            outline = GD.text3,
            outlineVariant = GD.surfaceHigh,
        ),
        content = content,
    )
}
