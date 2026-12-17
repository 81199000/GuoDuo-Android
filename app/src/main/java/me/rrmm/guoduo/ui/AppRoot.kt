package me.rrmm.guoduo.ui

import me.rrmm.guoduo.update.UpdateHost
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import me.rrmm.guoduo.data.SeriesRef

sealed interface Route {
    data class Detail(val ref: SeriesRef) : Route
    data class Player(val ref: SeriesRef, val index: Int, val positionMs: Long) : Route
    data object Settings : Route
    data object Login : Route
    data object Feedback : Route
    data object MyFeedback : Route
    data class FeedbackDetail(val id: String) : Route
    /** 「查看全部」/ 题材列表：zone 里的 board 榜；group 非空 = 再按 {group: option} 筛；fixed = 不能换榜（即将上线） */
    data class Board(val title: String, val zone: String, val board: String, val group: String = "", val option: String = "", val fixed: Boolean = false) : Route
}

enum class Tab(val label: String, val icon: ImageVector) {
    Home("首页", Icons.Filled.Home),
    Feed("推荐", Icons.Filled.SmartDisplay),
    Search("搜索", Icons.Filled.Search),
    Mine("我的", Icons.Filled.Person),
}

class Nav(private val stack: SnapshotStateList<Route>) {
    fun open(ref: SeriesRef) { if (ref.id.isNotEmpty()) stack.add(Route.Detail(ref)) }
    fun play(ref: SeriesRef, index: Int, positionMs: Long = 0) {
        if (ref.id.isEmpty()) return
        // 播放页 → 详情 → 又点了一集：换掉原来那个播放页，返回时不用退两层
        val below = stack.getOrNull(stack.lastIndex - 1)
        if (stack.lastOrNull() is Route.Detail && below is Route.Player && below.ref.id == ref.id) {
            stack.removeAt(stack.lastIndex); stack.removeAt(stack.lastIndex)
        }
        stack.add(Route.Player(ref, index, positionMs))
    }
    fun board(route: Route.Board) { stack.add(route) }
    fun settings() { if (stack.lastOrNull() != Route.Settings) stack.add(Route.Settings) }
    fun login() { if (stack.lastOrNull() != Route.Login) stack.add(Route.Login) }
    fun feedback() { if (stack.lastOrNull() != Route.Feedback) stack.add(Route.Feedback) }
    fun myFeedback() { if (stack.lastOrNull() != Route.MyFeedback) stack.add(Route.MyFeedback) }
    fun feedbackDetail(id: String) { stack.add(Route.FeedbackDetail(id)) }
    fun back() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    /** 从播放页看这部剧的详情：本来就是从详情进来的就退回去，不再叠一层 */
    fun detailFromPlayer(ref: SeriesRef) {
        val below = stack.getOrNull(stack.lastIndex - 1)
        if (below is Route.Detail && below.ref.id == ref.id) back() else open(ref)
    }
}

val LocalNav = staticCompositionLocalOf<Nav> { error("Nav 未提供") }

@Composable
fun AppRoot(activity: Activity) {
    val info = rememberLayoutInfo(activity)
    val density = LocalDensity.current
    val stack = remember { mutableStateListOf<Route>() }
    val nav = remember { Nav(stack) }
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    // 播放页是黑底：横屏让开挖孔的那一条也得是黑的，不然左边露一条灰
    val onMedia = stack.lastOrNull() is Route.Player || (stack.isEmpty() && tab == Tab.Feed)
    // 横屏时让开侧面的挖孔和三键导航；竖屏这两项都是 0（播放页例外，见下）
    BoxWithConstraints(
        Modifier.fillMaxSize().background(if (onMedia) Color.Black else GD.bg)
            // 播放页画面要铺到挖孔底下（横屏挖孔那一侧留黑边，开了铺满也像没铺满）：只让菜单自己避开挖孔
            .then(if (onMedia) Modifier else Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))),
    ) {
        val posture = computePosture(maxWidth, maxHeight, info, density)
        val holder = rememberSaveableStateHolder()

        BackHandler(stack.isNotEmpty()) { nav.back() }
        BackHandler(stack.isEmpty() && tab != Tab.Home) { tab = Tab.Home }

        CompositionLocalProvider(LocalPosture provides posture, LocalNav provides nav) {
            val top = stack.lastOrNull()
            if (top == null) {
                Tabs(tab, { tab = it }) { current ->
                    holder.SaveableStateProvider("tab:${current.name}") {
                        when (current) {
                            Tab.Home -> HomeScreen()
                            Tab.Feed -> FeedScreen(onBack = { tab = Tab.Home })
                            Tab.Search -> SearchScreen()
                            Tab.Mine -> MineScreen()
                        }
                    }
                }
            } else {
                holder.SaveableStateProvider("route:${stack.size}:$top") {
                    when (top) {
                        is Route.Detail -> DetailScreen(top.ref)
                        is Route.Player -> SeriesPlayerScreen(top)
                        is Route.Board -> BoardScreen(top)
                        Route.Settings -> SettingsScreen()
                        Route.Login -> LoginScreen()
                        Route.Feedback -> FeedbackScreen()
                        Route.MyFeedback -> MyFeedbackScreen()
                        is Route.FeedbackDetail -> FeedbackDetailScreen(top.id)
                    }
                }
            }
            UpdateHost(activity, quiet = onMedia)
        }
    }
}

