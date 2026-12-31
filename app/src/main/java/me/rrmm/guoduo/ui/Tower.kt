package me.rrmm.guoduo.ui

import android.view.HapticFeedbackConstants
import android.view.TextureView
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isUnspecified
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import ink.pengfei.lvguo.App
import ink.pengfei.lvguo.net.RedFruitUserAgent
import ink.pengfei.lvguo.img.ImageUrls
import kotlinx.coroutines.flow.first
import me.rrmm.guoduo.data.ShelfExternal
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// 旋转片塔（同 iOS HGTower）：竖着一列是一个分类。往哪个方向都能拖、能甩：上下挑片，左右转分类（首尾相连），
// 上下只动手指按着的那一列，各列各记各的位置。停下来在封面里放预览，点封面进播放；双指捏合放大缩小。
// 分类、片单、播放都用专辑架那一套（ShelfHome），这里只管摆和手势。

/** col 可以一直往一个方向数下去，取余才是第几个分类 */
internal data class TowerSlot(val col: Int, val row: Int)

/** 临界阻尼弹簧：不过冲，带着松手时的速度接着走 */
private class TowerSpring(val target: Float, var v: Float, val w: Float) {
    fun step(x: Float, dt: Float): Float {
        val d = x - target; val c = v + w * d; val e = exp(-w * dt)
        v = (v - w * c * dt) * e
        return target + (d + c * dt) * e
    }
}

internal class TowerSize(val w: Float, val h: Float, val pitch: Float, val radius: Float, val step: Float)

/** 一张封面投影到屏幕上的四个角（左上起顺时针） */
internal class TowerTile(val quad: List<Offset>, val size: TowerSize, val on: Float, val face: Float) {
    fun contains(p: Offset) = p.x in quad.minOf { it.x }..quad.maxOf { it.x } && p.y in quad.minOf { it.y }..quad.maxOf { it.y }
}

internal class TowerState {
    var onTurn: (String) -> Unit = {}
    var onSettle: (String, Int) -> Unit = { _, _ -> }
    var onNeedMore: () -> Unit = {}
    var onPlay: (ShelfItem) -> Unit = {}
    var onTick: () -> Unit = {}

    var cats by mutableStateOf<List<ShelfCategory>>(emptyList()); private set
    private val lists = mutableStateMapOf<String, List<ShelfItem>>()
    private val wide = HashMap<String, Boolean>()
    private var region by mutableStateOf(Rect.Zero)
    private var dp = 1f

    /** 转到第几列 / 每列各滑到第几部 / 手里那列拉过头的那一点 */
    var rot by mutableFloatStateOf(0f); private set
    private val depth = mutableStateMapOf<String, Float>()
    private var over by mutableFloatStateOf(0f)
    /** 上下滑的是哪一列：斜着拖时塔会转走，滑的还是按下去的那列 */
    private var grip = ""
    private var turning by mutableStateOf<TowerSpring?>(null)
    private val sliding = mutableStateMapOf<String, TowerSpring>()
    /** 外面最后给的分类；自己转出去、外面还没跟上的那几个 */
    private var given = ""
    private val pending = ArrayList<String>()
    /** 从列表里点选过几次；页面重建时接着数，不然会被当成又点了一次、跳回第一部 */
    var top = 0; private set
    private var told: Pair<String, Int>? = null
    private var ticked = 0
    private var tickedCol = 0

    private enum class Axis { Turn, Slide, Both }
    private var axis by mutableStateOf<Axis?>(null)
    private var originRot = 0f
    private var originDepth = 0f
    /** 手指按住了正在飞的塔 */
    private var held by mutableStateOf(false)
    private var stoppedAt = 0L

    /** 双指缩放，记住上次的大小 */
    var zoom by mutableFloatStateOf(App.prefs().getFloat(ZOOM, 1f)); private set
    private var zoomFrom = 1f
    private var pinching by mutableStateOf(false)

    val running get() = turning != null || sliding.isNotEmpty() || (over != 0f && axis == null)
    /** 正在滑 / 转 / 捏 */
    val moving get() = axis != null || held || turning != null || sliding.isNotEmpty() || over != 0f || pinching

