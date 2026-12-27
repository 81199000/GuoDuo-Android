package me.rrmm.guoduo.ui

import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import me.rrmm.guoduo.data.Review
import me.rrmm.guoduo.data.SeriesInfo
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.outlined.Download
import me.rrmm.guoduo.data.Offline
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ink.pengfei.lvguo.model.Episode
import ink.pengfei.lvguo.net.Authors
import ink.pengfei.lvguo.net.Repo
import ink.pengfei.lvguo.net.Session
import ink.pengfei.lvguo.store.Store
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.data.AuthorRef
import me.rrmm.guoduo.data.SeriesRef
import me.rrmm.guoduo.data.readable

/** 上次看到哪：这一集还剩 5 秒以上才接着播，否则从头。 */
fun Store.Item.resumeMs(): Long = if (durationMs > 0 && positionMs < durationMs - 5000) positionMs.toLong() else 0L

/** 剧详情。选季在本页原地切换（同 iOS HGDetailView），不往返回栈里再压一层 */
@Composable
fun DetailScreen(ref: SeriesRef) {
    var shown by remember(ref.id) { mutableStateOf(ref) }
    var seasonSeed by remember(ref.id) { mutableStateOf<List<Repo.Season>>(emptyList()) }
    key(shown.id) { DetailBody(shown, seasonSeed) { next, list -> seasonSeed = list; shown = next } }
}

