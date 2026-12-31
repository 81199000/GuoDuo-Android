package me.rrmm.guoduo.ui

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.imageLoader
import coil.request.ImageRequest
import ink.pengfei.lvguo.App
import ink.pengfei.lvguo.img.ImageUrls
import ink.pengfei.lvguo.model.Series
import ink.pengfei.lvguo.net.Browse
import ink.pengfei.lvguo.net.OtherSources
import ink.pengfei.lvguo.net.RedFruitUserAgent
import ink.pengfei.lvguo.store.Store
import ink.pengfei.lvguo.net.LibrarySync
import ink.pengfei.lvguo.net.Session
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rrmm.guoduo.R
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.data.SeriesRef
import me.rrmm.guoduo.data.readable
import me.rrmm.guoduo.data.ref

/**
 * 首页数据放在界面外：切到别的页再回来不重新加载。排法同 iOS HGHomeView（奈飞式）：
 * 顶部分区药丸 → 大海报 → 继续观看 / 我的追剧 → 一行一个榜。
 */
object HomeModel {
    data class Zone(val id: String, val name: String, val icon: ImageVector, val note: String)
    enum class Kind { Poster, Top10, Upcoming }
    data class Shelf(val zone: String, val board: String, val title: String, val kind: Kind) { val key get() = "$zone|$board" }

    /** 分区（空 = 全部）。顶部放得下几个摆几个，放不下的收进「类别」菜单 */
    val zones = listOf(
        Zone("human", "真人剧", Icons.Filled.Groups, "真人出演的短剧"),
        Zone("comic_series_rank", "漫剧", Icons.Filled.Palette, "动画 / 漫画短剧"),
        Zone("ai_playlet", "AI剧", Icons.Filled.AutoAwesome, "AI 生成的短剧"),
        Zone("series_album", "系列剧", Icons.Filled.Layers, "一部剧多季连播"),
        Zone(OtherSources.XIFAN, "西饭", Icons.Filled.VideoLibrary, "西饭短剧片源"),
        Zone(OtherSources.HEMA, "河马", Icons.Filled.VideoLibrary, "河马短剧片源"),
    )
    /** 西饭 / 河马是另外的片源（不走红果榜单） */
    fun otherSource(zone: String): String? = zone.takeIf { it == OtherSources.XIFAN || it == OtherSources.HEMA }
    private val defaultBoards = mapOf(
        "all" to "ranklist_hot_sc", "human" to "human_hot_sc", "comic_series_rank" to "comic_series_hot_rank",
        "ai_playlet" to "ai_playlet_hot_sc", "series_album" to "series_album_hot_sc",
    )

    var zone by mutableStateOf(App.prefs().getString("home.zone", "") ?: "")
        private set
    val rows = mutableStateMapOf<String, List<Series>>()
    val failed = mutableStateMapOf<String, String>()
    /** 某个分区下服务端给的榜单（id 到 名称） */
    val boards = mutableStateMapOf<String, List<Pair<String, String>>>()
    /** 西饭 / 河马的题材：它们没有榜单目录，首页按题材一行一行排 */
    val genres = mutableStateMapOf<String, List<OtherSources.Genre>>()
    var history by mutableStateOf<List<Store.Item>>(emptyList())
    /** 登录着时，云端历史 / 收藏拉回本地之前为 false（此时本地读到的空列表不算数） */
    var cloudReady by mutableStateOf(false)
    var favorites by mutableStateOf<List<Store.Item>>(emptyList())
    private val inflight = HashSet<String>()
    /** 翻页游标（专辑首页滑到架尾续加载用）：下一页（红果 = 偏移量，西饭 / 河马 = 页码）、会话、还有没有 */
    private data class Cursor(val next: Int, val session: String, val more: Boolean)
    private val cursors = HashMap<String, Cursor>()
    private val moreInflight = HashSet<String>()

    fun hasMore(zone: String, board: String): Boolean = cursors["$zone|$board"]?.more ?: true

    /** 接着往后拉一页，去重后追加到这一行末尾 */
    suspend fun loadMore(zone: String, board: String) {
        val key = "$zone|$board"
        val src = otherSource(zone)
        val c = cursors[key] ?: Cursor(if (src == null) rows[key]?.size ?: 0 else 2, "", true)
        if (!c.more || !moreInflight.add(key)) return
        try {
            if (src != null) { loadMoreSource(src, key, board, c.next); return }
            val r = Api.rankIn(zone, board, c.next, c.session)
            val seen = (rows[key] ?: emptyList()).mapNotNull { it.seriesId }.toHashSet()
            val fresh = r.items.filter { it.seriesId != null && seen.add(it.seriesId) }
            cursors[key] = Cursor(r.next, r.session, r.more && r.items.isNotEmpty())
            if (fresh.isNotEmpty()) rows[key] = (rows[key] ?: emptyList()) + fresh
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        } finally {
            moreInflight.remove(key)
        }
    }

