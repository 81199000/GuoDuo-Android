package me.rrmm.guoduo.ui

import android.graphics.RectF
import android.view.Surface
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** 用户手动套的圈：手机自然方向下摄像头的中心和宽高（px）。圆形时宽高相等 */
data class RingFit(val pill: Boolean, val x: Float, val y: Float, val w: Float, val h: Float) {
    fun raw() = listOf(if (pill) "pill" else "circle", x, y, w, h).joinToString(",")

    companion object {
        fun parse(s: String?): RingFit? {
            val p = s?.split(",") ?: return null
            val n = p.drop(1).mapNotNull { it.toFloatOrNull() }
            return if (n.size == 4 && n[2] > 0 && n[3] > 0) RingFit(p[0] == "pill", n[0], n[1], n[2], n[3]) else null
        }
    }
}

/** 一块屏（自然方向宽高）+ 当前转向：手动位置按自然方向存，转屏时换算过去，调一次横竖都对 */
data class RingScreen(val w: Float, val h: Float, val rotation: Int) {
    val key get() = "${w.toInt()}x${h.toInt()}"
    private val side get() = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270

    fun toWindow(f: RingFit): RectF {
        val (x, y) = when (rotation) {
            Surface.ROTATION_90 -> f.y to w - f.x
            Surface.ROTATION_180 -> w - f.x to h - f.y
            Surface.ROTATION_270 -> h - f.y to f.x
            else -> f.x to f.y
        }
        val rx = (if (side) f.h else f.w) / 2
        val ry = (if (side) f.w else f.h) / 2
        return RectF(x - rx, y - ry, x + rx, y + ry)
    }

    /** 窗口里的一点换回自然方向，夹在屏幕内 */
    fun toNatural(x: Float, y: Float): Pair<Float, Float> {
        val (nx, ny) = when (rotation) {
            Surface.ROTATION_90 -> w - y to x
            Surface.ROTATION_180 -> w - x to h - y
            Surface.ROTATION_270 -> y to h - x
            else -> x to y
        }
        return nx.coerceIn(0f, w) to ny.coerceIn(0f, h)
    }

    companion object {
        fun of(view: View): RingScreen {
            val r = view.display?.rotation ?: Surface.ROTATION_0
            val a = view.rootView.width.toFloat(); val b = view.rootView.height.toFloat()
            return if (r == Surface.ROTATION_90 || r == Surface.ROTATION_270) RingScreen(b, a, r) else RingScreen(a, b, r)
        }

        /** 分屏 / 小窗时窗口不是整块屏，手动位置对不上 */
        fun split(view: View): Boolean = view.context.findActivity()?.isInMultiWindowMode == true
    }
}

