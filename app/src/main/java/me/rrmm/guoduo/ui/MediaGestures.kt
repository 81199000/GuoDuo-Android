package me.rrmm.guoduo.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import android.view.HapticFeedbackConstants
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class Swipe { Left, Right, Up, Down }

/**
 * 播放画面和半折叠触控板共用的一套手势，数值照 iOS 版（PlayerGestureView / HGTrackpadSurface）：
 * 长按 0.3 秒进 2 倍速，按住上下滑过 50 锁定 / 解锁；双指滑 56 起算、主方向要比另一方向大三成；
 * 双指间距变到 0.94 以下 / 1.06 以上算捏合（只切铺满 / 完整画面，画面不跟手缩放）。
 * 每个手势认出来的那一下给一次轻震（进倍速、双击、双指滑、捏合、双指双击），锁定 / 解锁倍速震得重一点。
 */
class MediaGestures(
    /** 触控板：单击马上生效（双击时由调用方撤回）；画面上：等一下确认不是双击 */
    val immediateTap: Boolean = false,
    val onTap: () -> Unit,
    /** 手指刚落下的位置 */
    val onTouch: ((Offset) -> Unit)? = null,
    val onDoubleTap: () -> Unit,
    val onHold: (Boolean) -> Unit,
    val onHoldLock: (down: Boolean) -> Unit,
    val onSeekStart: () -> Unit,
    val onSeek: (dx: Float, width: Float) -> Unit,
    val onSeekEnd: (cancelled: Boolean) -> Unit,
    /** 单指上下滑。不给就不拦，留给外层翻页 */
    val onAdjustStart: ((left: Boolean) -> Unit)? = null,
    val onAdjust: ((dy: Float, height: Float) -> Unit)? = null,
    val onAdjustEnd: (() -> Unit)? = null,
    val onTwoSwipe: (Swipe) -> Unit,
    val onPinch: ((fill: Boolean) -> Unit)? = null,
    val onTwoDoubleTap: (() -> Unit)? = null,
    /** 双指按下 / 全部抬起：播放页据此锁住上下翻页，双指竖滑时视频不跟着翻集 */
    val onTwoFingers: ((Boolean) -> Unit)? = null,
)

private enum class Mode { Idle, Hold, Seek, Adjust, Two, Pass }

private fun center(points: List<PointerInputChange>): Offset {
    var x = 0f; var y = 0f
    points.forEach { x += it.position.x; y += it.position.y }
    return Offset(x / points.size, y / points.size)
}

private fun span(points: List<PointerInputChange>): Float = (points[0].position - points[1].position).getDistance()

/** gestures 每次手势开始时现取，拿到的总是最新一次重组传进来的那份。 */
@Composable
fun Modifier.mediaGestures(gestures: () -> MediaGestures): Modifier {
    val latest by rememberUpdatedState(gestures)
    val view = LocalView.current
    // 轻震：手势认出来的那一下；重一点：锁定 / 解锁倍速。跟随系统「触摸反馈」开关
    return pointerInput(Unit) { detect({ latest() }) { strong -> view.performHapticFeedback(if (strong) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.KEYBOARD_TAP) } }
}

