package me.rrmm.guoduo.ui

import android.content.Context
import android.os.StatFs
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ink.pengfei.lvguo.App
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.player.MediaCache
import java.io.File

private data class Usage(val app: Long, val video: Long, val offline: Long, val images: Long, val other: Long, val device: Long) {
    val total get() = app + video + offline + images + other
}

private fun size(f: File): Long = f.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

private suspend fun scan(context: Context): Usage = withContext(Dispatchers.IO) {
    val info = context.applicationInfo
    val app = (listOf(info.sourceDir) + (info.splitSourceDirs ?: emptyArray())).sumOf { File(it).length() }
    val video = size(File(context.cacheDir, MediaCache.DIR))
    val images = size(File(context.cacheDir, "image_cache"))
    val offline = size(File(context.filesDir, "offline"))
    val all = size(context.dataDir)
    Usage(app, video, offline, images, (all - video - images - offline).coerceAtLeast(0), StatFs(context.dataDir.path).totalBytes)
}

private val LIMITS = listOf(-1 to "默认（300 MB）", 200 to "200 MB", 100 to "100 MB", 50 to "50 MB", 0 to "关闭")

/** 「设置 → 缓存管理」（同 iOS DYStorageScreen）：占用明细、播放缓存上限、清理缓存；离线下载的视频不动 */
@Composable
fun StorageScreen() {
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var usage by remember { mutableStateOf<Usage?>(null) }
    var failed by remember { mutableStateOf(false) }
    var version by remember { mutableIntStateOf(0) }
    var limit by remember { mutableIntStateOf(App.prefs().getInt(MediaCache.LIMIT_KEY, -1)) }
    var confirm by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(version) {
        try { usage = scan(context); failed = false } catch (e: CancellationException) { throw e } catch (_: Throwable) { failed = true }
    }

    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding().navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = GD.text) }
            Text("缓存管理", color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, contentPadding = PaddingValues(16.dp)) {
            item {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val u = usage
                    if (u == null) Text(if (failed) "统计失败，点这里重试" else "正在统计缓存…", color = GD.text2, fontSize = 15.sp,
                        modifier = Modifier.clickable(enabled = failed) { version++ }.padding(vertical = 24.dp))
                    else {
                        val rows = listOf(
                            Triple("App 大小", u.app, GD.settingGray), Triple("播放缓存", u.video, GD.settingOrange), Triple("离线视频", u.offline, GD.settingBlue),
                            Triple("封面 / 头像缓存", u.images, GD.settingGreen), Triple("其他 App 数据", u.other, GD.text3),
                        ).filter { it.second > 0 }
                        Text(bytesText(u.total), color = GD.text, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                        Text("占手机总容量的 ${percent(u.total, u.device)}", color = GD.text2, fontSize = 13.sp)
                        Row(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(GD.surfaceHigh)) {
                            rows.forEach { (_, b, c) -> Box(Modifier.weight(b.toFloat()).fillMaxHeight().background(c)) }
                        }
                        Caption("占用明细")
                        Card { rows.forEach { (t, b, c) -> UsageRow(t, b, u.total, c) } }
                    }
                    Caption("播放缓存上限")
                    Card {
                        LIMITS.forEach { (mb, name) ->
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    limit = mb
                                    App.prefs().edit().putInt(MediaCache.LIMIT_KEY, mb).apply()
                                    scope.launch {
                                        withContext(Dispatchers.IO) { try { MediaCache.enforce(context) } catch (_: Throwable) { } }
                                        version++
                                    }
                                }.padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(name, color = GD.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
                                if (limit == mb) Icon(Icons.Filled.Check, contentDescription = "已选", tint = GD.accent)
                            }
                        }
                    }
                    Text("超过上限时，从最久没看的集开始清掉。关闭后只保留正在看的和预加载的下一集；离线视频和封面不受此项影响。", color = GD.text3, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(horizontal = 16.dp))
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            result?.let { Text(it, color = GD.text2, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp)) }
            Box(
                Modifier.widthIn(max = 480.dp).fillMaxWidth().clip(CircleShape).background(if (clearing) GD.surfaceHigh else GD.accent)
                    .clickable(enabled = !clearing) { confirm = true }.padding(vertical = 14.dp), contentAlignment = Alignment.Center,
            ) { Text(if (clearing) "正在清理…" else "清理缓存", color = GD.onMedia, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
        }
    }

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false }, containerColor = GD.surfaceHigh,
        title = { Text("清理缓存？", color = GD.text) },
        text = { Text("清除在线播放缓存和封面图片。封面清掉后会重新下载；离线视频、观看记录、收藏不受影响。", color = GD.text2) },
        confirmButton = {
            TextButton(onClick = {
                confirm = false; clearing = true; result = null
                scope.launch {
                    result = try { Api.clearCache(context); "缓存已清理" } catch (e: CancellationException) { throw e } catch (_: Throwable) { "部分缓存未能清理，请重试。" }
                    clearing = false; version++
                }
            }) { Text("清理缓存", color = GD.accent) }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消", color = GD.text2) } },
    )
}

private fun percent(part: Long, total: Long): String {
    val p = part * 100.0 / total.coerceAtLeast(1)
    return if (p > 0 && p < 0.01) "<0.01%" else String.format(java.util.Locale.ROOT, "%.2f%%", p)
}

@Composable
private fun Caption(text: String) = Text(text, color = GD.text2, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, top = 14.dp))

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(GD.surface), content = content)

@Composable
private fun UsageRow(title: String, bytes: Long, total: Long, color: Color) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(9.dp).background(color, CircleShape))
        Text(title, color = GD.text, fontSize = 16.sp)
        Text(percent(bytes, total), color = GD.text2, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(bytesText(bytes), color = GD.text2, fontSize = 15.sp)
    }
}