    private fun mod(k: Int): Int { val n = max(1, cats.size); return ((k % n) + n) % n }
    fun cat(k: Int) = cats[mod(k)]
    val col get() = (turning?.target ?: rot).roundToInt()
    fun item(s: TowerSlot): ShelfItem? = lists[cat(s.col).id]?.getOrNull(s.row)
    /** 这一列现在看到第几部：短的列停在最后一部 */
    fun at(id: String): Float {
        val d = depth[id] ?: 0f
        val n = lists[id]?.size ?: return d
        return min(d, max(0, n - 1).toFloat())
    }

    /** 重新露面：停在哪部要再报一次 */
    fun appear() { told = null; axis = null; held = false; pinching = false; settle(); tell() }

    fun apply(categories: List<ShelfCategory>, current: String, top: Int, new: Map<String, List<ShelfItem>>, region: Rect, dp: Float) {
        if (categories.isEmpty()) return
        this.dp = dp
        if (region != this.region) this.region = region
        val index = categories.indexOfFirst { it.id == current }.coerceAtLeast(0)
        if (categories.map { it.id } != cats.map { it.id }) {
            // 换了一组（短剧 / 某个影库）：从选中的那列开始；只是多了几个题材就留着各列的位置
            val same = categories.any { c -> cats.any { it.id == c.id } }
            cats = categories
            if (!same) { lists.clear(); wide.clear(); depth.clear(); over = 0f; sliding.clear() }
            rot = index.toFloat(); turning = null; axis = null; held = false; told = null
            pending.clear(); tickedCol = index
        } else if (current != given && current !in pending && mod(col) != index) {
            // 从列表里选的：走近的那边转过去；离得远的只转最后两格
            val n = cats.size
            var d = mod(index - mod(col))
            if (d > n / 2) d -= n
            val to = col + d
            if (abs(d) > 2) rot = (to - if (d > 0) 2 else -2).toFloat()
            turning = TowerSpring(to.toFloat(), 0f, 7f)
        }
        given = current
        if (pending.lastOrNull() == current) pending.clear()
        if (top != this.top) { this.top = top; depth[current] = 0f; over = 0f; sliding.remove(current) }
        for ((id, items) in new) {
            val old = lists[id]
            if (old == items) continue
            val known = items.take(60).mapNotNull { x -> (x.external as? ShelfExternal.Nas)?.item?.aspect?.takeIf { it > 0f } }
            wide[id] = known.count { it > 1f } * 2 > known.size
            lists[id] = items
            val was = depth[id]
            if (!old.isNullOrEmpty() && was != null) {
                val end = (old.size - 1).toFloat()
                val i = was.roundToInt().coerceIn(0, old.size - 1)
                val j = items.indexOfFirst { it.id == old[i].id }
                // 继续观看：刚看的那部排到最前，跟过去；其余重排时别跳到别的片
                if (cats.any { it.id == id && it.kind == ShelfKind.Continue } && old.first().id != items.firstOrNull()?.id) { depth[id] = 0f; sliding.remove(id) }
                else if (j >= 0 && j != i) { depth[id] = j.toFloat(); sliding.remove(id) }
                // 停在最后一部时后面又拉到了新的：还停在这部
                else if (was > end) { depth[id] = end; sliding.remove(id) }
            }
        }
        tell()
    }

    // MARK: 摆放

    /** 没缩放时多宽、最宽能放到多宽 */
    private fun widths(id: String): Pair<Float, Float> {
        val room = max(40 * dp, region.height - 44 * dp)
        if (wide[id] == true) return minOf(region.width * 0.72f, region.height * 0.5f * 16 / 9, 600 * dp) to min(region.width * 0.94f, room * 16 / 9)
        // 横着的屏幕高度紧，正中那张多占一点
        val tall = if (region.width > region.height) 0.78f else 0.64f
        return minOf(region.width * (if (region.height > region.width * 1.5f) 0.66f else 0.56f), region.height * tall / 1.4f, 400 * dp) to min(region.width * 0.94f, room / 1.4f)
    }
    fun size(id: String): TowerSize {
        val (base, cap) = widths(id)
        val w = min(max(base, cap), base * zoom)
        val h = if (wide[id] == true) w * 9 / 16 else w * 1.4f
        // 缩小后塔身不跟着变细，露出更多列
        val radius = max((w + 18 * dp) / (2 * sin(STEP / 2)), region.width * 0.48f)
        return TowerSize(w, h, h + 38 * dp, radius, 2 * asin(min(1f, (w + 18 * dp) / (2 * radius))))
    }

