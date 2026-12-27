package me.rrmm.guoduo.ui

import android.graphics.RectF
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.TouchApp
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ink.pengfei.lvguo.App
import me.rrmm.guoduo.player.PlayerHolder
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

// MARK: - 设置项（键名同 iOS，换机迁设置时一一对应）

/** 下胶囊 / 播放菜单的设置：改了立刻生效（各页读的是同一份 Compose 状态） */
object NavPrefs {
    const val LEFT_KEY = "hg.player.capsuleLeft.v1"
    const val INSET_KEY = "hg.nav.extraInset"
    const val TINT_KEY = "hg.player.navTint.v1"
    const val TINT_CUSTOM_KEY = "hg.player.navTintCustom.v1"
    const val TINT_CUSTOM_DEFAULT = "#3A7BFF"
    const val UP_KEY = "hg.twoFinger.up.v1"
    const val DOWN_KEY = "hg.twoFinger.down.v1"
    const val CAMERA_RING_KEY = "hg.cameraRing.v1"
    const val RING_TINT_KEY = "hg.cameraRing.tint.v1"
    const val RING_CUSTOM_KEY = "hg.cameraRing.tintCustom.v1"
    const val RING_FIT_KEY = "hg.cameraRing.fit.v1."
    const val GUIDE_KEY = "hg.gestureGuide.v2"

    private val prefs get() = App.prefs()

    private var leftState = mutableStateOf(prefs.getBoolean(LEFT_KEY, false))
    var left: Boolean
        get() = leftState.value
        set(v) { leftState.value = v; prefs.edit().putBoolean(LEFT_KEY, v).apply() }

    private var insetState = mutableFloatStateOf(prefs.getFloat(INSET_KEY, 0f))
    /** 「下胶囊离边」0–60：在自动位置上再往里收多少 */
    var extraInset: Float
        get() = insetState.floatValue
        set(v) { insetState.floatValue = v; prefs.edit().putFloat(INSET_KEY, v).apply() }

    private var tintState = mutableStateOf(NavTint.of(prefs.getString(TINT_KEY, null)))
    var tint: NavTint
        get() = tintState.value
        set(v) { tintState.value = v; prefs.edit().putString(TINT_KEY, v.raw).apply() }

    private var customState = mutableStateOf(prefs.getString(TINT_CUSTOM_KEY, null) ?: TINT_CUSTOM_DEFAULT)
    var custom: String
        get() = customState.value
        set(v) { customState.value = v; prefs.edit().putString(TINT_CUSTOM_KEY, v).apply() }

    private var upState = mutableStateOf(TwoFingerChoice.of(prefs.getString(UP_KEY, null), TwoFingerChoice.More))
    var up: TwoFingerChoice
        get() = upState.value
        set(v) { upState.value = v; prefs.edit().putString(UP_KEY, v.raw).apply() }

    private var downState = mutableStateOf(TwoFingerChoice.of(prefs.getString(DOWN_KEY, null), TwoFingerChoice.Immersive))
    var down: TwoFingerChoice
        get() = downState.value
        set(v) { downState.value = v; prefs.edit().putString(DOWN_KEY, v.raw).apply() }

    private var ringState = mutableStateOf(prefs.getBoolean(CAMERA_RING_KEY, true))
    /** 「灵动岛进度圈」：沉浸时进度绕前摄挖孔画一圈 */
    var cameraRing: Boolean
        get() = ringState.value
        set(v) { ringState.value = v; prefs.edit().putBoolean(CAMERA_RING_KEY, v).apply() }

    private val ringFits = androidx.compose.runtime.mutableStateMapOf<String, RingFit?>()
    /** 手动套的圈，一块屏一份（折叠屏内外屏分开记）；null = 自动识别 */
    fun ringFit(screen: String): RingFit? =
        if (ringFits.containsKey(screen)) ringFits[screen] else RingFit.parse(prefs.getString(RING_FIT_KEY + screen, null))
    fun setRingFit(screen: String, fit: RingFit?) {
        ringFits[screen] = fit
        prefs.edit().run { if (fit == null) remove(RING_FIT_KEY + screen) else putString(RING_FIT_KEY + screen, fit.raw()) }.apply()
    }

    private var ringTintState = mutableStateOf(RingTint.of(prefs.getString(RING_TINT_KEY, null)))
    /** 进度圈颜色，默认彩虹（同抖Duo） */
    var ringTint: NavTint
        get() = ringTintState.value
        set(v) { ringTintState.value = v; prefs.edit().putString(RING_TINT_KEY, v.raw).apply() }

