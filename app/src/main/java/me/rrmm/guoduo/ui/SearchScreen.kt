package me.rrmm.guoduo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import ink.pengfei.lvguo.net.OtherSources
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed as listItemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ink.pengfei.lvguo.App
import ink.pengfei.lvguo.model.Series
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.data.Suggestion
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import me.rrmm.guoduo.data.readable
import me.rrmm.guoduo.data.ref

object SearchModel {
    var text by mutableStateOf("")
    /** 已经搜出结果的那个词；空 = 还没搜 */
    var query by mutableStateOf("")
    val results = mutableStateListOf<Series>()
    var suggestions by mutableStateOf<List<Suggestion>>(emptyList())
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    /** 搜哪个片源：空 = 红果，另外是西饭 / 河马 */
    var source by mutableStateOf("")
    private var page by mutableIntStateOf(0)
    private var more = false
    /** 最近搜索：最多 12 条，新的在前。存法跟电视版一样（偏好里的一个 JSON 数组） */
    val history = mutableStateListOf<String>().apply {
        try {
            val saved = org.json.JSONArray(App.prefs().getString(HISTORY_KEY, "[]"))
            for (i in 0 until saved.length()) add(saved.getString(i))
        } catch (_: Throwable) { }
    }
    private const val HISTORY_KEY = "search_history"

    private fun saveHistory() { App.prefs().edit().putString(HISTORY_KEY, org.json.JSONArray(history.toList()).toString()).apply() }
    private fun remember(word: String) {
        if (word.contains("://")) return   // 没认出来的链接不记
        history.remove(word); history.add(0, word)
        while (history.size > 12) history.removeAt(history.size - 1)
        saveHistory()
    }
    /** 传 null = 全清 */
    fun forget(word: String?) { if (word == null) history.clear() else history.remove(word); saveHistory() }

    fun clear() { text = ""; query = ""; results.clear(); error = null; suggestions = emptyList() }

    /** 粘进来的链接没认出是哪部剧：停在这个词上给个说明，不拿整条链接去搜（搜了只会报服务出错） */
    fun missedLink(link: String) { text = link; query = link; results.clear(); error = null; suggestions = emptyList(); more = false }

    suspend fun search(word: String) {
        val q = word.trim()
        if (q.isEmpty()) return
        text = q; query = q; results.clear(); page = 0; more = true; suggestions = emptyList()
        remember(q)
        next()
    }

    suspend fun next() {
        if (loading || !more || query.isEmpty()) return
        loading = true; error = null
        try {
            val known = results.mapTo(HashSet()) { it.seriesId }
            val fresh: List<Series>
            if (source.isEmpty()) {
                val result = Api.search(query, page + 1)
                page = result.number.coerceAtLeast(page + 1)
                fresh = result.items.filter { known.add(it.seriesId) }
                more = result.more && fresh.isNotEmpty()
            } else {
                val result = Api.sourceSearch(source, query, page + 1)
                page += 1
                fresh = result.items.filter { known.add(it.seriesId) }
                more = result.more && fresh.isNotEmpty()
            }
            results.addAll(fresh)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e.readable()
        } finally {
            loading = false
        }
    }
}

private val sources = listOf("" to "红果", OtherSources.XIFAN to "西饭", OtherSources.HEMA to "河马")