    private class Frame(val radius: Float, val step: Float, val persp: Float, val mid: Offset, val side: Float)
    private fun frame(): Frame {
        val a = size(cat(floor(rot).toInt()).id); val b = size(cat(ceil(rot).toInt()).id); val t = rot - floor(rot)
        fun mix(x: Float, y: Float) = x + (y - x) * t
        val step = mix(a.step, b.step)
        // 细长屏：正中那张往上提，停在第一部时上面不空一大块；上一部仍露出半截
        val y = min(region.center.y - 12 * dp, region.top + mix(a.h, b.h) * 0.5f + max(24 * dp, region.height * 0.1f))
        return Frame(mix(a.radius, b.radius), step, max(900 * dp, mix(a.w, b.w) * 5), Offset(region.center.x, y), 1.31f / step)
    }
    private val ready get() = cats.isNotEmpty() && region.width > 40 * dp && region.height > 40 * dp
    /** 左右各露出几列（缩小后看得到更多） */
    val span: Int get() = if (ready) max(2, ceil(frame().side).toInt()) else 2

    /** 现在看得见的封面，远的在前 */
    fun visible(): List<TowerSlot> {
        if (!ready) return emptyList()
        val f = frame(); val n = cats.size.toFloat(); val out = ArrayList<TowerSlot>()
        for (k in ceil(rot - f.side).toInt()..floor(rot + f.side).toInt()) {
            val d = k - rot
            // 分类不够一圈时，同一个分类别在两边各出现一次；侧到只剩一条边的不画
            if (d <= -n / 2 || d > n / 2 || cos(d * f.step) <= 0.26f) continue
            val id = cat(k).id; val z = size(id)
            val count = lists[id]?.size ?: 100_000   // 还没拉到：先摆空的
            if (count == 0) continue
            val reach = region.bottom * 0.7f / z.pitch
            val c = at(id) + (if (id == grip) over else 0f) - d * 0.24f
            for (r in max(0, floor(c - reach).toInt())..min(count - 1, ceil(c + reach).toInt())) out += TowerSlot(k, r)
        }
        return out.sortedByDescending { abs(it.col - rot) }
    }

    fun tile(s: TowerSlot): TowerTile? {
        if (!ready) return null
        val f = frame(); val d = s.col - rot; val id = cat(s.col).id; val z = size(id)
        val pos = at(id) + if (id == grip) over else 0f
        // 缩小后往下看过几部，这一列就回到中间，上下都有片
        val down = min(1f, max(0f, at(id) / 3)) * min(1f, max(0f, (1 - zoom) / 0.3f))
        val cy = f.mid.y + (region.center.y - 12 * dp - f.mid.y) * down
        val angle = d * f.step
        val y = (s.row - pos) * z.pitch + d * z.pitch * 0.24f
        val on = max(0f, 1 - abs(d) * 2) * max(0f, 1 - abs(s.row - pos) * 2)
        val r = f.radius + on * 18 * dp
        fun p(lx: Float, ly: Float): Offset {
            val x = lx * cos(angle) + r * sin(angle)
            val depth = -lx * sin(angle) + r * cos(angle) - f.radius
            val k = f.persp / (f.persp - depth)
            return Offset(f.mid.x + x * k, cy + (y + ly) * k)
        }
        return TowerTile(listOf(p(-z.w / 2, -z.h / 2), p(z.w / 2, -z.h / 2), p(z.w / 2, z.h / 2), p(-z.w / 2, z.h / 2)), z, on, max(0f, cos(angle)))
    }

    // MARK: 动

    fun tick(dt: Float) {
        turning?.let { s ->
            rot = s.step(rot, dt)
            if (abs(rot - s.target) < 0.002f && abs(s.v) < 0.02f) { rot = s.target; turning = null }
        }
        for ((id, s) in sliding.toMap()) {
            val d = s.step(depth[id] ?: 0f, dt)
            if (abs(d - s.target) < 0.002f && abs(s.v) < 0.02f) { depth[id] = s.target; sliding.remove(id) } else depth[id] = d
        }
        if (axis == null && over != 0f) { over *= exp(-11 * dt); if (abs(over) < 0.002f) over = 0f }
        clicks(); tell()
    }

