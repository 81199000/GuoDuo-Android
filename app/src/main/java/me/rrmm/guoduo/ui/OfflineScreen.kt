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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ink.pengfei.lvguo.net.Repo
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.Offline
import me.rrmm.guoduo.data.SeriesRef

/**
 * 详情页「下载」（同 iOS HGOfflinePicker）：一次挑一批——全集 / 没看的（从看到那集起往后）/ 自选。
 * 上面显示这部已下好的、在下的、失败的。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflinePickerSheet(ref: SeriesRef, detail: Repo.Detail, watched: Int?, onClose: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = GD.panel, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) { OfflinePicker(ref, detail, watched) }
}

@Composable
private fun OfflinePicker(ref: SeriesRef, detail: Repo.Detail, watched: Int?) {
    var custom by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(setOf<Int>()) }
    val entry = Offline.entry(ref.id)
    fun stateOf(i: Int) = detail.episodes.getOrNull(i)?.vid?.let { v -> entry?.items?.firstOrNull { it.vid == v }?.state }
    fun todo(list: List<Int>) = list.filter { stateOf(it).let { s -> s == null || s is Offline.State.Failed } }
    val all = detail.episodes.indices.toList()
    val from = watched ?: 0
    val unwatched = all.filter { it >= from }
    fun enqueue(list: List<Int>) = Offline.enqueue(ref.id, detail.title.ifEmpty { ref.title }, detail.cover.ifEmpty { ref.cover }, detail, list)

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("下载到本机", color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterHorizontally))
        if (entry != null) SeriesStatus(entry)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(Triple("全集", "${all.size} 集", all), Triple("没看的", (watched?.let { "第 ${it + 1} 集起 · " } ?: "还没看过 · ") + "${unwatched.size} 集", unwatched)).forEach { (t, sub, eps) ->
                val left = todo(eps)
                OptionCard(t, if (left.isEmpty() && eps.isNotEmpty()) "都下好了" else if (left.size < eps.size) "还差 ${left.size} 集" else sub, on = false,
                    enabled = left.isNotEmpty(), modifier = Modifier.weight(1f)) { custom = false; enqueue(left) }
            }
            OptionCard("自选", if (custom) "点集数勾选" else "挑几集", on = custom, enabled = true, modifier = Modifier.weight(1f)) { custom = !custom; picked = emptySet() }
        }
        if (custom) {
            val free = todo(all).toSet()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("已选 ${picked.size} 集", color = GD.text2, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(if (picked == free && free.isNotEmpty()) "全不选" else "全选", color = GD.accent, fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { picked = if (picked == free) emptySet() else free }.padding(6.dp))
            }
            LazyVerticalGrid(GridCells.Adaptive(52.dp), Modifier.heightIn(max = 300.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(detail.episodes) { i, ep ->
                    val st = stateOf(i)
                    val done = st == Offline.State.Done
                    val busy = st != null && !done && st !is Offline.State.Failed
                    val on = i in picked
                    Box(
                        Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(GD.radiusSmall))
                            .background(if (on) GD.accent.copy(alpha = 0.85f) else GD.surface)
                            .clickable(enabled = !done && !busy) { picked = if (on) picked - i else picked + i },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("${ep.index.takeIf { it > 0 } ?: (i + 1)}", color = if (on) GD.onMedia else if (!(done || busy)) GD.text else GD.text3, fontSize = 14.sp, modifier = Modifier.padding(vertical = 10.dp))
                        if (done) Icon(Icons.Filled.CheckCircle, null, tint = GD.text2, modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).size(10.dp))
                    }
                }
            }
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(GD.radius)).background(if (picked.isEmpty()) GD.surfaceHigh else GD.accent)
                    .clickable(enabled = picked.isNotEmpty()) { enqueue(picked.sorted()); picked = emptySet(); custom = false }.padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) { Text(if (picked.isEmpty()) "选择要下载的集" else "下载 ${picked.size} 集", color = if (picked.isEmpty()) GD.text else GD.onMedia, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
        }
        Text("视频只存在果多里，不进相册、不能导出；在「我的 → 下载」里管理和清理。", color = GD.text3, fontSize = 11.sp, lineHeight = 15.sp)
    }
}

@Composable
private fun OptionCard(title: String, sub: String, on: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(GD.radius + 2.dp)).background(if (on) GD.accent.copy(alpha = 0.15f) else GD.surface)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp)
            .semantics { contentDescription = "下载$title" },
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        val a = if (enabled) 1f else 0.5f
        Text(title, color = (if (on) GD.accent else GD.text).copy(alpha = a), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(sub, color = GD.text2.copy(alpha = a), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SeriesStatus(e: Offline.Series) {
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(GD.radius + 2.dp)).background(GD.surface).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("已下载 ${e.doneCount}/${e.items.size} 集", color = GD.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(bytesText(e.bytes), color = GD.text2, fontSize = 12.sp, modifier = Modifier.weight(1f))
            if (e.failedCount > 0) Text("重试失败的 ${e.failedCount} 集", color = GD.accent, fontSize = 12.sp, modifier = Modifier.clickable { Offline.retryFailed(e.id) })
            Box {
                Icon(Icons.Filled.MoreHoriz, "更多下载操作", tint = GD.text2, modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { menu = true }.padding(2.dp))
                DropdownMenu(menu, { menu = false }, containerColor = GD.surfaceHigh) {
                    if (e.pendingCount > 0) DropdownMenuItem({ Text("停止没下完的", color = GD.text) }, { Offline.cancelPending(e.id); menu = false })
                    val w = Offline.watchedVids(e)
                    if (w.isNotEmpty()) DropdownMenuItem({ Text("清理看过的 ${w.size} 集", color = GD.text) }, { Offline.delete(e.id, w); menu = false })
                    DropdownMenuItem({ Text("删除这部剧的离线视频", color = GD.accent) }, { Offline.delete(e.id); menu = false })
                }
            }
        }
        if (e.pendingCount > 0) {
            LinearProgressIndicator(
                progress = { ((e.doneCount + (e.activeProgress ?: 0f)) / e.items.size.coerceAtLeast(1)).coerceIn(0f, 1f) },
                color = GD.accent, trackColor = GD.surfaceHigh, modifier = Modifier.fillMaxWidth(),
            )
            Text("按集数顺序一集一集下，退到后台会暂停，回来接着下", color = GD.text3, fontSize = 11.sp)
        }
    }
}

/** 「我的 → 下载」离线管理（同 iOS HGOfflineManager）：占用、一键清理看过的、全部清理、按剧删 */
@Composable
fun OfflineScreen() {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var watched by remember { mutableStateOf(0 to 0L) }
    var confirmWatched by remember { mutableStateOf(false) }
    var confirmAll by remember { mutableStateOf(false) }
    val list = Offline.all
    val total = Offline.totalBytes
    LaunchedEffect(list.size, total) { watched = Offline.watchedSummary() }

    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding().navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = GD.text) }
            Text("离线下载", color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(GD.radius + 4.dp)).background(GD.surface).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("离线视频占用", color = GD.text2, fontSize = 12.sp)
                    Text(bytesText(total), color = GD.text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text("${list.size} 部 · ${list.sumOf { it.doneCount }} 集", color = GD.text2, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ActionChip("清理看过的 ${watched.first} 集", watched.first > 0, Modifier.weight(1f)) { confirmWatched = true }
                        ActionChip("全部清理", list.isNotEmpty(), Modifier.weight(1f)) { confirmAll = true }
                    }
                    Text("「看过的」= 每部剧看到那集之前的集，正在看的那集和后面的都留着。", color = GD.text3, fontSize = 11.sp, lineHeight = 15.sp)
                }
            }
            if (list.isEmpty()) item {
                Text("还没有下载的剧。在剧集详情页点下载图标，可以下全集、没看的或自己挑。", color = GD.text3, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(vertical = 30.dp))
            }
            items(list.toList(), key = { it.id }) { e -> OfflineRow(e) { nav.open(SeriesRef(e.id, e.title, Offline.coverUri(e))) } }
        }
    }
    if (confirmWatched) AlertDialog(
        onDismissRequest = { confirmWatched = false }, containerColor = GD.surfaceHigh,
        title = { Text("清理看过的", color = GD.text) }, text = { Text("删掉 ${watched.first} 集，释放 ${bytesText(watched.second)}。", color = GD.text2) },
        confirmButton = { TextButton({ confirmWatched = false; scope.launch { Offline.cleanWatched(); watched = Offline.watchedSummary() } }) { Text("清理", color = GD.accent) } },
        dismissButton = { TextButton({ confirmWatched = false }) { Text("取消", color = GD.text2) } },
    )
    if (confirmAll) AlertDialog(
        onDismissRequest = { confirmAll = false }, containerColor = GD.surfaceHigh,
        title = { Text("全部清理 ${bytesText(total)}", color = GD.text) }, text = { Text("没下完的也会停掉，删了要联网重新下。", color = GD.text2) },
        confirmButton = { TextButton({ confirmAll = false; Offline.cleanAll() }) { Text("全部清理", color = GD.accent) } },
        dismissButton = { TextButton({ confirmAll = false }) { Text("取消", color = GD.text2) } },
    )
}

