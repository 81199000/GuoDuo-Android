package me.rrmm.guoduo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.CastBrowser
import me.rrmm.guoduo.data.CastSession
import me.rrmm.guoduo.data.CastTarget
import me.rrmm.guoduo.data.RemoteTv
import me.rrmm.guoduo.data.TvBrowser
import me.rrmm.guoduo.data.TvError
import me.rrmm.guoduo.data.TvLink
import me.rrmm.guoduo.data.TvStore

/** 「更多」里这一项的名字：投着的时候点它就是停 */
val castTitle: String get() = if (CastSession.target != null) "停止投屏" else "投到电视"

/** 播放页顶部：正在投屏的提示条（点「停止」收回手机接着放） */
@Composable
fun CastBanner(modifier: Modifier, onStop: () -> Unit) {
    val target = CastSession.target
    val note = CastSession.note
    if (note != null) Text(
        note, color = GD.onMedia, fontSize = 13.sp,
        modifier = modifier.clip(RoundedCornerShape(50)).background(GD.scrim).padding(horizontal = 14.dp, vertical = 8.dp),
    ) else if (target != null) Row(
        modifier.padding(horizontal = 16.dp).widthIn(max = 480.dp).fillMaxWidth().clip(RoundedCornerShape(GD.radius)).background(Color.Black.copy(alpha = 0.88f)).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Tv, contentDescription = null, tint = GD.accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("正在投到 ${target.name}", color = GD.onMedia, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(CastSession.title, color = GD.onMedia2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Text("停止", color = GD.onMedia, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(GD.accent).clickable(onClick = onStop).padding(horizontal = 16.dp, vertical = 8.dp))
    }
}

/** 窄屏：从底下弹出来 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastSheet(ui: PlayerUi) {
    ModalBottomSheet(
        onDismissRequest = { ui.cast = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = GD.panel, scrimColor = Color.Transparent,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) { CastPanel(ui, Modifier.imePadding(), showClose = false) { ui.cast = false } }
}

/**
 * 投到电视：选一台果多 TV，电视自己开播同一集并接上手机的进度（同 iOS 的「投到电视」）。
 * 绑过的直接点；没绑过的从「附近」里点，或者手输电视上显示的地址。
 */
@Composable
fun CastPanel(ui: PlayerUi, modifier: Modifier = Modifier, showClose: Boolean = true, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val browser = remember { TvBrowser(context.applicationContext) }
    val plain = remember { CastBrowser(context.applicationContext, scope) }
    DisposableEffect(Unit) { browser.start(); plain.start(); onDispose { browser.stop(); plain.stop() } }

    var address by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    /** 等着输密码的那台 */
    var pending by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    var ip by remember { mutableStateOf("") }
    fun push(t: CastTarget) { onClose(); ui.startCast(context, t) }
    fun probe() {
        if (busy) return
        val host = me.rrmm.guoduo.data.AdbTv.parse(ip)?.host
        if (host == null) { note = "IP 格式不对，比如 192.168.1.20"; return }
        busy = true; note = null
        scope.launch {
            try {
                val t = CastBrowser.probe(host)
                if (t == null) note = "这个地址上没找到能投屏的电视" else push(t)
            } finally { busy = false }
        }
    }

    fun connect(host: String, port: Int) {
        if (busy) return
        busy = true; note = null
        scope.launch {
            try {
                val tv = TvLink.connect(host, port, password.takeIf { it.isNotEmpty() })
                pending = null; password = ""
                onClose(); ui.castTo(tv)
            } catch (e: CancellationException) { throw e }
            catch (e: TvError) { if (e.needPassword) pending = host to port; note = e.message }
            catch (e: Throwable) { note = e.message ?: "连接失败" }
            finally { busy = false }
        }
    }

    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("投到电视", color = GD.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (busy) CircularProgressIndicator(color = GD.text2, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            if (showClose) IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "关闭投屏", tint = GD.text2) }
        }
        val bound = TvStore.devices
        if (bound.isNotEmpty()) {
            Label("绑过的电视")
            bound.forEach { tv -> TvRow(tv, "投到这台") { onClose(); ui.castTo(tv) } }
        }
        val nearby = browser.found.filter { f -> bound.none { it.id == f.id } }
        if (nearby.isNotEmpty()) {
            Label("附近的果多 TV")
            nearby.forEach { tv -> TvRow(tv, "连接") { connect(tv.host, tv.port) } }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("其他电视（不用装果多 TV）", color = GD.text2, fontSize = 12.sp, modifier = Modifier.weight(1f))
            if (!plain.scanning) Text("重新查找", color = GD.text2, fontSize = 12.sp, modifier = Modifier.clickable { plain.start() }.padding(vertical = 4.dp))
        }
        plain.found.forEach { t -> TvRow(t.name, "${t.kind} · ${t.host}", "投到这台") { push(t) } }
        if (plain.scanning) Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(color = GD.text2, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(10.dp))
            Text("正在找同一 Wi-Fi 下的电视…", color = GD.text2, fontSize = 13.sp)
        } else if (plain.found.isEmpty()) Text("没找到电视。确认手机和电视连的是同一个 Wi-Fi，电视已开机。", color = GD.text3, fontSize = 13.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field(ip, { ip = it }, "找不到就输电视的 IP", KeyboardType.Uri, false, Modifier.weight(1f).semantics { contentDescription = "电视 IP" })
            Action("投屏") { probe() }
        }
        Label("手动连接果多 TV")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field(address, { address = it }, "电视上显示的地址，如 192.168.1.20:8765", KeyboardType.Uri, false, Modifier.weight(1f).semantics { contentDescription = "电视地址" })
            Action("连接") {
                val parsed = TvLink.parseAddress(address)
                if (parsed == null) note = "地址不对：照电视上显示的填，比如 192.168.1.20:8765" else connect(parsed.first, parsed.second)
            }
        }
        val waiting = pending
        if (waiting != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Field(password, { password = it }, "电视上设置的遥控密码", KeyboardType.Password, true, Modifier.weight(1f).semantics { contentDescription = "遥控密码" })
                Action("确定") { connect(waiting.first, waiting.second) }
            }
        }
        val message = note
        if (message != null) Text(message, color = GD.accent, fontSize = 13.sp)
        Text("手机和电视要在同一个 Wi-Fi，投完手机可以接着看别的。装了果多 TV 的电视自己取片源；其他电视从手机上拉这一集，投屏期间别关果多。", color = GD.text3, fontSize = 12.sp, lineHeight = 17.sp)
    }
}