    /** 每过一部、每转过一列轻轻「哒」一下 */
    private fun clicks() {
        val c = rot.roundToInt(); val r = at(cat(c).id).roundToInt()
        if (c == tickedCol && r == ticked) return
        tickedCol = c; ticked = r
        onTick()
    }

    /** 慢下来就报一次停在哪部；飞快滑过的不报 */
    private fun tell() {
        if (cats.isEmpty()) return
        val id = cat(col).id; val n = lists[id]?.size ?: 0
        if (n == 0 || axis != null || held || abs(sliding[id]?.v ?: 0f) >= 2.5f) return
        val now = id to at(id).roundToInt().coerceIn(0, n - 1)
        if (told == now) return
        told = now
        onSettle(now.first, now.second)
    }

    /** 带着松手的速度滑过去，但不冲过头 */
    private fun spring(from: Float, to: Float, v: Float, w: Float): TowerSpring {
        val d = to - from
        return TowerSpring(to, if (v * d > 0) (if (d > 0) 1 else -1) * min(abs(v), abs(d) * w) else 0f, w)
    }

    fun turn(to: Int, v: Float = 0f, w: Float = 9f) {
        turning = spring(rot, to.toFloat(), v, w)
        val id = cat(to).id
        if (id == (pending.lastOrNull() ?: given)) return
        pending += id
        onTurn(id)
    }

    private fun slide(id: String, to: Float, v: Float, w: Float) {
        val n = lists[id]?.size ?: 1
        sliding[id] = spring(at(id), to.roundToInt().coerceIn(0, max(0, n - 1)).toFloat(), v, w)
        if (id == cat(col).id && to >= n - 8) onNeedMore()
    }

    /** 停在两格中间的，归到最近那格 */
    private fun settle() {
        if (cats.isEmpty()) return
        if (turning == null && abs(rot - rot.roundToInt()) > 0.001f) turn(rot.roundToInt())
        settleRows(null)
    }
    private fun settleRows(skip: String?) {
        for ((id, d) in depth.toMap()) if (id != skip && sliding[id] == null && abs(d - d.roundToInt()) > 0.001f) slide(id, d, 0f, 9f)
    }

    // MARK: 手势

    private fun now() = android.os.SystemClock.uptimeMillis()

    fun touchDown() {
        // 正在飞快地滑 / 转：手指按下就停住，这一下不算点击
        for ((id, s) in sliding.toMap()) if (abs(s.v) > 1.5f) { sliding.remove(id); held = true }
        turning?.let { if (abs(it.v) > 0.8f) { turning = null; held = true } }
        if (held) stoppedAt = now()
    }
    fun released() {
        if (held) stoppedAt = now()
        held = false
        if (axis == null) { settle(); tell() }
    }

    fun pinchBegin() {
        axis = null; pinching = true; stoppedAt = now()
        val (base, cap) = widths(cat(col).id)
        zoomFrom = min(zoom, max(1f, cap / base))
    }
    fun pinch(scale: Float) {
        val (base, cap) = widths(cat(col).id)
        val most = max(1f, cap / base); val z = (zoomFrom * scale).coerceIn(0.45f, most)
        if (z != zoom && (z == most || z == 0.45f)) onTick()
        zoom = z
    }
    fun pinchEnd() {
        pinching = false; stoppedAt = now()
        // 接近原来大小就吸回去
        if (abs(zoom - 1) < 0.06f) zoom = 1f
        App.prefs().edit().putFloat(ZOOM, zoom).apply()
        released()
    }

