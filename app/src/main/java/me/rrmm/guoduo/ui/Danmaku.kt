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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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

/** 弹幕设置（存在本机）。选项和默认值同 iOS：密度 正常、透明度 100%、字号 中、位置 顶部飘入、行数 顶部 2 / 气泡 5 */
object DanmakuPrefs {
    val DENSITIES = listOf("简约", "正常", "密集")
    val MAX_LANES = intArrayOf(2, 4, 6)
    val PER_SECOND = intArrayOf(1, 2, 4)
    val OPACITIES = listOf("25%", "50%", "75%", "100%")
    val OPACITY_VALUES = floatArrayOf(0.25f, 0.5f, 0.75f, 1f)
    val FONTS = listOf("小", "中", "大")
    val FONT_SIZES = intArrayOf(15, 17, 20)
    val STYLES = listOf("顶部飘入", "气泡弹幕")
    /** 两种位置能选的行数，0 = 自动：顶部飘入按密度，气泡按屏幕高度 */
    private val TOP_LINES = intArrayOf(0, 1, 2, 3, 4, 5)
    private val BUBBLE_LINES = intArrayOf(0, 3, 5, 7)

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
    /** 显示位置：0 = 顶部飘入，1 = 气泡弹幕 */
    private val styleState = int("dm_style", 0, 1)
    var style: Int get() = styleState.intValue; set(v) { styleState.intValue = v; save("dm_style", v) }
    val bubble: Boolean get() = style == 1
    /** 行数两种位置各记各的；顶部那份接着用旧版选过的 */
    private val topLinesState = int("dm_lines_top", if (App.prefs().contains("dm_lines")) App.prefs().getInt("dm_lines", 0) else 2, 5)
    private val bubbleLinesState = int("dm_lines_bubble", 5, 7)
    val topLines: Int get() = topLinesState.intValue
    val bubbleLines: Int get() = bubbleLinesState.intValue
    private val lineValues: IntArray get() = if (bubble) BUBBLE_LINES else TOP_LINES
    /** 当前位置的行数选项，和选中的是第几项 */
    val lineOptions: List<String> get() = lineValues.map { if (it == 0) "自动" else "${it}行" }
    var lineIndex: Int
        get() = lineValues.indexOf(if (bubble) bubbleLines else topLines).coerceAtLeast(0)
        set(i) {
            val v = lineValues[i]
            if (bubble) { bubbleLinesState.intValue = v; save("dm_lines_bubble", v) } else { topLinesState.intValue = v; save("dm_lines_top", v) }
        }
    /** 剧名上方的「弹」按钮 */
    private val entryState = mutableStateOf(App.prefs().getBoolean("dm_entry", true))
    var entry: Boolean
        get() = entryState.value
        set(v) { entryState.value = v; App.prefs().edit().putBoolean("dm_entry", v).apply() }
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
internal class Seg(val text: String?, val icon: Drawable?, val width: Float)

internal class Flying(val bullet: Bullet, val segs: List<Seg>, val width: Float, val lane: Int, var born: Double, val speed: Float, val screen: Float) {
    /** 点开菜单时停在这一刻 */
    var heldAt: Double? = null
    /** 位置只跟视频时间走：暂停自然停住，倍速跟着快 */
    fun x(t: Double): Float = screen - (((heldAt ?: t) - born) * speed).toFloat()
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
internal class DanmakuEngine {
    private var queue: List<Bullet> = emptyList()
    private var cursor = 0
    val flying = ArrayList<Flying>()
    private val lastShown = HashMap<String, Double>()
    private val spawnedAt = ArrayList<Double>()
    private var lastT = -1.0
    /** 上一帧画在哪，点弹幕时用 */
    var blockTop = 0f
    var laneH = 0f

    /** 自己刚发的：插进还没出场的那一段 */
    fun insert(b: Bullet) {
        val at = (cursor until queue.size).firstOrNull { queue[it].offsetMs > b.offsetMs } ?: queue.size
        queue = queue.subList(0, at) + b + queue.subList(at, queue.size)
    }

