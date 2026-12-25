package me.rrmm.guoduo.ui

import android.content.Context
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rrmm.guoduo.data.AdbError
import me.rrmm.guoduo.data.AdbRecent
import me.rrmm.guoduo.data.AdbScanner
import me.rrmm.guoduo.data.AdbSession
import me.rrmm.guoduo.data.AdbTv
import me.rrmm.guoduo.data.Aerial
import me.rrmm.guoduo.data.AerialSetup
import me.rrmm.guoduo.data.AerialStatus
import me.rrmm.guoduo.data.TvFailure
import java.io.IOException

/** 「电视桌面」的状态。放在页面外面：改到一半退出页面也会做完，电视不会停在中间状态 */
object TvDesktop {
    data class Work(val text: String, val progress: Float? = null)

    var tv by mutableStateOf<AdbTv?>(null); private set
    var title by mutableStateOf(""); private set
    var status by mutableStateOf<AerialStatus?>(null); private set
    var latest by mutableStateOf<String?>(null); private set
    /** 上一个动作的结果 */
    var note by mutableStateOf<String?>(null); private set
    var error by mutableStateOf<String?>(null); private set
    var work by mutableStateOf<Work?>(null); private set
    val busy get() = work != null
    /** 已经在改电视上的东西，不能中途取消；连接、等授权、只看状态时随时能取消 */
    var locked by mutableStateOf(false); private set
    var approving by mutableStateOf(false); private set
    @Volatile private var session: AdbSession? = null
    /** 每次动作 / 取消加一，旧连接晚到的结果作废 */
    @Volatile private var generation = 0
    val needsUpdate: Boolean get() {
        val st = status ?: return false
        return !st.lite && older(st.installed?.removeSuffix("-guard") ?: return false, latest ?: return false)
    }
    private val scope = MainScope()

    private fun older(a: String, b: String): Boolean {
        val x = a.split(".").map { it.toIntOrNull() ?: 0 }; val y = b.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) { val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }; if (d != 0) return d < 0 }
        return false
    }

    fun open(context: Context, d: AdbTv) { if (busy) return; tv = d; title = d.name; status = null; run(context, "正在连接电视…", changes = false) { _, _ -> null } }
    /** 放弃这次连接，回到选电视 */
    fun cancel() {
        if (!busy || locked) return
        generation++
        val s = session; session = null
        scope.launch(Dispatchers.IO) { s?.close() }
        work = null; approving = false; tv = null; status = null; note = null; error = null
    }
    fun close() { if (busy) return; tv = null; status = null; note = null; error = null }

    fun install(context: Context) = run(context, "正在查询官方最新版本…") { setup, alive ->
        val v = Aerial.latestVersion()
        val st = setup.status()
        val got = setup.install(st, v, alive,
            onDownload = { work = Work("正在从 Aerial 官网下载 $v…", it) },
            onPush = { work = Work(if (it >= 1f) "电视正在安装…" else "正在把安装包传到电视…", it) })
        if (!st.lite && st.sdk >= 24) { work = Work("装好了，正在让它在电视上更流畅（约半分钟）…"); try { setup.optimize() } catch (_: IOException) { } }
        "已装好 Aerial $got，并在电视上打开了。"
    }

    fun takeOver(context: Context) = run(context, "正在设为默认桌面…") { setup, _ ->
        when (setup.takeOver()) {
            AerialSetup.Takeover.Home -> "设好了，按遥控器主页键就会回到 Aerial。"
            AerialSetup.Takeover.Guard -> "设好了。这台电视的系统锁定了自家桌面，由 Aerial 的桌面守护切回来，按主页键时可能会闪一下原桌面。"
            AerialSetup.Takeover.Choose -> "请在电视上按一下主页键，选 Aerial Lite，再选「始终」。"
        }
    }

    fun restore(context: Context, uninstall: Boolean) = run(context, "正在恢复原来的桌面…") { setup, _ ->
        if (setup.restore(uninstall).startsWith(Aerial.PACKAGE)) "电视仍把 Aerial 当默认桌面，请重启电视后再看一次。"
        else if (uninstall) "已恢复原来的桌面，并卸载了 Aerial。" else "已恢复原来的桌面，Aerial 还在应用列表里。"
    }

    /** 每个动作单独连一次电视，做完就断开 */
    private fun run(context: Context, text: String, changes: Boolean = true, job: (AerialSetup, () -> Unit) -> String?) {
        val d = tv ?: return
        if (busy) return
        work = Work(text); note = null; error = null
        val cache = context.applicationContext.cacheDir
        val g = ++generation
        val s = AdbSession(d.host, d.port)
        session = s
        scope.launch {
            // 改界面都回主线程，和 cancel() 排队，取消后晚到的结果进不来
            suspend fun show(change: () -> Unit) = withContext(Dispatchers.Main) { if (g != generation) throw CancellationException("已取消"); change() }
            try {
                withContext(Dispatchers.IO) {
                    s.connect { launch(Dispatchers.Main) { if (g == generation && !locked) { approving = true; work = Work("请看电视屏幕：在「允许 USB 调试？」里勾选「始终允许」，再点「允许」") } } }
                    val name = s.title.ifEmpty { d.name }
                    show { locked = changes; approving = false; work = Work(text); title = name }
                    AdbRecent.remember(d.copy(name = name))
                    val setup = AerialSetup(s, cache)
                    val done = job(setup) { ensureActive() }
                    show { locked = false; work = Work("正在读取电视状态…") }
                    val st = setup.status()
                    show { status = st }
                    val v = latest ?: try { Aerial.latestVersion() } catch (_: IOException) { null }
                    show { latest = v; note = done }
                }
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                Log.i("GuoDuo", "电视桌面 失败 ${e.javaClass.simpleName}: ${e.message}")
                if (g == generation) error = if (e is AdbError || e is TvFailure) e.message else "出错了，请重试"
            } finally { withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { s.close() }; if (g == generation) { session = null; locked = false; approving = false; work = null } }
        }
    }
}