    fun panBegin(t: Offset, v: Offset) {
        if (cats.isEmpty()) return
        // 明显横着 / 竖着就只走那个方向，免得手抖带歪；斜着拖两个方向一起走
        val x = abs(t.x) + abs(v.x) * 0.02f; val y = abs(t.y) + abs(v.y) * 0.02f
        val a = if (cats.size < 2 || y > x * 2) Axis.Slide else if (x > y * 2) Axis.Turn else Axis.Both
        axis = a
        if (a != Axis.Slide) turning = null
        if (a != Axis.Turn) {
            val id = cat(col).id
            if (id != grip) { grip = id; over = 0f }
            depth[id] = at(id); sliding.remove(id)
        }
        originRot = rot; originDepth = at(grip) + over / 0.3f
        // 另一个方向若被按停在半路，先归位
        if (a == Axis.Slide && turning == null && abs(rot - rot.roundToInt()) > 0.001f) turn(rot.roundToInt())
        settleRows(if (a == Axis.Turn) null else grip)
    }
    fun panMove(t: Offset) {
        val a = axis ?: return
        if (a != Axis.Slide) rot = originRot - t.x / turnWidth
        if (a != Axis.Turn) {
            val end = max(0, (lists[grip]?.size ?: 1) - 1).toFloat()
            val p = originDepth - t.y / size(grip).pitch
            val d = p.coerceIn(0f, end)
            depth[grip] = d; over = (p - d) * 0.3f
        }
        clicks()
    }
    fun panEnd(v: Offset) {
        val was = axis ?: return
        axis = null; held = false
        // 慢推停得利索，甩得越快滑得越远；拖过三成就走一格
        fun stop(start: Float, p: Float): Float { val to = p.roundToInt().toFloat(); return if (to == start && abs(p - start) > 0.3f) to + (if (p > start) 1 else -1) else to }
        if (was != Axis.Slide) {
            // 大屏封面宽，按封面算会甩不动：惯性最多按 260 宽算
            val vr = -v.x / min(260 * dp, turnWidth); val w = 8 - 5 * min(1f, abs(v.x) / (1400 * dp))
            turn(stop(originRot.roundToInt().toFloat(), rot + (vr / w).coerceIn(-8f, 8f)).toInt(), vr, w)
        }
        if (was != Axis.Turn) {
            val vr = -v.y / size(grip).pitch; val w = 8 - 5 * min(1f, abs(v.y) / (2500 * dp))
            slide(grip, stop(originDepth.roundToInt().toFloat(), at(grip) + vr / w), vr, w)
        }
        settle()
    }
    private val turnWidth get() = max(90 * dp, size(cat(originRot.roundToInt()).id).w * 1.05f)

    /** 点哪张放哪张；旁边的先转到正中 */
    fun tap(p: Offset) {
        if (now() - stoppedAt < 400) return
        val s = visible().lastOrNull { tile(it)?.contains(p) == true } ?: return
        val id = cat(s.col).id
        val it = item(s)
        if (s.col != col) { onTick(); turn(s.col) }
        if (it == null) return
        if ((sliding[id]?.target ?: at(id)).roundToInt() != s.row) { onTick(); slide(id, s.row.toFloat(), 0f, 8f) }
        onPlay(it)
    }

    companion object {
        private const val STEP = (40 * PI / 180).toFloat()
        private const val ZOOM = "tower.zoom"
    }
}