    fun drop(id: String) {
        val before = queue.take(cursor).count { it.id == id }
        queue = queue.filterNot { it.id == id }; cursor -= before
        flying.removeAll { it.bullet.id == id }
    }

    fun hit(p: Offset, slop: Float): DanmakuHit? {
        val f = flying.lastOrNull {
            val x = it.x(lastT); val y = blockTop + it.lane * laneH
            it.bullet.id.isNotEmpty() && p.x in x - slop..x + it.width + slop && p.y in y..y + laneH
        } ?: return null
        return DanmakuHit(f.bullet, hold = {
            if (f !in flying) null else {
                f.heldAt = lastT
                val x = f.x(lastT); val y = blockTop + f.lane * laneH
                Rect(x, y, x + f.width, y + laneH)
            }
        }, release = { f.heldAt?.let { f.born += lastT - it }; f.heldAt = null })
    }

    private var series: String? = null
    private var owner: Any? = null
    private var retiredAt = 0L
    /** 刚换集：进度从上一集跳到这一集不算拖进度，屏上在飞的挪到新时间上接着飞 */
    private var handing = false

    /** 换到这一集：同一部剧屏上在飞的不清。弹幕层拆掉超过 1 秒的不接（关了弹幕再开，旧的不该回来） */
    fun begin(seriesId: String, who: Any) {
        if (series != seriesId || (retiredAt > 0 && System.nanoTime() - retiredAt > 1_000_000_000L)) flying.clear()
        series = seriesId; owner = who; retiredAt = 0L; handing = true
        queue = emptyList(); cursor = 0; lastShown.clear(); spawnedAt.clear()
    }

    /** 弹幕层拆掉了；已经交给下一集的不管 */
    fun retire(who: Any) { if (owner === who) retiredAt = System.nanoTime() }

    fun load(items: List<Bullet>) { queue = items; cursor = 0; lastShown.clear(); spawnedAt.clear(); handing = true }

    /** 出场时刻整体挪到新的时间上，位置原地接上 */
    private fun rebase(t: Double) {
        if (lastT >= 0) { val shift = t - lastT; flying.forEach { f -> f.born += shift; f.heldAt = f.heldAt?.plus(shift) } } else flying.clear()
        seek(t)
    }

    private fun reset(t: Double) { flying.clear(); seek(t) }

