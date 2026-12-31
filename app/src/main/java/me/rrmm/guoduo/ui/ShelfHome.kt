@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package me.rrmm.guoduo.ui

import androidx.compose.material.icons.filled.Info
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import ink.pengfei.lvguo.net.OtherSources
import me.rrmm.guoduo.data.Offline
import android.content.Context
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PlayDisabled
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.geometry.isUnspecified
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import ink.pengfei.lvguo.App
import ink.pengfei.lvguo.img.ImageUrls
import ink.pengfei.lvguo.net.RedFruitUserAgent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rrmm.guoduo.R
import me.rrmm.guoduo.player.LastPlayed
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.data.PlayItem
import me.rrmm.guoduo.data.SeriesRef
import me.rrmm.guoduo.data.ref
import me.rrmm.guoduo.data.Jellyfin
import me.rrmm.guoduo.data.ShelfExternal
import me.rrmm.guoduo.data.ShelfSources
import me.rrmm.guoduo.data.SourceShelf
import me.rrmm.guoduo.data.VodApi
import me.rrmm.guoduo.data.VodStore
import me.rrmm.guoduo.data.sourceError
import me.rrmm.guoduo.player.ExternalPlayback
import me.rrmm.guoduo.player.Handoff
import me.rrmm.guoduo.player.PlayerRelay
import me.rrmm.guoduo.player.mediaItem
import me.rrmm.guoduo.player.newPlayer
import me.rrmm.guoduo.data.PlaySource
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * 专辑首页（同 iOS HGShelfHome）：黑玻璃台面 + 一排竖长方形「影碟盒」，中间那盒正对、两侧斜排露书脊，台面上有倒影；
 * 左右拖翻盒子，点盒子直接播放（续播按断点）。底部一颗玻璃胶囊 = 当前分类：横拖换分类，点开列出全部。
 * 停稳 2 秒盒面上放这部剧的片段（出声 / 自动播放两颗钮在胶囊左边）。
 */

/** 首页样式：专辑（默认）/ 奈飞式 / 红果瀑布流。设置里切，切了首页立刻换 */
object HomeStyle {
    const val KEY = "home.style"
    const val NETFLIX = "netflix"
    const val CLASSIC = "classic"
    const val SHELF = "shelf"
    /** 旋转片塔：数据和播放跟专辑架是同一套 */
    const val WALL = "wall"
    var style by mutableStateOf(run {
        // 2.0：所有人首页统一切到专辑（只切一次，之后用户自己改的照旧）
        val p = App.prefs()
        if (!p.getBoolean("home.style.migrated.v2", false)) p.edit().putString(KEY, SHELF).putBoolean("home.style.migrated.v2", true).apply()
        p.getString(KEY, SHELF) ?: SHELF
    })
        private set
    val shelf: Boolean get() = style == SHELF || style == WALL
    val wall: Boolean get() = style == WALL && !me.rrmm.guoduo.data.Offline.mode
    /** 首页现在摆的是不是专辑架：离线模式强制专辑架，只摆下好的剧（同 iOS） */
    val showsShelf: Boolean get() = shelf || me.rrmm.guoduo.data.Offline.mode
    fun set(style: String) {
        this.style = style
        App.prefs().edit().putString(KEY, style).apply()
    }
}

/** 架子上的一盒 */
internal data class ShelfItem(
    val ref: SeriesRef,
    val intro: String,
    /** 第二行：继续观看「看到第3集 / 共80集」，榜单用题材 / 集数 */
    val subtitle: String,
    val plays: Long = 0,
    val tags: List<String> = emptyList(),
    /** 继续观看的断点（有就按它续播） */
    val resumeIndex: Int? = null,
    val resumeMs: Long = 0,
    /** 总集数：没有热度和播放量时第一行显示它，免得和下面的标签重复 */
    val episodes: Int = 0,
    /** 来自「我的片源」（NAS / 影视接口）：不走短剧那一套取详情和播放 */
    val external: ShelfExternal? = null,
) {
    val id get() = ref.id
    /** 片源的副标题已经显示在第一行，下面不再重复 */
    val second get() = if (external == null) subtitle else ""
}

internal sealed interface ShelfKind {
    data object Continue : ShelfKind
    data object Favorites : ShelfKind
    /** 「我的 → 离线」开着：首页只摆下好的剧 */
    data object Offline : ShelfKind
    data class Source(val shelf: SourceShelf) : ShelfKind
    data class Rank(val zone: String, val board: String) : ShelfKind { val key get() = "$zone|$board" }
}

internal class ShelfCategory(val id: String, val title: String, val icon: ImageVector, val kind: ShelfKind)

private val offlineCategory = ShelfCategory("offline", "离线影片", Icons.Filled.AirplanemodeActive, ShelfKind.Offline)
/** 底部胶囊里的一组分类：果多自己的、每个 NAS 影库、每个影视接口各一组 */
private class ShelfGroup(val id: String, val title: String, val categories: List<ShelfCategory>)

/** 离线模式只有一架「离线影片」 */
private fun shelfGroups(): List<ShelfGroup> {
    if (Offline.mode) return listOf(ShelfGroup("offline", "离线", listOf(offlineCategory)))
    val out = arrayListOf(ShelfGroup("guoduo", "短剧", onlineCategories))
    fun source(title: String, icon: ImageVector, s: SourceShelf) = ShelfCategory(s.key, title, icon, ShelfKind.Source(s))
    if (Jellyfin.account != null) ShelfSources.libraries.forEach { l ->
        out += ShelfGroup("nas|${l.id}", l.name, listOf(source("最近加入", Icons.Filled.Storage, SourceShelf.Nas(l.id, ""))) + l.genres.map { source(it, Icons.Filled.Movie, SourceShelf.Nas(l.id, it)) })
    }
    VodStore.sites.filter { it.problem == null }.forEach { v ->
        // 电影类排前面，其余保持片源原来的顺序
        val (movie, rest) = v.kinds.partition { it.name.endsWith("片") || "电影" in it.name }
        out += ShelfGroup(v.id, v.name, listOf(source(v.firstKind, Icons.Filled.AutoAwesome, SourceShelf.Vod(v.id, ""))) +
            movie.map { source(it.name, Icons.Filled.Movie, SourceShelf.Vod(v.id, it.id)) } + rest.map { source(it.name, Icons.Filled.Tv, SourceShelf.Vod(v.id, it.id)) })
    }
    return out
}

private fun shelfItem(x: ShelfExternal): ShelfItem = when (x) {
    is ShelfExternal.Vod -> x.item.let { ShelfItem(SeriesRef(x.id, it.title, it.cover), it.blurb, it.subtitle.ifEmpty { it.kind }, external = x) }
    is ShelfExternal.Nas -> ShelfItem(SeriesRef(x.id, x.item.title, Jellyfin.poster(x.item).orEmpty()), "", x.item.subtitle, external = x)
}
private val onlineCategories = listOf(
    ShelfCategory("continue", "继续观看", Icons.Filled.PlayCircle, ShelfKind.Continue),
    ShelfCategory("favorites", "我的追剧", Icons.Filled.Favorite, ShelfKind.Favorites),
    ShelfCategory("hot", "今日热播", Icons.Filled.LocalFireDepartment, ShelfKind.Rank("all", "ranklist_hot_play_sc")),
    ShelfCategory("foryou", "为你推荐", Icons.Filled.AutoAwesome, ShelfKind.Rank("all", "ranklist_hot_sc")),
    ShelfCategory("new", "新剧上线", Icons.Filled.Movie, ShelfKind.Rank("all", "ranklist_new_rank_sc")),
    ShelfCategory("must", "口碑必看", Icons.Filled.Star, ShelfKind.Rank("all", "ranklist_must_watch")),
    ShelfCategory("search", "大家都在搜", Icons.Filled.Search, ShelfKind.Rank("all", "ranklist_hot_search_sc")),
    ShelfCategory("chase", "正在追更", Icons.Filled.Update, ShelfKind.Rank("all", "ranklist_chase_update")),
    ShelfCategory("human", "真人剧热播", Icons.Filled.Groups, ShelfKind.Rank("human", "human_hot_play")),
    ShelfCategory("comic", "漫剧推荐", Icons.Filled.Palette, ShelfKind.Rank("comic_series_rank", "comic_series_hot_rank")),
    ShelfCategory("ai", "AI剧推荐", Icons.Filled.AutoFixHigh, ShelfKind.Rank("ai_playlet", "ai_playlet_hot_sc")),
    ShelfCategory("season", "系列剧新季", Icons.Filled.Layers, ShelfKind.Rank("series_album", "series_album_new_rank")),
    ShelfCategory("followed", "收藏最多", Icons.Filled.Bookmark, ShelfKind.Rank("all", "ranklist_followed")),
    ShelfCategory("prestige", "臻果精选", Icons.Filled.WorkspacePremium, ShelfKind.Rank("all", "ranklist_prestige")),
    // 另外两个片源各一架（board 空 = 它们的默认题材），不再往下细分
    ShelfCategory("xifan", "西饭热播", Icons.Filled.VideoLibrary, ShelfKind.Rank(OtherSources.XIFAN, "")),
    ShelfCategory("hema", "河马短剧", Icons.Filled.VideoLibrary, ShelfKind.Rank(OtherSources.HEMA, "")),
)