    /** 西饭 / 河马按页码往后拉；整页都是已有的就接着要下一页，一次最多连要 5 页 */
    private suspend fun loadMoreSource(src: String, key: String, genre: String, first: Int) {
        var page = first
        repeat(5) {
            val r = Api.sourceBrowse(src, genre, page)
            val seen = (rows[key] ?: emptyList()).mapNotNull { it.seriesId }.toHashSet()
            val fresh = r.items.filter { it.seriesId != null && seen.add(it.seriesId) }
            android.util.Log.i("GuoDuo", "专辑架续页 $key page=$page got=${r.items.size} fresh=${fresh.size} more=${r.more}")
            page++
            cursors[key] = Cursor(page, "", r.more)
            if (fresh.isNotEmpty()) { rows[key] = (rows[key] ?: emptyList()) + fresh; return }
            if (!r.more) return
        }
    }

    fun pick(id: String) { zone = id; App.prefs().edit().putString("home.zone", id).apply() }
    fun name(id: String): String? = zones.firstOrNull { it.id == id }?.name
    /** 热播榜前 10：别的行里这些剧的海报左上角挂 TOP 10 */
    val top10: Set<String> get() = (rows["all|ranklist_hot_play_sc"] ?: emptyList()).take(10).mapNotNull { it.seriesId }.toSet()

    fun heroBoard(zone: String): String = when {
        zone.isEmpty() -> "ranklist_hot_sc"
        otherSource(zone) != null -> ""
        else -> boards[zone]?.firstOrNull { it.second == "推荐榜" }?.first ?: defaultBoards[zone] ?: "ranklist_hot_sc"
    }
    fun heroKey(zone: String) = "${zone.ifEmpty { "all" }}|${heroBoard(zone)}"

    fun shelves(zone: String): List<Shelf> {
        if (zone.isEmpty()) return listOf(
            Shelf("all", "ranklist_hot_play_sc", "今日热播 Top 10", Kind.Top10),
            Shelf("all", "ranklist_hot_sc", "为你推荐", Kind.Poster),
            Shelf("all", "ranklist_new_rank_sc", "新剧上线", Kind.Poster),
            Shelf("all", "ranklist_must_watch", "口碑必看", Kind.Poster),
            Shelf("comic_series_rank", "comic_series_hot_rank", "漫剧推荐", Kind.Poster),
            Shelf("all", "ranklist_hot_search_sc", "大家都在搜", Kind.Poster),
            Shelf("human", "human_hot_play", "真人剧热播", Kind.Poster),
            Shelf("all", "ranklist_chase_update", "正在追更", Kind.Poster),
            Shelf("series_album", "series_album_new_rank", "系列剧新季", Kind.Poster),
            Shelf("ai_playlet", "ai_playlet_hot_sc", "AI剧推荐", Kind.Poster),
            Shelf("all", "ranklist_followed", "收藏最多", Kind.Poster),
            Shelf("all", "ranklist_prestige", "臻果精选", Kind.Poster),
            Shelf("all", "ranklist_subscribe", "即将上线", Kind.Upcoming),
        )
        // 西饭 / 河马：第一行默认题材（大海报也取它），下面按它们自己的题材一行一个
        if (otherSource(zone) != null) {
            val first = Shelf(zone, "", if (zone == OtherSources.XIFAN) "都市热播" else "全部短剧", Kind.Poster)
            return listOf(first) + (genres[zone] ?: emptyList()).filter { it.label != "都市" }.take(14).map { Shelf(zone, it.slug, it.label, Kind.Poster) }
        }
        // 选了分区：按服务端目录排这个分区的各榜（热播做 Top 10 放最前，预约放最后）
        val name = name(zone) ?: ""
        val all = (boards[zone] ?: emptyList()).map { (id, label) ->
            when (label) {
                "热播榜" -> Shelf(zone, id, "${name}热播 Top 10", Kind.Top10)
                "推荐榜" -> Shelf(zone, id, "为你推荐", Kind.Poster)
                "新剧榜" -> Shelf(zone, id, "新剧上线", Kind.Poster)
                "新季榜" -> Shelf(zone, id, "新季上线", Kind.Poster)
                "必看榜" -> Shelf(zone, id, "口碑必看", Kind.Poster)
                "热搜榜" -> Shelf(zone, id, "大家都在搜", Kind.Poster)
                "收藏榜" -> Shelf(zone, id, "收藏最多", Kind.Poster)
                "预约榜" -> Shelf(zone, id, "即将上线", Kind.Upcoming)
                else -> Shelf(zone, id, label, Kind.Poster)
            }
        }
        return all.filter { it.kind == Kind.Top10 } + all.filter { it.kind == Kind.Poster } + all.filter { it.kind == Kind.Upcoming }
    }

