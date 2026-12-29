package me.rrmm.guoduo.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ink.pengfei.lvguo.App
import ink.pengfei.lvguo.net.Account
import ink.pengfei.lvguo.net.LibrarySync
import ink.pengfei.lvguo.net.PhoneLogin
import ink.pengfei.lvguo.net.QrLogin
import ink.pengfei.lvguo.net.Session
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 登录红果账号。流程、文案和底层调用全部照果多 TV 的 LoginActivity（PhoneLogin / QrLogin / Session 原样），
 * 排法照 iOS HGLoginSheet：手机号 + 验证码（默认）/ 扫码；红果风控时要求「用登录的手机号发一条短信」做二次验证。
 * TV 那页是横屏左右两栏 + 遥控器焦点，手机竖屏排不下，所以界面改成单列。
 */
@Composable
fun LoginScreen() {
    val nav = LocalNav.current
    val context = LocalContext.current
    var phoneMode by rememberSaveable { mutableStateOf(true) }
    var expiredNote by remember { mutableStateOf(Session.wasExpired()) }

    // 登录成功：关掉登录页回到「我的」（Session 听众在别处刷新资料和云端记录）
    var done by remember { mutableStateOf(false) }
    fun finish() {
        if (done) return
        done = true
        LibrarySync.pull()
        nav.back()
    }

    // 登录页保持亮屏，扫码等确认时屏幕别灭
    DisposableEffect(Unit) {
        val w = (context as? android.app.Activity)?.window
        w?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { w?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = GD.text) }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 460.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    if (expiredNote && !phoneMode) "请重新扫码登录" else "登录红果账号", color = GD.text, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                )
                Text("登录后推荐按你的红果账号来，并同步观看记录、收藏、预约（只读，不会改动账号）。", color = GD.text2, fontSize = 13.sp, lineHeight = 19.sp)

                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(GD.radius + 2.dp)).background(GD.surface).padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    ModeTab("手机号登录", phoneMode, Modifier.weight(1f)) { phoneMode = true }
                    ModeTab("扫码登录", !phoneMode, Modifier.weight(1f)) { phoneMode = false }
                }

                if (phoneMode) PhonePane(onDone = ::finish, onUseQr = { phoneMode = false })
                else QrPane(onDone = ::finish)
            }
        }
    }
}

@Composable
private fun ModeTab(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(38.dp).clip(RoundedCornerShape(GD.radius)).background(if (selected) GD.surfaceHigh else Color.Transparent).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (selected) GD.text else GD.text2, fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) }
}

// ------------------------------------------------------------------ 手机号 + 验证码