/** 盒子下面的统计 / 标签 / 主演（详情接口取，按剧缓存） */
private data class ShelfInfo(val heat: String, val plays: Long, val tags: List<String>, val actors: List<String>, val intro: String)
private data class ShelfSeason(val id: String, val title: String, val cover: String, val number: Int)

/** 右下竖胶囊（另一张卡做的全局主菜单）：贴物理边 6、宽 50、离底 34。各段内容按它留位 */
private object NavCapsule {
    val edge = 6.dp
    val width = 50.dp
    val bottom = 34.dp
    /** 内容要让出的宽度：胶囊外沿 + 8 的缝 */
    val reserve = edge + width + 8.dp
}

private val brush = FontFamily(Font(R.font.mashanzheng))
private val goldBrush = Brush.verticalGradient(listOf(GD.shelfGoldLight, GD.shelfGold, GD.shelfGoldDark))
private val white = GD.onMedia

// MARK: - 几何（竖长方形盒子版 CD 架，数值同 iOS HGShelfGeometry；单位 px）

private class ShelfGeo(val w: Float, val h: Float, val cx: Float, val cy: Float, val reach: Int, private val dp: Float) {
    companion object {
        const val SIDE = 60.0
        const val FIRST = 0.82f
        const val STEP = 0.27f
        const val PERSP = 0.22f
        const val DEPTH = 0.085f
        /** 倒影露出来的那截（按盒高算） */
        const val REFL = 0.3f

        private fun reach(regionW: Float, w: Float) = max(2, ceil((regionW / 2 / w - FIRST) / STEP).toInt() + 2)

        /** 从底部胶囊往上排：胶囊 → 片名区 → 倒影 → 盒子 */
        fun normal(W: Float, H: Float, top: Float, bottom: Float, captionH: Float, dp: Float): ShelfGeo {
            val avail = H - top - bottom - captionH
            val h = max(120 * dp, minOf(avail / (1 + REFL), H * 0.56f, W * 0.56f / 0.75f))
            val w = h * 0.75f
            val boxBottom = H - bottom - captionH - h * REFL
            return ShelfGeo(w, h, W / 2, boxBottom - h / 2, reach(W, w), dp)
        }

        /** 半折叠：盒底压在折痕上沿，盒子撑满上半屏，倒影落到下半屏 */
        fun fold(W: Float, top: Float, boxBottom: Float, dp: Float): ShelfGeo {
            val h = max(120 * dp, min(boxBottom - top, W * 0.62f / 0.75f))
            val w = h * 0.75f
            return ShelfGeo(w, h, W / 2, boxBottom - h / 2, reach(W, w), dp)
        }

        /** 横屏矮屏：盒子放左边一块的正中，撑满屏高，右边留给信息栏 */
        fun wide(regionX: Float, regionW: Float, top: Float, bottom: Float, H: Float, dp: Float): ShelfGeo {
            val h = max(120 * dp, min((H - top - bottom) / (1 + REFL * 0.4f), regionW * 0.62f / 0.75f))
            val w = h * 0.75f
            return ShelfGeo(w, h, regionX + regionW / 2, top + h / 2, reach(regionW, w), dp)
        }
    }

    val thickness get() = max(5 * dp, w * DEPTH)
    /** 手指走多远挪一盒 */
    val pitch get() = max(40 * dp, w * 0.55f)
    val top get() = cy - h / 2
    val bottom get() = cy + h / 2

    fun x(d: Float): Float {
        val near = d.coerceIn(-1f, 1f)
        // 离中间越近挪得越慢（1.3 次方）：翻页全程盒子互不相碰
        val ease = abs(near).pow(1.3f) * (if (near < 0) -1 else 1)
        return (ease * FIRST + (d - near) * STEP) * w
    }

    fun angle(d: Float): Double {
        val near = d.coerceIn(-1f, 1f)
        val t = min(1f, abs(near) / 0.4f)
        val ease = t * t * (3 - 2 * t)
        val centered = 1 - abs(near)
        // 中间那盒微微侧一点，露出一丝盒子厚度
        val rest = -12.0 * centered * centered
        return -(if (near < 0) -ease else ease) * SIDE + rest
    }

    fun dimming(d: Float): Float { val a = abs(d); return min(0.45f, min(1f, a) * 0.12f + max(0f, a - 1) * 0.05f) }
    fun spineFacing(d: Float): Float = abs(sin(angle(d) * PI / 180)).toFloat()

    /** 盒子本地 3D 点（以盒心为原点，z 朝观众）→ 屏幕：先绕竖轴转 angle，再按 m34 = -0.22 / w 透视（同 iOS） */
    fun project(d: Float, x: Float, y: Float, z: Float): Offset {
        val a = angle(d) * PI / 180
        val c = cos(a).toFloat(); val s = sin(a).toFloat()
        val xr = x * c + z * s
        val zr = -x * s + z * c
        val wh = 1 - PERSP * zr / w
        return Offset(cx + x(d) + xr / wh, cy + y / wh)
    }

    fun visible(position: Float, count: Int): IntRange {
        if (count <= 0) return IntRange.EMPTY
        val c = position.roundToInt().coerceIn(0, count - 1)
        return max(0, c - reach)..min(count - 1, c + reach)
    }
}

// MARK: - 停稳 2 秒的盒面片段

internal object ShelfPreview {
    private var player: ExoPlayer? = null
    private var job: Job? = null
    private val scope = MainScope()
    var id by mutableStateOf<String?>(null)
        private set
    var ready by mutableStateOf(false)
        private set
    /** 盒面正在放第几集 */
    private var index = 0

    /** 定时关闭到点：盒面片段也停掉，露出封面 */
    init { me.rrmm.guoduo.player.SleepTimer.pauseShelf = { cancel() } }

    private var source: PlaySource? = null
    /** 这段是从播放页接回来的：画面本来就在放，淡入要快 */
    var relayed by mutableStateOf(false)
        private set
    private val frameListener = object : Player.Listener { override fun onRenderedFirstFrame() { ready = true } }

    private fun player(context: Context): ExoPlayer = player ?: newPlayer(context.applicationContext, focus = false).also { p ->
        p.repeatMode = Player.REPEAT_MODE_ONE   // 放完从头再来，盒面上一直有画面
        p.addListener(frameListener)
        player = p
    }

    /** 点进播放页：正放着的这台整个交出去，声音画面不断。没在放这部就返回 null */
    fun handoff(seriesId: String): Handoff? {
        val p = player ?: return null
        val s = source ?: return null
        if (id != seriesId || !ready) return null
        val h = Handoff(p, seriesId, index, s)
        if (!h.alive) return null
        p.removeListener(frameListener); p.removeListener(sizeListener)
        player = null; source = null
        job?.cancel(); job = null
        id = null; ready = false
        return h
    }

    /** 从播放页退回来：接着放同一台 */
    private fun adopt(h: Handoff, muted: Boolean) {
        player?.release()
        val p = h.player
        player = p; source = h.source; index = h.index
        ready = false; relayed = true
        p.addListener(frameListener); p.addListener(sizeListener)
        sizeListener.onVideoSizeChanged(p.videoSize)
        p.volume = if (muted) 0f else 1f
        p.playWhenReady = true
        view?.let { p.setVideoTextureView(it) }
        id = h.seriesId
        android.util.Log.i("GuoDuo", "盒面接回播放器 第${h.index + 1}集 ${p.currentPosition}ms")
    }

    fun cancel() {
        job?.cancel(); job = null
        player?.stop(); player?.clearMediaItems()
        id = null; ready = false; source = null; relayed = false
    }

    fun setMuted(muted: Boolean) { player?.volume = if (muted) 0f else 1f }

    /** 同 iOS：一退到后台立刻静音 + 暂停（不等系统慢慢收），回来按原开关接着放 */
    fun background() { player?.let { it.volume = 0f; it.pause() } }
    fun foreground(muted: Boolean) { player?.let { it.volume = if (muted) 0f else 1f; if (id != null) it.play() } }

    fun start(context: Context, it: ShelfItem, muted: Boolean) {
        cancel()
        PlayerRelay.takeForShelf(it.id)?.let { h -> adopt(h, muted); return }
        job = scope.launch {
            try {
                // 刚从播放页退回来：从播放页停下的那一集那一秒接着放，别回到旧断点
                val (index, at) = if (LastPlayed.fresh(it.id, 30 * 60_000L)) downloadedPoint(it.id, LastPlayed.index to LastPlayed.positionMs) else startPoint(it)
                val d = Api.detail(it.id)
                if (d.episodes.isEmpty()) return@launch
                val i = index.coerceIn(0, d.episodes.lastIndex)
                val ep = d.episodes[i]
                val item = PlayItem(it.id, it.ref.title, it.ref.cover, i, ep.index.takeIf { n -> n > 0 } ?: (i + 1), ep.vid, d.episodes.size, track = false)
                val source = Api.source(item)
                val p = player(context)
                p.removeListener(sizeListener); p.addListener(sizeListener)
                view?.let { v -> p.setVideoTextureView(v) }
                p.setMediaItem(mediaItem(item, source))
                p.volume = if (muted) 0f else 1f
                p.prepare()
                if (at > 1000) p.seekTo(at)
                android.util.Log.i("GuoDuo", "盒面起播 ${it.ref.title} 第${i + 1}集 从${at}ms")
                p.playWhenReady = true
                this@ShelfPreview.index = i
                this@ShelfPreview.source = source
                id = it.id
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                android.util.Log.i("GuoDuo", "盒面片段没放成：${e.message}")
            }
        }
    }