/** 设置 →「电视桌面」（同 iOS HGTVDesktopView）：选电视 → 装 / 更新 Aerial、设为默认桌面、恢复。安装和设默认分两步 */
@Composable
fun TvDesktopScreen() {
    val context = LocalContext.current
    val nav = LocalNav.current
    val links = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val scanner = remember { AdbScanner(context.applicationContext, scope) }
    var recent by remember { mutableStateOf(AdbRecent.load()) }
    var address by remember { mutableStateOf("") }
    var bad by remember { mutableStateOf(false) }
    var askTakeOver by remember { mutableStateOf(false) }
    var askRestore by remember { mutableStateOf(false) }
    val m = TvDesktop
    fun begin(tv: AdbTv) { bad = false; scanner.stop(); m.open(context, tv) }

    DisposableEffect(Unit) { if (m.tv == null) scanner.start(); onDispose { scanner.stop() } }
    KeepAwake(m.busy)

    TvPage("电视桌面") {
        Group("Aerial 电视桌面", footer = "由第三方开发者 pengchujin 开发（MIT 许可），不是果多的产品。果多每次从它的官网下载最新版，核对官方签名后再装到电视。") {
            SettingRow(Icons.Filled.Tv, GD.settingBlue, "无广告的开源电视桌面", "支持动态壁纸和屏保") { }
            Divider()
            ActionRow("查看开源项目") { links.openUri("https://github.com/pengchujin/aerial-tv") }
        }
        val tv = m.tv
        if (tv == null) {
            Group("选一台电视") {
                scanner.devices.forEachIndexed { i, d -> if (i > 0) Divider(); DeviceRow(d) { begin(d) } }
                if (scanner.devices.isEmpty()) Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (scanner.scanning) CircularProgressIndicator(Modifier.size(16.dp), color = GD.text2, strokeWidth = 2.dp)
                    Text(when {
                        scanner.scanning -> "正在局域网里找电视…"
                        scanner.noWifi -> "手机没连 Wi-Fi，先连上和电视同一个 Wi-Fi"
                        else -> "没找到电视。确认电视已打开 ADB 调试，或在下面输入电视 IP"
                    }, color = GD.text2, fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { nav.tvInstall() }) { Text("怎么打开 ADB 调试", color = GD.accent, fontSize = 13.sp) }
                if (!scanner.scanning) TextButton(onClick = { scanner.start() }) { Text("重新扫描", color = GD.accent, fontSize = 13.sp) }
            }
            val extra = recent.filter { r -> scanner.devices.none { it.id == r.id } }
            if (extra.isNotEmpty()) Group("最近连过") { extra.forEachIndexed { i, d -> if (i > 0) Divider(); DeviceRow(d) { begin(d) } } }
            Text("手动输入电视 IP", color = GD.text2, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, top = 22.dp, bottom = 7.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PlainField(address, { address = it }, "例如 192.168.1.20", Modifier.weight(1f))
                Pill("连接") { AdbTv.parse(address)?.let { begin(it) } ?: run { bad = true } }
            }
            if (bad) Text("IP 格式不对，应类似 192.168.1.20", color = GD.accent, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, top = 7.dp))
        } else {
            val st = m.status
            Group("这台电视") {
                SettingRow(Icons.Filled.Tv, GD.settingBlue, m.title, tv.host) { }
                if (st != null) {
                    Divider(); ValueRow("Aerial", st.installed?.let { "已安装 $it" } ?: "未安装")
                    if (!st.lite) m.latest?.let { Divider(); ValueRow("官方最新版", it) }
                    Divider(); ValueRow("默认桌面", if (st.takenOver) "Aerial" else "电视原来的桌面")
                }
                m.work?.let { WorkRow(it.text, it.progress) }
                m.note?.let { ResultRow(it, true) }
                m.error?.let { ResultRow(it, false) }
            }
            if (m.busy && !m.locked) Group("操作", footer = if (m.approving) "电视上没弹窗？按遥控器「确定」键唤醒屏幕，再取消重连一次。" else null) {
                ActionRow("取消，换一台电视", GD.text) { m.cancel(); recent = AdbRecent.load(); scanner.start() }
            }
            if (!m.busy) Group("操作") {
                if (st == null) { ActionRow("重试") { m.open(context, tv) }; Divider() }
                else if (st.installed == null) { ActionRow("安装官方最新版") { m.install(context) }; Divider() }
                else {
                    if (m.needsUpdate) { ActionRow("更新到 ${m.latest}") { m.install(context) }; Divider() }
                    if (!st.takenOver) { ActionRow("设为默认桌面") { askTakeOver = true }; Divider() }
                    ActionRow("添加壁纸") { nav.tvWallpaper(tv.host) }; Divider()
                    ActionRow(if (st.takenOver) "恢复原来的桌面" else "恢复设置 / 卸载 Aerial") { askRestore = true }; Divider()
                }
                ActionRow("换一台电视", GD.text) { m.close(); recent = AdbRecent.load(); scanner.start() }
            }
        }
    }

    if (askTakeOver) Ask("把 Aerial 设为默认桌面？", "会给 Aerial 开启桌面守护和通知使用权。原来的桌面不会删除，随时可以在这里恢复。各品牌限制不同，不保证每台电视都能成功。",
        listOf("设为默认桌面" to { m.takeOver(context) })) { askTakeOver = false }
    if (askRestore) Ask("恢复电视原来的桌面？", "卸载会同时删掉传到电视上的壁纸。",
        listOf("恢复，保留 Aerial" to { m.restore(context, false) }, "恢复并卸载 Aerial" to { m.restore(context, true) })) { askRestore = false }
}

