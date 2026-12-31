package me.rrmm.guoduo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.VodApi
import me.rrmm.guoduo.data.VodItem
import me.rrmm.guoduo.data.VodSite
import me.rrmm.guoduo.data.VodStore
import me.rrmm.guoduo.data.sourceError
import me.rrmm.guoduo.player.ExternalPlayback

/** 片单内容：进详情再回来不重新加载 */
private class VodGrid {
    var items by mutableStateOf<List<VodItem>>(emptyList())
    var error by mutableStateOf<String?>(null)
    var loading by mutableStateOf(false)
    var page = 0
    var pages = 1
    var query: Pair<String, String>? = null
}
private val vodGrids = HashMap<String, VodGrid>()

/** 影视接口的全部影片：分类 + 搜索（同 iOS HGVodBrowser） */
@Composable
fun VodBrowserScreen(site: VodSite) {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var kind by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    val m = remember { vodGrids.getOrPut(site.id) { VodGrid() } }

    suspend fun more() {
        val q = m.query ?: return
        if (m.loading || m.page >= m.pages) return
        m.loading = true; m.error = null
        try {
            val p = VodApi.list(site, if (q.second.isEmpty()) q.first else "", m.page + 1, q.second)
            if (q != m.query) return
            val have = m.items.mapTo(HashSet()) { it.id }
            m.items = m.items + p.items.filter { have.add(it.id) }
            m.page++; m.pages = if (p.items.isEmpty()) m.page else p.pages
        } catch (e: CancellationException) { throw e } catch (e: Exception) { if (q == m.query) m.error = sourceError(e) }
        finally { if (q == m.query) m.loading = false }
    }
    LaunchedEffect(kind, search) {
        val q = kind to search.trim()
        if (m.query == q && m.items.isNotEmpty()) { m.loading = false; return@LaunchedEffect }
        if (search.isNotEmpty()) delay(500)
        m.query = q; m.items = emptyList(); m.page = 0; m.pages = 1; m.loading = false
        more()
    }
    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding().imePadding()) {
        PageBar(site.name) { }
        SourceField(search, "搜片名", Modifier.padding(horizontal = 16.dp)) { search = it }
        if (search.isEmpty() && site.kinds.isNotEmpty()) LazyRow(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf("" to site.firstKind) + site.kinds.map { it.id to it.name }) { (id, name) ->
                val on = id == kind
                Text(name, color = if (on) GD.accent else GD.text2, fontSize = 12.sp,
                    modifier = Modifier.clip(CircleShape).background(if (on) GD.accent.copy(alpha = 0.2f) else GD.surfaceHigh).clickable { kind = id }.padding(horizontal = 12.dp, vertical = 7.dp))
            }
        }
        LazyVerticalGrid(
            GridCells.Adaptive(104.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 14.dp, 16.dp, 40.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            items(m.items, key = { it.id }) { i ->
                if (i.id == m.items.lastOrNull()?.id) LaunchedEffect(m.items.size) { scope.launch { more() } }
                Column(Modifier.clickable { nav.vodDetail(i) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    VodCover(i.cover, Modifier.fillMaxWidth())
                    Text(i.title, color = GD.text, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (i.subtitle.isNotEmpty()) Text(i.subtitle, color = GD.text3, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().heightIn(min = 60.dp), contentAlignment = Alignment.Center) {
                    val e = m.error
                    if (e != null) TextButton({ scope.launch { more() } }) { Text("$e，点这里重试", color = GD.text2) }
                    else if (m.loading) CircularProgressIndicator(Modifier.size(24.dp), color = GD.text2, strokeWidth = 2.dp)
                    else if (m.items.isEmpty() && m.page > 0) Text("没有找到影片", color = GD.text3, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun VodCover(url: String, modifier: Modifier) {
    Box(modifier.aspectRatio(3f / 4f).clip(RoundedCornerShape(GD.radius)).background(GD.surfaceHigh), contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.Movie, null, tint = GD.text3)
        AsyncImage(url.ifEmpty { null }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** 一部片：线路 + 选集（同 iOS HGVodDetail） */
@Composable
fun VodDetailScreen(first: VodItem) {
    val nav = LocalNav.current
    var item by remember { mutableStateOf(first) }
    var line by rememberSaveable { mutableStateOf(VodStore.seen[first.id]?.line ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(version) {
        if (item.lines.isNotEmpty()) return@LaunchedEffect
        error = null
        val s = VodStore.site(item.site)
        if (s == null) { error = "这个片源已经删除"; return@LaunchedEffect }
        try { item = VodApi.detail(item, s) } catch (e: CancellationException) { throw e } catch (e: Exception) { error = sourceError(e) }
    }
    val l = item.lines.firstOrNull { it.name == line } ?: item.lines.firstOrNull()
    val seen = VodStore.seen[item.id]
    val wide: LazyGridSpan = { GridItemSpan(maxLineSpan) }
    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding()) {
        PageBar(item.title) { }
        LazyVerticalGrid(
            GridCells.Adaptive(84.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 40.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(span = wide) {
                Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    VodCover(item.cover, Modifier.width(112.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(item.title, color = GD.text, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
                        Text(listOf(item.kind, item.subtitle).filter { it.isNotEmpty() }.joinToString(" · "), color = GD.text2, fontSize = 13.sp)
                    }
                }
            }
            if (l == null) item(span = wide) {
                Box(Modifier.fillMaxWidth().height(200.dp)) { error?.let { ErrorBox(it) { version++ } } ?: Loading() }
            } else {
                val at = (seen?.episode ?: 0).coerceIn(0, l.episodes.lastIndex)
                item(span = wide) {
                    Box(Modifier.fillMaxWidth().height(46.dp).clip(CircleShape).background(GD.accent).clickable { nav.external(ExternalPlayback.vod(item, l, at)) }, contentAlignment = Alignment.Center) {
                        Text(if (seen == null) "播放" else if (l.episodes.size > 1) "继续看 ${l.episodes[at].name}" else "继续播放", color = GD.onMedia, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
                if (item.lines.size > 1) item(span = wide) {
                    Box {
                        Text("线路：${l.name} ▾", color = GD.text2, fontSize = 14.sp, modifier = Modifier.clip(CircleShape).clickable { menu = true }.padding(vertical = 10.dp, horizontal = 4.dp))
                        DropdownMenu(menu, { menu = false }) {
                            item.lines.forEach { x -> DropdownMenuItem({ Text(x.name, color = if (x.name == l.name) GD.accent else GD.text) }, onClick = { line = x.name; menu = false }) }
                        }
                    }
                }
                if (l.episodes.size > 1) itemsIndexed(l.episodes) { i, e ->
                    Box(Modifier.height(40.dp).clip(RoundedCornerShape(GD.radiusSmall)).background(GD.surfaceHigh).clickable { nav.external(ExternalPlayback.vod(item, l, i)) }.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                        Text(e.name, color = if (seen?.episode == i) GD.accent else GD.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
            }
            if (item.blurb.isNotEmpty()) item(span = wide) { Text(item.blurb, color = GD.text2, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 8.dp)) }
        }
    }
}

private typealias LazyGridSpan = androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan
