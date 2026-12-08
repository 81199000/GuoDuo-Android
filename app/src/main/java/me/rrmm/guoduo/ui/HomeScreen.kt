package me.rrmm.guoduo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ink.pengfei.lvguo.model.Series
import ink.pengfei.lvguo.net.Repo
import ink.pengfei.lvguo.store.Store
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.data.readable
import me.rrmm.guoduo.data.ref

/** 首页数据放在界面外：切到别的页再回来不重新加载。 */
object HomeModel {
    data class Row(val items: List<Series> = emptyList(), val loading: Boolean = false, val error: String? = null)

    val boards = listOf("热播榜" to Repo.BOARD_HOT, "推荐榜" to Repo.BOARD_RECOMMEND, "新剧榜" to Repo.BOARD_NEW)
    val rows = mutableStateMapOf<String, Row>()
    var history by mutableStateOf<List<Store.Item>>(emptyList())

    suspend fun load(board: String, force: Boolean = false) {
        val now = rows[board]
        if (now != null && (now.loading || (!force && now.items.isNotEmpty()))) return
        rows[board] = Row(now?.items ?: emptyList(), loading = true)
        rows[board] = try {
            Row(Api.rank(board))
        } catch (e: CancellationException) {
            rows[board] = Row(now?.items ?: emptyList()); throw e
        } catch (e: Throwable) {
            Row(now?.items ?: emptyList(), error = e.readable())
        }
    }

    suspend fun loadHistory() {
        history = try { Api.history() } catch (e: CancellationException) { throw e } catch (_: Throwable) { emptyList() }
    }
}

@Composable
fun HomeScreen() {
    val nav = LocalNav.current
    val posture = LocalPosture.current
    val scope = rememberCoroutineScope()
    val cardWidth = if (posture.roomy) 136.dp else 108.dp

    LaunchedEffect(Unit) {
        HomeModel.loadHistory()
        HomeModel.boards.forEach { (_, board) -> launch { HomeModel.load(board) } }
    }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "top") {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("果多", color = GD.text, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = {
                    scope.launch { HomeModel.loadHistory() }
                    HomeModel.boards.forEach { (_, board) -> scope.launch { HomeModel.load(board, force = true) } }
                }) { Icon(Icons.Filled.Refresh, contentDescription = "刷新", tint = GD.text2) }
            }
        }
        if (HomeModel.history.isNotEmpty()) {
            item(key = "history") {
                SectionTitle("继续观看")
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(HomeModel.history, key = { it.seriesId }) { item ->
                        SeriesCard(item.ref(), cardWidth, sub = "看到第 ${item.lastEpisode.coerceAtLeast(1)} 集") {
                            nav.play(item.ref(), item.episodeIndex.coerceAtLeast(0), item.positionMs.toLong())
                        }
                    }
                }
            }
        }
        HomeModel.boards.forEach { (title, board) ->
            item(key = board) {
                val row = HomeModel.rows[board] ?: HomeModel.Row(loading = true)
                SectionTitle(title)
                when {
                    row.items.isNotEmpty() -> LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        itemsIndexed(row.items, key = { _, s -> s.seriesId }) { i, s ->
                            SeriesCard(s.ref(), cardWidth, sub = s.epText(), rank = if (board == Repo.BOARD_HOT) i + 1 else 0) { nav.open(s.ref()) }
                        }
                    }
                    row.error != null -> Box(Modifier.fillMaxWidth().height(160.dp)) {
                        ErrorBox(row.error) { scope.launch { HomeModel.load(board, force = true) } }
                    }
                    else -> Box(Modifier.fillMaxWidth().height(160.dp)) { Loading() }
                }
            }
        }
    }
}