/** 主菜单胶囊的尺寸：跟播放页右侧栏同宽、同样离右边，进出推荐页时两根栏在同一条竖线上。 */
object TabRail {
    val width = Rail.width
    val side = Rail.side
    /** 胶囊底到屏幕下沿（系统导航条之上） */
    val bottom = 24.dp
    val item = 52.dp
    /** 各页右边要让出的宽度：离边 + 栏宽 + 8 的间隙 */
    val reserve = side + width + 8.dp
    /** 窄屏底部横胶囊：每格宽、离下沿、各页底下要让出的高度（胶囊高 + 上下间隙） */
    val barItem = 64.dp
    val barGap = 10.dp
    val bottomBar = width + barGap + 12.dp
}

/** 标签页要让开的地方：右边是主菜单胶囊，下边是系统导航条。不在标签页里（详情 / 设置…）时都是 0。 */
data class TabInsets(val end: Dp = 0.dp, val bottom: Dp = 0.dp)

val LocalTabInsets = compositionLocalOf { TabInsets() }

/**
 * 主菜单。宽屏（折叠屏展开、平板、横过来的直板机）同 iOS 在 Duo 上的系统标签栏：右下角一根竖着的玻璃胶囊，
 * 内容给它让出右边一条，横滑的海报照样从它底下穿过去。
 * 窄屏（直板机竖屏、折叠屏外屏）同 iPhone 的系统标签栏：底部居中一条横着的玻璃胶囊，
 * 竖胶囊在 400dp 宽的屏上要吃掉右边 70dp，用户看着像「右边显示不全」。
 */
@Composable
private fun Tabs(tab: Tab, onTab: (Tab) -> Unit, content: @Composable (Tab) -> Unit) {
    // 推荐页同 iOS：整屏画面，不留主菜单，右侧栏上的返回键回首页
    if (tab == Tab.Feed) { Box(Modifier.fillMaxSize()) { content(tab) }; return }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val side = LocalPosture.current.wide
    Box(Modifier.fillMaxSize()) {
        val insets = if (side) TabInsets(end = TabRail.reserve, bottom = navBottom)
        else TabInsets(end = 0.dp, bottom = navBottom + TabRail.bottomBar)
        CompositionLocalProvider(LocalTabInsets provides insets) { content(tab) }
        val bar = Modifier.clip(CircleShape).background(GD.tabGlass).border(0.5.dp, GD.glassStroke, CircleShape).selectableGroup()
        val item: @Composable (Tab, Modifier) -> Unit = { t, m ->
            val on = t == tab
            Box(
                m.clip(RoundedCornerShape(21.dp))
                    .background(if (on) GD.tabSelected else Color.Transparent)
                    .selectable(selected = on, role = Role.Tab, onClick = { onTab(t) }),
                contentAlignment = Alignment.Center,
            ) { Icon(t.icon, contentDescription = t.label, tint = if (on) GD.text else GD.text.copy(alpha = 0.8f), modifier = Modifier.size(25.dp)) }
        }
        if (side) Column(
            Modifier.align(Alignment.BottomEnd).padding(end = TabRail.side, bottom = TabRail.bottom + navBottom)
                .width(TabRail.width).then(bar).padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) { Tab.entries.forEach { t -> item(t, Modifier.size(TabRail.width, TabRail.item).padding(horizontal = 4.dp)) } }
        else Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = TabRail.barGap + navBottom)
                .then(bar).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { Tab.entries.forEach { t -> item(t, Modifier.size(TabRail.barItem, TabRail.width).padding(vertical = 4.dp)) } }
    }
}