@Composable
internal fun Tower(s: TowerState, headerY: Float, region: Rect, title: String, videoId: String?, onPick: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val dp = density.density
    val measurer = rememberTextMeasurer(cacheSize = 80)
    s.onTick = { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    LaunchedEffect(s) {
        s.appear()
        while (true) {
            snapshotFlow { s.running }.first { it }
            var last = 0L
            while (s.running) withFrameNanos { t ->
                val dt = if (last == 0L) 1f / 120 else min(1f / 20, (t - last) / 1e9f)
                last = t
                s.tick(dt)
            }
        }
    }
    val slots by remember(s) { derivedStateOf { s.visible() } }
    // 缩小后封面小，用小图；捏着的时候跨过这条线才换
    val big by remember(s) { derivedStateOf { s.cats.isNotEmpty() && s.size(s.cat(s.col).id).w > 170 * dp } }
    val painters = HashMap<TowerSlot, Painter>()
    for (slot in slots) key(slot) {
        val cover = s.item(slot)?.ref?.cover
        val px = if (big) 720 else 360
        val req = remember(cover, px) {
            ImageRequest.Builder(context).data(ImageUrls.sized(ImageUrls.compatible(cover), px)?.takeIf { it.isNotEmpty() })
                .addHeader("User-Agent", RedFruitUserAgent.app()).size(px, px * 4 / 3).build()
        }
        painters[slot] = rememberAsyncImagePainter(req)
    }

    Box(Modifier.fillMaxSize()) {
        Canvas(
            Modifier.fillMaxWidth().height(with(density) { (region.bottom + 40 * dp).toDp() }).semantics { contentDescription = "片塔：$title" }.pointerInput(s) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    s.touchDown()
                    val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
                    var moved = Offset.Zero; var base = Offset.Zero; var scale = 1f
                    var panning = false; var pinched = false; var finished = false; var upAt = 0L
                    try {
                        while (true) {
                            val e = awaitPointerEvent()
                            val on = e.changes.filter { it.pressed }
                            if (on.size > 1) {
                                if (!pinched) { pinched = true; panning = false; s.pinchBegin() }
                                scale *= e.calculateZoom(); s.pinch(scale)
                            } else if (!pinched) e.changes.firstOrNull { it.id == down.id }?.let { c ->
                                tracker.addPosition(c.uptimeMillis, c.position); upAt = c.uptimeMillis
                                moved += c.positionChange()
                                if (!panning && moved.getDistance() > viewConfiguration.touchSlop) {
                                    panning = true; base = moved
                                    s.panBegin(moved, tracker.calculateVelocity().let { Offset(it.x, it.y) })
                                }
                                if (panning) s.panMove(moved - base)
                            }
                            e.changes.forEach { if (it.positionChange() != Offset.Zero) it.consume() }
                            if (on.isEmpty()) break
                        }
                        finished = true
                    } finally {
                        if (pinched) s.pinchEnd()
                        else if (panning) s.panEnd(if (finished) tracker.calculateVelocity().let { Offset(it.x, it.y) } else Offset.Zero)
                        else { s.released(); if (finished && upAt - down.uptimeMillis < 500) s.tap(down.position) }
                    }
                }
            },
        ) {
            val canvas = drawContext.canvas
            canvas.saveLayer(Rect(Offset.Zero, size), Paint())
            for (slot in slots) s.tile(slot)?.let { drawTile(it, s.item(slot), painters[slot], measurer) }
            // 顶上淡出，不压着分类名
            drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to GD.ink, startY = region.top - 8 * dp, endY = region.top + 22 * dp), blendMode = BlendMode.DstIn)
            canvas.restore()
        }

        val front = s.cats.takeIf { it.isNotEmpty() }?.let { TowerSlot(s.col, s.at(s.cat(s.col).id).roundToInt()) }
        if (videoId != null && !s.moving && front != null && s.item(front)?.id == videoId) TowerVideo(s, front)

        // 分类名：正中金色，点它列出全部分类；点旁边的转过去
        val names by remember(s) { derivedStateOf { val n = s.cats.size; (ceil(s.rot - 1.6f).toInt()..floor(s.rot + 1.6f).toInt()).filter { n >= 4 || (it - s.rot > -n / 2f && it - s.rot <= n / 2f) } } }
        val gap = min(210 * dp, region.width * 0.34f)
        if (s.cats.isNotEmpty()) for (k in names) key(k) {
            val main by remember(s, k) { derivedStateOf { abs(k - s.rot) < 0.5f } }
            Row(
                Modifier.layout { m, c ->
                    val p = m.measure(Constraints(maxWidth = max(120 * dp, region.width * 0.52f).toInt()))
                    layout(p.width, p.height) {
                        val d = k - s.rot; val near = 0.68f + max(0f, 1 - abs(d)) * 0.32f
                        p.placeWithLayer(IntOffset((region.center.x + d * gap - p.width / 2).roundToInt(), (headerY - p.height / 2).roundToInt())) { scaleX = near; scaleY = near; alpha = max(0f, 1 - abs(d) * 0.55f) }
                    }
                }.clip(CircleShape).clickable { if (k == s.col) onPick() else s.turn(k) }.padding(horizontal = 10.dp, vertical = 8.dp)
                    .semantics { contentDescription = if (main) "分类 ${s.cat(k).title}" else "转到 ${s.cat(k).title}" },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(s.cat(k).title, color = if (main) GD.shelfGold else GD.onMedia, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Icon(Icons.Filled.KeyboardArrowDown, null, tint = GD.shelfGold, modifier = Modifier.size(20.dp).graphicsLayer { alpha = if (main) 1f else 0f })
            }
        }
    }
}