    private var ringCustomState = mutableStateOf(prefs.getString(RING_CUSTOM_KEY, null) ?: TINT_CUSTOM_DEFAULT)
    var ringCustom: String
        get() = ringCustomState.value
        set(v) { ringCustomState.value = v; prefs.edit().putString(RING_CUSTOM_KEY, v).apply() }

    var guideShown: Boolean
        get() = prefs.getBoolean(GUIDE_KEY, false)
        set(v) { prefs.edit().putBoolean(GUIDE_KEY, v).apply() }
}

/** 双指上 / 下滑做什么（同 iOS HGTwoFingerChoice：默认上滑更多、下滑沉浸） */
enum class TwoFingerChoice(val raw: String, val title: String) {
    More("more", "打开更多菜单"),
    Immersive("immersive", "进入 / 退出沉浸"),
    Episodes("episodes", "打开选集"),
    None("none", "不响应");

    companion object {
        fun of(raw: String?, fallback: TwoFingerChoice) = entries.firstOrNull { it.raw == raw } ?: fallback
    }
}

/** 菜单胶囊颜色（同 iOS DYNavTint） */
enum class NavTint(val raw: String, val title: String) {
    Black("black", "黑色"), Clear("clear", "透明"), Rainbow("rainbow", "彩虹"), White("white", "白色"), Gray("gray", "灰色"),
    Red("red", "红色"), Orange("orange", "橙色"), Yellow("yellow", "黄色"), Green("green", "绿色"), Mint("mint", "薄荷"),
    Blue("blue", "蓝色"), Indigo("indigo", "靛蓝"), Purple("purple", "紫色"), Pink("pink", "粉色"), Custom("custom", "自定义");

    val tintOpacity: Float get() = when (this) { Black -> 0.45f; White -> 0.7f; else -> 0.6f }

    fun solid(custom: String): Color? = when (this) {
        Black -> GD.navBlack; Clear, Rainbow -> null; White -> GD.navWhite; Gray -> GD.navGray
        Red -> GD.navRed; Orange -> GD.navOrange; Yellow -> GD.navYellow; Green -> GD.navGreen; Mint -> GD.navMint
        Blue -> GD.navBlue; Indigo -> GD.navIndigo; Purple -> GD.navPurple; Pink -> GD.navPink
        Custom -> color(custom) ?: GD.navCustom
    }

    /** 浅色底：图标换深色 */
    fun prefersDarkGlyph(custom: String): Boolean = when (this) {
        White, Yellow -> true
        Custom -> (color(custom) ?: GD.navCustom).let { luma(it) > 0.7f }
        else -> false
    }

    /** 黑底、很暗的自定义色：描一圈细白边，压在黑画面上也看得出轮廓 */
    fun needsOutline(custom: String): Boolean = when (this) {
        Black -> true
        Custom -> (color(custom) ?: GD.navCustom).let { luma(it) < 0.25f }
        else -> false
    }

    companion object {
        val rainbow: List<Color> get() = listOf(GD.navRed, GD.navOrange, GD.navYellow, GD.navGreen, GD.navBlue, GD.navPurple)
        fun of(raw: String?) = entries.firstOrNull { it.raw == raw } ?: Black
        fun luma(c: Color) = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
        fun color(hex: String): Color? {
            val s = hex.trim().removePrefix("#")
            if (s.length != 6) return null
            val v = s.toLongOrNull(16) ?: return null
            return Color(0xFF000000 or v)
        }
    }
}

// MARK: - 尺寸 & 位置（同 iOS HGNavMetrics / HGNavPlacement）

object NavMetrics {
    val width = 50.dp
    val edge = 6.dp
    val itemHeight = 36.dp
    val padding = 4.dp
    val bottom = 34.dp
    fun height(items: Int): Dp = itemHeight * items + padding * 2
}

/** 胶囊中线离贴靠那一侧窗口边多远：这一侧有挖孔 / 三键导航（直板机横屏）就整根挪到安全区里面 */
@Composable
fun navCenterFromEdge(left: Boolean, insideSafe: Boolean = false): Dp {
    val density = LocalDensity.current
    val dir = LocalLayoutDirection.current
    val insets = WindowInsets.safeDrawing
    val column = with(density) {
        (if (left == (dir == LayoutDirection.Ltr)) insets.getLeft(this, dir) else insets.getRight(this, dir)).toDp()
    }
    // 同 iOS：这一侧安全区宽过 20（直板机横屏的挖孔 / 导航键那一侧）才整根挪进去
    val auto = if (insideSafe) NavMetrics.edge + NavMetrics.width / 2 else if (column > 20.dp) column + NavMetrics.edge + NavMetrics.width / 2 else NavMetrics.edge + NavMetrics.width / 2
    return auto + NavPrefs.extraInset.dp
}