    /** 盒面正放着这部：放到第几集第几毫秒（点进去从这里接着播） */
    fun spot(seriesId: String): Pair<Int, Long>? {
        val p = player ?: return null
        if (id != seriesId || !ready) return null
        return index to p.currentPosition
    }

    private var view: TextureView? = null
    private var videoW = 0
    private var videoH = 0
    private val sizeListener = object : androidx.media3.common.Player.Listener {
        override fun onVideoSizeChanged(size: androidx.media3.common.VideoSize) {
            videoW = (size.width * size.pixelWidthHeightRatio).roundToInt(); videoH = size.height; crop()
        }
    }

    /** 片段按原比例铺满盒面（中心裁切），不拉伸 */
    private fun crop() {
        val v = view ?: return
        val vw = v.width.toFloat(); val vh = v.height.toFloat()
        if (vw <= 0f || vh <= 0f || videoW <= 0 || videoH <= 0) return
        val s = max(vw / videoW, vh / videoH)
        val m = android.graphics.Matrix()
        // TextureView 默认把画面拉满整块：先缩回原比例，再按铺满放大
        m.setScale(videoW * s / vw, videoH * s / vh, vw / 2f, vh / 2f)
        v.setTransform(m)
    }

    fun attach(v: TextureView) {
        view = v
        player?.removeListener(sizeListener); player?.addListener(sizeListener)
        player?.setVideoTextureView(v)
        v.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> crop() }
        crop()
    }
    fun detach(v: TextureView) { player?.clearVideoTextureView(v); if (view === v) view = null }

    /** 从哪集哪毫秒放：继续观看按断点；其余按本机进度，没有就第 1 集开头 */
    suspend fun startPoint(it: ShelfItem): Pair<Int, Long> {
        val point = if (it.resumeIndex != null) it.resumeIndex to it.resumeMs else {
            val seen = try { Api.watched(it.id) } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
            (seen?.episodeIndex?.coerceAtLeast(0) ?: 0) to (seen?.resumeMs() ?: 0L)
        }
        return downloadedPoint(it.id, point)
    }

    /** 离线模式：断点那集没下就跳到下好的那集开头 */
    private fun downloadedPoint(id: String, point: Pair<Int, Long>): Pair<Int, Long> {
        if (!Offline.mode) return point
        val e = Offline.entry(id) ?: return point
        val i = Offline.firstDownloaded(id, e.episodes.map { ep -> ep.vid }, point.first) ?: return point
        return if (i == point.first) point else i to 0L
    }
}

// MARK: - 首页

/** 专辑架记着停在哪部：进播放页 / 详情再退回来还停在那部；继续观看按最近观看排，刚看的那部排到第一个，盒子跟过去 */
private object ShelfMemory {
    var anchorId: String? = null
    /** 继续观看排第一的那部：退回来发现换了，就停到新的第一个 */
    var first: String? = null
    /** 这次离开是进了播放页 / 详情（会退回来），不是换页 */
    var keep = false
}

private val infos = mutableStateMapOf<String, ShelfInfo>()
private val seasons = mutableStateMapOf<String, List<ShelfSeason>>()

/** 片塔各列停在哪，进播放页再退回来还在原处 */
private val tower by lazy { TowerState() }

