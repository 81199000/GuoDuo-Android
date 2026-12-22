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
    /** 画面上的玻璃按钮（右侧栏、返回键） */
    val glass = Color(0x70202024)
    val glassStroke = Color(0x24FFFFFF)
    /** 主菜单胶囊：垫在页面内容上（不是视频上），比 glass 实一些，海报从底下过时图标还看得清 */
    val tabGlass = Color(0xD12E2E33)
    val tabSelected = Color(0x8C000000)
    /** 面板里的方块按钮：没选中 / 选中（同 iOS tileOff / tileOn 夜晚值） */
    val tileOff = Color(0x1AFFFFFF)
    val tileOffStroke = Color(0x14FFFFFF)
    val tileOn = Color(0xEBFFFFFF)
    val tileOnText = Color(0xFF000000)
    val warning = Color(0xFFFFC53D)
    val onMedia = Color(0xFFFFFFFF)
    val onMedia2 = Color(0xCCFFFFFF)
    /** 半折叠下半屏（触控板）的底 */
    val console = Color(0xFF09090B)
    val panel = Color(0xFF1C1C1F)
    /** 设置页每行左边的小方块图标底色、开关的绿（同 iOS 系统色的夜晚值） */
    val settingGray = Color(0xFF8E8E93)
    val settingOrange = Color(0xFFFF9F0A)
    val settingGreen = Color(0xFF30D158)
    val settingRed = Color(0xFFFF453A)
    val settingBlue = Color(0xFF0A84FF)
    val toggleOn = Color(0xFF30D158)
    /** 专辑首页：黑玻璃台面底、毛笔金字三段金、热度小图标金、盒子没封面时的底、压暗用的墨 */
    val shelfBase = Color(0xFF060606)
    val shelfGoldLight = Color(0xFFFFEBB8)
    val shelfGold = Color(0xFFFFDB99)
    val shelfGoldDark = Color(0xFFE6B86B)
    val shelfIcon = Color(0xFFF2C780)
    val shelfCase = Color(0xFF292929)
    val ink = Color(0xFF000000)
    /** 关于页抖音卡的青、红 */
    val douyinCyan = Color(0xFF26F2ED)
    val douyinRed = Color(0xFFFF2B54)
    /** 下胶囊可选底色（同 iOS DYNavTint，取系统色的夜晚值） */
    val navBlack = Color(0xFF000000)
    val navWhite = Color(0xFFFFFFFF)
    val navGray = Color(0xFF8E8E93)
    val navRed = Color(0xFFFF453A)
    val navOrange = Color(0xFFFF9F0A)
    val navYellow = Color(0xFFFFD60A)
    val navGreen = Color(0xFF30D158)
    val navMint = Color(0xFF63E6E2)
    val navBlue = Color(0xFF0A84FF)
    val navIndigo = Color(0xFF5E5CE6)
    val navPurple = Color(0xFFBF5AF2)
    val navPink = Color(0xFFFF375F)
    val navCustom = Color(0xFF3A7BFF)
    /** 胶囊玻璃边的彩虹进度（同 iOS HGRainbowCapsuleView：九个色相、饱和 0.45、亮度 1） */
    val navRing: List<Color> = listOf(0f, 0.08f, 0.15f, 0.33f, 0.5f, 0.6f, 0.75f, 0.88f, 1f).map { Color.hsv((it % 1f) * 360f, 0.45f, 1f) }
    /** 手势说明卡：底下压暗 + 卡片 */
    val guideScrim = Color(0x8C000000)
    val guideCard = Color(0xEB1C1C1F)
    val guideIcon = Color(0x29FFFFFF)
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
