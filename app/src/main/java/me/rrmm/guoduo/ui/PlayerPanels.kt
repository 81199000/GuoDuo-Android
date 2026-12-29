package me.rrmm.guoduo.ui

import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SubtitlesOff
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.CropPortrait
import androidx.compose.material.icons.filled.DoNotTouch
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.data.Comment
import me.rrmm.guoduo.data.PlayItem
import me.rrmm.guoduo.data.readable
import me.rrmm.guoduo.player.SleepTimer
import kotlin.math.abs

val RATES = listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 3f)

// MARK: 方块按钮（「更多」面板和触控板共用）

@Composable
fun Modifier.tile(on: Boolean, radius: androidx.compose.ui.unit.Dp = GD.radius): Modifier {
    val shape = RoundedCornerShape(radius)
    return if (on) clip(shape).background(GD.tileOn) else clip(shape).background(GD.tileOff).border(0.5.dp, GD.tileOffStroke, shape)
}

/** 第一行的宽按钮：点赞 / 评论 / 收藏 */
@Composable
fun WideButton(icon: ImageVector, title: String, modifier: Modifier = Modifier, tint: Color = GD.text, onClick: () -> Unit) {
    Row(
        modifier.height(52.dp).tile(false).clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(title, color = GD.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
fun SocialRow(ui: PlayerUi, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (ui.social) {
            WideButton(if (ui.liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, ui.likeLabel, Modifier.weight(1f), if (ui.liked) GD.accent else GD.text) { ui.toggleLike() }
            WideButton(Icons.Outlined.Sms, ui.commentLabel, Modifier.weight(1f)) { ui.more = false; ui.comments = true }
        }
        WideButton(if (ui.favorite) Icons.Filled.Star else Icons.Filled.StarBorder, if (ui.favorite) "已收藏" else "收藏", Modifier.weight(1f), if (ui.favorite) GD.warning else GD.text) { ui.toggleFavorite() }
    }
}

/** 选项药丸（清晰度 / 倍速的各档） */
@Composable
private fun Option(text: String, on: Boolean, onClick: () -> Unit) {
    Text(
        text, color = if (on) GD.tileOnText else GD.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1,
        modifier = Modifier.tile(on, 18.dp).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

/** 清晰度 / 倍速点开后展开的选项块 */
@Composable
fun SubPanel(ui: PlayerUi, sub: MoreSub, modifier: Modifier = Modifier, maxHeight: Dp = Dp.Unspecified, console: Boolean = false) {
    if (sub == MoreSub.Danmaku) { DanmakuOptions(modifier, maxHeight, console); return }
    if (sub == MoreSub.Sleep) { SleepOptions(modifier); return }
    Column(modifier.fillMaxWidth().tile(false).padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (sub == MoreSub.Quality) "清晰度" else "倍速", color = GD.text2, fontSize = 12.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (sub) {
                MoreSub.Quality -> {
                    Option("自动", ui.quality == "auto") { ui.pickQuality("auto") }
                    // 只列这一集这台机器真能播的档；选的那档这一集没有时，实际播的那档也标出来
                    ui.holder.definitions.forEach { d -> Option(d.uppercase(), ui.quality == d || (ui.quality != "auto" && ui.quality !in ui.holder.definitions && ui.holder.definition == d)) { ui.pickQuality(d) } }
                }
                MoreSub.Rate -> RATES.forEach { r -> Option(rateText(r), ui.holder.rate == r) { ui.pickRate(r) } }
                MoreSub.Danmaku, MoreSub.Sleep, MoreSub.Cast -> Unit
            }
        }
    }
}

/** 定时关闭：不定时 / 几分钟后 / 看完几集（同 iOS） */
@Composable
private fun SleepOptions(modifier: Modifier) {
    val mode = SleepTimer.mode
    Column(modifier.fillMaxWidth().tile(false).padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("定时关闭", color = GD.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Pill("不定时", !SleepTimer.active, Modifier.width(80.dp)) { SleepTimer.set(SleepTimer.Mode.Off) }
        }
        OptionRow("分钟后", SleepTimer.MINUTES.map { "$it 分" }, SleepTimer.MINUTES.indexOf((mode as? SleepTimer.Mode.Minutes)?.value), true) { SleepTimer.set(SleepTimer.Mode.Minutes(SleepTimer.MINUTES[it])) }
        OptionRow("看完", SleepTimer.EPISODES.map { SleepTimer.episodeTitle(it) }, SleepTimer.EPISODES.indexOf((mode as? SleepTimer.Mode.Episodes)?.value), true) { SleepTimer.set(SleepTimer.Mode.Episodes(SleepTimer.EPISODES[it])) }
    }
}

/**
 * 弹幕选项：开关 + 密度 / 不透明度 / 字号 / 显示行数 / 显示位置，标签在左、选项在右。
 * 每一行的各档平分这一行的宽度，面板再窄也不会伸出屏幕；够宽（每列放得下 5 档）才排两列，矮面板里也能一眼看全；还放不下就竖着滚。
 * console = 桌面姿态的触控板：多一行「位置 影片区 / 触控板」（同 iOS）。
 */
@Composable
private fun DanmakuOptions(modifier: Modifier, maxHeight: Dp, console: Boolean) {
    val on = DanmakuPrefs.on
    BoxWithConstraints(modifier.fillMaxWidth().tile(false).heightIn(max = maxHeight)) {
        val wide = maxWidth >= 640.dp
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("弹幕", color = GD.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Switch(
                    checked = on, onCheckedChange = { DanmakuPrefs.on = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = GD.onMedia, checkedTrackColor = GD.toggleOn, checkedBorderColor = Color.Transparent,
                        uncheckedThumbColor = GD.onMedia, uncheckedTrackColor = GD.surfaceHigh, uncheckedBorderColor = Color.Transparent,
                    ),
                    modifier = Modifier.semantics { contentDescription = if (on) "弹幕开关 开" else "弹幕开关 关" },
                )
            }
            Column(Modifier.alpha(if (on) 1f else 0.45f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (console) OptionRow("位置", DanmakuPrefs.AREAS, if (DanmakuPrefs.inConsole) 1 else 0, on, Modifier.semantics { contentDescription = "弹幕位置" }) { v -> DanmakuPrefs.inConsole = v == 1 }
                val density: @Composable (Modifier) -> Unit = { OptionRow("密度", DanmakuPrefs.DENSITIES, DanmakuPrefs.density, on, it) { v -> DanmakuPrefs.density = v } }
                val opacity: @Composable (Modifier) -> Unit = { OptionRow("不透明度", DanmakuPrefs.OPACITIES, DanmakuPrefs.opacity, on, it) { v -> DanmakuPrefs.opacity = v } }
                val font: @Composable (Modifier) -> Unit = { OptionRow("字号", DanmakuPrefs.FONTS, DanmakuPrefs.font, on, it) { v -> DanmakuPrefs.font = v } }
                val lines: @Composable (Modifier) -> Unit = { OptionRow("显示行数", DanmakuPrefs.LINES, DanmakuPrefs.lines, on, it) { v -> DanmakuPrefs.lines = v } }
                val place: @Composable (Modifier) -> Unit = { OptionRow("显示位置", DanmakuPrefs.PLACES, DanmakuPrefs.place, on, it) { v -> DanmakuPrefs.place = v } }
                val side: @Composable (Modifier) -> Unit = { OptionRow("竖屏剧横着看", DanmakuPrefs.SIDES, DanmakuPrefs.side, on, it) { v -> DanmakuPrefs.side = v } }
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { density(Modifier.weight(1f)); opacity(Modifier.weight(1f)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { font(Modifier.weight(1f)); lines(Modifier.weight(1f)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { place(Modifier.weight(1f)); side(Modifier.weight(1f)) }
                } else {
                    density(Modifier); opacity(Modifier); font(Modifier); lines(Modifier); place(Modifier); side(Modifier)
                }
            }
        }
    }
}

@Composable
private fun OptionRow(label: String, options: List<String>, selected: Int, enabled: Boolean, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = GD.text2, fontSize = 12.sp, maxLines = 1, modifier = Modifier.width(54.dp))
        // 各档均分剩下的宽度：以前是横滑，半折叠的窄列里最后几档被挤出屏幕右边
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEachIndexed { i, name -> Pill(name, i == selected, Modifier.weight(1f)) { if (enabled) onPick(i) } }
        }
    }
}

/** 弹幕选项的一档：宽度由外面分，字居中 */
@Composable
private fun Pill(text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(34.dp).tile(on, 17.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, color = if (on) GD.tileOnText else GD.text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
    }
}

fun qualityLabel(ui: PlayerUi): String = if (ui.quality == "auto") "清晰度" else ui.holder.definition.ifEmpty { ui.quality }.uppercase()
fun rateLabel(ui: PlayerUi): String = if (ui.holder.rate == 1f) "倍速" else rateText(ui.holder.rate)

// MARK: 「更多」对话框里的格子（同 iOS navMoreItems 的顺序）

fun moreItems(ui: PlayerUi, series: Boolean, onDetail: () -> Unit, onEpisodes: () -> Unit): List<NavMoreItem> = buildList {
    if (ui.social) {
        add(NavMoreItem("like", if (ui.liked) "已点赞" else "点赞", if (ui.liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, on = ui.liked, closes = false) { ui.toggleLike() })
        add(NavMoreItem("comments", "评论", Icons.Outlined.Sms) { ui.comments = true })
    }
    add(NavMoreItem("favorite", if (ui.favorite) "已收藏" else "收藏", if (ui.favorite) Icons.Filled.Star else Icons.Filled.StarBorder, on = ui.favorite, closes = false) { ui.toggleFavorite() })
    add(NavMoreItem("episodes", if (series) "选集" else "看全集", Icons.Filled.FormatListNumbered, action = onEpisodes))
    add(NavMoreItem("immersive", "沉浸式", Icons.Filled.Fullscreen, on = Immersive.on) { ui.toggleImmersive() })
    add(NavMoreItem("fill", if (ui.fill) "完整画面" else "铺满全屏", if (ui.fill) Icons.Filled.FitScreen else Icons.Filled.AspectRatio, on = ui.fill) { ui.fill(!ui.fill) })
    add(NavMoreItem("tv", castTitle, Icons.Filled.Tv, closes = false) { ui.openCast(inMenu = true) })
    add(NavMoreItem("quality", qualityLabel(ui), Icons.Filled.Hd, closes = false) { ui.sub = MoreSub.Quality })
    add(NavMoreItem("rate", rateLabel(ui), Icons.Filled.Speed, on = ui.holder.rate != 1f, closes = false) { ui.sub = MoreSub.Rate })
    add(NavMoreItem("danmaku", if (DanmakuPrefs.on) "弹幕" else "弹幕关", if (DanmakuPrefs.on) Icons.Filled.Subtitles else Icons.Filled.SubtitlesOff, on = DanmakuPrefs.on, closes = false) { ui.sub = MoreSub.Danmaku })
    add(NavMoreItem("sleep", SleepTimer.title, Icons.Filled.Timer, on = SleepTimer.active, closes = false) { ui.sub = MoreSub.Sleep })
    add(NavMoreItem("minimal", if (ui.minimal) "退出极简" else "极简模式", Icons.Filled.CropPortrait, on = ui.minimal) { ui.toggleMinimal() })
    add(NavMoreItem("guard", "防误触", Icons.Filled.DoNotTouch, on = TapGuard.on) { ui.toggleTapGuard() })
    if (ui.pipSupported) add(NavMoreItem("pip", "画中画", Icons.Filled.PictureInPictureAlt) { ui.enterPip() })
    add(NavMoreItem("rotate", if (ui.landscape) "竖屏" else "横屏", Icons.Filled.ScreenRotation) { ui.landscape(!ui.landscape) })
    add(NavMoreItem("side", if (NavPrefs.left) "菜单靠右" else "菜单靠左", Icons.Filled.SwapHoriz) { NavPrefs.left = !NavPrefs.left })
    @Suppress("UNUSED_EXPRESSION") onDetail
}

// MARK: 「更多」气泡里的二级页（气泡不关，换内容；气泡一直是深色，字色固定用 onMedia）

val MoreSub.title: String get() = when (this) {
    MoreSub.Quality -> "清晰度"; MoreSub.Rate -> "倍速"; MoreSub.Danmaku -> "弹幕"; MoreSub.Cast -> "投到电视"; MoreSub.Sleep -> "定时关闭"
}

@Composable
fun MenuSub(ui: PlayerUi, sub: MoreSub) {
    when (sub) {
        MoreSub.Quality -> {
            val defs = ui.holder.definitions
            // 选的那档这一集没有时，实际播的那档也标出来
            val picked = if (ui.quality == "auto") 0 else 1 + (defs.indexOf(ui.quality).takeIf { it >= 0 } ?: defs.indexOf(ui.holder.definition).takeIf { it >= 0 } ?: -2)
            if (ui.holder.definition.isNotEmpty()) MenuHint("当前 ${ui.holder.definition.uppercase()}")
            MenuPills(listOf("自动") + defs.map { it.uppercase() }, picked) { i -> ui.pickQuality(if (i == 0) "auto" else defs[i - 1]) }
        }
        MoreSub.Rate -> MenuPills(RATES.map { rateText(it) }, RATES.indexOf(ui.holder.rate)) { ui.pickRate(RATES[it]) }
        MoreSub.Danmaku -> MenuDanmaku()
        MoreSub.Cast -> CastMenu(ui)
        MoreSub.Sleep -> MenuSleep()
    }
}

@Composable
fun MenuHint(text: String) = Text(text, color = GD.onMedia.copy(alpha = 0.6f), fontSize = 12.sp, lineHeight = 17.sp)

/** 4 档以内排一行，再多每行 3 个 */
@Composable
private fun MenuPills(options: List<String>, selected: Int, enabled: Boolean = true, onPick: (Int) -> Unit) {
    val cols = if (options.size <= 4) options.size.coerceAtLeast(1) else 3
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.indices.chunked(cols).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { i ->
                    val on = i == selected
                    Box(
                        Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(10.dp)).background(GD.onMedia.copy(alpha = if (on) 0.92f else 0.1f))
                            .clickable(enabled = enabled) { onPick(i) }.semantics { this.selected = on },
                        contentAlignment = Alignment.Center,
                    ) { Text(options[i], color = if (on) GD.navBlack else GD.onMedia, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false) }
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** 定时关闭：不定时 / 几分钟后 / 看完几集 */
@Composable
private fun MenuSleep() {
    val mode = SleepTimer.mode
    MenuPills(listOf("不定时"), if (SleepTimer.active) -1 else 0) { SleepTimer.set(SleepTimer.Mode.Off) }
    MenuHint("分钟后")
    MenuPills(SleepTimer.MINUTES.map { "$it 分" }, SleepTimer.MINUTES.indexOf((mode as? SleepTimer.Mode.Minutes)?.value)) { SleepTimer.set(SleepTimer.Mode.Minutes(SleepTimer.MINUTES[it])) }
    MenuHint("看完")
    MenuPills(SleepTimer.EPISODES.map { SleepTimer.episodeTitle(it) }, SleepTimer.EPISODES.indexOf((mode as? SleepTimer.Mode.Episodes)?.value)) { SleepTimer.set(SleepTimer.Mode.Episodes(SleepTimer.EPISODES[it])) }
}

@Composable
private fun MenuDanmaku() {
    val on = DanmakuPrefs.on
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("显示弹幕", color = GD.onMedia, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Switch(
            checked = on, onCheckedChange = { DanmakuPrefs.on = it },
            colors = SwitchDefaults.colors(
                checkedThumbColor = GD.onMedia, checkedTrackColor = GD.toggleOn, checkedBorderColor = Color.Transparent,
                uncheckedThumbColor = GD.onMedia, uncheckedTrackColor = GD.onMedia.copy(alpha = 0.2f), uncheckedBorderColor = Color.Transparent,
            ),
            modifier = Modifier.semantics { contentDescription = if (on) "弹幕开关 开" else "弹幕开关 关" },
        )
    }
    Column(Modifier.alpha(if (on) 1f else 0.45f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MenuHint("密度"); MenuPills(DanmakuPrefs.DENSITIES, DanmakuPrefs.density, on) { DanmakuPrefs.density = it }
        MenuHint("不透明度"); MenuPills(DanmakuPrefs.OPACITIES, DanmakuPrefs.opacity, on) { DanmakuPrefs.opacity = it }
        MenuHint("字号"); MenuPills(DanmakuPrefs.FONTS, DanmakuPrefs.font, on) { DanmakuPrefs.font = it }
        MenuHint("显示行数"); MenuPills(DanmakuPrefs.LINES, DanmakuPrefs.lines, on) { DanmakuPrefs.lines = it }
        MenuHint("显示位置"); MenuPills(DanmakuPrefs.PLACES, DanmakuPrefs.place, on) { DanmakuPrefs.place = it }
        MenuHint("竖屏剧横着看"); MenuPills(DanmakuPrefs.SIDES, DanmakuPrefs.side, on) { DanmakuPrefs.side = it }
    }
}

// MARK: 选集

/** 右半屏（书本姿态常驻）或下半屏（桌面姿态点「选集」）的选集。推荐流里点了是打开那部剧的那一集。 */
@Composable
fun EpisodePane(
    item: PlayItem, series: Boolean, items: List<PlayItem>, onClose: (() -> Unit)?, onPick: (Int) -> Unit,
    seasons: List<ink.pengfei.lvguo.net.Repo.Season> = emptyList(), onSeason: (ink.pengfei.lvguo.net.Repo.Season) -> Unit = {},
    glass: Boolean = false,
) {
    // glass：盖在画面上，跟「更多」气泡同款深色半透明，字色固定用浅色
    val ink = if (glass) GD.onMedia else GD.text
    val ink2 = if (glass) GD.onMedia.copy(alpha = 0.7f) else GD.text2
    val ink3 = if (glass) GD.onMedia.copy(alpha = 0.4f) else GD.text3
    val tile = if (glass) GD.onMedia.copy(alpha = 0.12f) else GD.surfaceHigh
    val total = if (series) items.size else item.total
    var seen by remember(item.seriesId) { mutableStateOf<Set<Int>>(emptySet()) }
    LaunchedEffect(item.key) { seen = Api.watchedEpisodes(item.seriesId) }
    val state = rememberLazyGridState()
    LaunchedEffect(item.key) { if (item.index in 0 until total) state.scrollToItem(item.index) }
    Column(
        Modifier.fillMaxSize().background(if (glass) GD.panelGlass else GD.surface)
            .then(if (onClose == null) Modifier.statusBarsPadding() else Modifier.twoFingerSwipeClose(rightOnly = true, onClose = onClose))
            .navigationBarsPadding(),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = if (onClose != null) 4.dp else 18.dp, top = if (onClose != null) 6.dp else 20.dp, bottom = if (onClose != null) 0.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(item.title, color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text("共 $total 集", color = ink2, fontSize = 12.sp, modifier = Modifier.padding(start = 12.dp))
            if (onClose != null) IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "收起选集", tint = ink2) }
        }
        // 多季剧：直接在这里换季，不用退回详情
        if (series && seasons.size > 1) androidx.compose.foundation.lazy.LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        ) {
            items(seasons.size, key = { seasons[it].id }) { i ->
                val s = seasons[i]
                val on = s.id == item.seriesId
                val pending = s.episodes == 0 && !on
                Text(
                    if (pending) "第${s.number}季 待上线" else "第${s.number}季",
                    color = when { on -> GD.onMedia; pending -> ink3; else -> ink2 }, fontSize = 14.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) GD.accent else tile)
                        .clickable(enabled = !on && !pending) { onSeason(s) }.padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(56.dp), state = state,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(total, key = { it }) { i ->
                val number = if (series) items[i].number else i + 1
                val on = i == item.index
                val gray = !on && i in seen
                Box(
                    Modifier.height(40.dp).clip(RoundedCornerShape(GD.radiusSmall)).background(if (on) GD.accent else tile).clickable { onPick(i) },
                    contentAlignment = Alignment.Center,
                ) { Text("$number", color = if (on) GD.onMedia else if (gray) (if (glass) ink3 else GD.watchedText) else ink, fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal) }
            }
        }
    }
}

// MARK: 评论

/**
 * 自带滚动的区域上接双指横滑 = 收起 / 返回；不吞单指滚动。
 * rightOnly：只认双指右滑（详情页、选集这种「双指左滑进来」的页面，右滑回到视频，同触控板「双指右滑：返回」）。
 */
fun Modifier.twoFingerSwipeClose(rightOnly: Boolean = false, onClose: () -> Unit): Modifier = pointerInput(rightOnly) {
    val min = 56.dp.toPx()
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var start: Offset? = null
        var fired = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val pressed = event.changes.filter { it.pressed }
            if (pressed.isEmpty()) break
            if (pressed.size >= 2) {
                val c = Offset(pressed.map { it.position.x }.average().toFloat(), pressed.map { it.position.y }.average().toFloat())
                val from = start ?: c.also { start = it }
                val d = c - from
                if (!fired && abs(d.x) >= min && abs(d.x) > abs(d.y) * 1.3f && (!rightOnly || d.x > 0)) { fired = true; onClose() }
                pressed.forEach { it.consume() }
            }
        }
    }
}

@Composable
fun CommentPanel(item: PlayItem, vid: String?, fillsPane: Boolean, atTop: Boolean = true, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val rows = remember(item.key) { mutableStateListOf<Comment>() }
    var total by remember(item.key) { mutableStateOf<Long?>(null) }
    var cursor by remember(item.key) { mutableStateOf("") }
    var more by remember(item.key) { mutableStateOf(false) }
    var loading by remember(item.key) { mutableStateOf(false) }
    var loaded by remember(item.key) { mutableStateOf(false) }
    var error by remember(item.key) { mutableStateOf<String?>(null) }
    val close by rememberUpdatedState(onClose)

    suspend fun load() {
        if (loading) return
        loading = true; error = null
        try {
            val page = Api.comments(item.seriesId, vid ?: item.vid, cursor)
            val known = rows.mapTo(HashSet()) { it.id }
            rows.addAll(page.items.filter { known.add(it.id) })
            if (page.total > 0) total = page.total
            cursor = page.next
            more = page.more && page.next.isNotEmpty() && page.items.isNotEmpty()
            loaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e.readable()
        } finally {
            loading = false
        }
    }
    LaunchedEffect(item.key, vid) { if (!loaded) load() }

    Column(
        Modifier.fillMaxSize().then(if (fillsPane) Modifier.background(GD.surface) else Modifier)
            // 下半屏（桌面姿态）不挨着状态栏，不用再让一截
            .then(if (fillsPane && atTop) Modifier.statusBarsPadding() else Modifier)
            .twoFingerSwipeClose { close() },
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if ((total ?: 0) > 0) "评论 $total" else "评论", color = GD.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "收起评论", tint = GD.text2) }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            items(rows, key = { it.id }) { c ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Cover(c.avatar, Modifier.size(34.dp).clip(CircleShape), requestWidthPx = 96)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(c.user, color = GD.text2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(c.text, color = GD.text, fontSize = 15.sp, lineHeight = 21.sp)
                    }
                    if (c.likes > 0) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.FavoriteBorder, contentDescription = null, tint = GD.text3, modifier = Modifier.size(16.dp))
                        Text(countText(c.likes), color = GD.text3, fontSize = 11.sp)
                    }
                }
            }
            item {
                Box(Modifier.fillMaxWidth().heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                    val message = error
                    when {
                        message != null -> Text("$message　点这里重试", color = GD.text2, fontSize = 13.sp, modifier = Modifier.clickable { scope.launch { load() } })
                        loaded && rows.isEmpty() -> Text("本集还没有评论", color = GD.text2, fontSize = 13.sp)
                        more || !loaded -> {
                            CircularProgressIndicator(color = GD.text2, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                            if (loaded) LaunchedEffect(cursor) { load() }
                        }
                    }
                }
            }
        }
    }
}

fun countText(n: Long): String = if (n >= 10_000) "%.1f万".format(n / 10_000.0) else n.toString()

/** 窄屏上评论从底下弹出来，占屏高 62%（同 iOS DYBottomSheetKind.comments），点外面收起 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentSheet(item: PlayItem, vid: String?, onClose: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = GD.surface, scrimColor = Color.Transparent,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.62f)) { CommentPanel(item, vid, fillsPane = false, onClose = onClose) }
    }
}
