package me.rrmm.guoduo.ui

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.compose.material.icons.outlined.AirplanemodeActive
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import me.rrmm.guoduo.data.Offline
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import ink.pengfei.lvguo.net.Session
import ink.pengfei.lvguo.net.Account
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ink.pengfei.lvguo.store.Store
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.rrmm.guoduo.R
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.data.SeriesRef
import me.rrmm.guoduo.data.ref

private enum class Shelf(val label: String, val key: String, val empty: String) {
    History("历史", "history", "还没有观看记录"),
    Favorites("收藏", "fav", "还没有收藏"),
    Likes("点赞", "like", "还没有点赞"),
}

private enum class HistoryFilter(val label: String) { All("全部"), Ten("看10集以上") }

/** 书架里的一格。keys = 删的时候要删哪几条（点赞按集记，一部剧可能有好几条） */
private class Cell(val ref: SeriesRef, val sub: String, val history: Store.Item?, val keys: List<String>)

/**
 * 「我的」，排法同 iOS HGMineView：头部 → 快捷入口横排 → 历史 / 收藏 / 点赞 三个页签 + 网格 → 品牌页脚。
 * 安卓版还没做红果账号登录，所以没有登录入口和「预约」页签，记录只存在这台设备上。
 */
@Composable
fun MineScreen() {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var favorites by remember { mutableStateOf<List<Store.Item>>(emptyList()) }
    var history by remember { mutableStateOf<List<Store.Item>>(emptyList()) }
    var likes by remember { mutableStateOf<List<Store.Item>>(emptyList()) }
    var cache by remember { mutableStateOf<Long?>(null) }
    var shelf by rememberSaveable { mutableStateOf(Shelf.History) }
    var filter by rememberSaveable { mutableStateOf(HistoryFilter.All) }
    var managing by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(shelf, filter) { expanded = false }
    var version by remember { mutableIntStateOf(0) }
    var loggedIn by remember { mutableStateOf(Session.loggedIn()) }
    var profile by remember { mutableStateOf(Session.profile()) }
    DisposableEffect(Unit) {
        val watcher = Runnable { loggedIn = Session.loggedIn(); profile = Session.profile(); version++ }
        Session.listen(watcher)
        // 云端历史 / 收藏晚于本页拉回来时（刚开 App 登录态还在恢复），拉完重读一次，不再空白
        val library = Store.Listener { version++ }
        Store.listen(library)
        onDispose { Session.unlisten(watcher); Store.unlisten(library) }
    }
    // 登录着就去拉一次资料（头像、昵称），失败不打扰
    LaunchedEffect(loggedIn) {
        if (loggedIn) try { profile = withContext(Dispatchers.IO) { Account.profile() } } catch (e: CancellationException) { throw e } catch (_: Throwable) { }
    }

    ReloadShelvesWithLibrary()
    LaunchedEffect(version) {
        try { favorites = Api.favorites(); history = Api.history(); likes = Api.likes(); cache = Api.cacheBytes(context) }
        catch (e: CancellationException) { throw e } catch (_: Throwable) { }
    }

    // 点赞按「哪一集」记（id = 剧#集）：书架上按剧合成一格
    val likedSeries = likes.groupBy { it.seriesId.substringBefore('#') }
    val cells: List<Cell> = when (shelf) {
        Shelf.History -> history.filter { filter == HistoryFilter.All || it.lastEpisode >= 10 }.map {
            Cell(it.ref(), if (it.episodeCount > 0) "${it.lastEpisode.coerceAtLeast(1)}集/${it.episodeCount}集" else "看到第 ${it.lastEpisode.coerceAtLeast(1)} 集", it, listOf(it.seriesId))
        }
        Shelf.Favorites -> favorites.map { Cell(it.ref(), if (it.episodeCount > 0) "全${it.episodeCount}集" else "", null, listOf(it.seriesId)) }
        Shelf.Likes -> likedSeries.map { (id, rows) -> Cell(SeriesRef(id, rows.first().title ?: "", rows.first().cover ?: ""), "赞了 ${rows.size} 集", null, rows.map { it.seriesId }) }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding().padding(end = LocalTabInsets.current.end)) {
        // 封面宽约 110（外屏一排 3 个），列数按宽度自适应
        val columns = (((maxWidth - 32.dp + 10.dp) / 120.dp).toInt()).coerceAtLeast(3)
        val quickPerRow = if (LocalPosture.current.wide) 4 else 2
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp + LocalTabInsets.current.bottom),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).then(if (loggedIn) Modifier else Modifier.clickable { nav.login() }),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(Modifier.size(60.dp).clip(if (loggedIn && profile.avatar.isNotEmpty()) CircleShape else RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                            if (loggedIn && profile.avatar.isNotEmpty()) Cover(profile.avatar, Modifier.fillMaxSize())
                            else Image(painterResource(R.drawable.launcher_mark_source), contentDescription = null, modifier = Modifier.requiredSize(90.dp))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(if (loggedIn) profile.name.ifEmpty { "红果用户" } else "登录红果账号", color = GD.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (loggedIn) (if (profile.signature.isNotEmpty()) profile.signature else "已登录 · 记录同步到红果账号")
                                else if (Session.wasExpired()) "登录已过期，点这里重新登录" else "登录后同步观看记录和收藏",
                                color = GD.text3, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!loggedIn) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = GD.text3, modifier = Modifier.size(22.dp))
                        // 同 iOS：右上角「遥控」进电视遥控器
                        Icon(
                            Icons.Filled.SettingsRemote, contentDescription = "遥控", tint = GD.text,
                            modifier = Modifier.clip(CircleShape).background(GD.surface).clickable { nav.remote() }.padding(9.dp).size(22.dp),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                        Stat(history.size, "历史"); Stat(favorites.size, "追剧"); Stat(likedSeries.size, "点赞")
                    }
                    // 同 iOS：一整块四格均分（离线 / 下载 / 储存 / 设置），追剧和预约跟下面页签重复已去掉，反馈收进设置
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(GD.radius + 4.dp)).background(GD.surface)) {
                        val off = Offline.mode
                        Quick(if (off) Icons.Filled.AirplanemodeActive else Icons.Outlined.AirplanemodeActive, "离线",
                            if (off) "${Offline.playable.size} 部可看" else "飞行模式看", on = off, desc = "离线播放模式") { Offline.switchMode(!off) }
                        val busy = Offline.all.sumOf { it.pendingCount }
                        Quick(Icons.Outlined.Download, "下载", if (busy > 0) "$busy 集下载中" else if (Offline.all.isEmpty()) "管理离线" else Offline.sizeText(), desc = "离线下载管理") { nav.offline() }
                        Quick(Icons.Outlined.Storage, "储存", cache?.let { "缓存 ${bytesText(it)}" } ?: "清理缓存") { nav.storage() }
                        val unread = me.rrmm.guoduo.data.Feedback.unreadCount
                        val news = me.rrmm.guoduo.data.Notices.unread
                        Quick(Icons.Outlined.Settings, "设置", if (unread > 0) "反馈有进度" else if (news > 0) "有新通知" else "播放 / 关于", dot = unread + news > 0) { nav.settings() }
                    }
                    // 同 iOS：我的片源（自己添加的直播源、NAS 影库）
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(GD.radius + 4.dp)).background(GD.surface).clickable { nav.sources() }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Outlined.LiveTv, null, tint = GD.text, modifier = Modifier.size(24.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("我的片源", color = GD.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("自己添加的直播源、NAS 影库", color = GD.text3, fontSize = 11.sp)
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = GD.text3, modifier = Modifier.size(20.dp))
                    }
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(22.dp), modifier = Modifier.padding(top = 6.dp)) {
                        Shelf.entries.forEach { t ->
                            val on = t == shelf
                            Text(
                                t.label, color = if (on) GD.text else GD.text2, fontSize = if (on) 17.sp else 15.sp,
                                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { shelf = t; managing = false }.padding(vertical = 4.dp),
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (shelf == Shelf.History) HistoryFilter.entries.forEach { f ->
                            val on = f == filter
                            Text(
                                f.label, color = if (on) GD.accent else GD.text2, fontSize = 12.sp,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (on) GD.accent.copy(alpha = 0.2f) else GD.surfaceHigh)
                                    .clickable { filter = f }.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (cells.isNotEmpty() || managing) Text(
                            if (managing) "完成" else "管理", color = GD.text, fontSize = 12.sp,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { managing = !managing }.padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            if (cells.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(if (HomeModel.shelvesReady || shelf == Shelf.Likes) shelf.empty else "正在同步云端记录…", color = GD.text3, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp))
            }
            // 同 iOS：默认只摆最近 6 部，其余折起来；管理时全显示
            val folded = !managing && !expanded && cells.size > FOLD_LIMIT
            items(if (folded) cells.take(FOLD_LIMIT) else cells, key = { "${shelf.key}:${it.ref.id}" }) { cell ->
                Column(
                    Modifier.clickable {
                        if (managing) scope.launch {
                            try { cell.keys.forEach { Api.remove(shelf.key, it) } } catch (e: CancellationException) { throw e } catch (_: Throwable) { }
                            version++
                        } else {
                            val seen = cell.history
                            if (seen != null) nav.play(cell.ref, seen.episodeIndex.coerceAtLeast(0), seen.resumeMs()) else nav.open(cell.ref)
                        }
                    },
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box {
                        Cover(cell.ref.cover, Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(GD.radius)))
                        if (managing) Icon(
                            Icons.Filled.RemoveCircle, contentDescription = "删除 ${cell.ref.title}", tint = GD.accent,
                            modifier = Modifier.padding(4.dp).size(24.dp).background(GD.onMedia, CircleShape),
                        )
                    }
                    Text(cell.ref.title, color = GD.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (cell.sub.isNotEmpty()) Text(cell.sub, color = GD.text3, fontSize = 11.sp, maxLines = 1)
                }
            }
            if (!managing && cells.size > FOLD_LIMIT) item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { expanded = !expanded }.padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (expanded) "收起" else "展开全部 ${cells.size} 部", color = GD.text2, fontSize = 13.sp)
                    Icon(if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, tint = GD.text2, modifier = Modifier.size(18.dp))
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { BrandFooter(Modifier.padding(top = 20.dp)) }
        }
    }
}