/** wall = 片塔样式 */
@Composable
fun ShelfHome(wall: Boolean = false) {
    val nav = LocalNav.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val dp = density.density
    val scope = rememberCoroutineScope()
    val model = HomeModel
    val prefs = remember { App.prefs() }
    var categoryId by remember { mutableStateOf(prefs.getString("shelf.category", "") ?: "") }
    var sound by remember { mutableStateOf(prefs.getBoolean("shelf.sound", true)) }
    var autoplay by remember { mutableStateOf(prefs.getBoolean("shelf.autoplay", true)) }
    var dockOpen by remember { mutableStateOf(false) }
    var tint by remember { mutableStateOf<Color?>(null) }
    var busy by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    val position = remember { Animatable(if (wall) tower.at(categoryId) else 0f) }
    /** 变一次 = 从分类列表里点选的，从那个分类的第一部看起 */
    var wallTop by remember { mutableIntStateOf(if (wall) tower.top else 0) }
    val wallMoving by remember(wall) { derivedStateOf { wall && tower.moving } }
    val wallSpan by remember(wall) { derivedStateOf { if (wall) tower.span else 1 } }
    var infoOf by remember { mutableStateOf<ShelfItem?>(null) }

    LaunchedEffect(Unit) { model.loadShelves(); loaded = true }
    ReloadShelvesWithLibrary()
    val shelvesReady = loaded && model.shelvesReady

    // 没选过：有观看记录先给继续观看，没有给今日热播
    val groups = shelfGroups()
    val category = groups.firstNotNullOfOrNull { g -> g.categories.firstOrNull { it.id == categoryId } } ?: groups[0].categories.let { if (Offline.mode || model.history.isNotEmpty()) it[0] else it[2] }
    // 横拖只在当前这组里换，不会从短剧滑进别的片源
    val group = groups.first { category in it.categories }
    val categories = group.categories
    LaunchedEffect(ShelfSources.libraries.map { it.id }) { ShelfSources.loadGenres() }
    val categoryIndex = categories.indexOf(category)
    fun itemsFor(c: ShelfCategory): List<ShelfItem>? = when (val k = c.kind) {
        ShelfKind.Continue -> if (!shelvesReady) null else model.history.take(30).map { h ->
            val ep = h.episodeIndex.coerceAtLeast(0) + 1
            ShelfItem(h.ref(), "", if (h.episodeCount > 0) "看到第${ep}集 / 共${h.episodeCount}集" else "看到第${ep}集",
                resumeIndex = h.episodeIndex.coerceAtLeast(0), resumeMs = h.resumeMs())
        }
        ShelfKind.Favorites -> if (!shelvesReady) null else model.favorites.map { f ->
            ShelfItem(f.ref(), "", if (f.episodeIndex >= 0 && f.lastEpisode > 0) "看到第${f.episodeIndex + 1}集" else if (f.episodeCount > 0) "共${f.episodeCount}集" else "追剧中")
        }
        ShelfKind.Offline -> Offline.playable.map { e ->
            ShelfItem(SeriesRef(e.id, e.title, Offline.coverUri(e)), e.intro, "", tags = listOf("已下载 ${e.doneCount} 集", bytesText(e.bytes)))
        }
        is ShelfKind.Source -> ShelfSources.items(k.shelf)?.map(::shelfItem)
        is ShelfKind.Rank -> model.rows[k.key]?.map { s ->
            val tags = (s.category ?: "").split(Regex("[,，/、· ]+")).filter { it.isNotBlank() }.take(2)
            ShelfItem(s.ref(), s.intro ?: "", tags.joinToString(" · ").ifEmpty { if (s.episodeCount > 0) "共${s.episodeCount}集" else "" }, s.playCount, tags, episodes = if (tags.isEmpty()) 0 else s.episodeCount)
        }
    }
    val items = itemsFor(category)
    val count = items?.size ?: 0
    val selected = if (count == 0) 0 else position.value.roundToInt().coerceIn(0, count - 1)
    val current = items?.getOrNull(selected)
    val settledId = if (dragging || wallMoving || position.isRunning) null else current?.id

    fun pick(id: String) {
        categoryId = id; prefs.edit().putString("shelf.category", id).apply()
        ShelfPreview.cancel()
        ShelfMemory.anchorId = null; ShelfMemory.first = null
        scope.launch { position.snapTo(0f) }
    }
    fun preloadHeads(all: Boolean) {
        val n = categories.size
        val pickList = if (all) categories else (1..min(wallSpan, max(1, n / 2))).flatMap { listOf(categories[(categoryIndex + it) % n], categories[((categoryIndex - it) % n + n) % n]) }.distinct()
        if (!all) pickList.forEach { c -> (c.kind as? ShelfKind.Source)?.let { k -> scope.launch { ShelfSources.load(k.shelf) } } }
        pickList.forEach { c -> (c.kind as? ShelfKind.Rank)?.let { k -> if (model.rows[k.key] == null) scope.launch { model.load(k.zone, k.board) } } }
    }
    fun setDock(open: Boolean) { if (open) preloadHeads(true); dockOpen = open }
    /** 电影点了就放；有好几集的先进选集页 */
    fun playExternal(x: ShelfExternal) {
        ShelfPreview.cancel()
        ShelfMemory.keep = true
        when (x) {
            is ShelfExternal.Nas -> if (x.item.isSeries) nav.nasEpisodes(x.item) else nav.external(ExternalPlayback.nas(x.item).also { it.onNasProgress = ::nasProgress })
            is ShelfExternal.Vod -> scope.launch {
                busy = true
                try {
                    val full = VodApi.detail(x.item, VodStore.site(x.item.site) ?: return@launch)
                    if (full.lines.any { it.episodes.size > 1 }) nav.vodDetail(full) else nav.external(ExternalPlayback.vod(full, full.lines.first(), 0))
                } catch (e: CancellationException) { throw e } catch (e: Exception) {
                    android.widget.Toast.makeText(context, sourceError(e), android.widget.Toast.LENGTH_LONG).show()
                } finally { busy = false }
            }
        }
    }
    fun play(it: ShelfItem) {
        if (busy) return
        it.external?.let { x -> playExternal(x); return }
        busy = true
        val spot = ShelfPreview.spot(it.id)
        ShelfPreview.handoff(it.id)?.let { h -> PlayerRelay.toPage(h) }
        ShelfPreview.cancel()
        ShelfMemory.keep = true
        scope.launch {
            try {
                val (i, at) = spot ?: ShelfPreview.startPoint(it)
                android.util.Log.i("GuoDuo", "专辑架点进 ${it.ref.title} 盒面=${spot != null} 第${i + 1}集 ${at}ms")
                nav.play(it.ref, i, at)
            } finally { busy = false }
        }
    }

    LaunchedEffect(category.id) {
        (category.kind as? ShelfKind.Rank)?.let { model.load(it.zone, it.board) }
        (category.kind as? ShelfKind.Source)?.let { ShelfSources.load(it.shelf) }
    }
    LaunchedEffect(category.id, wallSpan) { preloadHeads(false) }
    // 翻到离架尾还剩 6 盒时接着拉下一页（榜单分类）
    LaunchedEffect(selected, count, category.id) {
        (category.kind as? ShelfKind.Source)?.let { if (count > 0 && selected >= count - 6) ShelfSources.more(it.shelf) }
        val k = category.kind as? ShelfKind.Rank ?: return@LaunchedEffect
        if (count > 0 && selected >= count - 6 && model.hasMore(k.zone, k.board)) model.loadMore(k.zone, k.board)
    }
    // 台面主色：连翻时只取停下来那盒
    LaunchedEffect(current?.id) {
        val c = current ?: return@LaunchedEffect
        delay(120)
        try { heroTint(context, c.ref.cover)?.let { tint = it } } catch (e: CancellationException) { throw e } catch (_: Throwable) { }
    }
    // 统计 / 选季：停稳才拉，拉过的不重拉
    LaunchedEffect(settledId) {
        val id = settledId ?: return@LaunchedEffect
        if (current?.external != null) return@LaunchedEffect
        delay(250)
        if (infos[id] == null) try {
            val d = Api.detail(id)
            infos[id] = ShelfInfo(d.heatText, d.playCount, listOfNotNull(d.hotTag.takeIf { it.isNotEmpty() }), d.actors.toList(), d.intro)
        } catch (e: CancellationException) { throw e } catch (_: Throwable) { }
        // 西饭 / 河马没有选季
        if (seasons[id] == null && !OtherSources.`is`(id)) try {
            val list = Api.seasons(id).map { ShelfSeason(it.id, it.title, it.cover, it.number) }.sortedBy { it.number }
            seasons[id] = list
            list.forEach { s -> if (seasons[s.id] == null) seasons[s.id] = list }   // 同系列各季都记上
        } catch (e: CancellationException) { throw e } catch (_: Throwable) { }
    }
    // 退回来时盒子停回原来那部（按剧认，不按位置）
    var restored by remember { mutableStateOf(ShelfMemory.anchorId == null) }
    LaunchedEffect(items?.map { it.id }) {
        val list = items ?: return@LaunchedEffect
        // 片塔自己记着各列的位置
        if (wall) { restored = true; return@LaunchedEffect }
        if (category.kind == ShelfKind.Continue && list.isNotEmpty()) {
            if (ShelfMemory.first != null && ShelfMemory.first != list[0].id) ShelfMemory.anchorId = list[0].id
            ShelfMemory.first = list[0].id
        }
        val a = ShelfMemory.anchorId
        val j = if (a == null) -1 else list.indexOfFirst { it.id == a }
        if (j >= 0 && !dragging && j != selected) position.snapTo(j.toFloat())
        if (list.isNotEmpty()) restored = true
    }
    LaunchedEffect(settledId, restored) { if (restored && position.value.roundToInt() == selected) settledId?.let { ShelfMemory.anchorId = it } }
    // 停在一盒上就开始放（取详情、片源、缓冲本身要时间，不再额外等）；续播的从断点放
    // 盒子还没停回原来那部时不放：不然先放了第 1 盒，播放页交回来的播放器就对不上号了
    LaunchedEffect(settledId, autoplay, dockOpen, restored) {
        // 刚归位的那一下，这里拿到的还是归位前的盒子：等界面跟上再放
        if (!restored || position.value.roundToInt() != selected) return@LaunchedEffect
        ShelfPreview.cancel()
        val it = current
        if (!autoplay || settledId == null || it == null || it.external != null || dockOpen) return@LaunchedEffect
        ShelfPreview.start(context, it, muted = !sound)
    }
    DisposableEffect(Unit) {
        ShelfMemory.keep = false
        onDispose {
            ShelfPreview.cancel()
            // 点进播放页时交出去的那台不能关；去别处就关掉没人接的
            if (!ShelfMemory.keep) PlayerRelay.drop()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { ShelfPreview.background(); PlayerRelay.drop() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { ShelfPreview.foreground(muted = !sound) }
    // 离线开关一切，专辑架换一套
    // 只在真的切了开关时换；从播放页退回来也会走到这里，那时不能把盒子归零、把接回来的播放器关掉
    var offlineShown by remember { mutableStateOf(Offline.mode) }
    LaunchedEffect(Offline.mode) {
        if (offlineShown == Offline.mode) return@LaunchedEffect
        offlineShown = Offline.mode
        ShelfPreview.cancel(); position.snapTo(0f)
    }

    val shade by animateColorAsState(tint ?: GD.surfaceHigh, tween(600), label = "shelfTint")
    val posture = LocalPosture.current
    val tabs = LocalTabInsets.current
    var originY by remember { mutableStateOf(0f) }

    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { originY = it.positionInWindow().y }) {
        val W = maxWidth
        val H = maxHeight
        val statusTop = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
        val navBottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
        // 竖胶囊底边离屏底 34。全局竖胶囊还没合进来时（窄屏仍是底部横胶囊），分类胶囊垫到横胶囊上面，不叠在一起
        val dockBottom = if (tabs.end == 0.dp && tabs.bottom > navBottom) max(NavCapsule.bottom.value, (tabs.bottom + 8.dp).value).dp else NavCapsule.bottom
        val reserve = max(NavCapsule.reserve.value, tabs.end.value).dp
        val dockH = 66.dp
        val captionH = 116.dp
        val headerH = 96.dp
        val tallCaptionH = 46.dp

        // 半折叠（桌面姿态，横折痕）：上半屏只放专辑，下半屏放信息 + 分类胶囊
        val crease = posture.split?.takeIf { it.separating && !it.vertical }?.let { s ->
            val shift = with(density) { originY.toDp() }
            (s.start - shift) to (s.end - shift)
        }?.takeIf { it.first > H * 0.2f && it.second < H * 0.85f }
        // 直板机竖屏（细长）：片名 + 热度挪到盒子上方，盒子下面只放选季
        val tall = crease == null && H / W > 1.75f
        // 直板机横屏（矮屏）：左半屏大盒子，右半屏信息栏 + 分类胶囊
        val wide = crease == null && W / H > 1.6f && H < 520.dp
        val shelfW = W * 0.5f
        val infoX = shelfW + 4.dp
        val infoW = W - infoX - reserve
        val top = max(statusTop.value, 20f).dp + 20.dp + (if (tall) headerH else 0.dp)
        val g = when {
            crease != null -> ShelfGeo.fold(W.value * dp, (max(statusTop.value, 20f) + 8) * dp, crease.first.value * dp, dp)
            wide -> ShelfGeo.wide(0f, shelfW.value * dp, 18 * dp, 14 * dp, H.value * dp, dp)
            else -> ShelfGeo.normal(W.value * dp, H.value * dp, top.value * dp, (dockBottom + dockH + 14.dp).value * dp, (if (tall) tallCaptionH else captionH).value * dp, dp)
        }
        fun px(v: Float) = (v / dp).dp

        // 黑玻璃台面：近黑底 + 中间那盒封面主色当「玻璃里的光」，上沿极淡白光、底下压暗
        Canvas(Modifier.fillMaxSize()) {
            val r = max(size.width, size.height)
            drawRect(GD.shelfBase)
            drawRect(Brush.radialGradient(listOf(shade.copy(alpha = 0.55f), shade.copy(alpha = 0.16f), Color.Transparent), Offset(size.width * 0.5f, size.height * 0.22f), r * 0.75f))
            drawRect(Brush.radialGradient(listOf(shade.copy(alpha = 0.2f), Color.Transparent), Offset(size.width * 0.5f, size.height * 1.05f), r * 0.6f))
            drawRect(Brush.horizontalGradient(listOf(shade.copy(alpha = 0.12f), Color.Transparent, shade.copy(alpha = 0.12f))))
            drawRect(Brush.verticalGradient(listOf(white.copy(alpha = 0.05f), Color.Transparent, GD.ink.copy(alpha = 0.3f))))
        }

        val dragMod = Modifier.pointerInput(count, g.pitch) {
            val tracker = VelocityTracker()
            var origin = 0f
            var dx = 0f
            detectHorizontalDragGestures(
                onDragStart = { origin = position.value; dx = 0f; tracker.resetTracking(); dragging = true; ShelfPreview.cancel() },
                onDragEnd = {
                    dragging = false
                    val n = max(1, count)
                    // 预测落点只信一半，轻轻一甩不至于飞出去十几盒
                    val v = tracker.calculateVelocity().x
                    val end = dx + v * 0.25f * 0.5f
                    val target = (origin - end / g.pitch).roundToInt().coerceIn(0, n - 1).toFloat()
                    scope.launch { position.animateTo(target, spring(dampingRatio = 0.86f, stiffness = 190f)) }
                },
                onDragCancel = { dragging = false; scope.launch { position.animateTo(position.value.roundToInt().coerceIn(0, max(0, count - 1)).toFloat()) } },
            ) { change, amount ->
                dx += amount
                tracker.addPosition(change.uptimeMillis, change.position)
                val n = max(1, count).toFloat()
                var p = origin - dx / g.pitch
                // 越过两头带阻尼
                if (p < 0) p *= 0.25f else if (p > n - 1) p = n - 1 + (p - n + 1) * 0.25f
                scope.launch { position.snapTo(p) }
            }
        }
        // 点盒子 = 直接播这一部（两侧的也一样）
        // 手势协程只在 key 变时重启：selected / dockOpen / play 要读最新的，不然一直按第一次的「第 0 盒」算，点哪盒都播第一部
        val tapState = rememberUpdatedState(Triple(items, dockOpen, ::play))
        val tapMod = Modifier.pointerInput(g.cx, g.cy, g.w) {
            detectTapGestures { p ->
                val (list0, docked, playNow) = tapState.value
                val list = list0 ?: return@detectTapGestures
                if (docked || list.isEmpty() || abs(p.y - g.cy) > g.h / 2 + 10 * dp) return@detectTapGestures
                val selected = position.value.roundToInt().coerceIn(0, list.size - 1)
                val base = selected.toFloat()
                val best = g.visible(base, list.size).minByOrNull { abs(g.cx + g.x(it - base) - p.x) } ?: return@detectTapGestures
                if (best != selected) scope.launch { position.animateTo(best.toFloat(), spring(dampingRatio = 0.86f, stiffness = 190f)) }
                playNow(list[best])
            }
        }

        if (wall) {
            // 塔占满，底下一条胶囊；半折叠：塔在上半屏，简介和胶囊在下半屏
            val headerY = max(statusTop.value, 14f) + 24
            val floorY = crease?.first?.value ?: (H - dockBottom - dockH - 6.dp).value
            val region = Rect(8 * dp, (headerY + 26) * dp, (W - reserve).value * dp, max(headerY + 66, floorY) * dp)
            val n = categories.size
            val near = (-wallSpan..wallSpan).map { categories[((categoryIndex + it) % n + n) % n] }.distinct()
            val lists = near.mapNotNull { c -> itemsFor(c)?.let { c.id to it } }.toMap()
            tower.onTurn = { id ->
                categoryId = id; prefs.edit().putString("shelf.category", id).apply()
                ShelfPreview.cancel()
                scope.launch { position.snapTo(tower.at(id)) }
            }
            tower.onSettle = { id, r -> if (id == category.id) scope.launch { position.snapTo(r.toFloat()) } }
            tower.onNeedMore = { scope.launch { when (val k = category.kind) {
                is ShelfKind.Source -> ShelfSources.more(k.shelf)
                is ShelfKind.Rank -> if (model.hasMore(k.zone, k.board)) model.loadMore(k.zone, k.board)
                else -> Unit
            } } }
            tower.onPlay = ::play
            SideEffect { tower.apply(categories, category.id, wallTop, lists, region, dp) }
            Tower(tower, headerY * dp, region, current?.ref?.title ?: "", ShelfPreview.id) { setDock(true) }
            if (crease != null && current != null) FoldPanel(current, W - 8.dp - reserve, crease.second + 14.dp, H - (dockBottom + dockH + 12.dp), ::play) { ShelfMemory.keep = true; nav.open(it) }
        }
        // 片塔只在没片可摆时用下面这块：转圈、出错重试、空架子
        if (!wall || items?.isEmpty() == true || (items == null && (category.kind as? ShelfKind.Rank)?.let { model.failed[it.key] } != null)) Box(if (wall) Modifier.padding(top = 90.dp) else Modifier.fillMaxSize().then(dragMod).then(tapMod)) {
            when {
                items == null -> Box(Modifier.fillMaxWidth().height(px(g.bottom)), contentAlignment = Alignment.Center) {
                    val err = (category.kind as? ShelfKind.Rank)?.let { model.failed[it.key] }
                    if (err != null) Text("加载失败，点我重试\n$err", color = GD.text2, fontSize = 14.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.clickable { (category.kind as? ShelfKind.Rank)?.let { k -> scope.launch { model.load(k.zone, k.board, force = true) } } }.padding(24.dp))
                    else CircularProgressIndicator(color = white, strokeWidth = 2.dp)
                }
                items.isEmpty() -> Column(Modifier.fillMaxWidth().height(px(g.bottom)), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(category.icon, contentDescription = null, tint = white.copy(alpha = 0.5f), modifier = Modifier.size(34.dp))
                    val source = (category.kind as? ShelfKind.Source)?.shelf
                    val failed = source?.let { ShelfSources.error(it) }
                    if (failed != null) Text("$failed\n点我重试", color = white.copy(alpha = 0.6f), fontSize = 14.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.clickable { scope.launch { ShelfSources.retry(source) } }.padding(24.dp))
                    else Text(when (category.kind) { ShelfKind.Continue -> "还没有看过的剧"; ShelfKind.Favorites -> "还没有追的剧"; ShelfKind.Offline -> "还没有下载的剧：到剧集详情页点下载"; else -> "这一架暂时是空的" }, color = white.copy(alpha = 0.6f), fontSize = 14.sp)
                }
                else -> {
                    ShelfStage(items, position.value, g, maskW = if (wide) (shelfW + 8.dp).value * dp else null)
                    // 盒面片段：只给停稳的中间那盒，首帧出来才淡入
                    val vid = ShelfPreview.id
                    if (vid != null && vid == current?.id && !dragging) ShelfVideo(g, density)
                    when {
                        wide -> WidePanel(items[selected], infoX, infoW, H - (dockBottom + dockH + 12.dp), ::play) { ShelfMemory.keep = true; nav.open(it) }
                        crease != null -> FoldPanel(items[selected], W - 8.dp - reserve, crease.second + px(g.h * ShelfGeo.REFL * 0.3f), H - (dockBottom + dockH + 12.dp), ::play) { ShelfMemory.keep = true; nav.open(it) }
                        tall -> TallCaption(items[selected], g, W, reserve, top - headerH, headerH, tallCaptionH) { ShelfMemory.keep = true; nav.open(it) }
                        else -> Caption(items[selected], g, W, reserve, captionH) { ShelfMemory.keep = true; nav.open(it) }
                    }
                }
            }
        }

        // NAS 电影没有详情页：弹一张简介
        infoOf?.let { x ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { infoOf = null }, containerColor = GD.surface,
                title = { Text(x.ref.title, color = GD.text, fontSize = 18.sp) },
                text = { Text(listOf(x.subtitle, x.intro.ifEmpty { "没有简介" }).filter { it.isNotEmpty() }.joinToString("\n"), color = GD.text2) },
                confirmButton = { androidx.compose.material3.TextButton({ infoOf = null; play(x) }) { Text("播放", color = GD.accent) } },
                dismissButton = { androidx.compose.material3.TextButton({ infoOf = null }) { Text("关闭", color = GD.text2) } },
            )
        }
        // 拉开分类时整块压暗，点空白收起
        AnimatedVisibility(dockOpen, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(GD.ink.copy(alpha = 0.35f)).clickable(remember { MutableInteractionSource() }, null) { setDock(false) })
        }
        // 分类胶囊：原长度，在「屏幕左边 → 竖胶囊左边缘」这段里居中，底边跟竖胶囊底边对齐；横屏放右栏底部、宽同右栏
        val dockW = if (wide) infoW else max(220f, min((W - reserve * 2).value, 720f)).dp
        val dockX = if (wide) infoX else (W - (reserve - 8.dp) - dockW) / 2
        Dock(
            groups, group, category, categoryIndex, items?.firstOrNull(), dockW, H, dockH, dockOpen, sound, autoplay,
            onSound = { sound = !sound; prefs.edit().putBoolean("shelf.sound", sound).apply(); ShelfPreview.setMuted(!sound) },
            onAutoplay = { autoplay = !autoplay; prefs.edit().putBoolean("shelf.autoplay", autoplay).apply(); if (!autoplay) ShelfPreview.cancel() },
            onToggle = { setDock(!dockOpen) },
            onStep = { step -> val n = categories.size; pick(categories[(categoryIndex + step + n) % n].id) },
            onPick = { pick(it); wallTop++; setDock(false) },
            onInfo = if (!wall || current == null) null else ({ when (val x = current.external) {
                null -> { ShelfPreview.cancel(); ShelfMemory.keep = true; nav.open(current.ref) }
                is ShelfExternal.Vod -> { ShelfMemory.keep = true; nav.vodDetail(x.item) }
                is ShelfExternal.Nas -> if (x.item.isSeries) { ShelfMemory.keep = true; nav.nasEpisodes(x.item) } else infoOf = current
            } }),
            modifier = Modifier.align(Alignment.BottomStart).offset(x = dockX).padding(bottom = dockBottom),
        )
    }
}

