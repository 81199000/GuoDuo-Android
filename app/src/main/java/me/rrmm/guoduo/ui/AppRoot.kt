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
import androidx.compose.runtime.LaunchedEffect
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
    data class SettingsPage(val group: SettingsGroup) : Route
    data object RingAdjust : Route
    data object Login : Route
    data object Feedback : Route
    data object MyFeedback : Route
    data class FeedbackDetail(val id: String) : Route
    /** 整部剧的剧评（同 iOS HGReviewsScreen） */
    data class Reviews(val id: String, val title: String) : Route
    /** 作者（出品方）主页 */
    data class Author(val ref: me.rrmm.guoduo.data.AuthorRef) : Route
    data object Offline : Route
    data object Remote : Route
    data object Storage : Route
    data object Notices : Route
    data object About : Route
    data object TvInstall : Route
    data object TvDesktop : Route
    /** [host]：从哪台电视的页面来的 */
    data class TvWallpaper(val host: String? = null) : Route
    data object TvPlaza : Route
    data class TvPlazaItem(val item: me.rrmm.guoduo.data.PlazaItem) : Route
    data object TvPlazaUpload : Route
    data object TvPlazaShare : Route
    data object TvPlazaMine : Route
    /** 我的片源：自己添加的直播源、NAS 影库 */
    data object Sources : Route
    data object AddLive : Route
    data class Channels(val source: me.rrmm.guoduo.data.LiveSource) : Route
    data object NasLogin : Route
    data object Nas : Route
    data class NasGrid(val library: String?, val title: String) : Route
    data class NasEpisodes(val series: me.rrmm.guoduo.data.NasItem) : Route
    data class Watch(val target: SourceTarget) : Route
    data class VodBrowser(val site: me.rrmm.guoduo.data.VodSite) : Route
    data class VodDetail(val item: me.rrmm.guoduo.data.VodItem) : Route
    data class External(val play: me.rrmm.guoduo.player.ExternalPlayback) : Route
    /** 红果首页进的排行榜；upcoming = 只看预约榜 */
    data class Rank(val zone: String = "all", val upcoming: Boolean = false) : Route
    /** 红果首页进的筛选；fresh = 「新剧」，落在新剧榜 */
    data class Find(val fresh: Boolean = false) : Route
    /** 「查看全部」/ 题材列表：zone 里的 board 榜；group 非空 = 再按 {group: option} 筛；fixed = 不能换榜（即将上线） */
    data class Board(val title: String, val zone: String, val board: String, val group: String = "", val option: String = "", val fixed: Boolean = false) : Route
}

enum class Tab(val label: String, val icon: ImageVector) {
    Home("首页", Icons.Filled.Home),
    Feed("推荐", Icons.Filled.SmartDisplay),
    Search("搜索", Icons.Filled.Search),
    Mine("我的", Icons.Filled.Person),
}

class Nav(private val stack: SnapshotStateList<Route>, private val homeTab: () -> Boolean = { false }) {
    /** 现在露在最上面的是首页标签 */
    val atHome: Boolean get() = stack.isEmpty() && homeTab()