@Composable
private fun ActionChip(text: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(GD.radius)).background(GD.surfaceHigh).clickable(enabled = enabled, onClick = onClick).padding(vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (enabled) GD.text else GD.text3, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
}

@Composable
private fun OfflineRow(e: Offline.Series, onOpen: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(GD.radius + 2.dp)).background(GD.surface).clickable(onClick = onOpen).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Cover(Offline.coverUri(e), Modifier.width(54.dp).aspectRatio(3f / 4f).clip(RoundedCornerShape(6.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(e.title, color = GD.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val w = Offline.watchedVids(e).size
            Text("${e.doneCount} 集 · ${bytesText(e.bytes)}" + (if (w > 0) " · 看过 $w 集" else "") + (if (e.pendingCount > 0) " · 下载中" else ""), color = GD.text2, fontSize = 12.sp, maxLines = 1)
            if (e.pendingCount > 0) LinearProgressIndicator(
                progress = { ((e.doneCount + (e.activeProgress ?: 0f)) / e.items.size.coerceAtLeast(1)).coerceIn(0f, 1f) },
                color = GD.accent, trackColor = GD.surfaceHigh, modifier = Modifier.fillMaxWidth().height(3.dp),
            )
        }
        Box {
            Icon(Icons.Filled.MoreHoriz, "管理 ${e.title}", tint = GD.text2, modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { menu = true }.padding(4.dp))
            DropdownMenu(menu, { menu = false }, containerColor = GD.surfaceHigh) {
                val watched = Offline.watchedVids(e)
                if (watched.isNotEmpty()) DropdownMenuItem({ Text("清理看过的 ${watched.size} 集", color = GD.text) }, { Offline.delete(e.id, watched); menu = false })
                if (e.failedCount > 0) DropdownMenuItem({ Text("重试失败的", color = GD.text) }, { Offline.retryFailed(e.id); menu = false })
                if (e.pendingCount > 0) DropdownMenuItem({ Text("停止没下完的", color = GD.text) }, { Offline.cancelPending(e.id); menu = false })
                DropdownMenuItem({ Text("删除这部剧", color = GD.accent) }, { Offline.delete(e.id); menu = false })
            }
        }
    }
    Spacer(Modifier.height(0.dp))
}