// MARK: - 台面上那排盒子（一块画布画完：封面 / 书脊 / 倒影都按同一套 3D 投影）

@Composable
private fun ShelfStage(items: List<ShelfItem>, position: Float, g: ShelfGeo, maskW: Float?) {
    val context = LocalContext.current
    val measurer = rememberTextMeasurer()
    val range = g.visible(position, items.size)
    val painters = HashMap<String, Painter>()
    for (i in range) {
        val it = items[i]
        key(it.id) {
            val req = remember(it.ref.cover) {
                ImageRequest.Builder(context).data(ImageUrls.sized(ImageUrls.compatible(it.ref.cover), 480)?.takeIf { u -> u.isNotEmpty() })
                    .addHeader("User-Agent", RedFruitUserAgent.app()).size(480, 640).build()
            }
            painters[it.id] = rememberAsyncImagePainter(req)
        }
    }
    Canvas(Modifier.fillMaxSize().semantics { contentDescription = "专辑架：${items.getOrNull(position.roundToInt().coerceIn(0, items.size - 1))?.ref?.title ?: ""}" }) {
        val layer = maskW != null
        if (layer) drawContext.canvas.saveLayer(Rect(Offset.Zero, size), Paint())
        // 远的先画，近的压上面（同 iOS zIndex = -|d| + d·1e-4）
        val order = range.sortedBy { -abs(it - position) + (it - position) * 1e-4f }
        for (i in order) {
            val d = i - position
            val it = items[i]
            val painter = painters[it.id]
            drawReflection(g, d, painter)
            drawCover(g, d, painter, g.dimming(d))
            if (g.spineFacing(d) > 0.035f) drawSpine(g, d, painter, it.ref.title, measurer)
        }
        // 横屏：两边的盒子只在左半块里，右端渐隐，不钻到信息栏底下
        if (layer) {
            drawRect(Brush.horizontalGradient(0f to GD.ink, 0.88f to GD.ink, 1f to Color.Transparent, startX = 0f, endX = maskW!!), blendMode = BlendMode.DstIn)
            drawContext.canvas.restore()
        }
    }
}