    suspend fun load(zone: String, board: String, force: Boolean = false) {
        val key = "$zone|$board"
        if ((!force && rows[key] != null) || !inflight.add(key)) return
        try {
            val src = otherSource(zone)
            if (src != null) {
                val page = Api.sourceBrowse(src, board)
                if (page.genres.isNotEmpty()) genres[zone] = page.genres
                cursors[key] = Cursor(2, "", page.more)
                rows[key] = page.items
            } else {
                val r = Api.rankIn(zone, board)
                cursors[key] = Cursor(r.next, r.session, r.more && r.items.isNotEmpty())
                rows[key] = r.items
            }
            failed.remove(key)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            failed[key] = e.readable()
        } finally {
            inflight.remove(key)
        }
    }

    suspend fun loadBoards(zone: String) {
        val z = zone.ifEmpty { "all" }
        if (otherSource(z) != null || boards[z] != null) return
        try { boards[z] = Api.zoneBoards(z) } catch (e: CancellationException) { throw e } catch (_: Throwable) { }
    }

    /** 大海报：选了分区要先有这个分区的榜单目录，才知道取哪个榜 */
    suspend fun loadHero(zone: String, force: Boolean = false) {
        if (zone.isNotEmpty()) loadBoards(zone)
        load(zone.ifEmpty { "all" }, heroBoard(zone), force)
    }

    /** 书架数据是否已经可信：没登录，或云端那一份已经拉回来（拉失败 / 超时也放行） */
    val shelvesReady: Boolean get() = cloudReady || !Session.loggedIn()

    suspend fun loadShelves() {
        history = try { Api.history() } catch (e: CancellationException) { throw e } catch (_: Throwable) { emptyList() }
        favorites = try { Api.favorites() } catch (e: CancellationException) { throw e } catch (_: Throwable) { emptyList() }
    }
}

/**
 * 读「继续观看 / 我的追剧」的页面都要挂上：刚开 App 时云端历史、收藏比首页第一次读本地晚到，
 * 拉完要重读一遍；等云端的这段时间书架显示加载中，不显示「还没有」。
 */
@Composable
internal fun ReloadShelvesWithLibrary() {
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val library = Store.Listener { tick++ }
        val login = Runnable { tick++ }
        Store.listen(library); Session.listen(login)
        LibrarySync.whenHistoryReady { tick++ }
        onDispose { Store.unlisten(library); Session.unlisten(login) }
    }
    LaunchedEffect(tick) {
        if (tick > 0) HomeModel.loadShelves()
        if (LibrarySync.historyReady()) HomeModel.cloudReady = true
    }
    // 云端迟迟没回来也不能一直转圈
    LaunchedEffect(Unit) { delay(8000); HomeModel.cloudReady = true }
}

