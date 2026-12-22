package me.rrmm.guoduo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.RemoteTv
import me.rrmm.guoduo.data.SeriesRef
import me.rrmm.guoduo.data.TvBrowser
import me.rrmm.guoduo.data.TvError
import me.rrmm.guoduo.data.TvLink
import me.rrmm.guoduo.data.TvStore
import org.json.JSONObject

/**
 * 「我的」右上「遥控」进来（同 iOS HGTVRemoteView）：选一台果多 TV → 遥控器
 * （方向键 / OK / 返回 / 主页 / 菜单 / 音量 + 正在播的进度控制、接到手机继续看）。
 * 绑定 / 找电视复用投屏那套 TvLink / TvStore / TvBrowser。
 */
@Composable
fun RemoteScreen() {
    val nav = LocalNav.current
    var open by remember { mutableStateOf<RemoteTv?>(TvStore.devices.singleOrNull()) }
    val tv = open
    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding().navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (tv != null && TvStore.devices.size != 1) open = null else nav.back() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = GD.text)
            }
            Text(tv?.name ?: "电视遥控", color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (tv != null && TvStore.devices.size == 1) Text("换电视", color = GD.text2, fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { open = null }.padding(horizontal = 12.dp, vertical = 8.dp))
        }
        if (tv == null) TvPicker { open = it } else RemotePad(tv)
    }
}

@Composable
private fun TvPicker(onPick: (RemoteTv) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val browser = remember { TvBrowser(context.applicationContext) }
    DisposableEffect(Unit) { browser.start(); onDispose { browser.stop() } }
    var address by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    fun connect(host: String, port: Int) {
        if (busy) return
        busy = true; note = null
        scope.launch {
            try { val tv = TvLink.connect(host, port, password.takeIf { it.isNotEmpty() }); pending = null; password = ""; onPick(tv) }
            catch (e: CancellationException) { throw e }
            catch (e: TvError) { if (e.needPassword) pending = host to port; note = e.message }
            catch (e: Throwable) { note = e.message ?: "连接失败" }
            finally { busy = false }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val bound = TvStore.devices
        if (bound.isNotEmpty()) {
            Text("我的电视", color = GD.text2, fontSize = 13.sp)
            bound.forEach { tv -> TvLine(tv, "遥控") { onPick(tv) } }
        }
        val nearby = browser.found.filter { f -> bound.none { it.id == f.id } }
        if (nearby.isNotEmpty()) {
            Text("附近的果多 TV", color = GD.text2, fontSize = 13.sp)
            nearby.forEach { tv -> TvLine(tv, "连接") { connect(tv.host, tv.port) } }
        }
        Text("手动连接", color = GD.text2, fontSize = 13.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PlainField(address, { address = it }, "电视上显示的地址，如 192.168.1.20:8765", Modifier.weight(1f))
            Pill("连接") { TvLink.parseAddress(address)?.let { connect(it.first, it.second) } ?: run { note = "地址不对：照电视上显示的填，比如 192.168.1.20:8765" } }
        }
        pending?.let { w ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PlainField(password, { password = it }, "电视上设置的遥控密码", Modifier.weight(1f), secret = true)
                Pill("确定") { connect(w.first, w.second) }
            }
        }
        if (busy) Text("正在连接…", color = GD.text2, fontSize = 13.sp)
        note?.let { Text(it, color = GD.accent, fontSize = 13.sp) }
        Text("手机和电视要在同一个 Wi-Fi，电视上要先装好果多 TV。", color = GD.text3, fontSize = 12.sp, lineHeight = 17.sp)
        val nav = LocalNav.current
        Text("电视上还没有？现在装一个", color = GD.accent, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { nav.tvInstall() }.padding(vertical = 8.dp))
    }
}

@Composable
private fun TvLine(tv: RemoteTv, action: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(GD.radius + 2.dp)).background(GD.surface).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Filled.Tv, null, tint = GD.text, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(tv.name, color = GD.text, fontSize = 15.sp)
            Text("${tv.host}:${tv.port}", color = GD.text3, fontSize = 12.sp)
        }
        Text(action, color = GD.text2, fontSize = 13.sp)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = GD.text3, modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun PlainField(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier, secret: Boolean = false) {
    androidx.compose.foundation.text.BasicTextField(
        value, onChange, singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(color = GD.text, fontSize = 14.sp),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(GD.accent),
        visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        modifier = modifier.clip(RoundedCornerShape(10.dp)).background(GD.surface).padding(horizontal = 12.dp, vertical = 12.dp).semantics { contentDescription = hint },
        decorationBox = { inner -> Box { if (value.isEmpty()) Text(hint, color = GD.text3, fontSize = 13.sp, maxLines = 1); inner() } },
    )
}

@Composable
internal fun Pill(text: String, onClick: () -> Unit) {
    Text(text, color = GD.onMedia, fontSize = 14.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(GD.accent).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp))
}