/** 内容要给胶囊让出的宽度（胶囊外沿 + 8 缝）；在已经让开安全区的容器里算，安全区那段不重复 */
@Composable
fun navReserve(left: Boolean, insideSafe: Boolean = false): Dp = navCenterFromEdge(left, insideSafe) + NavMetrics.width / 2 + 8.dp

/** 胶囊底到窗口下沿：同 iOS 离底 34；三键导航条更高时站到导航条上面 */
@Composable
fun navBottom(): Dp = maxOf(NavMetrics.bottom, WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + NavMetrics.edge)

/** 放到所有页面同一个固定位置：右下（或左下）贴边 */
@Composable
fun BoxScope.NavPlaced(insideSafe: Boolean = false, content: @Composable () -> Unit) {
    val left = NavPrefs.left
    val side = navCenterFromEdge(left, insideSafe) - NavMetrics.width / 2
    Box(
        Modifier.align(if (left) Alignment.BottomStart else Alignment.BottomEnd)
            .padding(start = if (left) side else 0.dp, end = if (left) 0.dp else side, bottom = navBottom()),
    ) { content() }
}

class NavEntry(val id: String, val title: String, val icon: ImageVector, val selected: Boolean = false, val action: () -> Unit)

// MARK: - 胶囊本体（同 iOS HGNavCapsule：竖玻璃胶囊，按住上下滑出放大镜、松手就点）