/** 封面主色（整页染底色用）：取平均色，压暗、略提饱和，避免太亮抢海报 */
internal suspend fun heroTint(context: Context, cover: String?): Color? = withContext(Dispatchers.IO) {
    val url = ImageUrls.sized(ImageUrls.compatible(cover), 120)?.takeIf { it.isNotEmpty() } ?: return@withContext null
    val request = ImageRequest.Builder(context).data(url).addHeader("User-Agent", RedFruitUserAgent.app()).size(24).allowHardware(false).build()
    val bitmap = (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap ?: return@withContext null
    var r = 0L; var g = 0L; var b = 0L
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    if (pixels.isEmpty()) return@withContext null
    for (p in pixels) { r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF }
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV((r / pixels.size).toInt(), (g / pixels.size).toInt(), (b / pixels.size).toInt(), hsv)
    Color.hsv(hsv[0], (hsv[1] * 1.25f + 0.1f).coerceAtMost(1f), (hsv[2] * 0.55f).coerceIn(0.16f, 0.42f))
}

private val pillShape = RoundedCornerShape(12.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen() {
    // 首页样式：专辑（影碟盒架，默认）/ 奈飞式 / 红果瀑布流，设置里切
    // 同 iOS：离线模式强制专辑架，只摆下好的剧
    if (HomeStyle.showsShelf) { androidx.compose.runtime.key(HomeStyle.wall) { ShelfHome(HomeStyle.wall) }; return }
    if (HomeStyle.style == HomeStyle.CLASSIC) { ClassicHome(); return }
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val density = LocalDensity.current
    val model = HomeModel
    val zone = model.zone
    val list = rememberLazyListState()
    var scrolled by remember { mutableStateOf(false) }
    // 往下滑分类药丸那行弹上去收起，往上滑弹回来
    var chipsHidden by remember { mutableStateOf(false) }
    var headerH by remember { mutableStateOf(110.dp) }
    var refreshing by remember { mutableStateOf(false) }
    var tint by remember { mutableStateOf<Color?>(null) }

    LaunchedEffect(Unit) { model.loadShelves() }
    ReloadShelvesWithLibrary()
    LaunchedEffect(zone) { list.scrollToItem(0); model.loadHero(zone) }
    val hero = model.rows[model.heroKey(zone)]?.firstOrNull()
    LaunchedEffect(hero?.seriesId) {
        if (hero != null) try { heroTint(context, hero.cover)?.let { tint = it } } catch (e: CancellationException) { throw e } catch (_: Throwable) { }
    }
    LaunchedEffect(list) {
        val step = with(density) { 10.dp.toPx() }
        val top = with(density) { 40.dp.toPx() }
        val bar = with(density) { 12.dp.toPx() }
        var last = 0f
        snapshotFlow { list.firstVisibleItemIndex * 100_000f + list.firstVisibleItemScrollOffset }.collect { y ->
            scrolled = y > bar
            if (y < top) { chipsHidden = false; last = y }
            else if (y - last > step) { chipsHidden = true; last = y }
            else if (y - last < -step) { chipsHidden = false; last = y }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(GD.bg)) {
        val insets = LocalTabInsets.current
        // 右边让给主菜单胶囊：大海报、药丸、标题都按剩下的宽度排
        val w = maxWidth - insets.end
        val screenH = maxHeight
        val wide = w >= 600.dp
        // 直板机竖屏一屏露 2 张半（左边距 16、间距 8）；宽屏照旧
        val posterW = if (wide) 132.dp else ((w - 16.dp) / 2.5f - 8.dp).coerceAtLeast(110.dp)
        val heroW = if (wide) w - 32.dp else (w - 32.dp).coerceAtMost(520.dp)
        // 大海报主色从顶上铺下来，往下渐变成底色；滚走后淡掉
        val shade by animateColorAsState(tint?.copy(alpha = if (LocalDark.current) 1f else 0.28f) ?: GD.bg, tween(400), label = "tint")
        val shadeAlpha by animateFloatAsState(if (scrolled) 0.35f else 1f, tween(200), label = "tintAlpha")
        Box(Modifier.fillMaxSize().alpha(shadeAlpha).background(Brush.verticalGradient(0f to shade, 0.7f to GD.bg)))

        val shelves = model.shelves(zone).filter { model.rows[it.key]?.isEmpty() != true }
        val top10 = model.top10
        val pull = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                scope.launch {
                    refreshing = true
                    model.rows.clear(); model.failed.clear()
                    model.loadHero(zone, force = true); model.loadShelves()
                    refreshing = false
                }
            },
            state = pull,
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = pull, isRefreshing = refreshing, containerColor = GD.surfaceHigh, color = GD.text,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = headerH),
                )
            },
        ) {
            LazyColumn(
                Modifier.fillMaxSize(), state = list,
                // 内容从顶栏（展开态）下面开始；顶栏收起时内容不跟着跳
                contentPadding = PaddingValues(top = headerH + 4.dp, bottom = 32.dp + insets.bottom),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                item(key = "hero") {
                    Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp + insets.end)) {
                        val play: (Series) -> Unit = { s ->
                            scope.launch {
                                val seen = try { Api.watched(s.seriesId ?: "") } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
                                nav.play(s.ref(), seen?.episodeIndex?.coerceAtLeast(0) ?: 0, seen?.resumeMs() ?: 0L)
                            }
                        }
                        when {
                            hero != null && wide -> WideHeroCard(hero, heroW, screenH, { play(hero) }) { nav.open(hero.ref()) }
                            hero != null -> HeroCard(hero, heroW, { play(hero) }) { nav.open(hero.ref()) }
                            else -> Box(
                                Modifier.width(heroW).height(if (wide) wideHeroHeight(heroW, screenH) else heroW / 0.82f)
                                    .clip(RoundedCornerShape(14.dp)).background(GD.text.copy(alpha = 0.06f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                val error = model.failed[model.heroKey(zone)]
                                if (error != null) Text(
                                    "加载失败，点我重试\n$error", color = GD.text2, fontSize = 14.sp,
                                    modifier = Modifier.clickable { scope.launch { model.loadHero(zone, force = true) } }.padding(24.dp),
                                ) else Loading()
                            }
                        }
                    }
                }
                if (zone.isEmpty() && model.history.isNotEmpty()) item(key = "continue") {
                    Shelf("继续观看") {
                        items(model.history.take(20)) { item ->
                            ContinueCard(item, posterW) { nav.play(item.ref(), item.episodeIndex.coerceAtLeast(0), item.resumeMs()) }
                        }
                    }
                }
                if (zone.isEmpty() && model.favorites.isNotEmpty()) item(key = "favorites") {
                    Shelf("我的追剧") {
                        items(model.favorites) { item ->
                            Poster(item.cover, item.title ?: "", posterW, top10 = item.seriesId in top10) { nav.open(item.ref()) }
                        }
                    }
                }
                items(shelves, key = { it.key }) { shelf -> ShelfRow(shelf, posterW, top10) }
            }
        }
        // 顶栏浮在内容上面（不占位）：药丸收起只是顶栏自己动
        Header(w, zone, scrolled, chipsHidden) { headerH = it }
    }
}