@Composable
private fun DetailBody(ref: SeriesRef, seasonSeed: List<Repo.Season>, onSwitchSeason: (SeriesRef, List<Repo.Season>) -> Unit) {
    val nav = LocalNav.current
    val posture = LocalPosture.current
    val scope = rememberCoroutineScope()
    var detail by remember { mutableStateOf<Repo.Detail?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var watched by remember { mutableStateOf<Store.Item?>(null) }
    var picker by remember { mutableStateOf(false) }
    var favorite by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var info by remember { mutableStateOf<SeriesInfo?>(null) }
    var people by remember { mutableStateOf<Authors.People?>(null) }
    var seen by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var seasons by remember { mutableStateOf(seasonSeed) }
    var reviews by remember { mutableStateOf<List<Review>>(emptyList()) }
    var reviewTotal by remember { mutableStateOf(0L) }

    // 补充信息 / 选季 / 剧评：各自独立，哪个失败都不影响主体（同 iOS loadExtras）
    LaunchedEffect(ref.id) { info = runCatching { Api.seriesInfo(ref.id) }.getOrNull() }
    // 作者和演职员；登录 / 换号后重新核对关注状态
    LaunchedEffect(ref.id, Session.generation()) {
        try {
            val p = people ?: Api.people(ref.id).also { people = it }
            FollowStore.verify(listOfNotNull(p.author) + p.cast)
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { android.util.Log.w("GuoDuo", "演职员失败：${e.message}") }
    }
    LaunchedEffect(ref.id) {
        if (seasons.isEmpty()) {
            for (n in 0 until 3) {
                if (n > 0) kotlinx.coroutines.delay(2000)
                val list = runCatching { Api.seasons(ref.id) }.getOrNull() ?: continue
                if (list.size > 1) seasons = list.sortedBy { it.number }
                break
            }
        }
    }
    LaunchedEffect(ref.id) {
        runCatching { Api.reviews(ref.id, "") }.getOrNull()?.let { reviews = it.items; reviewTotal = it.total }
    }

    LaunchedEffect(ref.id, attempt) {
        error = null
        try {
            watched = Api.watched(ref.id)
            seen = Api.watchedEpisodes(ref.id)
            favorite = Api.isFavorite(ref.id)
            detail = Api.detail(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e.readable()
        }
    }

    val loaded = detail
    val full = SeriesRef(ref.id, loaded?.title?.takeIf { it.isNotEmpty() } ?: ref.title, loaded?.cover?.takeIf { it.isNotEmpty() } ?: ref.cover)
    val play: (Int) -> Unit = { index ->
        val last = watched
        nav.play(full, index, if (last != null && last.episodeIndex == index) last.resumeMs() else 0L)
    }
    val toggleFavorite: () -> Unit = {
        scope.launch {
            try { favorite = Api.toggleFavorite(full, loaded?.episodes?.firstOrNull()?.vid) } catch (e: CancellationException) { throw e } catch (_: Throwable) { }
        }
    }

    // 播放页双指左滑进来的，双指右滑回去（整页都认，选集网格的单指滚动不受影响）
    Column(Modifier.fillMaxSize().background(GD.bg).twoFingerSwipeClose(rightOnly = true) { nav.back() }.statusBarsPadding().navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = GD.text) }
            Spacer(Modifier.weight(1f))
            // 同 iOS：离线下载只放详情页，一次挑一批（全集 / 没看的 / 自选）
            val d = loaded
            if (d != null && d.episodes.isNotEmpty()) {
                val e = Offline.entry(full.id)
                IconButton(onClick = { picker = true }) {
                    Icon(
                        if (e != null && e.pendingCount == 0 && e.doneCount > 0) Icons.Filled.DownloadDone else Icons.Outlined.Download,
                        contentDescription = "下载", tint = if (e != null && e.pendingCount > 0) GD.accent else GD.text,
                    )
                }
            }
        }
        val d0 = loaded
        if (picker && d0 != null) OfflinePickerSheet(full, d0, watched?.episodeIndex?.takeIf { it in d0.episodes.indices }) { picker = false }
        when {
            loaded == null && error != null -> ErrorBox(error ?: "") { attempt++ }
            loaded == null -> Loading()
            posture.halfOpened || posture.wide -> TwoPane(
                first = {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        Header(full, loaded, watched, favorite, play, toggleFavorite)
                        Extras(full, loaded.intro, info, people, seasons, reviews, reviewTotal, onSwitchSeason, pad = true)
                    }
                },
                second = {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(52.dp),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) { episodes(loaded.episodes, watched?.episodeIndex ?: -1, seen, play) }
                },
            )
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(52.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    // 网格自己有 16dp 边距，头部内部不再加
                    Column {
                        Header(full, loaded, watched, favorite, play, toggleFavorite, pad = false)
                        Extras(full, loaded.intro, info, people, seasons, reviews, reviewTotal, onSwitchSeason, pad = false)
                        if (loaded.episodes.isNotEmpty()) Text("选集", color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp, bottom = 2.dp))
                    }
                }
                episodes(loaded.episodes, watched?.episodeIndex ?: -1, seen, play)
            }
        }
    }
}

private fun LazyGridScope.episodes(list: List<Episode>, current: Int, seen: Set<Int>, onPick: (Int) -> Unit) {
    if (list.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
        Text("这部剧暂时没有可播放的分集", color = GD.text2, fontSize = 14.sp, modifier = Modifier.padding(vertical = 24.dp))
    }
    itemsIndexed(list, key = { i, _ -> i }) { i, e -> EpisodeCell(e.index.takeIf { it > 0 } ?: (i + 1), i == current, i in seen) { onPick(i) } }
}

@Composable
fun EpisodeCell(number: Int, selected: Boolean, seen: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.aspectRatio(1.25f).clip(RoundedCornerShape(GD.radiusSmall))
            .background(if (selected) GD.accent else if (seen) GD.surface else GD.surfaceHigh).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text("$number", color = if (selected) GD.onMedia else if (seen) GD.watchedText else GD.text, fontSize = 14.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal) }
}