/** 本地矩形 (0,0)-(lw,lh) → 屏幕四边形的透视矩阵（四点对四点） */
private fun quad(lw: Float, lh: Float, p: List<Offset>): android.graphics.Matrix {
    val m = android.graphics.Matrix()
    m.setPolyToPoly(floatArrayOf(0f, 0f, lw, 0f, lw, lh, 0f, lh), 0, floatArrayOf(p[0].x, p[0].y, p[1].x, p[1].y, p[2].x, p[2].y, p[3].x, p[3].y), 0, 4)
    return m
}

private inline fun DrawScope.inQuad(m: android.graphics.Matrix, block: DrawScope.() -> Unit) {
    val c = drawContext.canvas.nativeCanvas
    c.save(); c.concat(m); block(); c.restore()
}

private fun ShelfGeo.coverQuad(d: Float): List<Offset> =
    listOf(project(d, -w / 2, -h / 2, 0f), project(d, w / 2, -h / 2, 0f), project(d, w / 2, h / 2, 0f), project(d, -w / 2, h / 2, 0f))

/** 盒子正面：封面铺满 + 影碟盒的塑料感（左侧铰链条、斜向覆膜反光、细边） */
/** 封面按原比例铺满（多出来的裁掉，同 iOS scaledToFill），不再硬拉成盒子比例 */
private fun DrawScope.drawFill(painter: Painter, w: Float, h: Float) {
    val src = painter.intrinsicSize
    if (src.isUnspecified || src.width <= 0f || src.height <= 0f) { with(painter) { draw(Size(w, h)) }; return }
    val s = max(w / src.width, h / src.height)
    val dw = src.width * s
    val dh = src.height * s
    clipRect(0f, 0f, w, h) {
        translate((w - dw) / 2f, (h - dh) / 2f) { with(painter) { draw(Size(dw, dh)) } }
    }
}

private fun DrawScope.drawCover(g: ShelfGeo, d: Float, painter: Painter?, dim: Float) {
    val w = g.w; val h = g.h; val dp = density
    inQuad(quad(w, h, g.coverQuad(d))) { coverFace(w, h, dp, painter, dim) }
}

private fun DrawScope.coverFace(w: Float, h: Float, dp: Float, painter: Painter?, dim: Float) {
    val clip = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, 3 * dp, 3 * dp)) }
    clipPath(clip) {
        drawRect(GD.shelfCase, size = Size(w, h))
        if (painter != null) drawFill(painter, w, h)
        // 铰链条：盒子左边一道压暗 + 一条高光
        drawRect(Brush.horizontalGradient(listOf(GD.ink.copy(alpha = 0.45f), white.copy(alpha = 0.10f), GD.ink.copy(alpha = 0.12f), Color.Transparent), 0f, w * 0.075f), size = Size(w * 0.075f, h))
        // 覆膜反光：左上一道斜光
        drawRect(Brush.linearGradient(0f to white.copy(alpha = 0.20f), 0.35f to white.copy(alpha = 0.04f), 0.5f to Color.Transparent, 1f to GD.ink.copy(alpha = 0.12f), start = Offset.Zero, end = Offset(w, h)), size = Size(w, h))
        if (dim > 0) drawRect(GD.ink.copy(alpha = dim), size = Size(w, h))
    }
    drawRoundRect(white.copy(alpha = 0.14f), size = Size(w, h), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3 * dp), style = Stroke(0.7f * dp))
}

/** 黑玻璃台面上的倒影：同样的变形以盒底为轴上下翻过来，越往下越淡 */
private fun DrawScope.drawReflection(g: ShelfGeo, d: Float, painter: Painter?) {
    val axis = g.bottom + 1 * density
    val q = g.coverQuad(d).map { Offset(it.x, 2 * axis - it.y) }
    val top = axis
    val bottom = axis + g.h * ShelfGeo.REFL
    drawContext.canvas.saveLayer(Rect(0f, top - g.h * 0.2f, size.width, bottom + 2), Paint())
    inQuad(quad(g.w, g.h, q)) { coverFace(g.w, g.h, density, painter, g.dimming(d)) }
    drawRect(
        Brush.verticalGradient(0f to GD.ink.copy(alpha = 0.5f), 0.4f to GD.ink.copy(alpha = 0.22f), 0.733f to GD.ink.copy(alpha = 0.06f), 1f to Color.Transparent, startY = top, endY = bottom),
        topLeft = Offset(0f, top - g.h * 0.2f), size = Size(size.width, bottom - top + g.h * 0.2f + 2), blendMode = BlendMode.DstIn,
    )
    drawContext.canvas.restore()
}

/** 书脊：竖在靠外那条边上往后伸一个厚度；封面压暗当底色，竖排剧名，转正时压暗 */
private fun DrawScope.drawSpine(g: ShelfGeo, d: Float, painter: Painter?, title: String, measurer: androidx.compose.ui.text.TextMeasurer) {
    val t = g.thickness; val h = g.h
    val outer = if (g.angle(d) > 0) -1f else 1f
    val ex = outer * g.w / 2
    // 本地书脊 (0..t) → 3D：outer=1 时 u=0 在正面、u=t 在背面；outer=-1 反过来
    val z0 = if (outer > 0) 0f else -t
    val z1 = if (outer > 0) -t else 0f
    val q = listOf(g.project(d, ex, -h / 2, z0), g.project(d, ex, -h / 2, z1), g.project(d, ex, h / 2, z1), g.project(d, ex, h / 2, z0))
    val facing = g.spineFacing(d)
    inQuad(quad(t, h, q)) {
        clipPath(Path().apply { addRect(Rect(0f, 0f, t, h)) }) {
            drawRect(GD.shelfCase, size = Size(t, h))
            if (painter != null) drawFill(painter, t, h)
            drawRect(GD.ink.copy(alpha = 0.45f), size = Size(t, h))
            val style = TextStyle(color = white.copy(alpha = 0.9f), fontSize = (max(6f, t / density * 0.5f)).sp, fontWeight = FontWeight.SemiBold)
            val layout = measurer.measure(title, style, maxLines = 1, softWrap = false)
            rotate(90f, Offset(t / 2, h / 2)) {
                drawText(layout, topLeft = Offset(t / 2 - layout.size.width / 2f, h / 2 - layout.size.height / 2f))
            }
            // 两条棱：一亮一暗
            drawRect(white.copy(alpha = 0.25f), size = Size(0.8f * density, h))
            drawRect(GD.ink.copy(alpha = 0.4f), topLeft = Offset(t - 0.8f * density, 0f), size = Size(0.8f * density, h))
            drawRect(GD.ink.copy(alpha = 0.32f * (1 - facing)), size = Size(t, h))
        }
    }
}