/** 顶栏：图标 + 分区名，下面一行分区药丸。滚起来后垫深灰底，海报从底下穿过 */
@Composable
private fun Header(width: Dp, zone: String, scrolled: Boolean, chipsHidden: Boolean, onHeight: (Dp) -> Unit) {
    val model = HomeModel
    val rail = LocalTabInsets.current.end
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val barAlpha by animateFloatAsState(if (scrolled) 0.97f else 0f, tween(200), label = "bar")
    val bounce = spring<Dp>(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)
    val chipH by animateDpAsState(if (chipsHidden) 0.dp else 36.dp, bounce, label = "chips")
    val gap by animateDpAsState(if (chipsHidden) 0.dp else 10.dp, bounce, label = "gap")
    val chipAlpha by animateFloatAsState(if (chipsHidden) 0f else 1f, tween(160), label = "chipAlpha")
    // 一行能放几个分区药丸：可用宽度 − 「类别」「全部」，按字宽逐个累加，放不下的进菜单
    val fits = remember(width) {
        val style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium)
        fun pill(text: String) = with(density) { measurer.measure(text, style).size.width.toDp() } + 32.dp
        var used = pill("类别") + 16.dp + pill("全部") + 8.dp
        var n = 0
        for (z in model.zones) { val one = pill(z.name) + 8.dp; if (used + one > width - 32.dp) break; used += one; n++ }
        n
    }
    Column(
        Modifier.fillMaxWidth()
            // 整条顶栏的高度（含状态栏那截）。只记药丸完全展开时的：内容顶边按它留，收起时内容不跳
            .onSizeChanged { if (!chipsHidden && chipH == 36.dp) onHeight(with(density) { it.height.toDp() }) }
            .background(GD.headerBar.copy(alpha = barAlpha)).statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp + rail, top = 6.dp, bottom = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // 图标素材四周留了一圈空（自适应图标前景），放大 1.5 倍裁掉
            Box(Modifier.size(30.dp).clip(RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.launcher_mark_source), contentDescription = null, modifier = Modifier.requiredSize(45.dp))
            }
            Text(model.name(zone) ?: "果多", color = GD.text, fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Spacer(Modifier.height(gap.coerceAtLeast(0.dp)))
        Box(Modifier.fillMaxWidth().height(chipH.coerceAtLeast(0.dp)).clipToBounds().alpha(chipAlpha)) {
            Row(
                Modifier.wrapContentHeight(Alignment.Top, unbounded = true).height(36.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // 选了分区不把别的藏起来，只把选中的那个字变主题色；最前面是「全部」
                Chip("全部", zone.isEmpty()) { model.pick("") }
                model.zones.take(fits).forEach { z -> Chip(z.name, zone == z.id) { model.pick(z.id) } }
                CategoryMenu(zone, model.zones.drop(fits))
            }
        }
    }
}