@Composable
private fun Header(
    ref: SeriesRef, detail: Repo.Detail, watched: Store.Item?, favorite: Boolean,
    play: (Int) -> Unit, toggleFavorite: () -> Unit, pad: Boolean = true,
) {
    val side = if (pad) 16.dp else 0.dp
    Row(Modifier.fillMaxWidth().padding(horizontal = side)) {
        Cover(ref.cover, Modifier.width(112.dp).aspectRatio(3f / 4f).clip(RoundedCornerShape(GD.radius)))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(ref.title, color = GD.text, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            val meta = listOfNotNull(
                detail.episodeCount.takeIf { it > 0 }?.let { "全 $it 集" },
                detail.rating.takeIf { it.isNotEmpty() && it != "0" }?.let { if (it.endsWith("分")) it else "$it 分" },
            ).joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, color = GD.text2, fontSize = 13.sp)
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = side, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val resume = watched?.episodeIndex?.takeIf { it in detail.episodes.indices }
        PillButton(
            if (resume != null) "继续看第 ${detail.episodes[resume].index.takeIf { it > 0 } ?: (resume + 1)} 集" else "播放",
            Icons.Filled.PlayArrow, GD.accent, Modifier.weight(1f), enabled = detail.episodes.isNotEmpty(),
        ) { play(resume ?: 0) }
        PillButton(if (favorite) "已追" else "追剧", if (favorite) Icons.Filled.Check else Icons.Filled.Add, GD.surfaceHigh, Modifier.weight(1f), onClick = toggleFavorite)
    }
}

private fun bigCount(n: Long): String = when {
    n >= 100_000_000 -> "%.1f亿".format(n / 1e8)
    n >= 10_000 -> "${n / 10_000}万"
    else -> "$n"
}

