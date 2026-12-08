package me.rrmm.guoduo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ink.pengfei.lvguo.core.CoreBridge
import ink.pengfei.lvguo.store.Store
import kotlinx.coroutines.CancellationException
import me.rrmm.guoduo.BuildConfig
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.data.ref

@Composable
fun MineScreen() {
    val nav = LocalNav.current
    val posture = LocalPosture.current
    var favorites by remember { mutableStateOf<List<Store.Item>>(emptyList()) }
    var history by remember { mutableStateOf<List<Store.Item>>(emptyList()) }
    val cardWidth = if (posture.roomy) 136.dp else 108.dp

    LaunchedEffect(Unit) {
        try { favorites = Api.favorites(); history = Api.history() } catch (e: CancellationException) { throw e } catch (_: Throwable) { }
    }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Text("我的", color = GD.text, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 6.dp)) }
        item {
            SectionTitle("我的追剧")
            if (favorites.isEmpty()) Text("还没有追的剧。在剧集页点「追剧」会出现在这里。", color = GD.text3, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            else LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(favorites, key = { it.seriesId }) { item -> SeriesCard(item.ref(), cardWidth) { nav.open(item.ref()) } }
            }
        }
        item {
            SectionTitle("观看记录")
            if (history.isEmpty()) Text("看过的剧会出现在这里。", color = GD.text3, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            else LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(history, key = { it.seriesId }) { item ->
                    SeriesCard(item.ref(), cardWidth, sub = "看到第 ${item.lastEpisode.coerceAtLeast(1)} 集") {
                        nav.play(item.ref(), item.episodeIndex.coerceAtLeast(0), item.resumeMs())
                    }
                }
            }
        }
        item {
            Text(
                "果多 ${BuildConfig.VERSION_NAME} · 取源核心 ${CoreBridge.version().ifEmpty { "未启动" }}\n开源软件，GPL-3.0 协议",
                color = GD.text3, fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 28.dp),
            )
        }
    }
}