@Composable
private fun Stat(count: Int, title: String) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("$count", color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text(title, color = GD.text2, fontSize = 12.sp, modifier = Modifier.padding(bottom = 2.dp))
    }
}

private const val FOLD_LIMIT = 6

@Composable
private fun RowScope.Quick(icon: ImageVector, title: String, sub: String, on: Boolean = false, dot: Boolean = false, desc: String = title, onClick: () -> Unit) {
    val tint = if (on) GD.accent else GD.text
    Column(
        Modifier.weight(1f).clickable(onClick = onClick).padding(vertical = 11.dp, horizontal = 2.dp).semantics(mergeDescendants = true) { contentDescription = desc },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box {
            Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
            if (dot) Box(Modifier.align(Alignment.TopEnd).size(7.dp).background(GD.accent, CircleShape))
        }
        Text(title, color = tint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(sub, color = if (on) GD.accent.copy(alpha = 0.8f) else GD.text3, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

fun bytesText(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format("%.1f GB", bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> String.format("%.1f MB", bytes / (1L shl 20).toDouble())
    else -> "${bytes / 1024} KB"
}

/** 页脚：图标 + 一句话介绍 + 片源说明（同 iOS HGBrandFooter） */
@Composable
fun BrandFooter(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.launcher_mark_source), contentDescription = null, modifier = Modifier.requiredSize(84.dp))
        }
        Text("果多", color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text("红果短剧客户端，同一个安装包适配直板机、折叠屏和平板。开源免费，非官方。", color = GD.text2, fontSize = 12.sp, lineHeight = 17.sp, textAlign = TextAlign.Center)
        Text("片源来自红果 / 西饭 / 河马公开接口，接口变化时可能失效。仅供个人学习使用。", color = GD.text3, fontSize = 11.sp, lineHeight = 16.sp, textAlign = TextAlign.Center)
    }
}