    fun open(ref: SeriesRef) { if (ref.id.isNotEmpty()) stack.add(Route.Detail(ref)) }
    fun play(ref: SeriesRef, index: Int, positionMs: Long = 0) {
        if (ref.id.isEmpty()) return
        // 播放页 → 详情 → 又点了一集（在详情里换了季也算）：换掉原来那个播放页，返回时不用退两层
        val below = stack.getOrNull(stack.lastIndex - 1)
        if (stack.lastOrNull() is Route.Detail && below is Route.Player) {
            stack.removeAt(stack.lastIndex); stack.removeAt(stack.lastIndex)
        }
        stack.add(Route.Player(ref, index, positionMs))
    }
    fun rank(route: Route.Rank) { stack.add(route) }
    fun find(route: Route.Find) { stack.add(route) }
    fun board(route: Route.Board) { stack.add(route) }
    fun settings() { if (stack.lastOrNull() != Route.Settings) stack.add(Route.Settings) }
    fun settings(group: SettingsGroup) = once(Route.SettingsPage(group))
    fun ringAdjust() { if (stack.lastOrNull() != Route.RingAdjust) stack.add(Route.RingAdjust) }
    fun login() { if (stack.lastOrNull() != Route.Login) stack.add(Route.Login) }
    fun feedback() { if (stack.lastOrNull() != Route.Feedback) stack.add(Route.Feedback) }
    fun myFeedback() { if (stack.lastOrNull() != Route.MyFeedback) stack.add(Route.MyFeedback) }
    fun feedbackDetail(id: String) { stack.add(Route.FeedbackDetail(id)) }
    fun reviews(id: String, title: String) { stack.add(Route.Reviews(id, title)) }
    /** 本来就是从这位作者的主页点进详情的，直接退回去，不重复叠一层 */
    fun author(ref: me.rrmm.guoduo.data.AuthorRef) {
        val below = stack.getOrNull(stack.lastIndex - 1)
        if (below is Route.Author && below.ref.id == ref.id) back() else once(Route.Author(ref))
    }
    fun offline() { if (stack.lastOrNull() != Route.Offline) stack.add(Route.Offline) }
    fun remote() { if (stack.lastOrNull() != Route.Remote) stack.add(Route.Remote) }
    fun storage() { if (stack.lastOrNull() != Route.Storage) stack.add(Route.Storage) }
    fun notices() { if (stack.lastOrNull() != Route.Notices) stack.add(Route.Notices) }
    fun about() { if (stack.lastOrNull() != Route.About) stack.add(Route.About) }
    fun tvInstall() { if (stack.lastOrNull() != Route.TvInstall) stack.add(Route.TvInstall) }
    private fun once(r: Route) { if (stack.lastOrNull() != r) stack.add(r) }
    fun tvDesktop() = once(Route.TvDesktop)
    fun tvWallpaper(host: String? = null) = once(Route.TvWallpaper(host))
    fun tvPlaza() = once(Route.TvPlaza)
    fun plazaItem(i: me.rrmm.guoduo.data.PlazaItem) = once(Route.TvPlazaItem(i))
    fun plazaUpload() = once(Route.TvPlazaUpload)
    fun plazaShare() = once(Route.TvPlazaShare)
    fun plazaMine() = once(Route.TvPlazaMine)
    fun sources() = once(Route.Sources)
    fun addLive() = once(Route.AddLive)
    fun channels(s: me.rrmm.guoduo.data.LiveSource) = once(Route.Channels(s))
    fun nasLogin() = once(Route.NasLogin)
    fun nas() = once(Route.Nas)
    fun nasGrid(library: String?, title: String) = once(Route.NasGrid(library, title))
    fun nasEpisodes(i: me.rrmm.guoduo.data.NasItem) = once(Route.NasEpisodes(i))
    fun watch(t: SourceTarget) = once(Route.Watch(t))
    fun vodBrowser(s: me.rrmm.guoduo.data.VodSite) = once(Route.VodBrowser(s))
    fun vodDetail(v: me.rrmm.guoduo.data.VodItem) = once(Route.VodDetail(v))
    fun external(p: me.rrmm.guoduo.player.ExternalPlayback) = once(Route.External(p))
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
    val stack = remember { mutableStateListOf<Route>() }
    val tab = rememberSaveable { mutableStateOf(Tab.Home) }
    // 画面类界面（播放页、专辑架）不跟白天走，连同里面弹出的面板一直是夜晚色，同 iOS
    val top = stack.lastOrNull()
    val media = top is Route.Player || top is Route.External || top is Route.Watch || (top == null && (tab.value == Tab.Feed || (tab.value == Tab.Home && HomeStyle.showsShelf)))
    val dark = media || Appearance.dark()
    LaunchedEffect(dark) {
        androidx.core.view.WindowCompat.getInsetsController(activity.window, activity.window.decorView).run {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    // 普通投屏时电视从手机上拉片：不管停在哪一页都别熄屏
    val casting = me.rrmm.guoduo.data.CastSession.target != null
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(casting) { view.keepScreenOn = casting; onDispose { view.keepScreenOn = false } }
    Themed(dark) { Root(activity, stack, tab) }
}

@Composable
private fun Root(activity: Activity, stack: SnapshotStateList<Route>, tabState: androidx.compose.runtime.MutableState<Tab>) {
    val info = rememberLayoutInfo(activity)
    val density = LocalDensity.current
    var tab by tabState
    val nav = remember { Nav(stack) { tab == Tab.Home } }
    LaunchedEffect(Unit) { me.rrmm.guoduo.data.Offline.load() }
    // 播放页是黑底：横屏让开挖孔的那一条也得是黑的，不然左边露一条灰
    // 套摄像头那页也要铺到挖孔底下
    val onMedia = stack.lastOrNull() is Route.Player || stack.lastOrNull() is Route.External || stack.lastOrNull() is Route.Watch || stack.lastOrNull() == Route.RingAdjust || (stack.isEmpty() && tab == Tab.Feed)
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

        val navTabs = remember(tab, stack.isEmpty()) { NavTabs(if (stack.isEmpty()) tab else null) { t -> stack.clear(); tab = t } }
        CompositionLocalProvider(LocalPosture provides posture, LocalNav provides nav, LocalNavTabs provides navTabs) {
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
                        is Route.SettingsPage -> SettingsGroupScreen(top.group)
                        Route.RingAdjust -> RingAdjustScreen()
                        Route.Login -> LoginScreen()
                        Route.Feedback -> FeedbackScreen()
                        Route.MyFeedback -> MyFeedbackScreen()
                        is Route.FeedbackDetail -> FeedbackDetailScreen(top.id)
                        is Route.Reviews -> ReviewsScreen(top.id, top.title)
                        is Route.Author -> AuthorScreen(top.ref)
                        Route.Offline -> OfflineScreen()
                        Route.Remote -> RemoteScreen()
                        Route.Storage -> StorageScreen()
                        Route.Notices -> NoticesScreen()
                        Route.About -> AboutScreen()
                        Route.TvInstall -> TvInstallScreen()
                        Route.TvDesktop -> TvDesktopScreen()
                        is Route.TvWallpaper -> TvWallpaperScreen(top.host)
                        Route.TvPlaza -> TvPlazaScreen()
                        is Route.TvPlazaItem -> TvPlazaItemScreen(top.item)
                        Route.TvPlazaUpload -> TvPlazaUploadScreen()
                        Route.TvPlazaShare -> TvPlazaShareScreen()
                        Route.TvPlazaMine -> TvPlazaMineScreen()
                        Route.Sources -> SourcesScreen()
                        Route.AddLive -> AddLiveScreen()
                        is Route.Channels -> ChannelsScreen(top.source)
                        Route.NasLogin -> NasLoginScreen()
                        Route.Nas -> NasHomeScreen()
                        is Route.NasGrid -> NasGridScreen(top.library, top.title)
                        is Route.NasEpisodes -> NasEpisodesScreen(top.series)
                        is Route.Watch -> SourcePlayerScreen(top.target)
                        is Route.VodBrowser -> VodBrowserScreen(top.site)
                        is Route.VodDetail -> VodDetailScreen(top.item)
                        is Route.External -> ExternalPlayerScreen(top.play)
                        is Route.Rank -> RankScreen(top)
                        is Route.Find -> FindScreen(top)
                    }
                }
            }
            NoticeHost(quiet = onMedia)
            UpdateHost(activity, quiet = onMedia)
        }
    }
}