@Composable
private fun RemotePad(tv: RemoteTv) {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<JSONObject?>(null) }
    var offline by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var pulling by remember { mutableStateOf(false) }
    LaunchedEffect(tv.id) {
        while (true) {
            try { status = TvLink.status(tv); offline = false } catch (e: CancellationException) { throw e } catch (_: Throwable) { offline = true }
            delay(1500)
        }
    }
    fun key(k: String) { scope.launch { try { TvLink.key(tv, k); note = null } catch (e: CancellationException) { throw e } catch (e: Throwable) { note = e.message } } }
    fun ctrl(a: String) { val v = status?.optInt("version") ?: 0; scope.launch { try { TvLink.control(tv, a, v) } catch (e: CancellationException) { throw e } catch (e: Throwable) { note = e.message } } }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        Box(Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
            val s = status
            val active = s != null && s.optBoolean("playing") && s.optString("id").isNotEmpty()
            when {
                offline -> Card { Text("连不上电视：确认电视开着、和手机同一个 Wi-Fi", color = GD.text2, fontSize = 14.sp) }
                active && s != null -> Card {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Cover(s.optString("cover"), Modifier.size(54.dp, 72.dp).clip(RoundedCornerShape(6.dp)))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("电视正在播", color = GD.text3, fontSize = 12.sp)
                            Text(s.optString("title"), color = GD.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text("第 ${s.optInt("episode")} 集 · ${clock(s.optLong("position"))} / ${clock(s.optLong("duration"))}", color = GD.text2, fontSize = 12.sp)
                        }
                    }
                    LinearProgressIndicator(progress = { (s.optLong("position").toFloat() / s.optLong("duration").coerceAtLeast(1)).coerceIn(0f, 1f) },
                        color = GD.accent, trackColor = GD.surfaceHigh, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CtrlKey(Icons.Filled.Replay10, "后退10秒", Modifier.weight(1f)) { ctrl("rewind") }
                        CtrlKey(if (s.optBoolean("paused")) Icons.Filled.PlayArrow else Icons.Filled.Pause, "播放暂停", Modifier.weight(1f)) { ctrl("toggle") }
                        CtrlKey(Icons.Filled.Forward10, "快进10秒", Modifier.weight(1f)) { ctrl("forward") }
                        CtrlKey(Icons.Filled.SkipNext, "下一集", Modifier.weight(1f)) { ctrl("next") }
                    }
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(GD.accent).clickable(enabled = !pulling) {
                            pulling = true
                            scope.launch {
                                try {
                                    val fresh = TvLink.status(tv)
                                    TvLink.control(tv, "pause", fresh.optInt("version"))
                                    nav.play(SeriesRef(fresh.optString("id"), fresh.optString("title"), fresh.optString("cover")), (fresh.optInt("episode") - 1).coerceAtLeast(0), fresh.optLong("position"))
                                } catch (e: CancellationException) { throw e } catch (e: Throwable) { note = e.message } finally { pulling = false }
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) { Text(if (pulling) "正在接过来…" else "接到手机继续看", color = GD.onMedia, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                }
                else -> Card { Text("电视现在没在播剧。手机上看剧时点「更多 → 投到电视」就能接到电视上。", color = GD.text2, fontSize = 13.sp, lineHeight = 18.sp) }
            }
        }
        // 方向键
        Box(Modifier.size(236.dp).clip(CircleShape).background(GD.surface), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Arrow(Icons.Filled.KeyboardArrowUp, "上") { key("up") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Arrow(Icons.Filled.KeyboardArrowLeft, "左") { key("left") }
                    Box(Modifier.size(84.dp).clip(CircleShape).background(GD.surfaceHigh).clickable { key("ok") }.semantics { contentDescription = "确定" }, contentAlignment = Alignment.Center) {
                        Text("OK", color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Arrow(Icons.AutoMirrored.Filled.KeyboardArrowRight, "右") { key("right") }
                }
                Arrow(Icons.Filled.KeyboardArrowDown, "下") { key("down") }
            }
        }
        Row(Modifier.widthIn(max = 520.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            PadKey(Icons.AutoMirrored.Filled.Undo, "返回", Modifier.weight(1f)) { key("back") }
            PadKey(Icons.Filled.Home, "主页", Modifier.weight(1f)) { key("home") }
            PadKey(Icons.Filled.Menu, "菜单", Modifier.weight(1f)) { key("menu") }
        }
        Row(Modifier.widthIn(max = 520.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            PadKey(Icons.AutoMirrored.Filled.VolumeOff, "静音", Modifier.weight(1f)) { key("mute") }
            PadKey(Icons.AutoMirrored.Filled.VolumeDown, "音量-", Modifier.weight(1f)) { key("vol_down") }
            PadKey(Icons.AutoMirrored.Filled.VolumeUp, "音量+", Modifier.weight(1f)) { key("vol_up") }
        }
        note?.let { Text(it, color = GD.text2, fontSize = 13.sp) }
        Spacer(Modifier.height(8.dp))
    }
}


@Composable
private fun Card(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(GD.surface).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
private fun Arrow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(76.dp).clip(CircleShape).clickable(onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = GD.text, modifier = Modifier.size(34.dp))
    }
}

@Composable
private fun PadKey(icon: ImageVector, title: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.heightIn(min = 64.dp).clip(RoundedCornerShape(14.dp)).background(GD.surface).clickable(onClick = onClick).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, null, tint = GD.text, modifier = Modifier.size(22.dp))
        Text(title, color = GD.text, fontSize = 12.sp)
    }
}

@Composable
private fun CtrlKey(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp)).background(GD.surfaceHigh).clickable(onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = GD.text, modifier = Modifier.size(22.dp))
    }
}
