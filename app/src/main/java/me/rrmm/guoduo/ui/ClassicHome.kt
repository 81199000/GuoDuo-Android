package me.rrmm.guoduo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ink.pengfei.lvguo.App
import ink.pengfei.lvguo.model.Series
import ink.pengfei.lvguo.net.OtherSources
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.data.readable
import me.rrmm.guoduo.data.ref

// 「红果」首页：频道条 + 四个入口 + 分类标签 + 两列瀑布流大卡，排法同 iOS HGDiscoverView。
// 筛选用核心的榜单目录（分区 → 榜 → 筛选组），和 iOS 的分类接口字段不同，能选的条件以服务端给的为准。

private enum class Channel(val title: String, val feed: String? = null, val zone: String? = null, val board: String = "", val source: String? = null, val chips: Boolean = false) {
    All("找剧", feed = "16"),
    Real("真人剧", feed = "39", zone = "human", board = "human_hot_sc", chips = true),
    Comic("漫剧", feed = "36", zone = "comic_series_rank", board = "comic_series_hot_rank", chips = true),
    Ai("AI剧", zone = "ai_playlet", board = "ai_playlet_hot_sc", chips = true),
    Album("系列剧", zone = "series_album", board = "series_album_hot_sc"),
    Xifan("西饭", source = OtherSources.XIFAN),
    Hema("河马", source = OtherSources.HEMA),
}

private class Chunk(val items: List<Series>, val next: Int, val session: String, val more: Boolean)

private fun chunk(r: ink.pengfei.lvguo.net.Browse.Result, offset: Int) =
    Chunk(r.items, if (r.next > offset) r.next else offset + r.items.size, r.session ?: "", r.more)

/** 一个能一直往下翻的剧列表 */
private class Pages(private val fetch: suspend (offset: Int, session: String) -> Chunk) {
    val items = mutableStateListOf<Series>()
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var more by mutableStateOf(true)
        private set
    var at = System.currentTimeMillis()
        private set
    private var next = 0
    private var session = ""
    private val seen = HashSet<String>()

    suspend fun load(reset: Boolean = false) {
        if (loading || (!more && !reset)) return
        loading = true; error = null
        try {
            var offset = if (reset) 0 else next
            var token = if (reset) "" else session
            var fresh = reset
            // 推荐流一页只有几部：首屏不够一屏接着补；连着三页没有新的就停
            var empty = 0
            var added: Int
            do {
                val c = fetch(offset, token)
                if (fresh) { items.clear(); seen.clear(); at = System.currentTimeMillis(); fresh = false }
                val add = c.items.filter { !it.seriesId.isNullOrEmpty() && seen.add(it.seriesId) }
                items.addAll(add)
                added = add.size
                empty = if (add.isEmpty()) empty + 1 else 0
                offset = c.next; token = c.session
                next = offset; session = token
                more = c.more && empty < 3
            } while (more && (items.size < 16 || added == 0))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e.readable()
        } finally {
            loading = false
        }
    }
}

/** 看过的频道 / 分类 / 榜：切回来或从详情退回来直接摆上次的列表，10 分钟内不重拉（下拉刷新才重拉） */
private object PagesCache {
    private val store = HashMap<String, Pages>()
    fun get(key: String, fetch: suspend (Int, String) -> Chunk): Pages {
        store[key]?.let { if (it.items.isNotEmpty() && System.currentTimeMillis() - it.at < 600_000) return it }
        return Pages(fetch).also { store[key] = it }
    }
}

/** 真人剧 / 漫剧 / AI剧 顶部的前三名卡片要不要显示（设置 → 外观，默认开） */
object TopCardPrefs {
    private const val KEY = "home.topcard"
    private var shown by mutableStateOf(App.prefs().getBoolean(KEY, true))
    var on: Boolean
        get() = shown
        set(v) { shown = v; App.prefs().edit().putBoolean(KEY, v).apply() }
}

private data class Chip(val group: String, val id: String, val name: String)

