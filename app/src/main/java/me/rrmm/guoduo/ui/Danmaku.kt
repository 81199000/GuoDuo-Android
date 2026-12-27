package me.rrmm.guoduo.ui

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.SpannableStringBuilder
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.ImageSpan
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ink.pengfei.lvguo.App
import kotlinx.coroutines.CancellationException
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.data.Bullet
import me.rrmm.guoduo.data.PlayItem
import me.rrmm.guoduo.player.PlayerHolder

/** 弹幕设置（存在本机）。选项和默认值同 iOS：密度 正常、透明度 100%、字号 中、行数 不限、位置 顶部 */
object DanmakuPrefs {
    val DENSITIES = listOf("简约", "正常", "密集")
    val MAX_LANES = intArrayOf(2, 4, 6)
    val PER_SECOND = intArrayOf(1, 2, 4)
    val OPACITIES = listOf("25%", "50%", "75%", "100%")
    val OPACITY_VALUES = floatArrayOf(0.25f, 0.5f, 0.75f, 1f)
    val FONTS = listOf("小", "中", "大")
    val FONT_SIZES = intArrayOf(15, 17, 20)
    val LINES = listOf("不限", "1行", "2行", "3行", "4行")
    val PLACES = listOf("顶部", "中部", "底部")

    private fun int(key: String, def: Int, max: Int) = mutableIntStateOf(App.prefs().getInt(key, def).coerceIn(0, max))
    private fun save(key: String, v: Int) = App.prefs().edit().putInt(key, v).apply()

    private val onState = mutableStateOf(App.prefs().getBoolean("dm_on", true))
    var on: Boolean
        get() = onState.value
        set(v) { onState.value = v; App.prefs().edit().putBoolean("dm_on", v).apply() }
    private val densityState = int("dm_density", 1, 2)
    var density: Int get() = densityState.intValue; set(v) { densityState.intValue = v; save("dm_density", v) }
    private val opacityState = int("dm_opacity", 3, 3)
    var opacity: Int get() = opacityState.intValue; set(v) { opacityState.intValue = v; save("dm_opacity", v) }
    private val fontState = int("dm_font", 1, 2)
    var font: Int get() = fontState.intValue; set(v) { fontState.intValue = v; save("dm_font", v) }
    /** 最多几行，0 = 不限（按密度） */
    private val linesState = int("dm_lines", 0, 4)
    var lines: Int get() = linesState.intValue; set(v) { linesState.intValue = v; save("dm_lines", v) }
    private val placeState = int("dm_place", 0, 2)
    var place: Int get() = placeState.intValue; set(v) { placeState.intValue = v; save("dm_place", v) }
    /** 横屏看竖屏剧：0 = 左侧气泡（默认），1 = 照旧横飞 */
    val SIDES = listOf("左侧", "横飞")
    private val sideState = int("dm_side", 0, 1)
    var side: Int get() = sideState.intValue; set(v) { sideState.intValue = v; save("dm_side", v) }
    /** 桌面姿态弹幕放哪：false = 影片区（上半屏），true = 触控板（下半屏）。同 iOS hg.danmaku.inConsole */
    val AREAS = listOf("影片区", "触控板")
    private val inConsoleState = mutableStateOf(App.prefs().getBoolean("dm_in_console", false))
    var inConsole: Boolean
        get() = inConsoleState.value
        set(v) { inConsoleState.value = v; App.prefs().edit().putBoolean("dm_in_console", v).apply() }
    /** 整块下半屏能放的更多：简约 3 / 正常 5 / 密集 8 条（同 iOS HGConsoleDanmaku） */
    val CONSOLE_LANES = intArrayOf(3, 5, 8)
}

private val SIDE_MENU_BOTTOM = 150.dp
/** 侧边气泡最快多久进一条：简约 / 正常 / 密集 */
private val SIDE_INTERVALS = floatArrayOf(1.8f, 0.9f, 0.6f)

/** 一段文字，或者一个表情图 */
private class Seg(val text: String?, val icon: Drawable?, val width: Float)

private class Flying(val segs: List<Seg>, val width: Float, val lane: Int, val born: Double, val speed: Float, val screen: Float) {
    /** 位置只跟视频时间走：暂停自然停住，倍速跟着快 */
    fun x(t: Double): Float = screen - ((t - born) * speed).toFloat()
}

/**
 * 弹幕用的平滑时钟（同 iOS DYDanmakuClock）。播放器的 currentPosition 由播放线程大约每 10ms 刷新一次、间隔还会抖，
 * 高刷屏上逐帧直接读它，有的帧没动、有的帧走两步，弹幕就一阵卡一阵顺。
 * 改成按屏幕帧时间往前推，每 0.25 秒和播放器对一次：偏差小就用 ±8% 的速率慢慢追平，偏差大（跳转、换速）才直接对齐。
 */