    private fun seek(t: Double) {
        lastShown.clear(); spawnedAt.clear()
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
        val jumped = lastT < 0 || t < lastT - 1.0 || t > lastT + 3.0
        if (handing) { if (jumped || queue.isNotEmpty()) rebase(t); if (queue.isNotEmpty()) handing = false } else if (jumped) reset(t)
        lastT = t
        flying.removeAll { it.heldAt == null && (it.x(t) + it.width < 0f || it.lane >= lanes) }
        if (lanes <= 0) { while (cursor < queue.size && queue[cursor].offsetMs / 1000.0 <= t) cursor++; return }
        spawnedAt.removeAll { t - it > 1.0 || it > t }
        while (cursor < queue.size && queue[cursor].offsetMs / 1000.0 <= t) {
            val d = queue[cursor]
            val offset = d.offsetMs / 1000.0
            if (t - offset > MAX_DELAY) { cursor++; continue }      // 太迟了，丢掉
            val key = d.text.filterNot { it.isWhitespace() }.lowercase()
            val last = lastShown[key]
            if (key.isEmpty() || (!d.mine && last != null && offset - last < 10.0)) { cursor++; continue }
            if (!d.mine && spawnedAt.size >= perSecond) break                  // 这一秒满了，下一帧再看
            val segs = segments(d.text, paint, emojiSize, pad, icon)
            val width = segs.sumOf { it.width.toDouble() }.toFloat()
            if (width <= 0f) { cursor++; continue }
            // 短的偏慢、长的偏快：过屏 8.5 秒到 6 秒
            val travel = 8.5f - 2.5f * (width / maxOf(screen * 0.6f, 1f)).coerceIn(0f, 1f)
            val speed = (screen + width) / travel
            val lane = freeLane(t, speed, screen, lanes, gap) ?: break   // 轨道都满：下一帧再试
            flying.add(Flying(d, segs, width, lane, t, speed, screen))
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

/**
 * 气泡弹幕：一条一个气泡，新的从左下角进来把旧的往上顶（同 iOS）。横屏看竖屏剧放画面左边的空白处，其它时候垫在画面上。
 * 整个播放页共用一份，换集时屏上的气泡留着继续走完。
 */
internal class SideEngine {
    private class Bubble(val bullet: Bullet, val layout: StaticLayout, val width: Float, val height: Float, val born: Float) {
        /** 超出行数被顶掉的时刻，-1 = 还在 */
        var leaving = -1f
        var x = 0f
        var y = 0f
    }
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
    private var series: String? = null
    /** 点开菜单时整摞停住 */
    private var held = false
    private val bubble = Paint(Paint.ANTI_ALIAS_FLAG)

    /** 换到这一集：同一部剧只换弹幕，屏上的气泡不清 */
    fun begin(seriesId: String) {
        if (series != seriesId) { clear(); series = seriesId }
        load(emptyList())
    }
    fun load(items: List<Bullet>) { queue = items; cursor = 0; lastT = -1.0; lastShown.clear(); pending.clear() }
    fun clear() { pending.clear(); shown.clear(); lastShown.clear(); push = 0f; lastEnter = life - 10f; lastT = -1.0; held = false }

    fun insert(b: Bullet) {
        val at = (cursor until queue.size).firstOrNull { queue[it].offsetMs > b.offsetMs } ?: queue.size
        queue = queue.subList(0, at) + b + queue.subList(at, queue.size)
    }

    fun drop(id: String) {
        val before = queue.take(cursor).count { it.id == id }
        queue = queue.filterNot { it.id == id }; cursor -= before
        pending.removeAll { it.first.id == id }
        shown.removeAll { it.bullet.id == id }
    }

    fun hit(p: Offset): DanmakuHit? {
        val b = shown.lastOrNull { it.leaving < 0f && it.bullet.id.isNotEmpty() && p.x in it.x..it.x + it.width && p.y in it.y..it.y + it.height } ?: return null
        return DanmakuHit(b.bullet, hold = { if (b !in shown) null else { held = true; Rect(b.x, b.y, b.x + b.width, b.y + b.height) } }, release = { held = false })
    }

    fun draw(
        canvas: android.graphics.Canvas, t: Double, playing: Boolean, left: Float, maxText: Int, top: Float, bottomEdge: Float, fade: Float, maxRows: Int, fill: Int,
        interval: Float, dp: Float, paint: TextPaint, layout: (String, Int) -> StaticLayout,
    ) {
        if (kotlin.math.abs(maxText - textWidth) > KEEP_WIDTH * dp || paint.textSize != textSize) { textWidth = maxText; textSize = paint.textSize; clear() }
        val jumped = lastT >= 0 && (t < lastT - 1.0 || t > lastT + 3.0)
        if (jumped) clear()
        if (lastT < 0) cursor = queue.indexOfFirst { it.offsetMs / 1000.0 >= t - 0.5 }.let { if (it < 0) queue.size else it }
        // 新一集的弹幕还没到时，进度可能还停在上一集：先不记，免得归零时被当成拖进度把气泡清掉
        lastT = if (queue.isEmpty()) -1.0 else t
        val now = System.nanoTime()
        val dt = if (playing && !held && lastNanos > 0) ((now - lastNanos) / 1e9f).coerceIn(0f, 0.064f) else 0f
        lastNanos = if (playing) now else 0L
        life += dt
        while (cursor < queue.size && queue[cursor].offsetMs / 1000.0 <= t) {
            val d = queue[cursor++]
            val at = d.offsetMs / 1000.0
            val key = d.text.filterNot { it.isWhitespace() }.lowercase()
            val last = lastShown[key]
            if (key.isEmpty() || t - at > MAX_WAIT || (!d.mine && last != null && at - last < 10.0)) continue
            lastShown[key] = at
            if (d.mine) pending.add(0, d to life) else pending.add(d to life)
            if (pending.size > PENDING_CAP) pending.removeAt(if (pending[0].first.mine) 1 else 0)
        }
        val padX = PAD_X * dp; val padY = PAD_Y * dp; val gap = GAP * dp
        pending.removeAll { life - it.second > MAX_WAIT }
        if (playing && !held && pending.isNotEmpty() && life - lastEnter >= interval) {
            val d = pending.removeAt(0).first
            val l = layout(d.text, maxText)
            var w = 1f
            for (i in 0 until l.lineCount) w = maxOf(w, l.getLineWidth(i))
            val b = Bubble(d, l, w + padX * 2, l.height + padY * 2, life)
            shown.add(b); push += b.height + gap; lastEnter = life
            val live = shown.filter { it.leaving < 0f }
            if (maxRows > 0) live.dropLast(maxRows).forEach { it.leaving = life }
        }
        push *= kotlin.math.exp(-dt / 0.09f)
        if (push < 0.5f) push = 0f
        var bottom = bottomEdge + push
        for (i in shown.indices.reversed()) {
            val b = shown[i]
            val y = bottom - b.height
            val age = life - b.born
            bottom = y - gap
            b.x = left; b.y = y
            if (y <= top || age >= LIFE || (b.leaving >= 0f && life - b.leaving >= LEAVE)) { shown.removeAt(i); continue }
            var a = minOf((y - top) / fade, age / 0.22f, (LIFE - age) / 0.7f)
            if (b.leaving >= 0f) a = minOf(a, 1f - (life - b.leaving) / LEAVE)
            a = a.coerceIn(0f, 1f)
            if (a <= 0f) continue
            val saved = canvas.saveLayerAlpha(left, y, left + b.width, y + b.height, (255 * a).toInt())
            bubble.color = fill
            canvas.drawRoundRect(left, y, left + b.width, y + b.height, 11 * dp, 11 * dp, bubble)
            canvas.translate(left + padX, y + padY)
            b.layout.draw(canvas)
            canvas.restoreToCount(saved)
        }
    }

    companion object {
        const val PAD_X = 10f; const val PAD_Y = 5f; const val GAP = 7f
        private const val MAX_WAIT = 5f; private const val LIFE = 14f; private const val PENDING_CAP = 8; private const val LEAVE = 0.25f
        /** 列宽变化不超过这么多，摞着的气泡不清 */
        private const val KEEP_WIDTH = 40f
        /** 垫在黑边上用实底，垫在画面上透一些 */
        const val SOLID = 0xE62C2C30.toInt(); const val OVER_VIDEO = 0x752C2C30
        /** 短剧自带的字幕，下沿大多不低于画面高度的这个位置 */
        const val SUBTITLE_FLOOR = 0.81f
    }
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
 * 弹幕层，盖在画面上，手势由播放页转过来（点中弹幕出菜单）。顶部飘入在画面上三分之一（状态栏下面再让 64），
 * 气泡从左下角往上摞；桌面姿态（fullPane）整块上半屏都能排。沉浸式只藏菜单，弹幕照常。
 */
@Composable
fun DanmakuLayer(deck: DanmakuDeck, holder: PlayerHolder, item: PlayItem, fullPane: Boolean, modifier: Modifier = Modifier, console: Boolean = false, menu: Boolean = false, capsule: Boolean = false, infoHeight: Int = 0) {
    val engine = deck.fly
    val owner = remember(item.key) { Any().also { engine.begin(item.seriesId, it) } }
    DisposableEffect(owner) { onDispose { engine.retire(owner) } }
    val side = deck.side
    remember(item.key) { side.begin(item.seriesId); item.key }
    var count by remember(item.key) { mutableIntStateOf(0) }
    val vid = holder.vid
    val ready = holder.durationMs > 0
    LaunchedEffect(item.key, vid, ready) {
        if (vid.isNullOrEmpty() || !ready) return@LaunchedEffect
        val list = try { Api.danmaku(item.seriesId, vid, (holder.durationMs / 1000).toInt()) }
        catch (e: CancellationException) { throw e } catch (_: Throwable) { emptyList() }
        val hidden = DanmakuHidden.all
        val shown = list.filterNot { it.id in hidden }
        engine.load(shown); side.load(shown); count = shown.size
    }
    var frame by remember { mutableLongStateOf(0L) }
    val clock = remember(item.key) { DanmakuClock() }
    // 只在有弹幕而且在播的时候跑帧；暂停时停帧，屏上的留在原地。气泡要接着走完上一集留下的，没弹幕也跑
    val running = (count > 0 || DanmakuPrefs.bubble || engine.flying.isNotEmpty()) && holder.playing
    /** 暂停时删掉一条也要重画 */
    var redraw by remember { mutableIntStateOf(0) }
    LaunchedEffect(running) { clock.reset(); if (running) while (true) withFrameNanos { frame = it } }

    val density = LocalDensity.current
    DisposableEffect(item.key) {
        val port = DanmakuPort(
            find = { p -> side.hit(p) ?: engine.hit(p, with(density) { 6.dp.toPx() }) },
            add = { engine.insert(it); side.insert(it); count++ },
            drop = { engine.drop(it); side.drop(it); redraw++ },
        )
        deck.port = port
        onDispose { if (deck.port === port) { deck.close(); deck.port = null } }
    }
    val context = LocalContext.current
    val icons = remember { HashMap<String, Drawable?>() }
    val icon: (String) -> Drawable? = { token ->
        icons.getOrPut(token) { Emoji.IDS[token]?.let { id -> androidx.core.content.ContextCompat.getDrawable(context, id)?.mutate() } }
    }
    // 菜单出来时气泡让到剧名上方，只剩底排时贴着底排，沉浸时落到底；暂停时也要能挪，所以用动画值带着重画
    val bar = bottomBarInset() + BottomBar.rowHeight
    val info = with(density) { infoHeight.toDp() }
    val sideBottom by animateDpAsState(if (menu) maxOf(SIDE_MENU_BOTTOM, info + 12.dp) else if (capsule) bar + 10.dp else 24.dp, label = "side-danmaku")
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val portraitBottom by animateDpAsState(if (menu) maxOf(info, bar) + 10.dp else if (capsule) bar + 10.dp else maxOf(navInset - 10.dp, 14.dp), label = "portrait-danmaku")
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
    Box(modifier.fillMaxSize()) {
    Canvas(Modifier.fillMaxSize().alpha(DanmakuPrefs.OPACITY_VALUES[DanmakuPrefs.opacity]).semantics { contentDescription = "弹幕 $count 条" }) {
        redraw
        val player = holder.player
        val playerT = player.currentPosition / 1000.0
        val t = if (running && frame > 0) clock.now(frame, playerT, player.playbackParameters.speed.toDouble()) else playerT
        if (DanmakuPrefs.bubble && !console && !fullPane) {
            engine.flying.clear()
            val aspect = holder.aspect
            val wide = size.width > size.height
            val rows = DanmakuPrefs.bubbleLines
            val dp = 1.dp.toPx()
            val edge = maxOf(leftInset, 12 * dp)
            val padX = SideEngine.PAD_X * 2 * dp
            val fm = sidePaint.fontMetrics
            val pitch = (fm.descent - fm.ascent) * 1.08f + (SideEngine.PAD_Y * 2 + SideEngine.GAP) * dp
            fun auto(room: Float) = ((room + SideEngine.GAP * dp) / pitch).toInt().coerceAtLeast(1)
            // 折行宽度一直按让开菜单后的算，菜单进出时气泡只平移
            val gapText = (size.width - size.height * aspect) / 2f - maxOf(edge, menuReserve) - 12 * dp - padX
            val left: Float; val text: Float; val top: Float; val bottom: Float; val fade: Float; val fill: Int; val max: Int
            if (wide && aspect < 1f && gapText >= sidePaint.textSize * 6f) {
                // 横屏看竖屏剧：放左边空白处
                left = if (capsule) maxOf(edge, menuReserve) else edge
                text = gapText; bottom = size.height - sideBottom.toPx(); fade = 48 * dp; fill = SideEngine.SOLID
                top = maxOf(size.height * 0.12f, topInset + 48 * dp)
                max = if (rows > 0) rows else auto(bottom - top)
            } else {
                // 垫在画面上：竖屏占屏宽六成，横屏占三成半
                val lead = if (wide) maxOf(edge, menuReserve) else maxOf(12 * dp, menuReserve)
                left = if (capsule) lead else if (wide) edge else 16 * dp
                text = (if (wide) minOf(320 * dp, size.width * 0.36f) else minOf(300 * dp, size.width * 0.6f) - maxOf(0f, lead - 12 * dp)) - padX
                val under = (if (wide) sideBottom else portraitBottom).toPx()
                bottom = size.height - under; fade = 12 * dp; fill = SideEngine.OVER_VIDEO
                // 自动行数：竖屏沉浸看竖屏剧只用自带字幕下面那一截，其它情况屏高三成
                val room = if (!capsule && !wide && aspect < 1f) {
                    val shown = maxOf(size.height, size.width / aspect.coerceAtLeast(0.1f))
                    maxOf(60 * dp, size.height - (size.height / 2 + (SideEngine.SUBTITLE_FLOOR - 0.5f) * shown) - under)
                } else (size.height * 0.3f).coerceIn(96 * dp, 280 * dp)
                max = if (rows > 0) rows else auto(room)
                top = topInset + 48 * dp
            }
            drawIntoCanvas { c ->
                side.draw(c.nativeCanvas, t, holder.playing, left, text.toInt().coerceAtLeast(1), top, bottom, fade, max, fill,
                    SIDE_INTERVALS[DanmakuPrefs.density], dp, sidePaint) { s, w -> sideLayout(s, sidePaint, w, icon) }
            }
            return@Canvas
        }
        side.clear()
        val laneH = (fontSize + 15).dp.toPx()
        // console = 画在下半屏触控板上：从折痕下 8dp 起铺满（下面的常驻按钮由调用方让开）
        // 横屏时画面矮：竖屏那套「状态栏下再让 64、只用上三分之一」只剩 0～1 行，弹幕等于没了。横屏只让 16、用上半屏
        val wide = size.width > size.height
        val top = when { console -> 8.dp.toPx(); fullPane -> maxOf(6.dp.toPx(), topInset * 0.5f); wide -> topInset + 16.dp.toPx(); else -> topInset + 64.dp.toPx() }
        val area = when { console -> size.height; fullPane -> size.height * 0.88f; wide -> size.height / 2f; else -> size.height / 3f }
        val cap = if (console) DanmakuPrefs.CONSOLE_LANES[DanmakuPrefs.density] else DanmakuPrefs.MAX_LANES[DanmakuPrefs.density]
        val areaLanes = minOf(cap, ((area - top) / laneH).toInt().coerceAtLeast(0))
        val limit = DanmakuPrefs.topLines
        val lanes = if (limit > 0) minOf(areaLanes, limit) else areaLanes
        val blockTop = top
        engine.blockTop = blockTop; engine.laneH = laneH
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
    DanmakuMenu(deck)
    }
}