/** 详情补充区，排序同 iOS：信息 → 选季 → 介绍 → 剧评（之后是选集） */
@Composable
private fun Extras(
    ref: SeriesRef, intro: String, info: SeriesInfo?, people: Authors.People?, seasons: List<Repo.Season>, reviews: List<Review>, reviewTotal: Long,
    onSwitchSeason: (SeriesRef, List<Repo.Season>) -> Unit, pad: Boolean,
) {
    val nav = LocalNav.current
    val side = if (pad) 16.dp else 0.dp
    Column(Modifier.fillMaxWidth().padding(horizontal = side), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // 补充信息：热度 / 播放 / 在追 + 角标；主演；原著
        if (info != null) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                if (info.heat.isNotEmpty() && info.heat != "0") Stat(Icons.Filled.LocalFireDepartment, info.heat.let { if (it.endsWith("热度")) it else it + "热度" })
                if (info.plays > 0) Stat(Icons.Filled.PlayArrow, bigCount(info.plays) + "播放")
                if (info.followers > 0) Stat(Icons.Filled.Favorite, bigCount(info.followers) + "在追")
                if (info.badge.isNotEmpty()) Text(info.badge, color = GD.onMedia, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(GD.accent).padding(horizontal = 6.dp, vertical = 2.dp))
            }
            if (info.original.isNotEmpty()) Text(info.original, color = GD.text3, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // 作者：点名字进主页，右边直接关注
        val author = people?.author?.let { AuthorRef(it.id, it.name, it.avatar) } ?: info?.author
        if (author != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.weight(1f, fill = false).clip(RoundedCornerShape(50)).background(GD.surfaceHigh).clickable { nav.author(author) }.padding(start = 5.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(author.avatar, Modifier.size(26.dp).clip(CircleShape), requestWidthPx = 96)
                Spacer(Modifier.width(8.dp))
                Text(author.name, color = GD.text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "作者主页", tint = GD.text3, modifier = Modifier.size(18.dp))
            }
            FollowButton(author.id, author.name, FollowSize.Row)
        }
        if (!people?.cast.isNullOrEmpty()) CastRow(people!!.cast)
        else if (info != null && info.actors.isNotEmpty()) Text("演员：${info.actors}", color = GD.text3, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // 选季：原地切换；还没分集的季只标「待上线」
        if (seasons.size > 1) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("选季", color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                seasons.forEach { s ->
                    val on = s.id == ref.id
                    val pending = s.episodes == 0 && !on
                    Text(
                        if (pending) "第${s.number}季 待上线" else "第${s.number}季",
                        color = when { on -> GD.onMedia; pending -> GD.text3; else -> GD.text2 }, fontSize = 14.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) GD.accent else GD.surfaceHigh)
                            .clickable(enabled = !on && !pending) { onSwitchSeason(SeriesRef(s.id, s.title.ifEmpty { ref.title }, s.cover), seasons) }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }
        }
        // 介绍：默认 3 行，点开看全
        if (intro.isNotEmpty()) {
            var expanded by remember(ref.id) { mutableStateOf(false) }
            Text(intro, color = GD.text2, fontSize = 13.sp, lineHeight = 19.sp,
                maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded })
        }
        // 剧评：标题行整行可点进全部，下面露 2 条热评
        if (reviews.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth().clickable { nav.reviews(ref.id, ref.title) }, verticalAlignment = Alignment.CenterVertically) {
                Text("剧评", color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(6.dp))
                Text("$reviewTotal", color = GD.text3, fontSize = 14.sp)
                Spacer(Modifier.weight(1f))
                Text("全部", color = GD.text2, fontSize = 14.sp)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = GD.text3, modifier = Modifier.size(18.dp))
            }
            reviews.take(2).forEach { ReviewRow(it, lines = 3) }
        }
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun Stat(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = GD.text2, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(3.dp))
        Text(text, color = GD.text2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

/** 一条剧评：头像 / 昵称 / 评分 / 点赞 / 正文 */
@Composable
fun ReviewRow(r: Review, lines: Int = Int.MAX_VALUE) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Cover(r.avatar, Modifier.size(30.dp).clip(CircleShape), requestWidthPx = 96)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(r.user, color = GD.text2, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (r.score > 0) { Spacer(Modifier.width(6.dp)); Text("${r.score}分", color = GD.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.weight(1f))
                if (r.likes > 0) {
                    Icon(Icons.Outlined.ThumbUp, contentDescription = null, tint = GD.text3, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(2.dp))
                    Text(countText(r.likes), color = GD.text3, fontSize = 11.sp)
                }
            }
            Text(r.text, color = GD.text, fontSize = 14.sp, lineHeight = 20.sp, maxLines = lines, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** 全部剧评：往下滚自动续页 */
@Composable
fun ReviewsScreen(id: String, title: String) {
    val nav = LocalNav.current
    val rows = remember(id) { mutableStateListOf<Review>() }
    var total by remember(id) { mutableStateOf(0L) }
    var cursor by remember(id) { mutableStateOf("") }
    var more by remember(id) { mutableStateOf(true) }
    var loading by remember(id) { mutableStateOf(false) }
    var error by remember(id) { mutableStateOf<String?>(null) }
    suspend fun load() {
        if (loading || !more) return
        loading = true
        try {
            val page = Api.reviews(id, cursor)
            val seen = rows.mapTo(HashSet()) { it.id }
            rows.addAll(page.items.filter { seen.add(it.id) })
            if (page.total > 0) total = page.total
            cursor = page.next
            more = page.more && page.next.isNotEmpty() && page.items.isNotEmpty()
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { error = e.readable(); more = false } finally { loading = false }
    }
    LaunchedEffect(id) { load() }
    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding().navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = GD.text) }
            Text(if (total > 0) "剧评 $total" else "剧评", color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            if (error != null && rows.isEmpty()) item { Text(error ?: "", color = GD.text2, fontSize = 14.sp) }
            items(rows, key = { it.id }) { ReviewRow(it) }
            if (more) item {
                Box(Modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = GD.text2, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    LaunchedEffect(cursor) { load() }
                }
            }
        }
    }
}

@Composable
fun PillButton(text: String, icon: ImageVector, fill: Color, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val ink = if (!enabled) GD.text3 else if (fill == GD.accent) GD.onMedia else GD.text
    Row(
        modifier.height(44.dp).clip(RoundedCornerShape(GD.radius)).background(if (enabled) fill else GD.surface).clickable(enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = ink)
        Spacer(Modifier.width(4.dp))
        Text(text, color = ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