@Composable
fun NavCapsule(
    entries: List<NavEntry>,
    onMore: () -> Unit,
    moreSelected: Boolean = false,
    /** 播放页：进度画在胶囊玻璃边上 */
    holder: PlayerHolder? = null,
    seeking: Boolean = false,
    seekMs: Long = 0L,
) {
    val left = NavPrefs.left
    val tint = NavPrefs.tint
    val custom = NavPrefs.custom
    val glyph = if (tint.prefersDarkGlyph(custom)) GD.navBlack else GD.onMedia
    val all = entries + NavEntry("more", "更多", Icons.Filled.MoreHoriz, moreSelected, onMore)
    val density = LocalDensity.current
    var touch by remember { mutableStateOf<Int?>(null) }
    val scale by animateFloatAsState(if (touch == null) 1f else 1.1f, spring(dampingRatio = 0.72f, stiffness = 500f), label = "navScale")
    fun index(y: Float): Int = with(density) { ((y - NavMetrics.padding.toPx()) / NavMetrics.itemHeight.toPx()).toInt().coerceIn(0, all.lastIndex) }

    Box(
        Modifier.graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(if (left) 0f else 1f, 1f) }
            .semantics { contentDescription = "菜单胶囊" },
    ) {
        Column(
            Modifier.width(NavMetrics.width).navGlass(tint, custom).padding(vertical = NavMetrics.padding)
                .pointerInput(all.size) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val start = index(down.position.y)
                        touch = start
                        var last = down.position
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            last = change.position
                            change.consume()
                            if (!change.pressed) break
                            touch = index(change.position.y)
                        }
                        touch = null
                        // 原地点一下 / 滑到别格松手都算点；手指甩出胶囊左右 70 以外算放弃
                        if (abs(last.x - size.width / 2f) < 70.dp.toPx()) all[index(last.y)].action()
                    }
                },
        ) {
            all.forEachIndexed { i, e ->
                Box(Modifier.size(NavMetrics.width, NavMetrics.itemHeight).semantics { contentDescription = e.title }, contentAlignment = Alignment.Center) {
                    Icon(
                        e.icon, contentDescription = null,
                        tint = glyph.copy(alpha = if (touch == i) 0f else if (e.selected) 1f else 0.62f),
                        modifier = Modifier.size(if (e.selected) 23.dp else 21.dp),
                    )
                }
            }
        }
        if (holder != null) NavProgressRing(holder, seeking, seekMs, Modifier.matchParentSize())
        // 放大镜：指下那格的图标放大在玻璃圆里，旁边一块文字
        val t = touch
        if (t != null) {
            val e = all[t]
            val d = 54.dp
            val y = NavMetrics.padding + NavMetrics.itemHeight * (t + 0.5f) - d / 2
            Row(
                Modifier.align(if (left) Alignment.TopStart else Alignment.TopEnd)
                    .offset(x = if (left) -(d - NavMetrics.width) / 2 + 2.dp else (d - NavMetrics.width) / 2 - 2.dp, y = y)
                    .wrapOutside(left, d),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val title: @Composable () -> Unit = {
                    Text(
                        e.title, color = GD.onMedia, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        modifier = Modifier.clip(CircleShape).background(GD.navBlack.copy(alpha = 0.6f)).padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                val icon: @Composable () -> Unit = {
                    Box(
                        Modifier.size(d).clip(CircleShape).background(GD.glass).border(1.dp, GD.onMedia.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Icon(e.icon, contentDescription = null, tint = GD.onMedia, modifier = Modifier.size(30.dp)) }
                }
                if (left) { icon(); title() } else { title(); icon() }
            }
        }
    }
}

/** 放大镜比胶囊宽：往胶囊外侧（屏幕里面）长，不顶出屏幕 */
private fun Modifier.wrapOutside(left: Boolean, d: Dp): Modifier = this.then(
    Modifier.layout { measurable, constraints ->
        val p = measurable.measure(constraints.copy(minWidth = 0, maxWidth = androidx.compose.ui.unit.Constraints.Infinity))
        layout(d.roundToPx(), p.height) { p.place(if (left) 0 else d.roundToPx() - p.width, 0) }
    },
)

/** 胶囊玻璃底：按设置着色（同 iOS DYNavTintGlass） */
fun Modifier.navGlass(tint: NavTint, custom: String): Modifier {
    val base = this.clip(CircleShape)
    return when (tint) {
        NavTint.Clear -> base.background(GD.glass).border(0.5.dp, GD.glassStroke, CircleShape)
        NavTint.Rainbow -> base.background(GD.glass).background(Brush.verticalGradient(NavTint.rainbow.map { it.copy(alpha = 0.55f) })).border(0.5.dp, GD.glassStroke, CircleShape)
        else -> {
            val c = (tint.solid(custom) ?: GD.navBlack).copy(alpha = tint.tintOpacity)
            val tinted = base.background(GD.glass).background(c)
            if (tint.needsOutline(custom)) tinted.border(0.75.dp, GD.onMedia.copy(alpha = 0.22f), CircleShape) else tinted
        }
    }
}

// MARK: - 胶囊边上的播放进度（同 iOS HGNavProgressRing：很细很淡的角向彩虹，从顶端正中顺时针，缓慢流转）

/** 进度每半秒变一次：只在这块画布里读，只重画这一圈，不连带整根胶囊 */
@Composable
fun NavProgressRing(holder: PlayerHolder, seeking: Boolean, seekMs: Long, modifier: Modifier) {
    val duration = holder.durationMs
    val position = if (seeking) seekMs else holder.positionMs
    val target = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val anim = remember { Animatable(target) }
    LaunchedEffect(target) {
        // 往回（换集、拖回去）不走动画，往前 0.25 秒匀速
        if (target < anim.value) anim.snapTo(target) else anim.animateTo(target, tween(250, easing = LinearEasing))
    }
    val spin by rememberInfiniteTransition(label = "navRing").animateFloat(0f, 360f, infiniteRepeatable(tween(8000, easing = LinearEasing), RepeatMode.Restart), label = "spin")
    val ring = GD.navRing
    Canvas(modifier.semantics { contentDescription = "播放进度 ${(target * 100).toInt()}%" }) {
        val base = 1.2.dp.toPx()
        val line = if (seeking) max(2.5.dp.toPx(), base + 1.dp.toPx()) else base
        val progressWidth = line * 1.5f
        val inset = progressWidth / 2
        val path = capsulePath(Offset(inset, inset), Size(size.width - inset * 2, size.height - inset * 2))
        drawPath(path, GD.onMedia.copy(alpha = 0.07f), style = Stroke(line))
        val f = max(anim.value, 0.004f)
        val part = Path()
        val m = PathMeasure().apply { setPath(path, false) }
        m.getSegment(0f, m.length * f, part, true)
        val brush = Brush.sweepGradient(ring, center)
        drawRingSegment(part, brush, spin, line * 3.5f, if (seeking) 0.35f else 0.12f)
        drawRingSegment(part, brush, spin, progressWidth, if (seeking) 0.9f else 0.42f)
    }
}

private fun DrawScope.drawRingSegment(part: Path, brush: Brush, spin: Float, width: Float, alpha: Float) {
    // 用转动的坐标系画角向渐变，路径事先反转同样角度，画出来路径不动、颜色在流
    val rotated = Path().apply { addPath(part) }
    val matrix = androidx.compose.ui.graphics.Matrix().apply {
        translate(center.x, center.y); rotateZ(-spin); translate(-center.x, -center.y)
    }
    rotated.transform(matrix)
    rotate(spin) { drawPath(rotated, brush, alpha = alpha, style = Stroke(width, cap = StrokeCap.Round)) }
}

/** 胶囊 / 圆形路径：从顶端正中出发顺时针一圈（同 iOS capsulePath） */
fun capsulePath(origin: Offset, s: Size): Path {
    val p = Path()
    val l = origin.x; val t = origin.y; val r = l + s.width; val b = t + s.height
    val radius = min(s.width, s.height) / 2
    val midX = (l + r) / 2
    p.moveTo(midX, t)
    if (s.width > s.height) {
        p.lineTo(r - radius, t)
        p.arcTo(androidx.compose.ui.geometry.Rect(r - 2 * radius, t, r, b), -90f, 180f, false)
        p.lineTo(l + radius, b)
        p.arcTo(androidx.compose.ui.geometry.Rect(l, t, l + 2 * radius, b), 90f, 180f, false)
        p.close()
        return p
    }
    p.arcTo(androidx.compose.ui.geometry.Rect(l, t, r, t + 2 * radius), -90f, 90f, false)
    p.lineTo(r, b - radius)
    p.arcTo(androidx.compose.ui.geometry.Rect(l, b - 2 * radius, r, b), 0f, 180f, false)
    p.lineTo(l, t + radius)
    p.arcTo(androidx.compose.ui.geometry.Rect(l, t, r, t + 2 * radius), 180f, 90f, false)
    return p
}

// MARK: - 沉浸时绕摄像头挖孔一圈的进度（同 iOS HGCameraRing）

/** 用户手动套过就按手动的画；否则只画正圆，认不准（长条、药丸、刘海、没有挖孔）就不画。线宽 2.5、离孔 3、顶端正中顺时针，颜色在设置里选。 */
@Composable
fun CameraRing(holder: PlayerHolder, modifier: Modifier = Modifier) {
    val view = LocalView.current
    val density = LocalDensity.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    // 转屏 / 折叠切屏后重取（挖孔会从顶边换到侧边）
    val auto: RectF? = remember(view.rootWindowInsets, config.orientation, config.screenWidthDp, config.screenHeightDp) {
        CameraCutout.find(view, density.density)
    }
    val screen = RingScreen.of(view)
    val fit = if (RingScreen.split(view)) null else NavPrefs.ringFit(screen.key)
    val cut = fit?.let { screen.toWindow(it) } ?: auto ?: return
    val duration = holder.durationMs
    val target = if (duration > 0) (holder.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val anim = remember { Animatable(target) }
    LaunchedEffect(target) { if (target < anim.value) anim.snapTo(target) else anim.animateTo(target, tween(250, easing = LinearEasing)) }
    val tint = NavPrefs.ringTint
    val custom = NavPrefs.ringCustom
    val spin = ringSpin(tint)
    Canvas(modifier.fillMaxSize().onGloballyPositioned { origin = it.boundsInWindow().topLeft }.semantics { contentDescription = "挖孔进度圈" }) {
        drawCameraRing(RectF(cut).apply { offset(-origin.x, -origin.y) }, max(anim.value, 0.004f), tint, custom, spin?.value ?: 0f)
    }
}

/**
 * 找前摄那个圆。只信系统给的真实轮廓 cutoutPath（Android 12+）：
 * 1. 轮廓本身是正圆：就是它；
 * 2. 轮廓是从屏幕边缘包到摄像头的长条：里侧那头确实是半圆，才取那个圆；
 * 3. 其它都返回 null，不画。boundingRects 只是从屏幕边缘包过来的外框，看不出圆在哪，不拿来猜。
 */
object CameraCutout {
    private var logged = ""

    fun find(view: android.view.View, dp: Float): RectF? {
        // 挖孔接口 Android 9 才有，更低版本直接当没有挖孔
        val c = if (android.os.Build.VERSION.SDK_INT >= 28) view.rootWindowInsets?.displayCutout else null
        val path = if (c != null && android.os.Build.VERSION.SDK_INT >= 31) c.cutoutPath else null
        val w = view.rootView.width.toFloat(); val h = view.rootView.height.toFloat()
        val shapes = ArrayList<String>()
        val hit = path?.let { inPath(it, w, h, dp, shapes) }
        // 真机各家报法不一样，记下来，用户反馈的日志里能看到
        val s = "挖孔 窗口${w.toInt()}x${h.toInt()} 密度$dp 轮廓$shapes 外框${if (android.os.Build.VERSION.SDK_INT >= 28) c?.boundingRects?.map { it.toShortString() } else null} → ${hit?.toShortString() ?: "不画"}"
        if (s != logged) { logged = s; android.util.Log.i("GuoDuo", s) }
        return hit
    }

    /** 逐段轮廓找圆，第一个认得准的就是；shapes 收每段的外框，写日志用 */
    fun inPath(path: android.graphics.Path, w: Float, h: Float, dp: Float, shapes: MutableList<String>): RectF? {
        var hit: RectF? = null
        val m = android.graphics.PathMeasure(path, false)
        do {
            val len = m.length
            if (len <= 0f) continue
            val p = FloatArray(2)
            val pts = (0 until SAMPLES).map { m.getPosTan(len * it / SAMPLES, p, null); Offset(p[0], p[1]) }
            val b = RectF(pts.minOf { it.x }, pts.minOf { it.y }, pts.maxOf { it.x }, pts.maxOf { it.y })
            shapes += b.toShortString()
            if (hit == null) hit = circle(pts, b, w, h, dp)
        } while (m.nextContour())
        return hit
    }

    private const val SAMPLES = 180

    /** 轮廓上的点是不是真落在一个圆上；是就返回这个圆的外框 */
    private fun circle(pts: List<Offset>, b: RectF, w: Float, h: Float, dp: Float): RectF? {
        val d = min(b.width(), b.height()); val long = max(b.width(), b.height()); val r = d / 2
        if (d / dp !in 6f..60f) return null
        fun fits(cx: Float, cy: Float, part: List<Offset>): RectF? {
            if (part.size < 12 || part.any { abs(kotlin.math.hypot(it.x - cx, it.y - cy) - r) > max(r * 0.08f, 1.5f) }) return null
            return RectF(cx - r, cy - r, cx + r, cy + r)
        }
        if (long <= d * 1.08f) return fits(b.centerX(), b.centerY(), pts)
        if (long > d * 4) return null
        return if (b.height() > b.width()) when {
            b.top <= dp -> (b.bottom - r).let { cy -> fits(b.centerX(), cy, pts.filter { it.y >= cy }) }
            b.bottom >= h - dp -> (b.top + r).let { cy -> fits(b.centerX(), cy, pts.filter { it.y <= cy }) }
            else -> null
        } else when {
            b.left <= dp -> (b.right - r).let { cx -> fits(cx, b.centerY(), pts.filter { it.x >= cx }) }
            b.right >= w - dp -> (b.left + r).let { cx -> fits(cx, b.centerY(), pts.filter { it.x <= cx }) }
            else -> null
        }
    }
}

// MARK: - 「更多」玻璃对话框（同 iOS HGNavCapsule.panel：三列图标格，尖角指向「更多」那格）

class NavMoreItem(val id: String, val title: String, val icon: ImageVector, val on: Boolean? = null, val closes: Boolean = true, val action: () -> Unit)

/** 漫画对话框：圆角矩形 + 贴胶囊那一侧一个弯尖角（同 iOS DYSpeechBubble） */
class SpeechBubble(private val radius: Float, private val tail: Float, private val tailBottom: Float, private val tailOnStart: Boolean) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: androidx.compose.ui.unit.Density): androidx.compose.ui.graphics.Outline {
        val r0 = radius * density.density; val tl = tail * density.density; val tb = tailBottom * density.density
        val bw = size.width - tl
        val r = minOf(r0, size.height / 2, bw / 2)
        val half = 10 * density.density
        val cy = (size.height - tb).coerceIn(r + half, size.height - r - half)
        val p = Path()
        // 先按尖角在右画，再按需要镜像
        p.moveTo(r, 0f)
        p.lineTo(bw - r, 0f)
        p.arcTo(androidx.compose.ui.geometry.Rect(bw - 2 * r, 0f, bw, 2 * r), -90f, 90f, false)
        p.lineTo(bw, cy - half)
        p.quadraticTo(bw + tl * 0.45f, cy - 2 * density.density, size.width, cy + 3 * density.density)
        p.quadraticTo(bw + tl * 0.35f, cy + half - density.density, bw, cy + half)
        p.lineTo(bw, size.height - r)
        p.arcTo(androidx.compose.ui.geometry.Rect(bw - 2 * r, size.height - 2 * r, bw, size.height), 0f, 90f, false)
        p.lineTo(r, size.height)
        p.arcTo(androidx.compose.ui.geometry.Rect(0f, size.height - 2 * r, 2 * r, size.height), 90f, 90f, false)
        p.lineTo(0f, r)
        p.arcTo(androidx.compose.ui.geometry.Rect(0f, 0f, 2 * r, 2 * r), 180f, 90f, false)
        p.close()
        if (tailOnStart) {
            val m = androidx.compose.ui.graphics.Matrix(); m.scale(-1f, 1f); m.translate(-size.width, 0f)
            p.transform(m)
        }
        return androidx.compose.ui.graphics.Outline.Generic(p)
    }
}