/** 盒面上的片段：贴在中间那盒正面（停稳时盒子侧 12°，同样的透视），首帧出来才淡入 */
@Composable
private fun ShelfVideo(g: ShelfGeo, density: androidx.compose.ui.unit.Density) {
    val alpha by animateFloatAsState(if (ShelfPreview.ready) 1f else 0f, tween(if (ShelfPreview.relayed) 120 else 600), label = "clip")
    val wDp = with(density) { g.w.toDp() }
    val hDp = with(density) { g.h.toDp() }
    // iOS 透视距离 = w / 0.22；安卓相机距离按「英寸 × 72」换算
    val camera = g.w / ShelfGeo.PERSP / 72f * density.density * 160f
    AndroidView(
        factory = { c -> TextureView(c).also { ShelfPreview.attach(it) } },
        onRelease = { ShelfPreview.detach(it) },
        // 旋转/透明/圆角直接设在 TextureView 自己身上：套 Compose graphicsLayer（离屏图层 + 裁切）时，
        // 视频帧和图层合成对不上拍，盒面会周期性整块闪黑
        update = { v ->
            v.alpha = alpha
            v.rotationY = g.angle(0f).toFloat()
            v.cameraDistance = camera
            if (v.outlineProvider !is RoundBox) { v.outlineProvider = RoundBox(3f * density.density); v.clipToOutline = true }
        },
        modifier = Modifier
            .offset { IntOffset((g.cx - g.w / 2).roundToInt(), (g.cy - g.h / 2).roundToInt()) }
            .size(wDp, hDp),
    )
}

private class RoundBox(private val r: Float) : android.view.ViewOutlineProvider() {
    override fun getOutline(view: android.view.View, outline: android.graphics.Outline) { outline.setRoundRect(0, 0, view.width, view.height, r) }
}

// MARK: - 文字区

@Composable
private fun Title(it: ShelfItem, size: Int = 31) {
    Text(
        it.ref.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
        style = TextStyle(brush = goldBrush, fontFamily = brush, fontSize = size.sp, shadow = Shadow(GD.shelfGold.copy(alpha = 0.55f), Offset.Zero, 18f)),
    )
}