private class DanmakuClock {
    private var anchorT = 0.0
    private var anchorNs = 0L
    private var rate = 1.0
    private var slew = 0.0
    private var started = false

    fun reset() { started = false }

    private fun predict(frameNs: Long) = anchorT + (frameNs - anchorNs) / 1e9 * rate * (1 + slew)

    fun now(frameNs: Long, playerT: Double, speed: Double): Double {
        if (!started || speed != rate || frameNs < anchorNs) {
            anchorT = playerT; anchorNs = frameNs; rate = speed; slew = 0.0; started = true
            return playerT
        }
        if (frameNs - anchorNs < SYNC_NS) return predict(frameNs)
        val predicted = predict(frameNs)
        val err = playerT - predicted
        anchorNs = frameNs
        if (kotlin.math.abs(err) > HARD_LIMIT) { anchorT = playerT; slew = 0.0; return playerT }
        anchorT = predicted
        slew = (err / maxOf(rate, 0.25)).coerceIn(-0.08, 0.08)
        return predicted
    }

    private companion object { const val SYNC_NS = 250_000_000L; const val HARD_LIMIT = 0.35 }
}

/** 排轨道的算法同 iOS DYDanmakuEngine：到点出场、每秒限量、10 秒内同内容去重、不追尾 */
private class DanmakuEngine {
    private var queue: List<Bullet> = emptyList()
    private var cursor = 0
    val flying = ArrayList<Flying>()
    private val lastShown = HashMap<String, Double>()
    private val spawnedAt = ArrayList<Double>()
    private var lastT = -1.0

    fun load(items: List<Bullet>) { queue = items; lastT = -1.0; flying.clear(); lastShown.clear(); spawnedAt.clear(); cursor = 0 }

    private fun reset(t: Double) {
        flying.clear(); lastShown.clear(); spawnedAt.clear()
        cursor = queue.indexOfFirst { it.offsetMs / 1000.0 >= t - 0.5 }.let { if (it < 0) queue.size else it }
    }

    /** 拆成文字段和表情图：最多 36 个字（一个表情算一个字），超了截断加省略号；不认识的记号照原样当文字 */
    private fun segments(raw: String, paint: Paint, emojiSize: Float, pad: Float, icon: (String) -> Drawable?): List<Seg> {
        val out = ArrayList<Seg>()
        var budget = 36
        var cursor = 0
        fun text(part: String) {
            if (part.isEmpty() || budget <= 0) return
            val shown = if (part.length > budget) part.take((budget - 1).coerceAtLeast(1)) + "…" else part
            budget -= part.length
            out.add(Seg(shown, null, paint.measureText(shown)))
        }
        for (m in Emoji.TOKEN.findAll(raw)) {
            if (budget <= 0) break
            text(raw.substring(cursor, m.range.first)); cursor = m.range.last + 1
            if (budget <= 0) break
            val d = icon(m.value)
            if (d != null) { out.add(Seg(null, d, emojiSize + pad * 2)); budget -= 1 } else text(m.value)
        }
        if (budget > 0 && cursor < raw.length) text(raw.substring(cursor))
        return out
    }

    fun step(t: Double, screen: Float, lanes: Int, perSecond: Int, paint: Paint, gap: Float, emojiSize: Float, pad: Float, icon: (String) -> Drawable?) {
        // 拖了进度（往回，或者一下跳出去好几秒）：清屏，从新位置接着发
        if (lastT < 0 || t < lastT - 1.0 || t > lastT + 3.0) reset(t)
        lastT = t
        flying.removeAll { it.x(t) + it.width < 0f || it.lane >= lanes }
        if (lanes <= 0) { while (cursor < queue.size && queue[cursor].offsetMs / 1000.0 <= t) cursor++; return }
        spawnedAt.removeAll { t - it > 1.0 || it > t }
        while (cursor < queue.size && queue[cursor].offsetMs / 1000.0 <= t) {
            val d = queue[cursor]
            val offset = d.offsetMs / 1000.0
            if (t - offset > MAX_DELAY) { cursor++; continue }      // 太迟了，丢掉
            val key = d.text.filterNot { it.isWhitespace() }.lowercase()
            val last = lastShown[key]
            if (key.isEmpty() || (last != null && offset - last < 10.0)) { cursor++; continue }
            if (spawnedAt.size >= perSecond) break                  // 这一秒满了，下一帧再看
            val segs = segments(d.text, paint, emojiSize, pad, icon)
            val width = segs.sumOf { it.width.toDouble() }.toFloat()
            if (width <= 0f) { cursor++; continue }
            // 短的偏慢、长的偏快：过屏 8.5 秒到 6 秒
            val travel = 8.5f - 2.5f * (width / maxOf(screen * 0.6f, 1f)).coerceIn(0f, 1f)
            val speed = (screen + width) / travel
            val lane = freeLane(t, speed, screen, lanes, gap) ?: break   // 轨道都满：下一帧再试
            flying.add(Flying(segs, width, lane, t, speed, screen))
            lastShown[key] = offset; spawnedAt.add(t); cursor++
        }
    }

