package me.rrmm.guoduo.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.platform.LocalView
import coil.compose.AsyncImage
import ink.pengfei.lvguo.App
import me.rrmm.guoduo.data.AdbRecent
import me.rrmm.guoduo.data.AdbScanner
import me.rrmm.guoduo.data.AdbTv
import me.rrmm.guoduo.data.TvApp
import me.rrmm.guoduo.data.TvCatalog
import me.rrmm.guoduo.data.TvInstaller
import me.rrmm.guoduo.data.TvInstaller.Phase

private val STEPS = listOf(
    "打开开发者模式" to "电视「设置 → 关于（设备信息）」，找到「版本号 / 内部版本」，用遥控器连按「确定」键 7 次，看到「已进入开发者模式」。",
    "打开 ADB 调试" to "回到「设置」，进入「开发者选项」（有的在「系统」或「更多设置」里），打开「USB 调试」。小米电视同时打开「ADB 调试」，部分品牌叫「网络调试 / ADB 网络调试」。",
    "确认同一个 Wi-Fi" to "手机和电视连同一个路由器（电视用网线也行，只要在同一个局域网）。",
    "找不到电视时查 IP" to "「设置 → 网络 → 当前网络」能看到 IP 地址，下面手动输入。",
    "点安装并在电视上允许" to "第一次连接，电视会弹「允许 USB 调试？」，勾选「始终允许」再点「允许」，之后就不用再点了。",
)

/** 设置 →「安装到电视」（同 iOS HGTVInstallView）：教程 → 找电视 / 填 IP → 下载并推过去装上 */
@Composable
fun TvInstallScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scanner = remember { AdbScanner(context.applicationContext, scope) }
    val installer = remember { TvInstaller(context.applicationContext, scope) }
    var recent by remember { mutableStateOf(AdbRecent.load()) }
    var picked by remember { mutableStateOf<AdbTv?>(null) }
    var address by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    var guide by remember { mutableStateOf(!App.prefs().getBoolean("tv_tutorial_seen", false)) }
    var apps by remember { mutableStateOf<List<TvApp>?>(null) }
    var app by remember { mutableStateOf<TvApp?>(null) }
    LaunchedEffect(Unit) { TvCatalog.load().let { l -> apps = l; app = l.firstOrNull { it.id == "guoduo" } ?: l.firstOrNull() } }
    fun begin(tv: AdbTv) {
        val a = app ?: run { note = if (apps == null) "应用列表还在读取，稍等一下" else "现在没有可以安装的应用"; return }
        note = null; scanner.stop(); picked = tv; installer.start(tv, a)
    }

    DisposableEffect(Unit) {
        App.prefs().edit().putBoolean("tv_tutorial_seen", true).apply()
        scanner.start()
        onDispose { scanner.stop(); if (installer.busy) installer.cancel() }
    }
    // 装的时候别锁屏，断了就得重来
    val view = LocalView.current
    DisposableEffect(installer.busy) { view.keepScreenOn = installer.busy; onDispose { view.keepScreenOn = false } }

    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding().navigationBarsPadding().imePadding()) {
        PageBar("安装到电视")
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(GD.surface)) {
                    Row(Modifier.fillMaxWidth().clickable { guide = !guide }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("先在电视上打开 ADB 调试（教程）", color = GD.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
                        Icon(if (guide) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = if (guide) "收起" else "展开", tint = GD.text3)
                    }
                    if (guide) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        STEPS.forEachIndexed { i, (t, b) ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(Modifier.size(20.dp).background(GD.accent, CircleShape), contentAlignment = Alignment.Center) {
                                    Text("${i + 1}", color = GD.onMedia, fontSize = 12.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(t, color = GD.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    Text(b, color = GD.text2, fontSize = 13.sp, lineHeight = 19.sp)
                                }
                            }
                        }
                        Text("装完可以回电视「开发者选项」把 USB 调试关掉。部分电视每次开机会自动关掉 ADB 调试，下次安装前需要再打开。", color = GD.text3, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                }
                Text("手机和电视需要连同一个 Wi-Fi。", color = GD.text3, fontSize = 12.sp, lineHeight = 17.sp,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp))

                val tv = picked
                if (tv != null && installer.phase != Phase.Idle) {
                    Spacer(Modifier.height(22.dp))
                    Progress(tv, installer, appName = app?.name.orEmpty(), onRetry = { installer.reset(); begin(tv) }) {
                        if (installer.busy) installer.cancel() else installer.reset()
                        picked = null; recent = AdbRecent.load()
                        if (scanner.devices.isEmpty()) scanner.start()
                    }
                } else {
                    Group("装哪个") {
                        apps.orEmpty().forEachIndexed { i, a -> if (i > 0) Divider(); AppRow(a, a.id == app?.id) { app = a } }
                        if (apps.isNullOrEmpty()) Text(if (apps == null) "正在读取应用列表…" else "现在没有可以安装的应用", color = GD.text2, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
                    }
                    Group("附近的电视") {
                        scanner.devices.forEachIndexed { i, d -> if (i > 0) Divider(); TvRow(d) { begin(d) } }
                        if (scanner.devices.isEmpty()) Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (scanner.scanning) CircularProgressIndicator(Modifier.size(16.dp), color = GD.text2, strokeWidth = 2.dp)
                            Text(
                                when {
                                    scanner.scanning -> "正在局域网里找电视…"
                                    scanner.noWifi -> "手机没连 Wi-Fi，先连上和电视同一个 Wi-Fi"
                                    else -> "没找到电视。确认已打开 ADB 调试，或在下面手动输入电视 IP"
                                }, color = GD.text2, fontSize = 13.sp, lineHeight = 18.sp,
                            )
                        }
                    }
                    if (!scanner.scanning) TextButton(onClick = { scanner.start() }, modifier = Modifier.align(Alignment.End)) { Text("重新扫描", color = GD.accent, fontSize = 13.sp) }
                    val extra = recent.filter { r -> scanner.devices.none { it.id == r.id } }
                    if (extra.isNotEmpty()) Group("最近连过") { extra.forEachIndexed { i, d -> if (i > 0) Divider(); TvRow(d) { begin(d) } } }
                    Text("找不到？手动输入电视 IP", color = GD.text2, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, top = 22.dp, bottom = 7.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PlainField(address, { address = it }, "例如 192.168.1.20", Modifier.weight(1f))
                        Pill("连接") { AdbTv.parse(address)?.let { begin(it) } ?: run { note = "IP 格式不对，应类似 192.168.1.20" } }
                    }
                    note?.let { Text(it, color = GD.accent, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, top = 7.dp)) }
                    Text("在电视「设置 → 网络 → 当前网络」里能看到 IP 地址。端口默认 5555，不用填。", color = GD.text3, fontSize = 12.sp, lineHeight = 17.sp,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp))
                }
            }
        }
    }
}