private suspend fun PointerInputScope.detect(gestures: () -> MediaGestures, buzz: (strong: Boolean) -> Unit) {
    val holdMs = 300L
    val swipeMin = 56.dp.toPx()
    val lockMin = 50.dp.toPx()
    val tapNear = 60.dp.toPx()
    coroutineScope {
        var lastTap = 0L
        var lastTapAt = Offset.Zero
        var pending: Job? = null
        var lastTwoTap = 0L
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val g = gestures()
            g.onTouch?.invoke(down.position)
            val slop = viewConfiguration.touchSlop
            var now = down.uptimeMillis
            var mode = Mode.Idle
            var holdLocked = false
            var twoCenter = Offset.Zero
            var twoSpan = 1f
            var twoFired = false
            var ratio = 1f
            var twoTravel = 0f
            while (true) {
                val event = if (mode == Mode.Idle) {
                    withTimeoutOrNull((holdMs - (now - down.uptimeMillis)).coerceAtLeast(1L)) { awaitPointerEvent() }
                } else awaitPointerEvent()
                if (event == null) { mode = Mode.Hold; buzz(false); g.onHold(true); continue }
                event.changes.firstOrNull()?.let { now = it.uptimeMillis }
                val pressed = event.changes.filter { it.pressed }
                if (pressed.isEmpty()) {
                    if (mode != Mode.Idle && mode != Mode.Pass) event.changes.forEach { it.consume() }
                    // 这一下点在画面上的按钮里，按钮已经处理了，不再当成单击画面
                    else if (event.changes.any { it.isConsumed }) mode = Mode.Pass
                    break
                }
                if (pressed.size >= 2 && mode != Mode.Two && mode != Mode.Hold) {
                    // 第二根手指落下：单指的快进 / 调节作废
                    if (mode == Mode.Seek) g.onSeekEnd(true)
                    if (mode == Mode.Adjust) g.onAdjustEnd?.invoke()
                    mode = Mode.Two
                    g.onTwoFingers?.invoke(true)
                    twoCenter = center(pressed)
                    twoSpan = span(pressed).coerceAtLeast(1f)
                }
                val p = (pressed.firstOrNull { it.id == down.id } ?: pressed.first()).position
                when (mode) {
                    Mode.Idle -> {
                        val d = p - down.position
                        if (d.getDistance() > slop) {
                            if (abs(d.x) > abs(d.y)) {
                                mode = Mode.Seek
                                g.onSeekStart(); g.onSeek(d.x, size.width.toFloat())
                                pressed.forEach { it.consume() }
                            } else if (g.onAdjustStart != null) {
                                mode = Mode.Adjust
                                g.onAdjustStart.invoke(down.position.x < size.width / 2f)
                                pressed.forEach { it.consume() }
                            } else mode = Mode.Pass
                        }
                    }
                    Mode.Hold -> {
                        val dy = p.y - down.position.y
                        if (!holdLocked && abs(dy) > lockMin) { holdLocked = true; buzz(true); g.onHoldLock(dy > 0) }
                        pressed.forEach { it.consume() }
                    }
                    Mode.Seek -> { g.onSeek(p.x - down.position.x, size.width.toFloat()); pressed.forEach { it.consume() } }
                    Mode.Adjust -> { g.onAdjust?.invoke(p.y - down.position.y, size.height.toFloat()); pressed.forEach { it.consume() } }
                    Mode.Two -> {
                        if (pressed.size >= 2) {
                            val t = center(pressed) - twoCenter
                            ratio = span(pressed) / twoSpan
                            twoTravel = max(twoTravel, t.getDistance())
                            val ax = abs(t.x); val ay = abs(t.y)
                            // 两指间距基本没变才算滑动，变了是捏合
                            if (!twoFired && t.getDistance() >= swipeMin && ratio in 0.75f..1.3f && max(ax, ay) > min(ax, ay) * 1.3f) {
                                twoFired = true
                                buzz(false)
                                g.onTwoSwipe(if (ax > ay) (if (t.x < 0) Swipe.Left else Swipe.Right) else (if (t.y < 0) Swipe.Up else Swipe.Down))
                            }
                        }
                        pressed.forEach { it.consume() }
                    }
                    Mode.Pass -> Unit
                }
            }
            when (mode) {
                Mode.Idle -> {
                    val near = (down.position - lastTapAt).getDistance() < tapNear
                    if (now - lastTap < 350 && near) {
                        pending?.cancel(); pending = null; lastTap = 0L
                        buzz(false)
                        g.onDoubleTap()
                    } else {
                        lastTap = now; lastTapAt = down.position
                        if (g.immediateTap) g.onTap() else pending = launch { delay(if (TapGuard.on) 350 else 260); gestures().onTap() }   // 防误触会在画面中间出按钮，等满双击的判定时间
                    }
                }
                Mode.Hold -> g.onHold(false)
                Mode.Seek -> g.onSeekEnd(false)
                Mode.Adjust -> g.onAdjustEnd?.invoke()
                Mode.Two -> if (!twoFired.also { g.onTwoFingers?.invoke(false) }) {
                    when {
                        ratio < 0.94f -> g.onPinch?.let { buzz(false); it(false) }
                        ratio > 1.06f -> g.onPinch?.let { buzz(false); it(true) }
                        twoTravel < slop && g.onTwoDoubleTap != null -> {
                            if (now - lastTwoTap < 400) { lastTwoTap = 0L; buzz(false); g.onTwoDoubleTap.invoke() } else lastTwoTap = now
                        }
                    }
                }
                Mode.Pass -> Unit
            }
        }
    }
}