    private fun freeLane(t: Double, speed: Float, screen: Float, lanes: Int, gap: Float): Int? {
        val last = arrayOfNulls<Flying>(lanes)
        for (f in flying) if (f.lane < lanes) { val p = last[f.lane]; if (p == null || f.born > p.born) last[f.lane] = f }
        for (lane in 0 until lanes) {
            val prev = last[lane] ?: return lane
            val tail = prev.x(t) + prev.width
            if (tail + gap > screen) continue                       // 前一条还没完全进屏
            if (speed > prev.speed) {
                val prevExit = tail / prev.speed                    // 前一条还要多久离屏
                val catchUp = (screen - tail - gap) / (speed - prev.speed)
                if (catchUp < prevExit) continue                    // 会追尾
            }
            return lane
        }
        return null
    }

    private companion object { const val MAX_DELAY = 3.0 }
}

/** 横屏看竖屏视频：弹幕放画面左边的空白处，一条一个气泡，新的从底部进来把旧的往上顶（同电视版 / iOS） */
private class SideEngine {
    private class Bubble(val layout: StaticLayout, val width: Float, val height: Float, val born: Float)
    private var queue: List<Bullet> = emptyList()
    private var cursor = 0
    private val pending = ArrayList<Pair<Bullet, Float>>()
    private val shown = ArrayList<Bubble>()                 // 旧的在前
    private val lastShown = HashMap<String, Double>()
    private var lastT = -1.0
    /** 只在播放时走的时钟：暂停期间气泡不老化 */
    private var life = 0f
    private var lastEnter = -10f
    private var push = 0f
    private var lastNanos = 0L
    private var textWidth = 0
    private var textSize = 0f
    private val bubble = Paint(Paint.ANTI_ALIAS_FLAG)

    fun load(items: List<Bullet>) { queue = items; lastT = -1.0; clear() }
    fun clear() { pending.clear(); shown.clear(); lastShown.clear(); push = 0f; lastEnter = life - 10f; lastT = -1.0 }

    fun draw(
        canvas: android.graphics.Canvas, t: Double, playing: Boolean, left: Float, maxText: Int, top: Float, bottomEdge: Float,
        interval: Float, dp: Float, paint: TextPaint, layout: (String, Int) -> StaticLayout,
    ) {
        if (maxText != textWidth || paint.textSize != textSize) { textWidth = maxText; textSize = paint.textSize; clear() }
        if (lastT < 0 || t < lastT - 1.0 || t > lastT + 3.0) {
            clear()
            cursor = queue.indexOfFirst { it.offsetMs / 1000.0 >= t - 0.5 }.let { if (it < 0) queue.size else it }
        }
        lastT = t
        val now = System.nanoTime()
        val dt = if (playing && lastNanos > 0) ((now - lastNanos) / 1e9f).coerceIn(0f, 0.064f) else 0f
        lastNanos = if (playing) now else 0L
        life += dt
        while (cursor < queue.size && queue[cursor].offsetMs / 1000.0 <= t) {
            val d = queue[cursor++]
            val at = d.offsetMs / 1000.0
            val key = d.text.filterNot { it.isWhitespace() }.lowercase()
            val last = lastShown[key]
            if (key.isEmpty() || t - at > MAX_WAIT || (last != null && at - last < 10.0)) continue
            lastShown[key] = at
            pending.add(d to life)
            if (pending.size > PENDING_CAP) pending.removeAt(0)
        }
        val padX = 10 * dp; val padY = 5 * dp; val gap = 7 * dp
        pending.removeAll { life - it.second > MAX_WAIT }
        if (playing && pending.isNotEmpty() && life - lastEnter >= interval) {
            val l = layout(pending.removeAt(0).first.text, maxText)
            var w = 1f
            for (i in 0 until l.lineCount) w = maxOf(w, l.getLineWidth(i))
            val b = Bubble(l, w + padX * 2, l.height + padY * 2, life)
            shown.add(b); push += b.height + gap; lastEnter = life
        }
        push *= kotlin.math.exp(-dt / 0.09f)
        if (push < 0.5f) push = 0f
        var bottom = bottomEdge + push
        val fade = 48 * dp
        for (i in shown.indices.reversed()) {
            val b = shown[i]
            val y = bottom - b.height
            val age = life - b.born
            bottom = y - gap
            if (y <= top || age >= LIFE) { shown.removeAt(i); continue }
            val a = minOf((y - top) / fade, age / 0.22f, (LIFE - age) / 0.7f).coerceIn(0f, 1f)
            if (a <= 0f) continue
            val saved = canvas.saveLayerAlpha(left, y, left + b.width, y + b.height, (255 * a).toInt())
            bubble.color = 0xE62C2C30.toInt()
            canvas.drawRoundRect(left, y, left + b.width, y + b.height, 11 * dp, 11 * dp, bubble)
            canvas.translate(left + padX, y + padY)
            b.layout.draw(canvas)
            canvas.restoreToCount(saved)
        }
    }

