package me.rrmm.guoduo.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.Notice
import me.rrmm.guoduo.data.Notices
import me.rrmm.guoduo.update.Updater

/** 交给系统打开链接（浏览器 / 对应 App）；没有能打开的返回 false */
internal fun openLink(context: Context, url: String): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))); true
} catch (_: Throwable) { false }

/** 正文里只认 **加粗** 和 [文字](链接)（链接只留文字，跳转走按钮） */
@Composable
private fun rich(s: String): AnnotatedString = buildAnnotatedString {
    s.replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1").split("**").forEachIndexed { i, part ->
        if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = GD.text)) { append(part) } else append(part)
    }
}

/** 打开 App / 回前台拉通知，有新的弹一次。正在看视频、有更新弹窗时不弹，下次再说（同 iOS ODNoticeHost）。 */
@Composable
fun NoticeHost(quiet: Boolean) {
    val owner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val busy by rememberUpdatedState(quiet)
    LaunchedEffect(Unit) {
        Notices.load()
        // 等首屏和更新提示先走
        delay(6000)
        var first = true
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            Notices.refresh(force = first)
            first = false
            if (!busy && Updater.prompt == Updater.Prompt.None && !Pip.active) Notices.present()
        }
    }
    val n = Notices.popup ?: return
    if (Pip.active || quiet) return
    val split = LocalPosture.current.split?.takeIf { it.separating }
    BackHandler { Notices.dismiss() }
    Box(Modifier.fillMaxSize().background(GD.scrim).pointerInput(Unit) { detectTapGestures { Notices.dismiss() } }) {
        Box(
            Modifier.fillMaxSize()
                .padding(start = if (split?.vertical == true) split.end else 0.dp, top = if (split?.vertical == false) split.end else 0.dp)
                .systemBarsPadding().padding(horizontal = 28.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.widthIn(max = 420.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(GD.surfaceHigh)
                    .pointerInput(Unit) { detectTapGestures { } }.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = GD.settingOrange, modifier = Modifier.size(18.dp))
                    Text("通知", color = GD.text2, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(n.date, color = GD.text3, fontSize = 12.sp)
                }
                Text(n.title, color = GD.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(rich(n.body), color = GD.text2, fontSize = 15.sp, lineHeight = 22.sp,
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()))
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NoticeButton("知道了", false, Modifier.weight(1f)) { Notices.dismiss() }
                    if (n.url.isNotEmpty()) NoticeButton(n.action, true, Modifier.weight(1f)) { Notices.dismiss(); openLink(context, n.url) }
                }
            }
        }
    }
}

@Composable
private fun NoticeButton(text: String, primary: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).background(if (primary) GD.accent else GD.tileOff).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (primary) GD.onMedia else GD.text, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
}

/** 二级页的标题栏 */
@Composable
internal fun PageBar(title: String, trailing: @Composable () -> Unit = { }) {
    val nav = LocalNav.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = GD.text) }
        Text(title, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** 设置 →「通知」：历史通知，未读红点，点开即已读 */
@Composable
fun NoticesScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    suspend fun pull() { loading = true; failed = !Notices.refresh(force = true); loading = false }
    LaunchedEffect(Unit) { pull() }
    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding().navigationBarsPadding()) {
        PageBar("通知") {
            if (Notices.unread > 0) TextButton(onClick = { Notices.markAllRead() }) { Text("全部已读", color = GD.accent) }
        }
        LazyColumn(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (Notices.items.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(vertical = 60.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Filled.NotificationsOff, contentDescription = null, tint = GD.text3, modifier = Modifier.size(32.dp))
                    Text(if (loading) "正在获取…" else if (failed) "没拉到通知，点这里重试" else "暂时没有通知", color = GD.text2, fontSize = 15.sp,
                        modifier = Modifier.clickable(enabled = failed && !loading) { scope.launch { pull() } }.padding(6.dp))
                    Text("新功能、使用教程会在这里发", color = GD.text3, fontSize = 13.sp)
                }
            }
            items(Notices.items, key = { it.id }) { n -> NoticeCard(n) { Notices.markRead(n); openLink(context, n.url) } }
        }
    }
}

@Composable
private fun NoticeCard(n: Notice, open: () -> Unit) {
    Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(GD.surface).clickable { Notices.markRead(n) }.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!Notices.isRead(n)) Box(Modifier.size(8.dp).background(GD.accent, CircleShape))
            Text(n.title, color = GD.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(n.date, color = GD.text3, fontSize = 12.sp)
        }
        Text(rich(n.body), color = GD.text2, fontSize = 14.sp, lineHeight = 21.sp)
        if (n.url.isNotEmpty()) Text(n.action + " ↗", color = GD.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = open).padding(vertical = 4.dp))
    }
}