@Composable
private fun Chip(title: String, on: Boolean, trailing: ImageVector? = null, onClick: () -> Unit) {
    Row(
        Modifier.height(36.dp).clip(pillShape).background(GD.tileOff).border(1.dp, GD.tileOffStroke, pillShape)
            .clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, color = if (on) GD.accent else GD.text, fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
        if (trailing != null) Icon(trailing, contentDescription = null, tint = if (on) GD.accent else GD.text, modifier = Modifier.size(16.dp))
    }
}

/** 「类别」：顶部放不下的分区放最上面，下面是题材（点了进该题材的列表） */
@Composable
private fun CategoryMenu(zone: String, hidden: List<HomeModel.Zone>) {
    val model = HomeModel
    val nav = LocalNav.current
    var open by remember { mutableStateOf(false) }
    val source = model.otherSource(zone)
    val type = zone.ifEmpty { "all" }
    var themes by remember(type) { mutableStateOf<List<Api.Theme>?>(null) }
    LaunchedEffect(open, type) {
        if (open && source == null && themes == null) themes = try { Api.themes(type) } catch (e: CancellationException) { throw e } catch (_: Throwable) { emptyList() }
    }
    val inMenu = hidden.firstOrNull { it.id == zone }
    Box {
        Chip(inMenu?.name ?: "类别", inMenu != null, Icons.Filled.KeyboardArrowDown) { open = true }
        DropdownMenu(open, onDismissRequest = { open = false }, containerColor = GD.surfaceHigh, modifier = Modifier.widthIn(min = 220.dp)) {
            if (hidden.isNotEmpty()) {
                MenuTitle("更多分区")
                hidden.forEach { z ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(z.name, color = GD.text, fontSize = 15.sp)
                                Text(z.note, color = GD.text2, fontSize = 12.sp)
                            }
                        },
                        leadingIcon = { Icon(if (zone == z.id) Icons.Filled.Check else z.icon, contentDescription = null, tint = GD.text) },
                        onClick = { open = false; model.pick(z.id) },
                    )
                }
            }
            MenuTitle("题材")
            if (source != null) {
                val genres = model.genres[zone] ?: emptyList()
                if (genres.isEmpty()) MenuNote("分类加载中…")
                genres.forEach { g ->
                    DropdownMenuItem(text = { Text(g.label, color = GD.text, fontSize = 15.sp) }, onClick = { open = false; nav.board(Route.Board(g.label, zone, g.slug)) })
                }
            } else {
                val all = themes
                if (all == null) MenuNote("分类加载中…") else if (all.isEmpty()) MenuNote("这个分区没有题材可选")
                all?.forEach { t ->
                    DropdownMenuItem(text = { Text(t.name, color = GD.text, fontSize = 15.sp) }, onClick = { open = false; nav.board(Route.Board(t.name, type, t.board, t.group, t.id)) })
                }
            }
        }
    }
}

@Composable private fun MenuTitle(text: String) = Text(text, color = GD.text2, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
@Composable private fun MenuNote(text: String) = Text(text, color = GD.text3, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))

/** 一行：标题 + 查看全部 + 横滑 */
@Composable
private fun Shelf(title: String, onAll: (() -> Unit)? = null, content: LazyListScope.() -> Unit) {
    val rail = LocalTabInsets.current.end
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp + rail), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = GD.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (onAll != null) Row(Modifier.clip(RoundedCornerShape(GD.radiusSmall)).clickable(onClick = onAll).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("查看全部", color = GD.text2, fontSize = 15.sp)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = GD.text2, modifier = Modifier.size(18.dp))
            }
        }
        // 海报横滑不裁：从主菜单胶囊底下穿过去，滑到头时最后一张停在胶囊左边
        LazyRow(contentPadding = PaddingValues(start = 16.dp, end = 16.dp + rail), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top, content = content)
    }
}