@Composable
private fun DeviceRow(tv: AdbTv, onClick: () -> Unit) = SettingRow(Icons.Filled.Tv, GD.settingGray, tv.name, tv.host, onClick = onClick) { Chevron() }

// MARK: 电视几个页面共用的小件

@Composable
internal fun TvPage(title: String, trailing: @Composable () -> Unit = { }, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding().navigationBarsPadding().imePadding()) {
        PageBar(title, trailing)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth(), content = content)
        }
    }
}

/** 传文件、改桌面的时候别锁屏 */
@Composable
internal fun KeepAwake(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(on) { view.keepScreenOn = on; onDispose { view.keepScreenOn = false } }
}

@Composable
internal fun ActionRow(text: String, color: Color = GD.accent, enabled: Boolean = true, onClick: () -> Unit) =
    Text(text, color = if (enabled) color else GD.text3, fontSize = 16.sp, modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp))

@Composable
internal fun ValueRow(name: String, value: String) = Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(name, color = GD.text, fontSize = 16.sp)
    Text(value, color = GD.text2, fontSize = 15.sp)
}

@Composable
internal fun SwitchRow(text: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(text, color = GD.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
    Toggle(text, on, onChange)
}

@Composable
internal fun WorkRow(text: String, progress: Float?) = Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (progress == null) CircularProgressIndicator(Modifier.size(18.dp), color = GD.text2, strokeWidth = 2.dp)
        Text(text, color = GD.text, fontSize = 15.sp, lineHeight = 21.sp)
    }
    if (progress != null) LinearProgressIndicator(progress = { progress }, color = GD.accent, trackColor = GD.surfaceHigh, drawStopIndicator = { }, modifier = Modifier.fillMaxWidth())
}

@Composable
internal fun ResultRow(text: String, ok: Boolean) =
    Text(text, color = if (ok) GD.settingGreen else GD.accent, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp))

@Composable
internal fun Ask(title: String, body: String?, actions: List<Pair<String, () -> Unit>>, onClose: () -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    containerColor = GD.surfaceHigh,
    title = { Text(title, color = GD.text, fontSize = 19.sp) },
    text = body?.let { { Text(it, color = GD.text2) } },
    confirmButton = {
        Column(horizontalAlignment = Alignment.End) {
            actions.forEach { (t, go) -> TextButton(onClick = { onClose(); go() }) { Text(t, color = GD.accent) } }
            TextButton(onClick = onClose) { Text("取消", color = GD.text2) }
        }
    },
)

/** 分段选择 */
@Composable
internal fun Segments(options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) =
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(GD.surfaceHigh).padding(2.dp)) {
        options.forEach { (id, name) ->
            Box(Modifier.weight(1f).clip(RoundedCornerShape(7.dp)).background(if (id == selected) GD.surface else Color.Transparent).clickable { onPick(id) }.padding(vertical = 7.dp), contentAlignment = Alignment.Center) {
                Text(name, color = if (id == selected) GD.text else GD.text2, fontSize = 13.sp)
            }
        }
    }
