package me.rrmm.guoduo.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ink.pengfei.lvguo.App

/** 外观：跟随系统 / 白天 / 夜晚（默认夜晚），同 iOS HGAppearance */
enum class Appearance(val id: String, val title: String) {
    System("system", "跟随系统"), Light("light", "白天"), Dark("dark", "夜晚");

    companion object {
        private const val KEY = "appearance"
        var current by mutableStateOf(App.prefs().getString(KEY, null).let { id -> entries.firstOrNull { it.id == id } ?: Dark })
            private set
        fun set(a: Appearance) { current = a; App.prefs().edit().putString(KEY, a.id).apply() }

        /** 现在该不该用夜晚色（跟随系统时看系统） */
        @Composable @ReadOnlyComposable
        fun dark(): Boolean = when (current) { System -> isSystemInDarkTheme(); Light -> false; Dark -> true }
    }
}

/** 当前这块界面用夜晚色还是白天色；播放页和专辑架一直是夜晚（见 AppRoot） */
val LocalDark = staticCompositionLocalOf { true }

@Composable @ReadOnlyComposable
private fun pick(light: Long, dark: Long): Color = Color(if (LocalDark.current) dark else light)

/**
 * 单一红色强调；夜晚冷炭底、白天浅灰白底，数值与 iOS 版 HGTheme 一致。页面里不写死颜色。
 * 随外观变的写成取值函数，按所在界面取；画面上的（onMedia、glass、专辑架、胶囊）不随外观变。
 */
object GD {
    /** 奈飞首页滚动后顶栏的底色 */
    val headerBar: Color @Composable @ReadOnlyComposable get() = pick(0xFFFAFAFA, 0xFF232323)
    val bg: Color @Composable @ReadOnlyComposable get() = pick(0xFFF5F5F7, 0xFF0F0F12)
    val surface: Color @Composable @ReadOnlyComposable get() = pick(0xFFFFFFFF, 0xFF1C1C1F)
    val surfaceHigh: Color @Composable @ReadOnlyComposable get() = pick(0xFFE6E6EB, 0xFF29292E)
    val accent = Color(0xFFED3B45)
    /** 看过的集：浅灰，跟没看过的分得开 */
    val watchedText: Color @Composable @ReadOnlyComposable get() = pick(0xFFADADAD, 0xFF7A7A7A)
    val text: Color @Composable @ReadOnlyComposable get() = pick(0xFF121212, 0xFFF5F5F5)
    val text2: Color @Composable @ReadOnlyComposable get() = pick(0xFF616161, 0xFF9E9E9E)
    val text3: Color @Composable @ReadOnlyComposable get() = pick(0xFF949494, 0xFF6B6B6B)
    val scrim = Color(0x99000000)
    /** 画面上的玻璃按钮（右侧栏、返回键） */
    val glass = Color(0x70202024)
    val glassStroke = Color(0x24FFFFFF)
    /** 盖在画面上的大面板（选集）：比 glass 实得多，底下的字幕、剧名不能透上来跟集数打架 */
    val panelGlass = Color(0xF217171A)
    /** 主菜单胶囊：垫在页面内容上（不是视频上），比 glass 实一些，海报从底下过时图标还看得清 */
    val tabGlass = Color(0xD12E2E33)
    val tabSelected = Color(0x8C000000)
    /** 面板里的方块按钮：没选中 / 选中（同 iOS tileOff / tileOn 夜晚值） */
    val tileOff: Color @Composable @ReadOnlyComposable get() = pick(0x0F000000, 0x1AFFFFFF)
    val tileOffStroke: Color @Composable @ReadOnlyComposable get() = pick(0x14000000, 0x14FFFFFF)
    val tileOn: Color @Composable @ReadOnlyComposable get() = pick(0xE01A1A1A, 0xEBFFFFFF)
    val tileOnText: Color @Composable @ReadOnlyComposable get() = pick(0xFFFFFFFF, 0xFF000000)
    val warning = Color(0xFFFFC53D)
    val onMedia = Color(0xFFFFFFFF)
    val onMedia2 = Color(0xCCFFFFFF)
    /** 半折叠下半屏（触控板）的底 */
    val console = Color(0xFF09090B)
    val panel: Color @Composable @ReadOnlyComposable get() = pick(0xFFFFFFFF, 0xFF1C1C1F)
    /** 设置页每行左边的小方块图标底色、开关的绿（同 iOS 系统色的夜晚值） */
    val settingGray = Color(0xFF8E8E93)
    val settingOrange: Color @Composable @ReadOnlyComposable get() = pick(0xFFFF9500, 0xFFFF9F0A)
    val settingGreen: Color @Composable @ReadOnlyComposable get() = pick(0xFF34C759, 0xFF30D158)
    val settingRed: Color @Composable @ReadOnlyComposable get() = pick(0xFFFF3B30, 0xFFFF453A)
    val settingBlue: Color @Composable @ReadOnlyComposable get() = pick(0xFF007AFF, 0xFF0A84FF)
    val toggleOn: Color @Composable @ReadOnlyComposable get() = pick(0xFF34C759, 0xFF30D158)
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
fun GuoDuoTheme(content: @Composable () -> Unit) = Themed(Appearance.dark(), content)

@Composable
fun Themed(dark: Boolean, content: @Composable () -> Unit) = CompositionLocalProvider(LocalDark provides dark) {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    MaterialTheme(
        colorScheme = base.copy(
            primary = GD.accent,
            onPrimary = GD.onMedia,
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
