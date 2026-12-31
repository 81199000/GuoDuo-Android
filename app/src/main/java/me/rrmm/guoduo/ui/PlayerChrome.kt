package me.rrmm.guoduo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Sms
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.min
import me.rrmm.guoduo.data.PlayItem
import me.rrmm.guoduo.player.PlayerHolder

/** 右侧栏的尺寸，同 iOS DDMedia：栏宽 50、图标 27、键距 9、组距 12、离边 12。 */
object Rail {
    val width = 50.dp
    val glyph = 27.dp
    val itemSpacing = 9.dp
    val groupSpacing = 12.dp
    val side = 12.dp
}

private val labelShadow = Shadow(Color(0x73000000), Offset(0f, 1f), 3f)

@Composable
fun GlassCircle(icon: ImageVector, label: String, modifier: Modifier = Modifier, size: Dp = Rail.width, onClick: () -> Unit) {
    Box(
        modifier.size(size).clip(CircleShape).background(GD.glass).border(0.5.dp, GD.glassStroke, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = GD.onMedia, modifier = Modifier.size(24.dp)) }
}

/** 底部 TikTok 一排（同 iOS DYTikTokBar）：图标 21.5 / 框 28 / 数字 14 / 图文距 5 / 行高 40 / 离上面剧名 12 */
object BottomBar {
    val glyph = 21.5.dp
    val iconBox = 28.dp
    val number = 14.sp
    val iconTextGap = 5.dp
    val rowHeight = 40.dp
    val gapAboveBar = 12.dp
    val side = 12.dp
}

/** 底排离窗口下沿：max(系统底边 − 12, 12)（同 iOS） */
@Composable
fun bottomBarInset(): Dp {
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    return maxOf(nav - 12.dp, 12.dp)
}

/**
 * 整屏画面上的菜单（同 iOS DouDuo TikTok 概念版）：没有右侧栏、没有返回键、没有底部进度条；
 * 点赞 · 评论 · 收藏 · 选集一排贴底，右边（或左边）只给下胶囊让位，进度画在胶囊玻璃边上。
 */
@Composable
fun PlayerChrome(ui: PlayerUi, onEpisodes: () -> Unit) {
    val left = NavPrefs.left
    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .padding(start = if (left) navReserve(true, insideSafe = true) else BottomBar.side, end = if (left) BottomBar.side else navReserve(false, insideSafe = true))
                .padding(bottom = bottomBarInset())
                .semantics { if (ui.external == null) contentDescription = if (ui.favorite) "已收藏" else "未收藏" },
        ) {
            val item = ui.holder.current
            if (ui.social) {
                BarButton(Icons.Filled.Favorite, ui.likeLabel, if (ui.liked) GD.accent else GD.onMedia, if (ui.liked) "已点赞" else "点赞") { ui.toggleLike() }
                BarButton(Icons.Filled.Sms, ui.commentLabel, GD.onMedia, "评论", scale = min(121f / 132, 108f / 120)) { ui.comments = true }
            }
            if (ui.external == null) BarButton(Icons.Filled.Star, if (ui.favorite) "已收藏" else "收藏", if (ui.favorite) GD.warning else GD.onMedia, "收藏", scale = min(121f / 128, 108f / 123)) { ui.toggleFavorite() }
            if (ui.external == null || ui.external!!.items.size > 1) BarButton(Icons.Filled.Layers, item?.let { "第${it.number}集" } ?: "选集", GD.onMedia, "选集", onClick = onEpisodes)
        }
    }
}

/** 底排一格：图标左、数字右，四格等宽、内容靠左 */
@Composable
private fun RowScope.BarButton(icon: ImageVector, text: String, tint: Color, name: String, scale: Float = 1f, onClick: () -> Unit) {
    Row(
        Modifier.weight(1f).height(BottomBar.rowHeight).clip(RoundedCornerShape(GD.radius)).clickable(onClick = onClick)
            .semantics { contentDescription = "$name，$text" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BottomBar.iconTextGap),
    ) {
        Box(Modifier.size(BottomBar.iconBox), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(BottomBar.glyph * scale))
        }
        Text(text, color = GD.onMedia, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = BottomBar.number, fontWeight = FontWeight.SemiBold, shadow = labelShadow))
    }
}