@Composable
private fun AppRow(a: TvApp, on: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().selectable(selected = on, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(GD.surfaceHigh), contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.Tv, contentDescription = null, tint = GD.text2, modifier = Modifier.size(20.dp))
        if (a.icon.isNotEmpty()) AsyncImage(a.icon, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
    Column(Modifier.weight(1f)) {
        Text(a.name, color = GD.text, fontSize = 16.sp)
        if (a.summary.isNotEmpty()) Text(a.summary, color = GD.text3, fontSize = 12.sp)
    }
    if (on) Icon(Icons.Filled.Check, contentDescription = null, tint = GD.accent)
}

@Composable
private fun TvRow(tv: AdbTv, onClick: () -> Unit) = SettingRow(Icons.Filled.Tv, GD.settingBlue, tv.name, tv.host, onClick = onClick) {
    Text("安装", color = GD.accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Progress(tv: AdbTv, w: TvInstaller, appName: String, onRetry: () -> Unit, onLeave: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(GD.surface).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Filled.Tv, contentDescription = null, tint = GD.accent, modifier = Modifier.size(26.dp))
            Column {
                Text(w.title.ifEmpty { tv.name }, color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(tv.host, color = GD.text3, fontSize = 12.sp)
            }
        }
        when (val p = w.phase) {
            Phase.Idle -> { }
            Phase.Connecting -> Waiting("正在连接电视…")
            Phase.Approving -> {
                Waiting("请看电视屏幕：在「允许 USB 调试？」里勾选「始终允许」，再点「允许」")
                Text("没弹窗？确认电视已开启 ADB 调试，并按遥控器「确定」键唤醒屏幕。", color = GD.text3, fontSize = 12.sp, lineHeight = 17.sp)
            }
            is Phase.Downloading -> Bar(if (w.size > 0) "正在下载安装包… %.1f / %.1f MB".format(p.p * w.size / 1e6, w.size / 1e6) else "正在下载安装包…", p.p)
            is Phase.Installing -> Bar(if (p.p >= 1f) "电视正在安装…" else "正在把安装包传到电视…", p.p)
            Phase.Done -> {
                Text(if (w.before == null) "已安装到电视" else "已更新到 ${w.version}", color = GD.settingGreen, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(if (w.launched) "已在电视上打开。" else "在电视的应用列表里找「$appName」打开。", color = GD.text2, fontSize = 13.sp)
                Pill("完成", onLeave)
            }
            is Phase.Failed -> {
                Text("没装成功", color = GD.accent, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(p.why, color = GD.text2, fontSize = 13.sp, lineHeight = 19.sp)
                Row(verticalAlignment = Alignment.CenterVertically) { Pill("重试", onRetry); TextButton(onClick = onLeave) { Text("换一台", color = GD.text2) } }
            }
        }
        if (w.busy) TextButton(onClick = onLeave) { Text("取消", color = GD.text2) }
    }
}

@Composable
private fun Waiting(text: String) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    CircularProgressIndicator(Modifier.size(18.dp), color = GD.text2, strokeWidth = 2.dp)
    Text(text, color = GD.text, fontSize = 15.sp, lineHeight = 21.sp)
}

@Composable
private fun Bar(text: String, p: Float) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(text, color = GD.text, fontSize = 15.sp)
    LinearProgressIndicator(progress = { p }, color = GD.accent, trackColor = GD.surfaceHigh, drawStopIndicator = { }, modifier = Modifier.fillMaxWidth())
}