@Composable
private fun Stats(it: ShelfItem) {
    val info = infos[it.id]
    val heat = info?.heat?.takeIf { it.isNotEmpty() }?.let { h -> if (h.contains("热")) h else "${h}热度" }
    val plays = (info?.plays?.takeIf { it > 0 } ?: it.plays.takeIf { it > 0 })?.let { "${count(it)}播放" }
    val parts = listOfNotNull(heat?.let { Icons.Filled.LocalFireDepartment to it }, plays?.let { Icons.Filled.PlayArrow to it })
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (parts.isEmpty()) Text(if (it.episodes > 0) "共${it.episodes}集" else it.subtitle.ifEmpty { " " }, color = white.copy(alpha = 0.72f), fontSize = 13.sp, maxLines = 1)
        parts.forEach { (icon, text) ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = GD.shelfIcon, modifier = Modifier.size(12.dp))
                Text(text, color = white.copy(alpha = 0.72f), fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

private fun count(n: Long): String {
    val d = n.toDouble()
    fun fmt(v: Double, whole: Boolean) = (if (whole) "%.0f" else "%.1f").format(v).removeSuffix(".0")
    return when {
        d >= 1e8 -> fmt(d / 1e8, d >= 1e9) + "亿"
        d >= 1e4 -> fmt(d / 1e4, d >= 1e6) + "万"
        else -> "$n"
    }
}

/** 选季：一排放得下就居中（leading = 靠左），放不下从最左排起横滑、右端渐隐 */
@Composable
private fun SeasonBar(list: List<ShelfSeason>, current: String, width: Dp, leading: Boolean = false, open: (SeriesRef) -> Unit) {
    val scroll = rememberScrollState()
    BoxWithConstraints(Modifier.width(width).height(30.dp)) {
        val fits = scroll.maxValue == 0
        Row(
            Modifier.fillMaxWidth().horizontalScroll(scroll)
                .graphicsLayer { alpha = 0.99f }
                .then(if (!fits) Modifier.fadeEnd() else Modifier),
            horizontalArrangement = Arrangement.spacedBy(8.dp, if (fits && !leading) Alignment.CenterHorizontally else Alignment.Start),
        ) {
            Spacer(Modifier.width(0.dp))
            list.forEach { s ->
                val on = s.id == current
                Box(
                    Modifier.height(30.dp).clip(CircleShape)
                        .then(if (on) Modifier.background(goldBrush) else Modifier.background(white.copy(alpha = 0.08f)).border(0.6.dp, white.copy(alpha = 0.18f), CircleShape))
                        .clickable { ShelfPreview.cancel(); ShelfMemory.keep = true; open(SeriesRef(s.id, s.title, s.cover)) }.padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("第${s.number}季", color = if (on) GD.ink.copy(alpha = 0.85f) else white.copy(alpha = 0.85f), fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1) }
            }
            Spacer(Modifier.width(0.dp))
        }
    }
}

/** 右端渐隐（选季放不下时） */
private fun Modifier.fadeEnd(): Modifier = this
    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(Brush.horizontalGradient(0f to GD.ink, 0.9f to GD.ink, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
    }

/** 盒子下面：毛笔金字片名 / 热度·播放 / 选季（排在倒影下面，不盖倒影） */
@Composable
private fun Caption(it: ShelfItem, g: ShelfGeo, W: Dp, reserve: Dp, captionH: Dp, open: (SeriesRef) -> Unit) {
    val density = LocalDensity.current
    val y = with(density) { (g.bottom + g.h * ShelfGeo.REFL).toDp() }
    val list = seasons[it.id] ?: emptyList()
    val colW = max(200f, (W - reserve * 2).value).dp
    // 选季跟分类胶囊同一段：屏幕最左边（留 8）→ 竖胶囊内沿
    val segW = W - 8.dp - reserve
    Column(Modifier.offset(y = y).width(W).height(captionH), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Box(Modifier.width(colW), contentAlignment = Alignment.Center) { Title(it) }
        Box(Modifier.width(colW), contentAlignment = Alignment.Center) { Stats(it) }
        if (list.size > 1) Box(Modifier.fillMaxWidth().padding(start = 8.dp)) { SeasonBar(list, it.id, segW, open = open) }
        else if (it.second.isNotEmpty()) Text(it.second, color = white.copy(alpha = 0.5f), fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** 直板机竖屏：片名 + 热度放到状态栏和盒顶之间的正中，盒子下面只放选季 */
@Composable
private fun TallCaption(it: ShelfItem, g: ShelfGeo, W: Dp, reserve: Dp, headerTop: Dp, headerH: Dp, tallCaptionH: Dp, open: (SeriesRef) -> Unit) {
    val density = LocalDensity.current
    val boxTop = with(density) { g.top.toDp() }
    val list = seasons[it.id] ?: emptyList()
    val colW = max(200f, (W - reserve * 2).value).dp
    Column(
        Modifier.offset(y = (headerTop - 20.dp + boxTop) / 2 - headerH / 2).width(W).height(headerH),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.width(colW), contentAlignment = Alignment.Center) { Title(it) }
        Stats(it)
        if (list.size <= 1 && it.second.isNotEmpty()) Text(it.second, color = white.copy(alpha = 0.5f), fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
    if (list.size > 1) {
        val y = with(density) { (g.bottom + g.h * ShelfGeo.REFL).toDp() }
        Box(Modifier.offset(x = 8.dp, y = y).height(tallCaptionH)) { SeasonBar(list, it.id, W - 8.dp - reserve, open = open) }
    }
}

/** 片名带金色 ▶，点了播放 */
@Composable
private fun PlayTitle(it: ShelfItem, play: (ShelfItem) -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).clickable { play(it) }.semantics { contentDescription = "播放 ${it.ref.title}" },
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f, fill = false)) { Title(it) }
        Box(Modifier.size(24.dp).clip(CircleShape).background(goldBrush), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = GD.ink.copy(alpha = 0.85f), modifier = Modifier.size(17.dp))
        }
    }
}

/** 横屏右栏：片名（点了播放）/ 热度 / 标签 / 简介 4 行 / 选季靠左，竖着居中 */
@Composable
private fun WidePanel(it: ShelfItem, x: Dp, w: Dp, h: Dp, play: (ShelfItem) -> Unit, open: (SeriesRef) -> Unit) {
    val info = infos[it.id]
    val list = seasons[it.id] ?: emptyList()
    Column(Modifier.offset(x = x).width(w).requiredHeight(h), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
        PlayTitle(it, play)
        Stats(it)
        val tags = (info?.tags.orEmpty() + it.tags).distinct().take(3)
        if (tags.isNotEmpty()) Text(tags.joinToString(" · "), color = white.copy(alpha = 0.55f), fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        val intro = it.intro.ifEmpty { info?.intro ?: "" }
        if (intro.isNotEmpty()) Text(intro, color = white.copy(alpha = 0.62f), fontSize = 13.sp, lineHeight = 18.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
        else if (it.second.isNotEmpty()) Text(it.second, color = white.copy(alpha = 0.5f), fontSize = 12.sp, maxLines = 1)
        if (list.size > 1) SeasonBar(list, it.id, w, leading = true, open = open)
    }
}

/** 半折叠下半屏：片名（点了播放）/ 热度 / 标签 · 主演 / 简介 3 行 / 选季；整块左右滑 = 翻专辑（跟上半屏同一个拖动） */
@Composable
private fun FoldPanel(it: ShelfItem, segW: Dp, y0: Dp, bottomLimit: Dp, play: (ShelfItem) -> Unit, open: (SeriesRef) -> Unit) {
    val info = infos[it.id]
    val list = seasons[it.id] ?: emptyList()
    Column(
        Modifier.offset(x = 8.dp, y = y0).width(segW).requiredHeight(max(80f, (bottomLimit - y0).value).dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        PlayTitle(it, play)
        Stats(it)
        val tags = (info?.tags.orEmpty() + it.tags).distinct().take(3).joinToString(" · ")
        val actors = info?.actors?.take(3)?.joinToString(" / ")?.let { "主演 $it" }
        // 标签 · 主演并一行，给简介腾出 3 行
        val meta = listOfNotNull(tags.takeIf { it.isNotEmpty() }, actors).joinToString("   ")
        if (meta.isNotEmpty()) Text(meta, color = white.copy(alpha = 0.55f), fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val intro = it.intro.ifEmpty { info?.intro ?: "" }
        if (intro.isNotEmpty()) Text(intro, color = white.copy(alpha = 0.62f), fontSize = 13.sp, lineHeight = 17.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 12.dp))
        else if (it.second.isNotEmpty()) Text(it.second, color = white.copy(alpha = 0.5f), fontSize = 12.sp, maxLines = 1)
        if (list.size > 1) SeasonBar(list, it.id, segW, open = open)
    }
}

// MARK: - 底部分类胶囊（横拖换分类，点一下伸出全部分类）

@Composable
private fun Dock(
    groups: List<ShelfGroup>, group: ShelfGroup, c: ShelfCategory, index: Int, head: ShelfItem?, w: Dp, screenH: Dp, dockH: Dp, open: Boolean, sound: Boolean, autoplay: Boolean,
    onSound: () -> Unit, onAutoplay: () -> Unit, onToggle: () -> Unit, onStep: (Int) -> Unit, onPick: (String) -> Unit, onInfo: (() -> Unit)?, modifier: Modifier,
) {
    val narrow = w < 380.dp
    val cols = if (w > 420.dp) 3 else 2
    /** 拉开时正在看哪一组分类 */
    var shownId by remember(open, group.id) { mutableStateOf(group.id) }
    val shown = groups.firstOrNull { it.id == shownId } ?: group
    val categories = group.categories
    val rows = (shown.categories.size + cols - 1) / cols
    val openH = min(screenH.value * 0.62f, (dockH + 26.dp + 56.dp * rows).value).dp
    val radius = if (open) 28.dp else dockH / 2
    val shape = RoundedCornerShape(radius)
    Column(
        modifier.width(w).clip(shape)
            .background(Brush.verticalGradient(listOf(GD.tabGlass, GD.panel.copy(alpha = 0.92f))))
            .background(Brush.verticalGradient(listOf(white.copy(alpha = 0.10f), Color.Transparent, GD.ink.copy(alpha = 0.18f))))
            .border(0.8.dp, Brush.verticalGradient(listOf(white.copy(alpha = 0.45f), white.copy(alpha = 0.08f), white.copy(alpha = 0.2f))), shape),
    ) {
        if (open) {
            if (groups.size > 1) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                groups.forEach { x ->
                    val on = x.id == shown.id
                    Text(x.title, color = if (on) GD.shelfGold else white.copy(alpha = 0.6f), fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1,
                        modifier = Modifier.clip(CircleShape).background(white.copy(alpha = if (on) 0.14f else 0.05f)).clickable { shownId = x.id }.padding(horizontal = 14.dp, vertical = 7.dp))
                }
            }
            LazyVerticalGrid(
                GridCells.Fixed(cols), Modifier.height(openH - dockH).fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(shown.categories) { cat ->
                    val on = cat.id == c.id
                    Row(
                        Modifier.height(46.dp).clip(RoundedCornerShape(14.dp))
                            .then(if (on) Modifier.background(goldBrush) else Modifier.background(white.copy(alpha = 0.07f)).border(0.6.dp, white.copy(alpha = 0.12f), RoundedCornerShape(14.dp)))
                            .clickable { onPick(cat.id) }.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        Icon(cat.icon, contentDescription = null, tint = if (on) GD.ink.copy(alpha = 0.85f) else GD.shelfGold, modifier = Modifier.size(16.dp))
                        Text(cat.title, color = if (on) GD.ink.copy(alpha = 0.88f) else white.copy(alpha = 0.9f), fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, modifier = Modifier.weight(1f))
                        if (on) Icon(Icons.Filled.Check, contentDescription = null, tint = GD.ink.copy(alpha = 0.8f), modifier = Modifier.size(14.dp))
                    }
                }
            }
            Box(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(0.6.dp).background(white.copy(alpha = 0.12f)))
        }
        val btn = if (narrow) 34.dp else 42.dp
        var drag by remember { mutableStateOf(0f) }
        Row(
            Modifier.height(dockH).fillMaxWidth().padding(start = if (narrow) 8.dp else 10.dp, end = if (narrow) 14.dp else 18.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (narrow) 6.dp else 10.dp),
        ) {
            DockButton(btn, if (sound) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff, sound, if (sound) "出声" else "静音", onSound)
            DockButton(btn, if (autoplay) Icons.Filled.SmartDisplay else Icons.Filled.PlayDisabled, autoplay, if (autoplay) "自动播放开" else "自动播放关", onAutoplay)
            if (onInfo != null) DockButton(btn, Icons.Filled.Info, true, "详情", onInfo)
            Box(Modifier.width(0.7.dp).height(28.dp).background(white.copy(alpha = 0.14f)))
            val density = LocalDensity.current
            Row(
                Modifier.weight(1f).fillMaxSize()
                    .clickable(remember { MutableInteractionSource() }, null, onClick = onToggle)
                    .pointerInput(open, index) {
                        val tracker = VelocityTracker()
                        detectHorizontalDragGestures(
                            onDragStart = { tracker.resetTracking(); drag = 0f },
                            onDragEnd = {
                                val v = tracker.calculateVelocity().x
                                val dx = (drag + v * 0.25f * 0.4f) / density.density
                                drag = 0f
                                if (!open && abs(dx) > 70) onStep(if (dx < 0) 1 else -1)
                            },
                            onDragCancel = { drag = 0f },
                        ) { change, amount -> if (!open) { drag += amount; tracker.addPosition(change.uptimeMillis, change.position) } }
                    }
                    .graphicsLayer { translationX = drag * 0.5f; alpha = 1 - min(0.6f, abs(drag / density.density) / 260f) }
                    .semantics { contentDescription = "${c.title}, ${index + 1}/${categories.size}" },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (narrow) 8.dp else 10.dp),
            ) {
                // 圆窗：头牌封面的上半截局部
                Box(Modifier.size(34.dp)) {
                    Box(Modifier.size(34.dp).clip(CircleShape).border(1.2.dp, goldBrush, CircleShape)) {
                        Cover(head?.ref?.cover, Modifier.width(34.dp).requiredHeight(46.dp).align(Alignment.TopCenter).offset(y = 6.dp), requestWidthPx = 120)
                    }
                    Box(Modifier.size(15.dp).align(Alignment.BottomEnd).offset(3.dp, 3.dp).clip(CircleShape).background(goldBrush), contentAlignment = Alignment.Center) {
                        Icon(c.icon, contentDescription = null, tint = GD.ink.copy(alpha = 0.85f), modifier = Modifier.size(9.dp))
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(c.title, color = white, fontSize = if (narrow) 15.sp else 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    if (!narrow) Text(if (open) "选择要看的分类" else "左右滑切换 · 点开全部", color = white.copy(alpha = 0.5f), fontSize = 11.sp, maxLines = 1)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Icon(if (open) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp, contentDescription = null, tint = white.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
                    if (onInfo == null || !narrow) Text("${index + 1}/${categories.size}", color = white.copy(alpha = 0.5f), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun DockButton(size: Dp, icon: ImageVector, on: Boolean, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(white.copy(alpha = if (on) 0.12f else 0.05f))
            .border(0.6.dp, white.copy(alpha = if (on) 0.28f else 0.12f), CircleShape)
            .clickable(onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = if (on) GD.shelfGold else white.copy(alpha = 0.55f), modifier = Modifier.size(18.dp)) }
}