/** 底排上面的剧名、集数、简介（跟着这一屏一起滑走）。 */
@Composable
fun PageInfo(item: PlayItem, series: Boolean, external: me.rrmm.guoduo.player.ExternalPlayback? = null, onDanmaku: (() -> Unit)? = null, onHeight: (Int) -> Unit = {}) {
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(220.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000)))))
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().onSizeChanged { onHeight(it.height) }
                .padding(
                    start = if (NavPrefs.left) navReserve(true, insideSafe = true) else BottomBar.side,
                    end = if (NavPrefs.left) BottomBar.side else navReserve(false, insideSafe = true),
                    bottom = bottomBarInset() + BottomBar.rowHeight + BottomBar.gapAboveBar,
                ),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (onDanmaku != null) Box(Modifier.padding(bottom = 2.dp)) { DanmakuEntryButton(onDanmaku) }
            Text(item.title, color = GD.onMedia, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, shadow = labelShadow))
            Text(
                if (external != null) (if (external.items.size > 1) "${external.names[item.index]} · 共 ${item.total} 集" else "我的片源")
                else if (series) "第 ${item.number} 集 · 共 ${item.total} 集" else "推荐 · 第 ${item.number} 集",
                color = GD.onMedia2, style = TextStyle(fontSize = 15.sp, shadow = labelShadow),
            )
            if (item.intro.isNotEmpty()) Text(item.intro, color = GD.onMedia, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, shadow = labelShadow))
        }
    }
}

/** 桌面姿态暂停时，画面左上角的剧名。 */
@Composable
fun ConsoleTitle(item: PlayItem, holder: PlayerHolder) {
    Column(Modifier.statusBarsPadding().padding(start = 16.dp, top = 12.dp, end = 16.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(item.title, color = GD.onMedia, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, shadow = labelShadow))
        val minutes = if (holder.durationMs > 0) " | ${(holder.durationMs + 59_999) / 60_000}分钟" else ""
        Text((holder.external?.let { if (it.items.size > 1) it.names[item.index] else "我的片源" } ?: "第${item.number}集") + minutes, color = GD.onMedia2, style = TextStyle(fontSize = 12.sp, shadow = labelShadow))
    }
}

/** 横滑快进时画面中间的时间。 */
@Composable
fun SeekBadge(ui: PlayerUi, modifier: Modifier = Modifier) {
    val delta = (ui.seekMs - ui.holder.positionMs) / 1000
    Text(
        "${clock(ui.seekMs)} / ${clock(ui.holder.durationMs)}   ${if (delta >= 0) "+" else ""}${delta}s",
        color = GD.onMedia, fontSize = 15.sp, fontWeight = FontWeight.Bold,
        modifier = modifier.background(GD.scrim, RoundedCornerShape(GD.radius)).padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

@Composable
fun HintCard(lines: List<String>, modifier: Modifier = Modifier) {
    Column(
        modifier.background(GD.scrim, RoundedCornerShape(GD.radius)).padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        lines.forEachIndexed { i, line -> Text(line, color = if (i == 0) GD.onMedia else GD.onMedia2, fontSize = if (i == 0) 15.sp else 13.sp, fontWeight = if (i == 0) FontWeight.SemiBold else FontWeight.Normal) }
    }
}

/**
 * 进度条：一条白色细轨道，按住变粗，整条都能点和拖（同 iOS HGProgressBar）。thumb = 触控板上那条，带圆点。
 * 进度每半秒变一次，只在这个小组件里读，免得整页菜单跟着重画。
 */
@Composable
fun Progress(ui: PlayerUi, modifier: Modifier, thumb: Boolean = false) {
    val holder = ui.holder
    val duration = holder.durationMs
    val position = if (ui.seeking) ui.seekMs else holder.positionMs
    val fraction = (if (duration > 0) position.toFloat() / duration else 0f).coerceIn(0f, 1f)
    Canvas(
        modifier.pointerInput(duration) {
            if (duration <= 0) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                ui.seekMs = ((down.position.x / size.width).coerceIn(0f, 1f) * duration).toLong()
                ui.seeking = true
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    change.consume()
                    ui.seekMs = ((change.position.x / size.width).coerceIn(0f, 1f) * duration).toLong()
                }
                holder.seek(ui.seekMs)
                ui.seeking = false
            }
        },
    ) {
        val y = size.height / 2
        val track = (if (ui.seeking) 6.dp else 3.dp).toPx()
        drawLine(Color(0x40FFFFFF), Offset(0f, y), Offset(size.width, y), track, StrokeCap.Round)
        if (duration > 0) {
            drawLine(GD.onMedia, Offset(0f, y), Offset(size.width * fraction, y), track, StrokeCap.Round)
            if (thumb) drawCircle(GD.onMedia, (if (ui.seeking) 9.dp else 7.dp).toPx(), Offset(size.width * fraction, y))
        }
    }
}
