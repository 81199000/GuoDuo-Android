package me.rrmm.guoduo.ui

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
import ink.pengfei.lvguo.net.Repo
import ink.pengfei.lvguo.store.Store
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.data.SeriesRef
import me.rrmm.guoduo.data.readable

/** 上次看到哪：这一集还剩 5 秒以上才接着播，否则从头。 */
fun Store.Item.resumeMs(): Long = if (durationMs > 0 && positionMs < durationMs - 5000) positionMs.toLong() else 0L

@Composable
fun DetailScreen(ref: SeriesRef) {
    val nav = LocalNav.current
    val posture = LocalPosture.current
    val scope = rememberCoroutineScope()
    var detail by remember { mutableStateOf<Repo.Detail?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var watched by remember { mutableStateOf<Store.Item?>(null) }
    var favorite by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(ref.id, attempt) {
        error = null
        try {
            watched = Api.watched(ref.id)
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
        val seen = watched
        nav.play(full, index, if (seen != null && seen.episodeIndex == index) seen.resumeMs() else 0L)
    }
    val toggleFavorite: () -> Unit = {
        scope.launch {
            try { favorite = Api.toggleFavorite(full, loaded?.episodes?.firstOrNull()?.vid) } catch (e: CancellationException) { throw e } catch (_: Throwable) { }
        }
    }

    // 播放页双指左滑进来的，双指右滑回去（整页都认，选集网格的单指滚动不受影响）
    Column(Modifier.fillMaxSize().background(GD.bg).twoFingerSwipeClose(rightOnly = true) { nav.back() }.statusBarsPadding().navigationBarsPadding()) {
        IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = GD.text) }
        when {
            loaded == null && error != null -> ErrorBox(error ?: "") { attempt++ }
            loaded == null -> Loading()
            posture.halfOpened || posture.wide -> TwoPane(
                first = {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        Header(full, loaded, watched, favorite, play, toggleFavorite)
                    }
                },
                second = {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(52.dp),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) { episodes(loaded.episodes, watched?.episodeIndex ?: -1, play) }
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
                    Column { Header(full, loaded, watched, favorite, play, toggleFavorite, pad = false) }
                }
                episodes(loaded.episodes, watched?.episodeIndex ?: -1, play)
            }
        }
    }
}

private fun LazyGridScope.episodes(list: List<Episode>, current: Int, onPick: (Int) -> Unit) {
    if (list.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
        Text("这部剧暂时没有可播放的分集", color = GD.text2, fontSize = 14.sp, modifier = Modifier.padding(vertical = 24.dp))
    }
    itemsIndexed(list, key = { i, _ -> i }) { i, e -> EpisodeCell(e.index.takeIf { it > 0 } ?: (i + 1), i == current) { onPick(i) } }
}

@Composable
fun EpisodeCell(number: Int, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.aspectRatio(1.25f).clip(RoundedCornerShape(GD.radiusSmall))
            .background(if (selected) GD.accent else GD.surfaceHigh).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text("$number", color = GD.text, fontSize = 14.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal) }
}

@Composable
private fun Header(
    ref: SeriesRef, detail: Repo.Detail, watched: Store.Item?, favorite: Boolean,
    play: (Int) -> Unit, toggleFavorite: () -> Unit, pad: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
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
                detail.heatText.takeIf { it.isNotEmpty() },
                detail.hotTag.takeIf { it.isNotEmpty() },
            ).joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, color = GD.text2, fontSize = 13.sp)
            if (detail.actors.isNotEmpty()) Text(detail.actors.joinToString(" / "), color = GD.text3, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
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
    if (detail.intro.isNotEmpty()) {
        Text(
            detail.intro, color = GD.text2, fontSize = 13.sp, lineHeight = 19.sp,
            maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(horizontal = side).padding(bottom = 14.dp),
        )
    }
}

@Composable
fun PillButton(text: String, icon: ImageVector, fill: Color, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        modifier.height(44.dp).clip(RoundedCornerShape(GD.radius)).background(if (enabled) fill else GD.surface).clickable(enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (enabled) GD.text else GD.text3)
        Spacer(Modifier.width(4.dp))
        Text(text, color = if (enabled) GD.text else GD.text3, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