object NavMore {
    val tile = 70.dp
    const val TAIL = 12f
    const val TAIL_BOTTOM = 34f
}

/**
 * 播放页「更多」：从胶囊旁边弹出的玻璃对话框（不是底部抽屉），同 iOS。
 * 点菜单以外任何地方都收起（整屏透明垫子接点击）。
 */
@Composable
fun BoxScope.NavMorePanel(
    open: Boolean, title: String, items: List<NavMoreItem>,
    subTitle: String? = null, onBack: () -> Unit = {}, sub: @Composable () -> Unit = {}, onClose: () -> Unit,
) {
    val left = NavPrefs.left
    // 透明垫子：点菜单外面任何地方 = 收起（只吃这一下，不传给视频）
    if (open) Box(
        Modifier.matchParentSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose)
            .semantics { contentDescription = "收起更多" },
    )
    val side = navCenterFromEdge(left) + NavMetrics.width / 2 + 4.dp
    val bottom = navBottom() + NavMetrics.padding + NavMetrics.itemHeight / 2 - NavMore.TAIL_BOTTOM.dp
    androidx.compose.animation.AnimatedVisibility(
        open,
        // 顶上让开状态栏：矮屏（横屏）放不下时里面滚
        Modifier.align(if (left) Alignment.BottomStart else Alignment.BottomEnd)
            .statusBarsPadding()
            .padding(start = if (left) side else 0.dp, end = if (left) 0.dp else side, top = 8.dp, bottom = bottom.coerceAtLeast(0.dp)),
        enter = androidx.compose.animation.scaleIn(spring(dampingRatio = 0.55f, stiffness = 420f), 0.1f, TransformOrigin(if (left) 0f else 1f, 1f)) + fadeIn(),
        exit = androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(160), 0.3f, TransformOrigin(if (left) 0f else 1f, 1f)) + fadeOut(),
    ) {
        val shape = SpeechBubble(26f, NavMore.TAIL, NavMore.TAIL_BOTTOM, tailOnStart = left)
        Column(
            Modifier.width(NavMore.tile * 3 + 6.dp * 2 + 28.dp + NavMore.TAIL.dp)
                .clip(shape).background(androidx.compose.ui.graphics.Color(0xFF17171A)).border(0.5.dp, GD.glassStroke, shape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }   // 面板里空白处不收
                .padding(14.dp)
                .padding(start = if (left) NavMore.TAIL.dp else 0.dp, end = if (left) 0.dp else NavMore.TAIL.dp)
                .semantics { contentDescription = "更多菜单" },
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (subTitle != null) Box(
                    Modifier.size(30.dp).clip(CircleShape).clickable(onClick = onBack).semantics { contentDescription = "返回更多" }, contentAlignment = Alignment.Center,
                ) { Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = GD.onMedia, modifier = Modifier.size(18.dp)) }
                Text(subTitle ?: title, color = GD.onMedia, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 6.dp))
                Box(Modifier.size(30.dp).clip(CircleShape).clickable(onClick = onClose).semantics { contentDescription = "收起" }, contentAlignment = Alignment.Center) {
                    Icon(androidx.compose.material.icons.Icons.Filled.Close, contentDescription = null, tint = GD.onMedia.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
                }
            }
            // 二级页和格子各用各的滚动位置
            androidx.compose.runtime.key(subTitle) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (subTitle != null) sub()
                    else items.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { item -> MoreTile(item, onClose) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MoreTile(item: NavMoreItem, onClose: () -> Unit) {
    val on = item.on == true
    Column(
        Modifier.width(NavMore.tile).height(74.dp).clip(RoundedCornerShape(14.dp))
            .clickable { if (item.closes) onClose(); item.action() }
            .semantics { contentDescription = item.title },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(46.dp).clip(CircleShape).background(if (on) GD.accent.copy(alpha = 0.22f) else GD.onMedia.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
            Icon(item.icon, contentDescription = null, tint = if (on) GD.accent else GD.onMedia, modifier = Modifier.size(22.dp))
        }
        Text(item.title, color = GD.onMedia.copy(alpha = if (on) 1f else 0.85f), fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

// MARK: - 手势说明（同 iOS HGGestureGuide）

class GuideItem(val id: String, val icon: ImageVector, val title: String, val detail: String)

object GestureGuide {
    fun items(up: TwoFingerChoice, down: TwoFingerChoice): List<GuideItem> = buildList {
        add(GuideItem("swipe", Icons.Filled.SwapVert, "上下滑", "切换上一集 / 下一集"))
        add(GuideItem("seek", Icons.Filled.SwapHoriz, "左右滑", "快退 / 快进"))
        add(GuideItem("tap", Icons.Filled.TouchApp, "单击 · 双击 · 长按", if (TapGuard.on) "出暂停键 · 点赞 · 按住 2 倍速" else "暂停继续 · 点赞 · 按住 2 倍速"))
        if (up != TwoFingerChoice.None) add(GuideItem("up", Icons.Filled.ArrowUpward, "双指上滑", up.title))
        if (down != TwoFingerChoice.None) add(GuideItem("down", Icons.Filled.ArrowDownward, "双指下滑", down.title))
        add(GuideItem("side", Icons.Filled.Gesture, "双指左滑 / 右滑", "剧集详情 / 返回"))
        add(GuideItem("pinch", Icons.Filled.OpenInFull, "双指捏合", "两指张开铺满全屏，捏拢恢复完整画面"))
    }
}

/** 手势说明卡：点「知道了」或点空白处关掉；横屏矮屏两列 */
@Composable
fun GestureGuideCard(onDone: () -> Unit) {
    val items = GestureGuide.items(NavPrefs.up, NavPrefs.down)
    BoxWithConstraints(
        Modifier.fillMaxSize().background(GD.guideScrim)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDone)
            .semantics { contentDescription = "手势说明" },
        contentAlignment = Alignment.Center,
    ) {
        val twoCol = maxHeight < 560.dp && maxWidth > 600.dp
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = if (twoCol) 640.dp else 360.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp)).background(GD.guideCard)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
                    .padding(if (twoCol) 18.dp else 22.dp),
                verticalArrangement = Arrangement.spacedBy(if (twoCol) 12.dp else 14.dp),
            ) {
                Text("手势说明", color = GD.onMedia, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                items.chunked(if (twoCol) 2 else 1).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        row.forEach { GuideRow(it, Modifier.weight(1f)) }
                        if (row.size == 1 && twoCol) Spacer(Modifier.weight(1f))
                    }
                }
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(GD.onMedia.copy(alpha = 0.92f))
                        .clickable(onClick = onDone).semantics { contentDescription = "知道了" },
                    contentAlignment = Alignment.Center,
                ) { Text("知道了", color = GD.navBlack, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
private fun GuideRow(item: GuideItem, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(GD.guideIcon), contentAlignment = Alignment.Center) {
            Icon(item.icon, contentDescription = null, tint = GD.onMedia, modifier = Modifier.size(18.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.title, color = GD.onMedia, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(item.detail, color = GD.onMedia.copy(alpha = 0.75f), fontSize = 13.sp, lineHeight = 17.sp)
        }
    }
}

/** 挂在播放页上：第一次进来 1.2 秒后弹一次 */
@Composable
fun GestureGuideHost(eligible: Boolean) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(eligible) {
        if (!eligible || NavPrefs.guideShown) return@LaunchedEffect
        kotlinx.coroutines.delay(1200)
        visible = true
    }
    AnimatedVisibility(visible && eligible, enter = fadeIn(tween(250)), exit = fadeOut(tween(200))) {
        GestureGuideCard { NavPrefs.guideShown = true; visible = false }
    }
}