/** 标签页要让开的地方：右边是下胶囊，下边是系统导航条。不在标签页里（详情 / 设置…）时都是 0。 */
data class TabInsets(val end: Dp = 0.dp, val bottom: Dp = 0.dp)

val LocalTabInsets = compositionLocalOf { TabInsets() }

/** 下胶囊上的四个标签（后面再接「更多」）：各页包括播放页都画同一根，点了回到对应标签页 */
class NavTabs(val current: Tab?, val select: (Tab) -> Unit) {
    fun entries(): List<NavEntry> = Tab.entries.map { t -> NavEntry("tab.${t.name}", t.label, t.icon, selected = t == current) { select(t) } }
}

val LocalNavTabs = staticCompositionLocalOf { NavTabs(null) { } }

/**
 * 主菜单 = 同 iOS 的 DouDuo 下胶囊：右下（或左下）一根竖玻璃胶囊，贴物理边 6、离底 34，所有页同一个位置。
 * 推荐页由播放层自己画同一根（「更多」= 播放菜单），其它页这里画（「更多」= 设置）。
 */
@Composable
private fun Tabs(tab: Tab, onTab: (Tab) -> Unit, content: @Composable (Tab) -> Unit) {
    if (tab == Tab.Feed) { Box(Modifier.fillMaxSize()) { content(tab) }; return }
    val nav = LocalNav.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val left = NavPrefs.left
    // 标签页外层已经让开了左右安全区：这里按安全区里面算。
    // 窄屏（直板机竖屏、折叠屏外屏）胶囊直接浮在内容上面，不让位；宽屏照旧让出一条
    val reserve = if (LocalPosture.current.wide) navReserve(left, insideSafe = true) else 0.dp
    Box(Modifier.fillMaxSize()) {
        // 胶囊在左：内容从左边让开；在右：交给各页按 end 让
        Box(Modifier.fillMaxSize().padding(start = if (left) reserve else 0.dp)) {
            CompositionLocalProvider(LocalTabInsets provides TabInsets(end = if (left) 0.dp else reserve, bottom = navBottom)) { content(tab) }
        }
        NavPlaced(insideSafe = true) { NavCapsule(LocalNavTabs.current.entries(), onMore = { nav.settings() }) }
    }
}
