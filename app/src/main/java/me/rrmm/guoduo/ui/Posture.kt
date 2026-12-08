package me.rrmm.guoduo.ui

import android.app.Activity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowLayoutInfo

/**
 * 折痕在窗口里的位置（窗口坐标）。vertical = 折痕竖着（左右两半），否则横着（上下两半）。
 * separating = 现在是半折叠（或双屏机的铰链），两半不在一个平面上，内容必须分开放。
 */
data class Split(val vertical: Boolean, val start: Dp, val end: Dp, val separating: Boolean)

/**
 * 当前窗口的形态。所有页面只看这个排版，不判断机型：
 * 直板机、折叠屏外屏 → 窄；折叠屏展开、平板 → wide；半折叠 → split。
 */
data class Posture(val width: Dp, val height: Dp, val split: Split?) {
    /** 够宽：侧边导航、内容分两栏。折叠屏展开、平板、横过来的直板机都算 */
    val wide: Boolean get() = width >= 600.dp
    /** 又宽又高（折叠屏展开、平板）：卡片放大 */
    val roomy: Boolean get() = width >= 600.dp && height >= 480.dp
    /** 半折叠：两半各放各的 */
    val halfOpened: Boolean get() = split?.separating == true
    val landscape: Boolean get() = width > height
}

val LocalPosture = compositionLocalOf { Posture(360.dp, 640.dp, null) }

@Composable
fun rememberLayoutInfo(activity: Activity): WindowLayoutInfo? {
    val flow = remember(activity) { WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity) }
    return flow.collectAsState(initial = null).value
}

fun computePosture(width: Dp, height: Dp, info: WindowLayoutInfo?, density: Density): Posture {
    val fold = info?.displayFeatures?.filterIsInstance<FoldingFeature>()?.firstOrNull()
    var split: Split? = null
    if (fold != null) {
        val vertical = fold.orientation == FoldingFeature.Orientation.VERTICAL
        with(density) {
            val start = (if (vertical) fold.bounds.left else fold.bounds.top).toDp()
            val end = (if (vertical) fold.bounds.right else fold.bounds.bottom).toDp()
            val whole = if (vertical) width else height
            // 折痕贴边（比如窗口只占了半边屏）就不分屏
            if (start > whole * 0.2f && end < whole * 0.8f) {
                split = Split(vertical, start, end, fold.state == FoldingFeature.State.HALF_OPENED || fold.isSeparating)
            }
        }
    }
    return Posture(width, height, split)
}

/**
 * 两块内容。半折叠时一块在折痕这边、一块在那边，中间让出折痕；
 * 展开摊平时也沿竖折痕分，内容不压在折痕上；没有折痕的宽屏按比例分。
 * 折痕位置是整个窗口的坐标，这里换算成这块区域自己的坐标（左边有竖栏、上面有返回键时也对得上）。
 */
@Composable
fun TwoPane(
    first: @Composable () -> Unit,
    second: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    firstWeight: Float = 0.45f,
    /** 给了就上下排：第一块在上、占这么高。只在没有半折叠时生效（半折叠必须按折痕分） */
    stackFirst: Dp? = null,
) {
    // 摊平且折痕横着时不上下分（上半屏放竖屏视频太小），按左右比例分
    val split = LocalPosture.current.split?.takeIf { it.separating || (it.vertical && stackFirst == null) }
    if (stackFirst != null && split == null) {
        Column(modifier.fillMaxSize()) {
            Box(Modifier.height(stackFirst).fillMaxWidth()) { first() }
            Box(Modifier.weight(1f).fillMaxWidth()) { second() }
        }
        return
    }
    val density = LocalDensity.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }) {
        val vertical = split?.vertical ?: true
        val local = split?.let { s ->
            val shift = with(density) { (if (s.vertical) origin.x else origin.y).toDp() }
            val whole = if (s.vertical) maxWidth else maxHeight
            val start = s.start - shift
            val end = s.end - shift
            if (start > whole * 0.15f && end < whole * 0.85f) start to end else null
        }
        if (vertical) Row(Modifier.fillMaxSize()) {
            Box((if (local != null) Modifier.width(local.first) else Modifier.weight(firstWeight)).fillMaxHeight()) { first() }
            if (local != null) Spacer(Modifier.width(local.second - local.first))
            Box(Modifier.weight(if (local != null) 1f else 1f - firstWeight).fillMaxHeight()) { second() }
        } else Column(Modifier.fillMaxSize()) {
            Box((if (local != null) Modifier.height(local.first) else Modifier.weight(firstWeight)).fillMaxWidth()) { first() }
            if (local != null) Spacer(Modifier.height(local.second - local.first))
            Box(Modifier.weight(if (local != null) 1f else 1f - firstWeight).fillMaxWidth()) { second() }
        }
    }
}