private object Discover {
    private const val KEY = "discover.channel"
    var channel by mutableStateOf(App.prefs().getString(KEY, null).let { n -> Channel.entries.firstOrNull { it.name == n } ?: Channel.All })
        private set
    var chip by mutableStateOf<Chip?>(null)
    /** 分区 → 各榜和筛选组 */
    val boards = mutableStateMapOf<String, List<Api.FilterBoard>>()
    /** 分区 → 推荐榜前 3 */
    val top = mutableStateMapOf<String, List<Series>>()
    fun pick(c: Channel) { if (c == channel) return; channel = c; chip = null; App.prefs().edit().putString(KEY, c.name).apply() }

    suspend fun loadBoards(zone: String) {
        if (boards[zone] != null) return
        try { Api.filterBoards(zone).takeIf { it.isNotEmpty() }?.let { boards[zone] = it } } catch (e: CancellationException) { throw e } catch (_: Throwable) { }
    }
    suspend fun loadTop(c: Channel) {
        val zone = c.zone ?: return
        if (!c.chips || top[zone] != null) return
        try { top[zone] = Api.rankIn(zone, c.board).items.take(3) } catch (e: CancellationException) { throw e } catch (_: Throwable) { }
    }

    fun pages(c: Channel, chip: Chip?): Pages = PagesCache.get("ch|${c.name}|${chip?.group}|${chip?.id}") { offset, session ->
        when {
            chip != null && c.zone != null -> chunk(Api.filterPage(c.zone, c.board, mapOf(chip.group to chip.id), offset, session), offset)
            c.feed != null -> chunk(Api.channelFeed(c.feed, offset), offset)
            c.source != null -> Api.sourceBrowse(c.source, "", offset + 1).let { Chunk(it.items, offset + 1, "", it.more) }
            else -> chunk(Api.rankIn(c.zone ?: "all", c.board, offset, session), offset)
        }
    }
}

@Composable
fun ClassicHome() {
    val nav = LocalNav.current
    val tabs = LocalNavTabs.current
    val channel = Discover.channel
    val chip = Discover.chip
    val pages = remember(channel, chip) { Discover.pages(channel, chip) }
    LaunchedEffect(channel) {
        if (channel.chips) channel.zone?.let { Discover.loadBoards(it) }
        Discover.loadTop(channel)
    }
    var allChips by remember(channel) { mutableStateOf(false) }
    val top = channel.zone?.let { Discover.top[it] }.orEmpty().takeIf { TopCardPrefs.on && channel.chips && chip == null && it.size >= 3 }

    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding()) {
        key(channel, chip) {
            Waterfall(pages, lead = top?.let { t -> { TopCard(t, onAll = { nav.rank(Route.Rank(channel.zone ?: "all")) }) { s -> nav.open(s.ref()) } } }) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(40.dp).clip(CircleShape).background(GD.surface)
                        .clickable { tabs.select(Tab.Search) }.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = GD.text3, modifier = Modifier.size(20.dp))
                    Text("搜索短剧", color = GD.text3, fontSize = 15.sp)
                }
                ChannelBar(channel) { Discover.pick(it) }
                if (channel == Channel.All) Entries(nav)
                if (channel.chips) {
                    val groups = channel.zone?.let { z -> Discover.boards[z] }?.let { b -> b.firstOrNull { it.id == channel.board } ?: b.firstOrNull() }?.groups.orEmpty()
                    ChipBar(groups, chip, allChips, onAll = { allChips = !allChips }) { Discover.chip = it; allChips = false }
                }
            }
        }
    }
}

@Composable
private fun ChannelBar(channel: Channel, onPick: (Channel) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Channel.entries.forEach { c ->
            val on = c == channel
            Text(
                c.title, color = if (on) GD.text else GD.text2, maxLines = 1,
                fontSize = if (on) 22.sp else 19.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.alignByBaseline().clickable { onPick(c) }.padding(vertical = 4.dp),
            )
        }
    }
}