/** 停在正中的封面里放预览：出了首帧才盖上 */
@Composable
private fun TowerVideo(s: TowerState, slot: TowerSlot) {
    val t = s.tile(slot) ?: return
    val density = LocalDensity.current
    val inset = 1.5f * density.density
    val w = t.quad[1].x - t.quad[0].x - inset * 2; val h = t.quad[3].y - t.quad[0].y - inset * 2
    if (w <= 0 || h <= 0) return
    val r = 8 * density.density
    AndroidView(
        factory = { c -> TextureView(c).also { v ->
            v.outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(view: View, o: android.graphics.Outline) { o.setRoundRect(0, 0, view.width, view.height, r) } }
            v.clipToOutline = true; v.alpha = 0f
            ShelfPreview.attach(v)
        } },
        onRelease = { ShelfPreview.detach(it) },
        update = { v -> v.animate().alpha(if (ShelfPreview.ready) 1f else 0f).setDuration(250).start() },
        modifier = Modifier.offset { IntOffset((t.quad[0].x + inset).roundToInt(), (t.quad[0].y + inset).roundToInt()) }.size(with(density) { w.toDp() }, with(density) { h.toDp() }),
    )
}

private fun DrawScope.drawTile(t: TowerTile, item: ShelfItem?, painter: Painter?, measurer: TextMeasurer) {
    val w = t.size.w; val h = t.size.h; val dp = density
    val m = android.graphics.Matrix()
    m.setPolyToPoly(floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0, FloatArray(8) { i -> t.quad[i / 2].let { if (i % 2 == 0) it.x else it.y } }, 0, 4)
    val show = ((t.face - 0.26f) / 0.2f).coerceIn(0f, 1f)
    val c = drawContext.canvas.nativeCanvas
    c.save(); c.concat(m)
    val box = RoundRect(0f, 0f, w, h, CornerRadius(9 * dp))
    clipPath(Path().apply { addRoundRect(box) }) {
        drawRect(GD.shelfBase, size = Size(w, h), alpha = show)
        drawRect(GD.onMedia, size = Size(w, h), alpha = 0.12f * show)
        val src = painter?.intrinsicSize
        if (painter == null || src == null || src.isUnspecified || src.width <= 0 || src.height <= 0) {
            item?.let {
                val l = measurer.measure(it.ref.title, TextStyle(color = GD.onMedia.copy(alpha = 0.6f), fontSize = 15.sp, textAlign = TextAlign.Center), TextOverflow.Ellipsis, maxLines = 3, constraints = Constraints.fixedWidth(max(1f, w - 20 * dp).toInt()))
                drawText(l, topLeft = Offset(10 * dp, (h - l.size.height) / 2), alpha = show)
            }
        } else {
            fun paint(k: Float, a: Float) = translate((w - src.width * k) / 2, (h - src.height * k) / 2) { with(painter) { draw(Size(src.width * k, src.height * k), a) } }
            val fill = max(w / src.width, h / src.height)
            val ratio = (src.width / src.height) / (w / h)
            // 跟格子横竖相反的图：完整放中间，后面垫一层放大的自己，不裁掉半张
            if (max(ratio, 1 / ratio) > 1.45f) { paint(fill, 0.35f * show); paint(min(w / src.width, h / src.height), show) } else paint(fill, show)
        }
        drawRect(GD.ink, size = Size(w, h), alpha = (1 - min(1f, 0.12f + 0.56f * t.face + 0.32f * t.on)) * show)
    }
    val lit = t.on > 0.5f
    drawRoundRect(if (lit) GD.shelfGold else GD.onMedia.copy(alpha = 0.16f), size = Size(w, h), cornerRadius = CornerRadius(9 * dp), style = Stroke((if (lit) 2f else 0.6f) * dp), alpha = show)
    val a = max(0f, t.face * 1.5f - 0.5f) * (0.72f + 0.28f * t.on) * show
    if (item != null && a > 0.02f) {
        val font = (w / dp * 0.062f).coerceIn(13f, 17f)
        val l = measurer.measure(item.ref.title, TextStyle(color = if (lit) GD.shelfGold else GD.onMedia, fontSize = font.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center), TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints.fixedWidth(max(1f, w).toInt()))
        drawText(l, topLeft = Offset(0f, h + 7 * dp), alpha = min(1f, a))
    }
    c.restore()
}
