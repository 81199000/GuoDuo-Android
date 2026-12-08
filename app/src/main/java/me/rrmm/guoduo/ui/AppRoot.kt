package me.rrmm.guoduo.ui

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
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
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
    // 横屏时让开侧面的挖孔和三键导航；竖屏这两项都是 0
    BoxWithConstraints(
        Modifier.fillMaxSize().background(if (onMedia) Color.Black else GD.bg)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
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
                    }
                }
            }
        }
    }
}

/** 窄屏（直板机 / 折叠屏外屏）底部标签栏；宽屏（折叠屏展开 / 平板）左侧竖栏。 */
@Composable
private fun Tabs(tab: Tab, onTab: (Tab) -> Unit, content: @Composable (Tab) -> Unit) {
    val posture = LocalPosture.current
    // 推荐页同 iOS：整屏画面，不留标签栏，右侧栏上的返回键回首页
    if (tab == Tab.Feed) { Box(Modifier.fillMaxSize()) { content(tab) }; return }
    if (posture.wide) {
        Row(Modifier.fillMaxSize()) {
            NavigationRail(containerColor = GD.bg) {
                Tab.entries.forEach { t ->
                    NavigationRailItem(
                        selected = t == tab,
                        onClick = { onTab(t) },
                        icon = { Icon(t.icon, contentDescription = t.label) },
                        label = { Text(t.label) },
                        colors = NavigationRailItemDefaults.colors(
                            selectedIconColor = GD.text, selectedTextColor = GD.text,
                            unselectedIconColor = GD.text3, unselectedTextColor = GD.text3,
                            indicatorColor = GD.surfaceHigh,
                        ),
                    )
                }
            }
            Box(Modifier.weight(1f)) { content(tab) }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            // 底部安全区由标签栏占了，内容里不用再让
            Box(Modifier.weight(1f).consumeWindowInsets(WindowInsets.navigationBars)) { content(tab) }
            NavigationBar(containerColor = GD.bg, tonalElevation = androidx.compose.ui.unit.Dp.Hairline) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = t == tab,
                        onClick = { onTab(t) },
                        icon = { Icon(t.icon, contentDescription = t.label) },
                        label = { Text(t.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = GD.text, selectedTextColor = GD.text,
                            unselectedIconColor = GD.text3, unselectedTextColor = GD.text3,
                            indicatorColor = Color.Transparent,
                        ),
                    )
                }
            }
        }
    }
}