/** 搜索页，排法同 iOS：胶囊搜索框 → 片源三选一 → 没输入时「热门搜索」一行横滑 +「为你推荐」列表 */
@Composable
fun SearchScreen() {
    val nav = LocalNav.current
    val posture = LocalPosture.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val submit: (String) -> Unit = { word ->
        keyboard?.hide(); focus.clearFocus()
        scope.launch {
            // 粘的是红果分享链接 / 口令：直接打开那部剧，认不出来再当普通词搜（同 iOS）
            val q = word.trim()
            val shared = if (q.contains("http") || q.contains("hongguo") || q.contains("红果")) Api.resolveShare(q) else null
            when {
                shared != null -> { SearchModel.clear(); nav.open(shared) }
                q.contains("://") -> SearchModel.missedLink(q)
                else -> SearchModel.search(word)
            }
        }
    }
    val model = SearchModel
    val home = HomeModel

    // 联想词：停手 250 毫秒再查；只有红果有联想
    LaunchedEffect(model.text, model.source) {
        val typed = model.text.trim()
        if (model.source.isNotEmpty() || typed.isEmpty() || typed == model.query) { model.suggestions = emptyList(); return@LaunchedEffect }
        delay(250)
        model.suggestions = try { Api.suggest(typed).filter { it.word != "热搜" } } catch (e: CancellationException) { throw e } catch (_: Throwable) { emptyList() }
    }
    LaunchedEffect(Unit) { home.load("all", "ranklist_hot_search_sc"); home.load("all", "ranklist_hot_sc") }

    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding().imePadding().padding(end = LocalTabInsets.current.end), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp).fillMaxWidth().height(42.dp).background(GD.surface, CircleShape).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = GD.text3, modifier = Modifier.size(20.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (model.text.isEmpty()) Text("剧名 / 演员 / 题材 / 分享链接", color = GD.text3, fontSize = 16.sp, maxLines = 1)
                BasicTextField(
                    value = model.text, onValueChange = { model.text = it }, singleLine = true,
                    textStyle = TextStyle(color = GD.text, fontSize = 16.sp), cursorBrush = SolidColor(GD.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit(model.text) }),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "搜索框" },
                )
            }
            if (model.text.isNotEmpty()) Icon(
                Icons.Filled.Cancel, contentDescription = "清空", tint = GD.text3,
                modifier = Modifier.size(20.dp).clip(CircleShape).clickable { model.clear() },
            )
        }
        // 片源三选一（分段控件）
        Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(34.dp).background(GD.surface, RoundedCornerShape(9.dp)).padding(2.dp)) {
            sources.forEach { (id, name) ->
                val on = model.source == id
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(7.dp)).background(if (on) GD.surfaceHigh else Color.Transparent)
                        .clickable { if (!on) { model.source = id; if (model.query.isNotEmpty()) scope.launch { model.search(model.query) } } },
                    contentAlignment = Alignment.Center,
                ) { Text(name, color = if (on) GD.text else GD.text2, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal) }
            }
        }
        when {
            model.suggestions.isNotEmpty() && model.text.trim() != model.query -> LazyColumn(Modifier.fillMaxSize()) {
                items(model.suggestions) { item ->
                    val series = item.series
                    if (series == null) {
                        Row(Modifier.fillMaxWidth().clickable { submit(item.word) }.padding(horizontal = 20.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            // 跟带封面的行左边对齐：图标占封面那么宽
                            Box(Modifier.width(38.dp), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Search, contentDescription = null, tint = GD.text3, modifier = Modifier.size(18.dp)) }
                            Text(item.word, color = GD.text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        // 这个词就是一部剧：带封面和集数，点了直接进详情，不用再从结果里找一遍
                        Row(
                            Modifier.fillMaxWidth().clickable { keyboard?.hide(); focus.clearFocus(); nav.open(series) }.padding(horizontal = 20.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Cover(series.cover, Modifier.size(38.dp, 50.dp).clip(RoundedCornerShape(5.dp)), requestWidthPx = 160)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(item.word, color = GD.text, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (item.episodes > 0) "共 ${item.episodes} 集" else "短剧", color = GD.text3, fontSize = 12.sp, maxLines = 1)
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = GD.text3, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
            model.query.isEmpty() && model.source.isEmpty() -> Idle(submit)
            model.results.isNotEmpty() -> LazyVerticalGrid(
                columns = GridCells.Adaptive(if (posture.roomy) 132.dp else 104.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp + LocalTabInsets.current.bottom),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(model.results, key = { _, s -> s.seriesId }) { i, s ->
                    if (i >= model.results.size - 4) LaunchedEffect(model.results.size) { model.next() }
                    SeriesCard(s.ref(), null, sub = s.epText()) { nav.open(s.ref()) }
                }
                if (model.loading) item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.height(64.dp)) { Loading() } }
                model.error?.let { message ->
                    item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.height(96.dp)) { ErrorBox(message) { scope.launch { model.next() } } } }
                }
            }
            model.loading -> Loading()
            model.error != null -> ErrorBox(model.error ?: "") { scope.launch { model.search(model.query) } }
            model.query.contains("://") -> ErrorBox("没认出这个链接，换一条红果的分享链接试试")
            model.query.isNotEmpty() -> ErrorBox("没有搜到「${model.query}」")
            else -> ErrorBox("搜索${sources.first { it.first == model.source }.second}")
        }
    }
}

/** 没输入时：最近搜索（可单条删）+ 热门搜索（热搜榜前 10，点了直接搜）+ 为你推荐（左封面 / 中剧名 / 右播放） */
@Composable
private fun Idle(submit: (String) -> Unit) {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val hot = (HomeModel.rows["all|ranklist_hot_search_sc"] ?: emptyList()).take(10)
    val rec = HomeModel.rows["all|ranklist_hot_sc"]
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp + LocalTabInsets.current.bottom), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (SearchModel.history.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("最近搜索", color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("清空", color = GD.text3, fontSize = 14.sp, modifier = Modifier.clip(CircleShape).clickable { SearchModel.forget(null) }.padding(horizontal = 8.dp, vertical = 2.dp))
                }
            }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SearchModel.history, key = { it }) { word ->
                        Row(Modifier.height(32.dp).widthIn(max = 220.dp).clip(CircleShape).background(GD.surface), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                word, color = GD.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false).clickable { submit(word) }.padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
                            )
                            Icon(
                                Icons.Filled.Close, contentDescription = "删除 $word", tint = GD.text3,
                                modifier = Modifier.clip(CircleShape).clickable { SearchModel.forget(word) }.padding(horizontal = 8.dp, vertical = 9.dp).size(14.dp),
                            )
                        }
                    }
                }
            }
        }
        if (hot.isNotEmpty()) {
            item { Text("热门搜索", color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 16.dp, top = 6.dp)) }
            // 一行横滑：不占竖向空间，「为你推荐」留在首屏
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listItemsIndexed(hot) { i, s ->
                        Row(
                            Modifier.height(32.dp).widthIn(max = 220.dp).clip(CircleShape).background(GD.surface).clickable { submit(s.title ?: "") }.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text("${i + 1}", color = if (i < 3) GD.accent else GD.text3, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(s.title ?: "", color = GD.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        item { Text("为你推荐", color = GD.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 10.dp)) }
        if (rec == null) item { Box(Modifier.fillMaxWidth().height(120.dp)) { Loading() } }
        items(rec ?: emptyList(), key = { it.seriesId }) { s ->
            Row(Modifier.fillMaxWidth().clickable { nav.open(s.ref()) }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Cover(s.cover, Modifier.size(66.dp, 88.dp).clip(RoundedCornerShape(6.dp)), requestWidthPx = 240)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(s.title ?: "", color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val sub = listOf(s.playText(), s.epText()).filter { it.isNotEmpty() }.joinToString(" · ")
                    if (sub.isNotEmpty()) Text(sub, color = GD.text3, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(
                    Icons.Outlined.PlayCircle, contentDescription = "播放 ${s.title ?: ""}", tint = GD.text,
                    modifier = Modifier.size(38.dp).clip(CircleShape).clickable {
                        scope.launch {
                            val seen = try { Api.watched(s.seriesId ?: "") } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
                            nav.play(s.ref(), seen?.episodeIndex?.coerceAtLeast(0) ?: 0, seen?.resumeMs() ?: 0L)
                        }
                    },
                )
            }
        }
    }
}
