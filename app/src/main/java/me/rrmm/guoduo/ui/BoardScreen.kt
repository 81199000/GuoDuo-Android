package me.rrmm.guoduo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ink.pengfei.lvguo.model.Series
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.data.readable
import me.rrmm.guoduo.data.ref

/** 一个榜 / 一个题材的全部剧：海报网格，滑到底接着拉。首页每行的「查看全部」和「类别」菜单里的题材都进这里 */
private class BoardModel(private val route: Route.Board) {
    val items = mutableStateListOf<Series>()
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var more by mutableStateOf(true)
    private var next = 0
    private var session = ""
    private val seen = HashSet<String>()
    /** 连着几页一条新的都没有就停，免得服务端一直说「还有」时空转 */
    private var emptyPages = 0

    suspend fun load() {
        if (loading || !more) return
        loading = true; error = null
        try {
            val source = HomeModel.otherSource(route.zone)
            val fresh: List<Series>
            if (source != null) {
                val page = Api.sourceBrowse(source, route.board, next + 1)
                fresh = page.items; more = page.more; next += 1
            } else {
                val res = if (route.group.isNotEmpty()) Api.themePage(route.zone, route.board, route.group, route.option, next, session)
                else Api.rankIn(route.zone, route.board, next, session)
                fresh = res.items; more = res.more; session = res.session
                next = if (res.next > next) res.next else next + res.items.size
            }
            val added = fresh.filter { !it.seriesId.isNullOrEmpty() && seen.add(it.seriesId) }
            items.addAll(added)
            emptyPages = if (added.isEmpty()) emptyPages + 1 else 0
            if (emptyPages >= 3) more = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e.readable()
        } finally {
            loading = false
        }
    }
}

@Composable
fun BoardScreen(route: Route.Board) {
    val nav = LocalNav.current
    val posture = LocalPosture.current
    val scope = rememberCoroutineScope()
    val model = remember(route) { BoardModel(route) }
    LaunchedEffect(model) { model.load() }

    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = GD.text) }
            Text(route.title, color = GD.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val failure = model.error
        when {
            model.items.isEmpty() && failure != null -> ErrorBox(failure) { scope.launch { model.load() } }
            model.items.isEmpty() && model.loading -> Loading()
            model.items.isEmpty() -> ErrorBox("这里暂时没有剧")
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(if (posture.roomy) 132.dp else 104.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(model.items, key = { _, s -> s.seriesId }) { i, s ->
                    if (i >= model.items.size - 6) LaunchedEffect(model.items.size) { model.load() }
                    BoxWithPoster(s) { nav.open(s.ref()) }
                }
                if (model.loading) item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.height(64.dp)) { Loading() } }
                if (failure != null) item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.height(96.dp)) { ErrorBox(failure) { scope.launch { model.load() } } }
                }
            }
        }
    }
}

/** 网格里的海报：宽度跟格子走，3:4 */
@Composable
internal fun BoxWithPoster(series: Series, onClick: () -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(3f / 4f)) {
        Poster(series.cover, series.title ?: "", maxWidth, onClick = onClick)
    }
}