/** 设置 → 进度圈位置和大小：整屏拖动把圈套到摄像头上，改了立即保存 */
@Composable
fun RingAdjustScreen() {
    val nav = LocalNav.current
    val view = LocalView.current
    val density = LocalDensity.current.density
    val config = LocalConfiguration.current
    val screen = remember(view.rootWindowInsets, config.orientation, config.screenWidthDp, config.screenHeightDp) { RingScreen.of(view) }
    val auto = remember(screen, view.rootWindowInsets) { CameraCutout.find(view, density) }
    // 没手动调过：从自动认到的位置开始；认不到就从系统报的挖孔外框、再不行从屏顶正中开始
    val start = remember(screen, auto) {
        val box = if (android.os.Build.VERSION.SDK_INT >= 28) view.rootWindowInsets?.displayCutout?.boundingRects?.firstOrNull() else null
        val d = auto?.width() ?: (24 * density)
        val (x, y) = when {
            auto != null -> screen.toNatural(auto.centerX(), auto.centerY())
            box != null -> screen.toNatural(box.exactCenterX(), box.exactCenterY())
            else -> screen.w / 2 to 20 * density
        }
        RingFit(false, x, y, d, d)
    }
    val saved = NavPrefs.ringFit(screen.key)
    val fit = saved ?: start
    fun change(f: (RingFit) -> RingFit) = NavPrefs.setRingFit(screen.key, f(NavPrefs.ringFit(screen.key) ?: start))
    fun move(dx: Float, dy: Float) = change {
        val at = screen.toWindow(it)
        val (x, y) = screen.toNatural(at.centerX() + dx, at.centerY() + dy)
        it.copy(x = x, y = y)
    }

    // 状态栏图标会挡着摄像头，先藏起来
    DisposableEffect(view) {
        val bars = view.context.findActivity()?.window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()) }
    }

    val tint = NavPrefs.ringTint
    val custom = NavPrefs.ringCustom
    val spin = ringSpin(tint)
    Box(Modifier.fillMaxSize().background(GD.navGray)) {
        Canvas(
            Modifier.fillMaxSize().semantics { contentDescription = "拖动进度圈" }
                .pointerInput(screen, start) { detectDragGestures { c, d -> c.consume(); move(d.x, d.y) } },
        ) { drawCameraRing(screen.toWindow(fit), 0.7f, tint, custom, spin?.value ?: 0f) }
        Column(
            Modifier.align(Alignment.Center).padding(16.dp).widthIn(max = 360.dp).fillMaxWidth()
                .clip(RoundedCornerShape(20.dp)).background(GD.surface)
                .pointerInput(Unit) { detectTapGestures { } }
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("把圈套到摄像头上", color = GD.text, fontSize = 17.sp)
            Text(
                when {
                    saved != null -> "正在用手动位置。在空白处拖动可以移动圈，箭头微调。"
                    auto != null -> "已自动认出摄像头。不准的话，在空白处拖动圈，箭头微调。"
                    else -> "这块屏没认出摄像头，播放时不画。在空白处拖动圈，套上就会显示。"
                },
                color = GD.text2, fontSize = 13.sp,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("形状", color = GD.text2, fontSize = 13.sp, modifier = Modifier.weight(1f))
                listOf(false to "圆形", true to "药丸").forEach { (pill, name) ->
                    TextButton(
                        onClick = {
                            if (fit.pill != pill) change {
                                val d = minOf(it.w, it.h)
                                it.copy(pill = pill, w = if (pill) d * 2 else d, h = d)
                            }
                        },
                        modifier = Modifier.semantics { contentDescription = name + if (fit.pill == pill) " 已选" else "" },
                    ) { Text(name, color = if (fit.pill == pill) GD.accent else GD.text2) }
                }
            }
            if (fit.pill) {
                FitSlider("宽", fit.w / density, 8f..160f) { v -> change { it.copy(w = v * density) } }
                FitSlider("高", fit.h / density, 8f..160f) { v -> change { it.copy(h = v * density) } }
            } else FitSlider("大小", fit.w / density, 8f..60f) { v -> change { it.copy(w = v * density, h = v * density) } }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                val step = density / 2
                listOf(
                    Triple(Icons.Filled.KeyboardArrowLeft, "左移", -step to 0f), Triple(Icons.Filled.KeyboardArrowUp, "上移", 0f to -step),
                    Triple(Icons.Filled.KeyboardArrowDown, "下移", 0f to step), Triple(Icons.Filled.KeyboardArrowRight, "右移", step to 0f),
                ).forEach { (icon, name, d) -> IconButton(onClick = { move(d.first, d.second) }) { Icon(icon, contentDescription = name, tint = GD.text) } }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { NavPrefs.setRingFit(screen.key, null) }, enabled = saved != null) {
                    Text("恢复自动识别", color = if (saved != null) GD.text else GD.text3)
                }
                TextButton(onClick = { nav.back() }) { Text("完成", color = GD.accent) }
            }
        }
    }
}

@Composable
private fun FitSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, color = GD.text2, fontSize = 13.sp)
        Slider(
            value.coerceIn(range), onChange, valueRange = range,
            colors = SliderDefaults.colors(thumbColor = GD.accent, activeTrackColor = GD.accent, inactiveTrackColor = GD.surfaceHigh),
            modifier = Modifier.weight(1f).semantics { contentDescription = label },
        )
        Text("%.1f".format(value), color = GD.text2, fontSize = 13.sp)
    }
}