/** 四个入口：窄屏四等分一行，宽屏每个最宽 150 */
@Composable
private fun Entries(nav: Nav) {
    val all = listOf<Triple<String, ImageVector, () -> Unit>>(
        Triple("筛选", Icons.Filled.FilterList) { nav.find(Route.Find()) },
        Triple("排行榜", Icons.Filled.Whatshot) { nav.rank(Route.Rank()) },
        Triple("新剧", Icons.Filled.PlayArrow) { nav.find(Route.Find(fresh = true)) },
        Triple("预约", Icons.Filled.CalendarMonth) { nav.rank(Route.Rank(upcoming = true)) },
    )
    Row(Modifier.widthIn(max = 656.dp).fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        all.forEach { (title, icon, go) ->
            Row(
                Modifier.weight(1f).heightIn(min = 36.dp).clip(chipShape).background(GD.surface).clickable(onClick = go).padding(horizontal = 4.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(22.dp).background(GD.accent, RoundedCornerShape(GD.radiusSmall)), contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = GD.onMedia, modifier = Modifier.size(15.dp))
                }
                Text(title, color = GD.text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

private val chipShape = RoundedCornerShape(8.dp)

@Composable
private fun ChipButton(name: String, on: Boolean, small: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = if (small) 30.dp else 34.dp).clip(chipShape).background(if (on) GD.accent.copy(alpha = 0.22f) else GD.surface)
            .clickable(onClick = onClick).padding(horizontal = if (small) 12.dp else 16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(name, color = if (on) GD.accent else GD.text, fontSize = if (small) 13.sp else 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1) }
}

/** 分类标签一行（选中的排最前），最右边展开全部 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipBar(groups: List<Api.FilterGroup>, chip: Chip?, all: Boolean, onAll: () -> Unit, onPick: (Chip?) -> Unit) {
    if (groups.isEmpty()) return
    val flat = remember(groups) { groups.flatMap { g -> g.items.map { Chip(g.name, it.id, it.name) } }.distinctBy { it.name } }
    Row(Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChipButton("推荐", chip == null) { onPick(null) }
            if (chip != null) ChipButton(chip.name, true) { }
            flat.filter { it != chip }.take(30).forEach { c -> ChipButton(c.name, false) { onPick(c) } }
        }
        Box(Modifier.size(40.dp, 34.dp).clip(chipShape).background(GD.surface).clickable(onClick = onAll), contentAlignment = Alignment.Center) {
            Icon(if (all) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = if (all) "收起分类" else "全部分类", tint = GD.text2, modifier = Modifier.size(20.dp))
        }
    }
    if (all) Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        groups.forEach { g ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(g.name, color = GD.text3, fontSize = 12.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    g.items.forEach { i -> val c = Chip(g.name, i.id, i.name); ChipButton(i.name, c == chip) { onPick(c) } }
                }
            }
        }
    }
}

/** 推荐榜卡：前 3 名 + 查看全部，占第一列最上面 */
@Composable
private fun TopCard(top: List<Series>, onAll: () -> Unit, onOpen: (Series) -> Unit) {
    Column(Modifier.fillMaxWidth().clip(cardShape).background(GD.surface).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("《 推荐榜 》", color = GD.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        top.take(3).forEachIndexed { i, s ->
            Row(Modifier.fillMaxWidth().clickable { onOpen(s) }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Cover(s.cover, Modifier.size(52.dp, 70.dp).clip(RoundedCornerShape(GD.radiusSmall)), requestWidthPx = 160)
                Text("${i + 1}", color = if (i == 0) GD.accent else GD.text2, fontSize = 15.sp, fontWeight = FontWeight.Black)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(s.title ?: "", color = GD.text, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    s.plays()?.let { Text(it, color = GD.text3, fontSize = 12.sp, maxLines = 1) }
                }
            }
        }
        Box(Modifier.fillMaxWidth().heightIn(min = 38.dp).clip(chipShape).background(GD.surfaceHigh).clickable(onClick = onAll), contentAlignment = Alignment.Center) {
            Text("查看全部", color = GD.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}

private val cardShape = RoundedCornerShape(12.dp)

private fun Series.plays(): String? = when {
    playCount >= 100_000_000L -> String.format(java.util.Locale.US, "%.1f亿播放", playCount / 1e8)
    playCount >= 10_000L -> "${playCount / 10_000}万播放"
    else -> null
}

/** 瀑布流大卡：封面 3:4 + 播放量 + 标题 + 最多三个标签 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BigCard(s: Series, rank: Int, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(cardShape).background(GD.surface).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f)) {
            Cover(s.cover, Modifier.fillMaxSize(), requestWidthPx = 540)
            s.plays()?.let {
                Row(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, GD.scrim)))
                        .padding(start = 10.dp, top = 24.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(Icons.Filled.Whatshot, contentDescription = null, tint = GD.onMedia, modifier = Modifier.size(13.dp))
                    Text(it, color = GD.onMedia, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
            if (rank > 0) Box(
                Modifier.heightIn(min = 26.dp).widthIn(min = 32.dp).background(if (rank <= 3) GD.accent else GD.surfaceHigh.copy(alpha = 0.92f), RoundedCornerShape(bottomEnd = GD.radius)).padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) { Text("$rank", color = if (rank <= 3) GD.onMedia else GD.text, fontSize = 15.sp, fontWeight = FontWeight.Black) }
        }
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(s.title ?: "", color = GD.text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val tags = remember(s.category) { (s.category ?: "").split(',', '，', '、', '/', '|', '·', ' ').map { it.trim() }.filter { it.isNotEmpty() }.take(3) }
            // 放得下几个就摆几个，不截成半截字
            if (tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), maxLines = 1) {
                tags.forEach { Text(it, color = GD.text2, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.background(GD.surfaceHigh, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 3.dp)) }
            }
        }
    }
}

/** 卡宽约 170：手机两列，展开的折叠屏和平板按宽度加列。头部（频道、筛选）跟着一起滚 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Waterfall(pages: Pages, showRank: Boolean = false, lead: (@Composable () -> Unit)? = null, header: @Composable () -> Unit) {
    val nav = LocalNav.current
    val insets = LocalTabInsets.current
    val scope = rememberCoroutineScope()
    val grid = rememberLazyStaggeredGridState()
    var refreshing by remember(pages) { mutableStateOf(false) }
    LaunchedEffect(pages) { if (pages.items.isEmpty()) pages.load() }
    PullToRefreshBox(refreshing, onRefresh = { scope.launch { refreshing = true; try { pages.load(reset = true) } finally { refreshing = false } } }, Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(end = insets.end)) {
            val gap: Dp = 10.dp
            val n = ((maxWidth - 32.dp + gap) / (170.dp + gap)).toInt().coerceAtLeast(2)
            val full = maxWidth
            LazyVerticalStaggeredGrid(
                StaggeredGridCells.Fixed(n), Modifier.fillMaxSize(), state = grid,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = insets.bottom + 24.dp),
                horizontalArrangement = Arrangement.spacedBy(gap), verticalItemSpacing = gap,
            ) {
                item(key = "header", span = StaggeredGridItemSpan.FullLine) {
                    // 频道条、标签条横滑要顶到屏幕边：头部按整屏宽排，抵掉网格的左右边距
                    Column(Modifier.bleed(full).padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { header() }
                }
                if (lead != null) item(key = "lead") { lead() }
                itemsIndexed(pages.items, key = { _, s -> s.seriesId }) { i, s ->
                    if (i >= pages.items.size - 6) LaunchedEffect(pages.items.size) { scope.launch { pages.load() } }
                    BigCard(s, if (showRank) i + 1 else 0) { nav.open(s.ref()) }
                }
                item(key = "footer", span = StaggeredGridItemSpan.FullLine) {
                    val failure = pages.error
                    Box(Modifier.fillMaxWidth()) {
                        when {
                            failure != null -> Box(Modifier.height(140.dp)) { ErrorBox(failure) { scope.launch { pages.load() } } }
                            pages.loading && !refreshing -> Box(Modifier.height(64.dp)) { Loading() }
                            pages.items.isEmpty() && !pages.more -> Text("没有符合条件的剧", color = GD.text3, fontSize = 13.sp, modifier = Modifier.align(Alignment.Center).padding(top = 40.dp))
                            else -> Spacer(Modifier.height(1.dp))
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.bleed(width: Dp): Modifier = layout { measurable, constraints ->
    val w = width.roundToPx()
    val p = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
    layout(constraints.maxWidth, p.height) { p.place((constraints.maxWidth - w) / 2, 0) }
}

@Composable
private fun SubPage(title: String, content: @Composable () -> Unit) {
    val nav = LocalNav.current
    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = GD.text) }
            Text(title, color = GD.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        content()
    }
}

/** 一行可横滑的选项，左边可带行名 */
@Composable
private fun Options(options: List<Pair<String, String>>, selected: String, label: String? = null, small: Boolean = true, onPick: (String) -> Unit) {
    if (options.isEmpty()) return
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (label != null) Text(label, color = GD.text3, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(start = 16.dp).widthIn(min = 30.dp))
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = if (label == null) 16.dp else 8.dp, end = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (id, name) -> ChipButton(name, id == selected, small) { onPick(id) } }
        }
    }
}

private val rankZones = listOf("all" to "全部", "human" to "真人剧", "comic_series_rank" to "漫剧", "ai_playlet" to "AI剧", "series_album" to "系列剧")

/** 排行榜：分区 × 榜。预约榜是还没上线的剧，只在「预约」入口里出现 */
@Composable
fun RankScreen(route: Route.Rank) {
    var zone by rememberSaveable { mutableStateOf(route.zone) }
    var board by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { rankZones.forEach { Discover.loadBoards(it.first) } }
    LaunchedEffect(zone) { Discover.loadBoards(zone) }
    fun visible(z: String) = Discover.boards[z].orEmpty().filter { it.id.contains("subscribe") == route.upcoming }
    val boards = visible(zone)
    val current = when {
        boards.any { it.id == board } -> board
        boards.isNotEmpty() -> boards.first().id
        route.upcoming -> "ranklist_subscribe"
        else -> HomeModel.heroBoard(if (zone == "all") "" else zone)
    }
    val pages = remember(zone, current) { PagesCache.get("rank|$zone|$current") { offset, session -> chunk(Api.rankIn(zone, current, offset, session), offset) } }
    SubPage(if (route.upcoming) "预约" else "排行榜") {
        key(zone, current) {
            Waterfall(pages, showRank = !route.upcoming) {
                Options(rankZones.filter { !route.upcoming || it.first == zone || visible(it.first).isNotEmpty() }, zone, small = false) { z ->
                    // 换分区尽量停在同名的榜
                    val name = boards.firstOrNull { it.id == current }?.name
                    zone = z; board = visible(z).firstOrNull { it.name == name }?.id ?: ""
                }
                if (!route.upcoming) Options(boards.map { it.id to it.name }, current) { board = it }
            }
        }
    }
}

/** 筛选：类型 → 排序（榜）→ 服务端给的各组条件，可以一起选 */
@Composable
fun FindScreen(route: Route.Find) {
    var zone by rememberSaveable { mutableStateOf("human") }
    var board by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf(mapOf<String, String>()) }
    LaunchedEffect(zone) { Discover.loadBoards(zone) }
    val boards = Discover.boards[zone].orEmpty().filter { !it.id.contains("subscribe") }
    val current = boards.firstOrNull { it.id == board } ?: boards.firstOrNull { route.fresh && it.name.contains("新") } ?: boards.firstOrNull()
    SubPage(if (route.fresh) "新剧" else "筛选") {
        if (current == null) { Loading(); return@SubPage }
        val chosen = picked.filter { (g, id) -> current.groups.any { it.name == g && it.items.any { i -> i.id == id } } }
        val pages = remember(zone, current.id, chosen) {
            PagesCache.get("find|$zone|${current.id}|${chosen.toSortedMap()}") { offset, session -> chunk(Api.filterPage(zone, current.id, chosen, offset, session), offset) }
        }
        Waterfall(pages) {
            Options(rankZones.filter { it.first != "series_album" }, zone, "类型") { z ->
                // 换类型：榜和条件的编号都不同，按名字对回去；对不上的清掉
                val name = current.name
                val names = chosen.mapNotNull { (g, id) -> current.groups.firstOrNull { it.name == g }?.items?.firstOrNull { it.id == id }?.let { g to it.name } }
                val next = Discover.boards[z].orEmpty()
                val b = next.firstOrNull { it.name == name } ?: next.firstOrNull()
                zone = z; board = b?.id ?: ""
                picked = names.mapNotNull { (g, n) -> b?.groups?.firstOrNull { it.name == g }?.items?.firstOrNull { it.name == n }?.let { g to it.id } }.toMap()
            }
            Options(boards.map { it.id to it.name }, current.id, "排序") { board = it }
            current.groups.forEach { g ->
                Options(listOf("" to "不限") + g.items.map { it.id to it.name }, chosen[g.name] ?: "", g.name) { id -> picked = if (id.isEmpty()) chosen - g.name else chosen + (g.name to id) }
            }
        }
    }
}