@Composable
private fun PhonePane(onDone: () -> Unit, onUseQr: () -> Unit) {
    val scope = rememberCoroutineScope()
    val account = remember { PhoneLogin() }
    var area by rememberSaveable { mutableStateOf("86") }
    var phone by rememberSaveable { mutableStateOf("") }
    val areaCode = area.ifEmpty { "86" }
    val phoneValid = PhoneLogin.valid(areaCode, phone)
    val fullPhone = if (areaCode == "86") phone else "+$areaCode$phone"
    var code by rememberSaveable { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var sentAt by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var mfa by remember { mutableStateOf<PhoneLogin.Mfa?>(null) }
    var mfaRound by remember { mutableIntStateOf(0) }
    var mfaNote by remember { mutableStateOf("") }
    var mfaWaiting by remember { mutableStateOf(false) }

    LaunchedEffect(sentAt) { while (sentAt > 0 && isActive && System.currentTimeMillis() - sentAt < 60_000) { now = System.currentTimeMillis(); delay(1000) }; now = System.currentTimeMillis() }
    DisposableEffect(Unit) { onDispose { account.cancelMfa() } }
    val cooldown = if (sentAt == 0L) 0 else (60 - (now - sentAt) / 1000).toInt().coerceAtLeast(0)

    fun fail(t: Throwable, fallback: String) {
        // 核心的网络错误会带上整条请求网址，用户看不懂，换成人话
        val raw = t.message?.takeIf { it.isNotBlank() } ?: fallback
        val text = if ("error sending request" in raw) "连不上红果服务器，请换个网络，或关掉去广告 / 代理后再试" else raw
        status = "$text · 可改用「扫码登录」"
    }

    fun send() {
        if (!phoneValid) { status = "请输入正确的手机号"; return }
        if (cooldown > 0 || busy) return
        sentAt = System.currentTimeMillis(); now = sentAt
        status = ""; busy = true
        scope.launch {
            val e = attempt { account.sendCode(fullPhone) }
            busy = false
            if (e == null) status = "验证码已发送" else { sentAt = 0L; fail(e, "发送失败") }
        }
    }

    fun login() {
        if (!phoneValid) { status = "请输入正确的手机号"; return }
        if (code.trim().length < 4) { status = "请输入验证码"; return }
        status = "登录中…"; busy = true
        scope.launch {
            val e = attempt { Session.begin(account.smsLogin(fullPhone, code.trim())) }
            busy = false
            when {
                e == null -> onDone()
                e is PhoneLogin.MfaRequired -> { mfa = e.mfa; status = ""; mfaNote = "" }
                else -> fail(e, "登录失败")
            }
        }
    }

    /** 每 3 秒确认一次，最多等 90 秒；用户没发或服务端还没收到时保持等待。 */
    fun startMfaCheck() {
        val round = ++mfaRound
        val deadline = System.currentTimeMillis() + 90_000
        mfaWaiting = true; mfaNote = "正在确认短信…"
        scope.launch {
            while (round == mfaRound) {
                val e = attempt { Session.begin(account.verifyMfa()) }
                if (round != mfaRound) return@launch
                if (e == null) { mfaWaiting = false; onDone(); return@launch }
                if (e is PhoneLogin.MfaPending) {
                    val left = (deadline - System.currentTimeMillis()) / 1000
                    if (left <= 0) { mfaWaiting = false; mfaNote = "尚未收到短信，请确认已用登录手机发送"; return@launch }
                    mfaNote = "正在等待红果确认短信…（${left} 秒）"; delay(3000)
                } else { mfaWaiting = false; mfa = null; account.cancelMfa(); fail(e, "验证失败"); return@launch }
            }
        }
    }

    val m = mfa
    if (m != null) {
        MfaPane(m, mfaNote, mfaWaiting, onSent = ::startMfaCheck, onBack = { mfaRound++; account.cancelMfa(); mfa = null; mfaWaiting = false; mfaNote = "" })
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(GD.radius + 2.dp)).background(GD.surface).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("+", color = GD.text2, fontSize = 15.sp)
            PlainField(area, { area = it.filter(Char::isDigit).take(4) }, "86", KeyboardType.Phone, Modifier.width(40.dp))
            PlainField(phone, { phone = it.filter(Char::isDigit).take(14) }, "手机号", KeyboardType.Phone, Modifier.weight(1f))
        }
        Row(
            Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(GD.radius + 2.dp)).background(GD.surface).padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlainField(code, { code = it.filter(Char::isDigit).take(8) }, "验证码", KeyboardType.NumberPassword, Modifier.weight(1f))
            TextButton(onClick = ::send, enabled = !busy && cooldown == 0 && phoneValid) {
                Text(if (cooldown > 0) "${cooldown}s" else if (sentAt == 0L) "发送验证码" else "重新获取", color = if (!busy && cooldown == 0 && phoneValid) GD.accent else GD.text3, fontSize = 14.sp)
            }
        }
        Box(
            Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(GD.radius + 2.dp)).background(if (busy || code.length < 4 || !phoneValid) GD.accent.copy(alpha = 0.4f) else GD.accent)
                .clickable(enabled = !busy && code.length >= 4 && phoneValid, onClick = ::login),
            contentAlignment = Alignment.Center,
        ) {
            if (busy && status == "登录中…") CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
            else Text("登录", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        if (status.isNotEmpty()) Text(status, color = GD.text2, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        if (status.contains("扫码登录")) TextButton(onClick = onUseQr, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("去扫码登录", color = GD.accent, fontSize = 14.sp) }
        Text("验证码由红果发到你的手机，果多只转交给红果登录，不保存手机号。", color = GD.text3, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun MfaPane(m: PhoneLogin.Mfa, note: String, waiting: Boolean, onSent: () -> Unit, onBack: () -> Unit) {
    val uri = LocalUriHandler.current
    val qr = remember(m) { smsQr(m.number, m.content) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("需要完成短信验证", color = GD.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("用登录的手机号发送以下短信，完成后点「我已发送」", color = GD.text2, fontSize = 14.sp, lineHeight = 20.sp)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(GD.surface).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("发送到", color = GD.text3, fontSize = 12.sp)
                Text(m.number, color = GD.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("短信内容", color = GD.text3, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                Text(m.content, color = GD.accent, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (qr != null) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Color.White).padding(6.dp)) {
                    Image(qr.asImageBitmap(), contentDescription = "短信二维码", modifier = Modifier.size(120.dp))
                }
                Text("另一台手机扫码直接发", color = GD.text3, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
        // 就在这台手机上登录：直接拉起短信 App，号码和内容都填好
        Box(
            Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(GD.radius + 2.dp)).background(GD.surfaceHigh)
                .clickable { runCatching { uri.openUri("sms:${m.number.replace(" ", "")}?body=${java.net.URLEncoder.encode(m.content, "UTF-8").replace("+", "%20")}") } },
            contentAlignment = Alignment.Center,
        ) { Text("去发短信", color = GD.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
        Box(
            Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(GD.radius + 2.dp)).background(if (waiting) GD.accent.copy(alpha = 0.4f) else GD.accent)
                .clickable(enabled = !waiting, onClick = onSent),
            contentAlignment = Alignment.Center,
        ) { Text("我已发送", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
        TextButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("返回", color = GD.text2, fontSize = 14.sp) }
        if (note.isNotEmpty()) Text(note, color = GD.text3, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

// ------------------------------------------------------------------ 扫码

@Composable
private fun QrPane(onDone: () -> Unit) {
    var image by remember { mutableStateOf<Bitmap?>(null) }
    var hint by remember { mutableStateOf("正在获取二维码…") }
    var detail by remember { mutableStateOf("") }
    var scanned by remember { mutableStateOf(false) }
    var expired by remember { mutableStateOf(false) }
    var leftSec by remember { mutableIntStateOf(0) }
    var round by remember { mutableIntStateOf(0) }

    // 一张码的一生：取码 → 倒计时 + 每 1.8 秒轮询 → 确认 / 过期 / 取消；到期自动换新码，连续换 10 次后停下等手动刷新
    LaunchedEffect(round) {
        var refreshes = 0
        while (isActive) {
            val session = QrLogin()
            hint = "正在获取二维码…"; detail = ""; scanned = false; expired = false; leftSec = 0
            val startErr = attempt { session.start() }
            if (startErr != null) { hint = "二维码获取失败，请检查网络"; detail = startErr.message ?: ""; expired = true; return@LaunchedEffect }
            image = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(session.image, 0, session.image.size) }
            hint = "请用另一台手机的红果 App 扫码"
            val issued = System.currentTimeMillis()
            val expiresAt = maxOf(issued + 5000, session.expiresAt)
            var nextPoll = 0L
            var ended = false
            while (isActive && !ended) {
                val now = System.currentTimeMillis()
                val left = expiresAt - now
                if (left <= 0) break
                leftSec = ((left + 999) / 1000).toInt()
                if (now >= nextPoll) {
                    nextPoll = now + 1800
                    val state = try { withContext(Dispatchers.IO) { session.poll() } } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
                    when (state) {
                        QrLogin.State.CONFIRMED -> {
                            hint = "登录成功，正在进入…"
                            withContext(Dispatchers.IO) { try { Account.profile() } catch (_: Throwable) { } }
                            onDone(); return@LaunchedEffect
                        }
                        QrLogin.State.SCANNED -> { hint = "已扫码，等待手机确认"; scanned = true }
                        QrLogin.State.EXPIRED -> ended = true
                        QrLogin.State.CANCELED -> { refreshes = 0; hint = "已取消，二维码已刷新"; ended = true }
                        else -> Unit
                    }
                }
                delay(500)
            }
            if (!isActive) return@LaunchedEffect
            if (++refreshes > 10) { hint = "二维码已过期"; detail = ""; expired = true; return@LaunchedEffect }
        }
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(220.dp).clip(RoundedCornerShape(16.dp)).background(Color.White), contentAlignment = Alignment.Center) {
            val bmp = image
            if (bmp != null) Image(bmp.asImageBitmap(), contentDescription = "登录二维码", modifier = Modifier.size(200.dp).then(if (scanned || expired) Modifier.background(Color.White.copy(alpha = 0.2f)) else Modifier))
            else CircularProgressIndicator(color = GD.accent, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
            if (scanned) Box(Modifier.fillMaxSize().background(Color(0xE6FFFFFF)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("扫码成功", color = Color(0xFF1C1C1E), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("请在手机上确认登录", color = Color(0xFF6B6B6B), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        Text(hint, color = GD.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        if (leftSec > 0 && !scanned) Text("${leftSec} 秒后刷新", color = GD.text3, fontSize = 12.sp)
        if (detail.isNotEmpty()) Text(detail, color = GD.text3, fontSize = 12.sp, textAlign = TextAlign.Center)
        if (expired) TextButton(onClick = { round++ }) { Text("刷新二维码", color = GD.accent, fontSize = 15.sp) }
        Text(
            "用另一台已登录红果的手机，打开红果 App「我的 → 右上角扫一扫」，对准这个二维码扫描并确认。\n红果不支持识别截图或相册里的二维码；只有这一台手机时请用「手机号登录」。",
            color = GD.text3, fontSize = 12.sp, lineHeight = 17.sp, textAlign = TextAlign.Center,
        )
    }
}

// ------------------------------------------------------------------ 小件

@Composable
private fun PlainField(value: String, onChange: (String) -> Unit, hint: String, type: KeyboardType, modifier: Modifier) {
    androidx.compose.foundation.text.BasicTextField(
        value = value, onValueChange = onChange, singleLine = true, modifier = modifier,
        textStyle = androidx.compose.ui.text.TextStyle(color = GD.text, fontSize = 16.sp),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(GD.accent),
        keyboardOptions = KeyboardOptions(keyboardType = type),
        decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (value.isEmpty()) Text(hint, color = GD.text3, fontSize = 16.sp); inner() } },
    )
}

/** 短信二维码：手机相机扫一下直接拉起短信 App，号码和内容都填好（同 TV：不经第三方网站）。 */
private fun smsQr(number: String?, content: String?): Bitmap? {
    if (number == null || content == null) return null
    val n = number.replace(" ", "")
    if (!n.matches(Regex("\\+?[0-9]{5,20}")) || content.isEmpty() || content.length > 256 || content.any { it.code < 0x20 || it.code == 0x7f }) return null
    return try {
        val hints = mapOf(
            com.google.zxing.EncodeHintType.MARGIN to 0,
            com.google.zxing.EncodeHintType.CHARACTER_SET to "UTF-8",
            com.google.zxing.EncodeHintType.ERROR_CORRECTION to com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.M,
        )
        val m = com.google.zxing.MultiFormatWriter().encode("SMSTO:$n:$content", com.google.zxing.BarcodeFormat.QR_CODE, 240, 240, hints)
        val bmp = Bitmap.createBitmap(m.width, m.height, Bitmap.Config.RGB_565)
        for (y in 0 until m.height) for (x in 0 until m.width) bmp.setPixel(x, y, if (m.get(x, y)) 0xFF111111.toInt() else 0xFFFFFFFF.toInt())
        bmp
    } catch (_: Throwable) { null }
}

/** 在 IO 线程跑一件阻塞的事，成功返回 null，失败返回异常（取消照常往外抛）。 */
private suspend fun attempt(work: () -> Unit): Throwable? =
    withContext(Dispatchers.IO) { try { work(); null } catch (e: CancellationException) { throw e } catch (t: Throwable) { t } }