@Composable
private fun ShelfRow(shelf: HomeModel.Shelf, posterW: Dp, top10: Set<String>) {
    val model = HomeModel
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val items = model.rows[shelf.key]
    val error = model.failed[shelf.key]
    LaunchedEffect(shelf.key) { model.load(shelf.zone, shelf.board) }
    Shelf(shelf.title, onAll = { nav.board(Route.Board(shelf.title, shelf.zone, shelf.board, fixed = shelf.kind == HomeModel.Kind.Upcoming)) }) {
        when {
            items != null && shelf.kind == HomeModel.Kind.Top10 -> itemsIndexed(items.take(10)) { i, s ->
                Top10Card(s, i + 1, posterW) { nav.open(s.ref()) }
            }
            items != null -> items(items) { s ->
                Poster(
                    s.cover, s.title ?: "", posterW,
                    top10 = shelf.kind == HomeModel.Kind.Poster && s.seriesId in top10,
                    label = if (shelf.kind == HomeModel.Kind.Upcoming) "即将上线" else null,
                ) { nav.open(s.ref()) }
            }
            error != null -> item {
                Text(
                    "加载失败，点我重试：$error", color = GD.text2, fontSize = 14.sp,
                    modifier = Modifier.height(posterW * 4 / 3).wrapContentHeight().clickable { scope.launch { model.load(shelf.zone, shelf.board, force = true) } },
                )
            }
            else -> items(6) { Box(Modifier.size(posterW, posterW * 4 / 3).clip(RoundedCornerShape(5.dp)).background(GD.text.copy(alpha = 0.06f))) }
        }
    }
}