@Composable
private fun Label(text: String) = Text(text, color = GD.text2, fontSize = 12.sp)

@Composable
private fun TvRow(tv: RemoteTv, action: String, onClick: () -> Unit) = TvRow(tv.name, "${tv.host}:${tv.port}", action, onClick)

@Composable
private fun TvRow(name: String, detail: String, action: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(GD.surfaceHigh).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Tv, contentDescription = null, tint = GD.text, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = GD.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, color = GD.text3, fontSize = 12.sp, maxLines = 1)
        }
        Text(action, color = GD.text2, fontSize = 13.sp)
    }
}

@Composable
private fun Action(title: String, onClick: () -> Unit) {
    Text(
        title, color = GD.tileOnText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(GD.text).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, hint: String, type: KeyboardType, secret: Boolean, modifier: Modifier) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true, modifier = modifier,
        placeholder = { Text(hint, color = GD.text3, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = GD.text, unfocusedTextColor = GD.text, cursorColor = GD.accent,
            focusedBorderColor = GD.text3, unfocusedBorderColor = GD.surfaceHigh,
        ),
    )
}

/** 「更多」气泡里的「投到电视」：直接点电视就投；要输地址或密码时打开完整页面 */
@Composable
fun CastMenu(ui: PlayerUi) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val browser = remember { TvBrowser(context.applicationContext) }
    val plain = remember { CastBrowser(context.applicationContext, scope) }
    DisposableEffect(Unit) { browser.start(); plain.start(); onDispose { browser.stop(); plain.stop() } }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    val bound = TvStore.devices
    if (bound.isNotEmpty()) {
        MenuHint("绑过的电视")
        bound.forEach { tv -> MenuTv(tv.name, tv.host) { ui.more = false; ui.castTo(tv) } }
    }
    val nearby = browser.found.filter { f -> bound.none { it.id == f.id } }
    if (nearby.isNotEmpty()) MenuHint("附近的果多 TV")
    nearby.forEach { tv ->
        MenuTv(tv.name, tv.host) {
            if (!busy) {
                busy = true; note = null
                scope.launch {
                    try { val linked = TvLink.connect(tv.host, tv.port, null); ui.more = false; ui.castTo(linked) }
                    catch (e: CancellationException) { throw e }
                    catch (e: TvError) { if (e.needPassword) { ui.more = false; ui.cast = true } else note = e.message }
                    catch (e: Throwable) { note = e.message ?: "连接失败" }
                    finally { busy = false }
                }
            }
        }
    }
    MenuHint(when { plain.found.isNotEmpty() -> "其他电视（不用装果多 TV）"; plain.scanning -> "正在找同一 Wi-Fi 下的电视…"; else -> "没找到其他电视，可以手动输入地址" })
    plain.found.forEach { t -> MenuTv(t.name, "${t.kind} · ${t.host}") { ui.more = false; ui.startCast(context, t) } }
    note?.let { Text(it, color = GD.accent, fontSize = 12.sp) }
    MenuTv("手动输入地址", null) { ui.more = false; ui.cast = true }
}

@Composable
private fun MenuTv(title: String, detail: String?, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(GD.onMedia.copy(alpha = 0.1f)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        Text(title, color = GD.onMedia, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detail != null) Text(detail, color = GD.onMedia.copy(alpha = 0.6f), fontSize = 11.sp, maxLines = 1)
    }
}
