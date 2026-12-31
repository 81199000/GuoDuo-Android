package me.rrmm.guoduo.ui

import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SubtitlesOff
import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoNotTouch
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import me.rrmm.guoduo.data.PlayItem
import kotlin.math.roundToInt

/**
 * 桌面姿态（横着半折叠）的下半屏 = 笔记本触控板，同 iOS HGConsolePane：
 * 没有「更多」键，按钮常驻——从上到下 选项块（展开时）→ 点赞 / 评论 / 收藏 → 一排功能小方块 → 进度条 + 时间，上面的空白当触控板。
 * 单指：单击立刻暂停 / 继续，双击点赞，左半边上下滑亮度、右半边音量，左右滑快进，长按 2×。
 * 双指：上滑下一集、下滑上一集、右滑返回、左滑详情，双指双击切铺满。
 */
@Composable
fun ConsolePane(
    ui: PlayerUi, item: PlayItem?,
    onBack: () -> Unit, onEpisodes: () -> Unit, onDetail: () -> Unit,
    onNext: () -> Unit, onPrevious: () -> Unit,
) {
    val holder = ui.holder
    val context = LocalContext.current
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    var locked by remember { mutableStateOf(false) }
    var adjust by remember { mutableStateOf<String?>(null) }
    var base by remember { mutableFloatStateOf(0f) }
    var left by remember { mutableStateOf(true) }
    var tapToggled by remember { mutableStateOf(false) }
    // 非沉浸式按钮常驻；沉浸式播放时全藏（只剩角标），暂停时出来
    val showButtons = !ui.clean || holder.userPaused
    LaunchedEffect(showButtons) { if (!showButtons) ui.sub = null }
    LaunchedEffect(adjust) { if (adjust != null) { delay(900); adjust = null } }
    // 下面常驻按钮那一摞的高度：弹幕画在触控板上时要让开
    var buttonsHeight by remember { mutableIntStateOf(0) }

    fun brightness(): Float {
        val window = (context as? Activity)?.window ?: return 0.5f
        val now = window.attributes.screenBrightness
        if (now >= 0f) return now
        return try { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f } catch (_: Throwable) { 0.5f }
    }
    fun volume(): Float {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    Box(Modifier.fillMaxSize().background(GD.console)) {
        Box(
            Modifier.fillMaxSize().then(
                if (locked) Modifier else Modifier.mediaGestures {
                    MediaGestures(
                        // 防误触的按钮就在正中：等一下确认不是双击再出，免得双击的第二下点到它
                        immediateTap = !TapGuard.on,
                        onTouch = { ui.danmaku.touch(it) },
                        onTap = {
                            if (ui.danmaku.tap()) tapToggled = false else
                            // 有展开的选项块时先收选项，不顺手暂停
                            if (ui.sub != null) { ui.sub = null; tapToggled = false } else { ui.tap(); tapToggled = !TapGuard.on }
                        },
                        onDoubleTap = {
                            if (tapToggled) { holder.toggle(); tapToggled = false }   // 撤回第一下的暂停
                            ui.tapButton = false
                            ui.doubleTapLike()
                        },
                        onHold = { holder.boost(it) },
                        onHoldLock = { down -> if (down) holder.lockBoost() else holder.unlockBoost() },
                        onSeekStart = { ui.seekStart() },
                        onSeek = { dx, width -> ui.seekBy(dx, width) },
                        onSeekEnd = { ui.seekEnd(it) },
                        onAdjustStart = { isLeft -> left = isLeft; base = if (isLeft) brightness() else volume() },
                        onAdjust = { dy, height ->
                            // 走过 70% 高度 = 0 → 100%
                            val value = (base - dy / (height * 0.7f)).coerceIn(0f, 1f)
                            if (left) {
                                (context as? Activity)?.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = value.coerceAtLeast(0.01f) } }
                                adjust = "亮度 ${(value * 100).roundToInt()}%"
                            } else {
                                val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                audio.setStreamVolume(AudioManager.STREAM_MUSIC, (value * max).roundToInt(), 0)
                                adjust = "音量 ${(value * 100).roundToInt()}%"
                            }
                        },
                        onAdjustEnd = { },
                        onTwoSwipe = {
                            when (it) {
                                Swipe.Up -> onNext()
                                Swipe.Down -> onPrevious()
                                Swipe.Right -> onBack()
                                Swipe.Left -> if (ui.sub != null) ui.sub = null else onDetail()
                            }
                        },
                        onTwoDoubleTap = { ui.fill(!ui.fill) },
                    )
                },
            ),
        )
        // 弹幕选了「触控板」：铺满折痕以下的空白，不压常驻按钮；锁定 / 拖进度时不画（同 iOS）
        val playing = holder.current ?: item
        if (ui.external == null && DanmakuPrefs.on && DanmakuPrefs.inConsole && !locked && !ui.seeking && playing != null) {
            val bottom = with(LocalDensity.current) { if (showButtons) buttonsHeight.toDp() else 0.dp }
            DanmakuLayer(ui.danmaku, holder, playing, fullPane = true, console = true, modifier = Modifier.padding(bottom = bottom))
        }
        when {
            locked -> Row(
                Modifier.align(Alignment.Center).background(GD.tileOff, CircleShape).clickable { locked = false; ui.flash("已解锁") }.padding(horizontal = 22.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Lock, contentDescription = null, tint = GD.text, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("解锁", color = GD.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            ui.seeking -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val delta = (ui.seekMs - holder.positionMs) / 1000
                Text(clock(ui.seekMs), color = GD.text, fontSize = 44.sp, fontWeight = FontWeight.Bold)
                Text("${if (delta >= 0) "+" else ""}${delta} 秒 · 共 ${clock(holder.durationMs)}", color = GD.text2, fontSize = 14.sp)
            }
            else -> {
                if (!showButtons) Brackets(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 18.dp))
                AnimatedVisibility(ui.hint, Modifier.align(Alignment.TopCenter).padding(top = 12.dp), enter = fadeIn(), exit = fadeOut()) {
                    HintCard(listOf("触控板", "双指上 / 下滑：下一集 / 上一集", "双指左滑：详情　双指右滑：返回", "双指双击：铺满 / 完整画面", "单指左边上下滑：亮度　右边：音量", if (TapGuard.on) "单击出暂停键　双击点赞　长按 2×" else "单击暂停 / 继续　双击点赞　长按 2×"))
                }
                // 防误触：按钮放在触控板空白处正中，让开下面常驻的按钮；选项块展开时先不出
                if (TapGuard.on && ui.sub == null && (ui.tapButton || holder.userPaused)) {
                    val bottom = with(LocalDensity.current) { if (showButtons) buttonsHeight.toDp() else 0.dp }
                    Box(Modifier.fillMaxSize().padding(bottom = bottom), contentAlignment = Alignment.Center) { PlayKey(ui, background = GD.tileOff) }
                }
                AnimatedVisibility(showButtons, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
                    Column(Modifier.fillMaxWidth().onSizeChanged { buttonsHeight = it.height }.navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val sub = ui.sub
                        // 面板只拿剩下的高度（大字号 / 矮下半屏时按钮排和进度条先保住），放不下就在面板里滚动
                        if (sub != null) SubPanel(ui, sub, Modifier.weight(1f, fill = false), maxHeight = 232.dp, console = true)
                        SocialRow(ui)
                        // 一排放得下就均分铺满整行，放不下（窄屏）才横滑
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val fits = maxWidth >= 62.dp * 12 + 8.dp * 11
                            Row(
                                if (fits) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val cell = if (fits) Modifier.weight(1f) else Modifier.width(68.dp)
                                if (ui.external == null || ui.external!!.items.size > 1) Tile(Icons.Filled.FormatListNumbered, "选集", cell, onClick = onEpisodes)
                                if (ui.external == null) Tile(Icons.Filled.Hd, qualityLabel(ui), cell, on = sub == MoreSub.Quality) { ui.sub = if (sub == MoreSub.Quality) null else MoreSub.Quality }
                                Tile(Icons.Filled.Speed, rateLabel(ui), cell, on = sub == MoreSub.Rate) { ui.sub = if (sub == MoreSub.Rate) null else MoreSub.Rate }
                                if (ui.external != null) listOf(MoreSub.Audio, MoreSub.Subtitle).forEach { t ->
                                    if (trackOptions(ui, t).size > 1) Tile(if (t == MoreSub.Audio) Icons.Filled.Audiotrack else Icons.Filled.Subtitles, t.title, cell, on = sub == t) { ui.sub = if (sub == t) null else t }
                                }
                                if (ui.external == null) Tile(if (DanmakuPrefs.on) Icons.Filled.Subtitles else Icons.Filled.SubtitlesOff, if (DanmakuPrefs.on) "弹幕" else "弹幕关", cell, on = sub == MoreSub.Danmaku) { ui.sub = if (sub == MoreSub.Danmaku) null else MoreSub.Danmaku }
                                Tile(Icons.Filled.Timer, me.rrmm.guoduo.player.SleepTimer.title, cell, on = sub == MoreSub.Sleep || me.rrmm.guoduo.player.SleepTimer.active) { ui.sub = if (sub == MoreSub.Sleep) null else MoreSub.Sleep }
                                Tile(if (ui.fill) Icons.Filled.FitScreen else Icons.Filled.AspectRatio, if (ui.fill) "完整画面" else "铺满全屏", cell) { ui.fill(!ui.fill) }
                                Tile(Icons.Filled.Fullscreen, "沉浸式", cell, on = ui.clean) { ui.toggleConsoleImmersive() }
                                Tile(Icons.Filled.DoNotTouch, "防误触", cell, on = TapGuard.on) { ui.toggleTapGuard() }
                                if (ui.external == null) Tile(Icons.Filled.Tv, castTitle, cell) { ui.openCast() }
                                if (ui.pipSupported) Tile(Icons.Filled.PictureInPictureAlt, "画中画", cell) { ui.enterPip() }
                                Tile(Icons.Filled.LockOpen, "锁定", cell) { locked = true; ui.sub = null; ui.flash("触控板已锁定") }
                                Tile(Icons.Filled.Close, "退出", cell, onClick = onBack)
                            }
                        }
                        Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(clock(if (ui.seeking) ui.seekMs else holder.positionMs), color = GD.onMedia2, fontSize = 11.sp)
                            Progress(ui, Modifier.weight(1f).height(32.dp), thumb = true)
                            Text(clock(holder.durationMs), color = GD.onMedia2, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
        val hud = adjust
        if (hud != null) Text(
            hud, color = GD.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 16.dp).background(GD.tileOff, CircleShape).padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

/** 第二行的功能小方块 */
@Composable
private fun Tile(icon: ImageVector, title: String, modifier: Modifier, on: Boolean = false, onClick: () -> Unit) {
    Column(
        modifier.height(58.dp).tile(on, 14.dp).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (on) GD.tileOnText else GD.text, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(4.dp))
        Text(title, color = if (on) GD.tileOnText else GD.text2, fontSize = 11.sp, maxLines = 1)
    }
}

/** 沉浸式藏掉按钮后，四个角留一点角标，提示这块还是触控板。 */
@Composable
private fun Brackets(modifier: Modifier) {
    Canvas(modifier) {
        val l = 18.dp.toPx(); val w = 2.dp.toPx(); val c = Color(0x33FFFFFF)
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            drawLine(c, Offset(x, y), Offset(x + dx * l, y), w, StrokeCap.Round)
            drawLine(c, Offset(x, y), Offset(x, y + dy * l), w, StrokeCap.Round)
        }
        corner(0f, 0f, 1f, 1f); corner(size.width, 0f, -1f, 1f)
        corner(0f, size.height, 1f, -1f); corner(size.width, size.height, -1f, -1f)
    }
}