/** 竖版海报：小圆角、不带标题（封面自带剧名）；左上 TOP 10、底部红色角标 */
@Composable
fun Poster(cover: String?, title: String, width: Dp, modifier: Modifier = Modifier, top10: Boolean = false, label: String? = null, onClick: (() -> Unit)? = null) {
    Box(
        modifier.size(width, width * 4 / 3).clip(RoundedCornerShape(5.dp)).semantics { contentDescription = title }
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Cover(cover, Modifier.fillMaxSize())
        if (top10) Column(
            Modifier.align(Alignment.TopStart).padding(4.dp).size(18.dp, 22.dp).background(GD.accent, RoundedCornerShape(2.dp)),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Text("TOP", color = Color.White, fontSize = 6.sp, lineHeight = 6.sp, fontWeight = FontWeight.Black)
            Text("10", color = Color.White, fontSize = 10.sp, lineHeight = 10.sp, fontWeight = FontWeight.Black)
        }
        if (label != null) Text(
            label, color = Color.White, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).background(GD.accent).padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/** Top 10：海报左边一个描边大数字（海报压在数字上） */
@Composable
private fun Top10Card(series: Series, rank: Int, width: Dp, onClick: () -> Unit) {
    val h = width * 4 / 3
    val size = with(LocalDensity.current) { (h * 0.78f).toSp() }
    val style = TextStyle(fontSize = size, lineHeight = size, fontWeight = FontWeight.Black, textGeometricTransform = TextGeometricTransform(scaleX = 0.8f))
    Row(Modifier.height(h).clickable(onClick = onClick), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(-(width * 0.22f))) {
        Box(Modifier.width(if (rank == 10) width * 0.78f else width * 0.46f).height(h), contentAlignment = Alignment.BottomEnd) {
            val number = Modifier.wrapContentHeight(Alignment.Bottom, unbounded = true).wrapContentWidth(Alignment.End, unbounded = true).offset(y = h * 0.03f)
            Text("$rank", color = GD.bg, style = style, maxLines = 1, softWrap = false, modifier = number)
            Text("$rank", color = GD.text.copy(alpha = 0.9f), style = style.copy(drawStyle = Stroke(width = with(LocalDensity.current) { 2.4.dp.toPx() })), maxLines = 1, softWrap = false, modifier = number)
        }
        Poster(series.cover, series.title ?: "", width)
    }
}

/** 继续观看：海报中间播放圈 + 底下红色进度条 + 第几集 */
@Composable
private fun ContinueCard(item: Store.Item, width: Dp, onClick: () -> Unit) {
    val number = item.lastEpisode.coerceAtLeast(1)
    val fraction = if (item.episodeCount > 0) (number.toFloat() / item.episodeCount).coerceIn(0.05f, 1f) else 0.05f
    Column(Modifier.width(width).clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Poster(item.cover, item.title ?: "", width)
            Box(Modifier.size(44.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape).border(1.5.dp, Color.White.copy(alpha = 0.9f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }
        Box(Modifier.fillMaxWidth().height(3.dp).background(GD.text.copy(alpha = 0.2f), CircleShape)) {
            Box(Modifier.fillMaxWidth(fraction).height(3.dp).background(GD.accent, CircleShape))
        }
        Text(if (item.episodeCount > 0) "第${number}集 / 共${item.episodeCount}集" else "第${number}集", color = GD.text2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun Series.meta(withCount: Boolean): String {
    val parts = ArrayList<String>()
    playText().takeIf { it.isNotEmpty() }?.let { parts += it }
    if (withCount && episodeCount > 0) parts += "共${episodeCount}集"
    parts += Browse.categoryNames(category).split(Regex("[,，/、|·\\s]+")).filter { it.isNotBlank() }.take(3)
    return parts.joinToString(" • ")
}

@Composable
private fun HeroButtons(series: Series, modifier: Modifier, each: Modifier, height: Dp, onPlay: () -> Unit) {
    val scope = rememberCoroutineScope()
    val id = series.seriesId ?: ""
    var favorite by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) { favorite = try { Api.isFavorite(id) } catch (e: CancellationException) { throw e } catch (_: Throwable) { false } }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(each.height(height).clip(CircleShape).background(Color.White).clickable(onClick = onPlay), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(4.dp))
            Text("播放", color = Color.Black, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        Row(
            each.height(height).clip(CircleShape).background(GD.glass).border(1.dp, GD.glassStroke, CircleShape).clickable {
                scope.launch { try { favorite = Api.toggleFavorite(series.ref(), series.firstVid); HomeModel.loadShelves() } catch (e: CancellationException) { throw e } catch (_: Throwable) { } }
            },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        ) {
            Icon(if (favorite) Icons.Filled.Check else Icons.Filled.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (favorite) "已追剧" else "追剧", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

private val heroShape = RoundedCornerShape(14.dp)

/** 大海报卡：封面铺满、底部渐黑，标签 + 白色「播放」+ 玻璃「追剧」。封面自带剧名艺术字，不再叠文字标题 */
@Composable
private fun HeroCard(series: Series, width: Dp, onPlay: () -> Unit, onOpen: () -> Unit) {
    Box(
        Modifier.size(width, width / 0.82f).clip(heroShape).border(1.dp, Color.White.copy(alpha = 0.18f), heroShape)
            .semantics { contentDescription = series.title ?: "" }.clickable(onClick = onOpen),
    ) {
        Cover(series.cover, Modifier.fillMaxSize(), requestWidthPx = 720)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.88f))))
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val meta = series.meta(withCount = false)
            if (meta.isNotEmpty()) Text(meta, color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            HeroButtons(series, Modifier.fillMaxWidth(), Modifier.weight(1f), 44.dp, onPlay)
        }
    }
}

/** 宽屏大海报的高度。直板机横过来屏很矮：不超过屏高的六成，不然一张卡就把整屏占了 */
private fun wideHeroHeight(width: Dp, screen: Dp): Dp = (width / 2.1f).coerceIn(300.dp, 460.dp).coerceAtMost((screen * 0.6f).coerceAtLeast(220.dp))

/**
 * 宽屏大海报：短剧只有竖海报 → 同一张海报放大模糊铺底 + 左侧压暗放剧名简介和按钮 + 右侧清晰竖海报完整不裁
 */
@Composable
private fun WideHeroCard(series: Series, width: Dp, screen: Dp, onPlay: () -> Unit, onOpen: () -> Unit) {
    val h = wideHeroHeight(width, screen)
    val short = h < 300.dp
    val posterH = h - 40.dp
    Box(Modifier.size(width, h).clip(heroShape).border(1.dp, Color.White.copy(alpha = 0.18f), heroShape).clickable(onClick = onOpen)) {
        Cover(series.cover, Modifier.fillMaxSize().scale(1.15f).blur(28.dp), requestWidthPx = 240)
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.78f), 0.45f to Color.Black.copy(alpha = 0.55f), 1f to Color.Black.copy(alpha = 0.15f))))
        Row(Modifier.fillMaxSize().padding(horizontal = 32.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(series.title ?: "", color = Color.White, fontSize = if (short) 26.sp else 34.sp, lineHeight = if (short) 32.sp else 40.sp, fontWeight = FontWeight.Black, maxLines = if (short) 1 else 2, overflow = TextOverflow.Ellipsis)
                val meta = series.meta(withCount = true)
                if (meta.isNotEmpty()) Text(meta, color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val intro = series.intro ?: ""
                if (intro.isNotBlank()) Text(intro, color = Color.White.copy(alpha = 0.8f), fontSize = 15.sp, lineHeight = 21.sp, maxLines = if (short) 1 else 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 460.dp))
                HeroButtons(series, Modifier.padding(top = 6.dp), Modifier.width(180.dp), 46.dp, onPlay)
            }
            Poster(series.cover, series.title ?: "", posterH * 3 / 4, Modifier.clip(RoundedCornerShape(8.dp)))
        }
    }
}