    private companion object { const val MAX_WAIT = 5f; const val LIFE = 14f; const val PENDING_CAP = 8 }
}

/** 侧边气泡的正文：最多两行，表情记号换成图 */
private fun sideLayout(raw: String, paint: TextPaint, width: Int, icon: (String) -> Drawable?): StaticLayout {
    val text = SpannableStringBuilder(raw.trim().replace(Regex("\\s+"), " "))
    val side = (paint.textSize * 1.15f).toInt()
    for (m in Emoji.TOKEN.findAll(text.toString())) {
        val d = icon(m.value)?.constantState?.newDrawable()?.mutate() ?: continue
        d.setBounds(0, 0, side, side)
        text.setSpan(ImageSpan(d, ImageSpan.ALIGN_BOTTOM), m.range.first, m.range.last + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return StaticLayout.Builder.obtain(text, 0, text.length, paint, width).setIncludePad(false).setLineSpacing(0f, 1.08f)
        .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).build()
}

/**
 * 弹幕层，盖在画面上、不接手势。区域同 iOS：默认在画面上三分之一（状态栏下面再让 64），
 * 选了「中部 / 底部」在上 88% 里排；桌面姿态（fullPane）整块上半屏都能排。沉浸式只藏菜单，弹幕照常。
 */
@Composable
fun DanmakuLayer(holder: PlayerHolder, item: PlayItem, fullPane: Boolean, modifier: Modifier = Modifier, console: Boolean = false, menu: Boolean = false, capsule: Boolean = false, infoHeight: Int = 0) {
    val engine = remember(item.key) { DanmakuEngine() }
    val side = remember(item.key) { SideEngine() }
    var count by remember(item.key) { mutableIntStateOf(0) }
    val vid = holder.vid
    val ready = holder.durationMs > 0
    LaunchedEffect(item.key, vid, ready) {
        if (vid.isNullOrEmpty() || !ready) return@LaunchedEffect
        val list = try { Api.danmaku(item.seriesId, vid, (holder.durationMs / 1000).toInt()) }
        catch (e: CancellationException) { throw e } catch (_: Throwable) { emptyList() }
        engine.load(list); side.load(list); count = list.size
    }
    var frame by remember { mutableLongStateOf(0L) }
    val clock = remember(item.key) { DanmakuClock() }
    // 只在有弹幕而且在播的时候跑帧；暂停时停帧，屏上的留在原地
    val running = count > 0 && holder.playing
    LaunchedEffect(running) { clock.reset(); if (running) while (true) withFrameNanos { frame = it } }

    val density = LocalDensity.current
    val context = LocalContext.current
    val icons = remember { HashMap<String, Drawable?>() }
    val icon: (String) -> Drawable? = { token ->
        icons.getOrPut(token) { Emoji.IDS[token]?.let { id -> androidx.core.content.ContextCompat.getDrawable(context, id)?.mutate() } }
    }
    // 菜单出来时气泡让到剧名上方；暂停时也要能挪，所以用动画值带着重画
    val sideBottom by animateDpAsState(if (menu) maxOf(SIDE_MENU_BOTTOM, with(density) { infoHeight.toDp() } + 12.dp) else 24.dp, label = "side-danmaku")
    val leftInset = WindowInsets.safeDrawing.getLeft(density, LocalLayoutDirection.current).toFloat()
    // 菜单靠左时气泡让开那根胶囊。折行宽度一直按让开后的算：宽度一变气泡会全部清掉，菜单出来只能平移
    val menuReserve = if (NavPrefs.left) with(density) { navReserve(true).toPx() } else 0f
    val topInset = WindowInsets.statusBars.getTop(density).toFloat()
    val fontSize = DanmakuPrefs.FONT_SIZES[DanmakuPrefs.font]
    val paint = remember(fontSize, density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xF2FFFFFF.toInt()
            textSize = with(density) { fontSize.sp.toPx() }
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setShadowLayer(with(density) { 1.5.dp.toPx() }, 0f, with(density) { 1.dp.toPx() }, 0xB3000000.toInt())
        }
    }
    val sidePaint = remember(fontSize, density) {
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textSize = with(density) { (fontSize - 2).sp.toPx() }
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
    }
    Canvas(modifier.fillMaxSize().alpha(DanmakuPrefs.OPACITY_VALUES[DanmakuPrefs.opacity]).semantics { contentDescription = "弹幕 $count 条" }) {
        val player = holder.player
        val playerT = player.currentPosition / 1000.0
        val t = if (running && frame > 0) clock.now(frame, playerT, player.playbackParameters.speed.toDouble()) else playerT
        // 横屏竖视频：左边空白放得下 6 个字就走侧边气泡，太窄照旧横飞
        val aspect = holder.aspect
        if (DanmakuPrefs.side == 0 && !console && !fullPane && size.width > size.height && aspect < 1f) {
            val edge = maxOf(leftInset, 12.dp.toPx())
            val left = if (capsule) maxOf(edge, menuReserve) else edge
            val room = (size.width - size.height * aspect) / 2f - maxOf(edge, menuReserve) - 12.dp.toPx() - 20.dp.toPx()
            if (room >= sidePaint.textSize * 6f) {
                engine.flying.clear()
                drawIntoCanvas { c ->
                    side.draw(c.nativeCanvas, t, holder.playing, left, room.toInt(), maxOf(size.height * 0.12f, topInset + 48.dp.toPx()),
                        size.height - sideBottom.toPx(), SIDE_INTERVALS[DanmakuPrefs.density], 1.dp.toPx(), sidePaint) { s, w -> sideLayout(s, sidePaint, w, icon) }
                }
                return@Canvas
            }
        }
        side.clear()
        val laneH = (fontSize + 15).dp.toPx()
        // console = 画在下半屏触控板上：从折痕下 8dp 起铺满（下面的常驻按钮由调用方让开）
        // 横屏时画面矮：竖屏那套「状态栏下再让 64、只用上三分之一」只剩 0～1 行，弹幕等于没了。横屏只让 16、用上半屏
        val wide = size.width > size.height
        val top = when { console -> 8.dp.toPx(); fullPane -> maxOf(6.dp.toPx(), topInset * 0.5f); wide -> topInset + 16.dp.toPx(); else -> topInset + 64.dp.toPx() }
        val place = DanmakuPrefs.place
        val area = when { console -> size.height; fullPane || place != 0 -> size.height * 0.88f; wide -> size.height / 2f; else -> size.height / 3f }
        val cap = if (console) DanmakuPrefs.CONSOLE_LANES[DanmakuPrefs.density] else DanmakuPrefs.MAX_LANES[DanmakuPrefs.density]
        val areaLanes = minOf(cap, ((area - top) / laneH).toInt().coerceAtLeast(0))
        val limit = DanmakuPrefs.lines
        val lanes = if (limit > 0) minOf(areaLanes, limit) else areaLanes
        val free = (area - top - lanes * laneH).coerceAtLeast(0f)
        val blockTop = top + when (place) { 1 -> free / 2f; 2 -> free; else -> 0f }
        val emojiSize = paint.textSize * 1.15f
        val pad = 2.dp.toPx()
        engine.step(t, size.width, lanes, DanmakuPrefs.PER_SECOND[DanmakuPrefs.density], paint, 24.dp.toPx(), emojiSize, pad, icon)
        val fm = paint.fontMetrics
        val base = (laneH - (fm.descent - fm.ascent)) / 2f - fm.ascent
        drawIntoCanvas { c ->
            val canvas = c.nativeCanvas
            for (f in engine.flying) {
                var x = f.x(t)
                val y = blockTop + f.lane * laneH
                for (seg in f.segs) {
                    val d = seg.icon
                    if (d == null) canvas.drawText(seg.text ?: "", x, y + base, paint)
                    else {
                        val left = (x + pad).toInt(); val top = (y + (laneH - emojiSize) / 2f).toInt(); val side = emojiSize.toInt()
                        d.setBounds(left, top, left + side, top + side); d.draw(canvas)
                    }
                    x += seg.width
                }
            }
        }
    }
}
