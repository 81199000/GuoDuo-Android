package me.rrmm.guoduo.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.HeartBroken
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ink.pengfei.lvguo.App
import ink.pengfei.lvguo.net.OtherSources
import ink.pengfei.lvguo.net.Session
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.data.Bullet
import me.rrmm.guoduo.data.readable
import me.rrmm.guoduo.player.PlayerHolder
import kotlin.math.roundToInt

/** 点中的一条弹幕。hold 停住它并回它现在的位置，已经飘走回 null；release 放开 */
class DanmakuHit(val bullet: Bullet, val hold: () -> Rect?, val release: () -> Unit)

/** 正在画弹幕的那一层交出来的口子 */
class DanmakuPort(val find: (Offset) -> DanmakuHit?, val add: (Bullet) -> Unit, val drop: (String) -> Unit)

/** 点了「不喜欢」或举报过的弹幕，以后不再出 */
object DanmakuHidden {
    private const val KEY = "dm_hidden"
    private fun list() = App.prefs().getString(KEY, "").orEmpty().split(',').filter { it.isNotEmpty() }
    val all: Set<String> get() = list().toSet()
    fun add(id: String) { App.prefs().edit().putString(KEY, (list() - id + id).takeLast(1000).joinToString(",")).apply() }
}

/** 弹幕的点按菜单和发送，整个播放页一份。菜单：点赞 / 回复 / 加一 / 不喜欢 / 更多（复制、举报） */
class DanmakuDeck(private val holder: PlayerHolder, private val scope: CoroutineScope, private val flash: (String, Long, Boolean) -> Unit) {
    internal val side = SideEngine()
    /** 顶部飘入也整页共用一份，换集不清屏 */
    internal val fly = DanmakuEngine()
    var port: DanmakuPort? = null

    var item by mutableStateOf<Bullet?>(null); private set
    var rect by mutableStateOf(Rect.Zero); private set
    var touchX by mutableStateOf(0f); private set
    /** 变一次就重新数收起的时间 */
    var closeAt by mutableStateOf(0L); private set
    val liked = mutableStateMapOf<String, Boolean>()
    /** 输入栏开着；replyTo 有值 = 回复这条弹幕 */
    var composing by mutableStateOf(false)
    var replyTo by mutableStateOf<Bullet?>(null)
    var moreFor by mutableStateOf<Bullet?>(null)
    var reportFor by mutableStateOf<Bullet?>(null)
    val draft = EmojiInput()
    val replyDraft = EmojiInput()

    private var probed: Pair<DanmakuHit, Float>? = null
    private var held: DanmakuHit? = null
    private val busy = HashSet<String>()

    /** 手指刚落下就记住碰到哪条：单击要等双击判定，等完弹幕已经飘走一截 */
    fun touch(p: Offset) { probed = port?.find?.invoke(p)?.let { it to p.x } }

    /** 单击：点中弹幕就开菜单，菜单开着点别处就收起。返回 true = 这一下已经用掉，不再暂停 */
    fun tap(): Boolean {
        val hit = probed
        probed = null
        val wasOpen = item != null
        close()
        val r = hit?.first?.hold?.invoke() ?: return wasOpen
        held = hit.first; rect = r; touchX = hit.second; item = hit.first.bullet
        closeSoon(6000)
        return true
    }

    fun close() { held?.release?.invoke(); held = null; item = null }
    private fun closeSoon(ms: Long) { closeAt = System.currentTimeMillis() + ms }

    private fun signedIn(): Boolean {
        if (Session.loggedIn()) return true
        flash("登录红果账号后才能操作弹幕（我的 → 登录）", 3000, true)
        return false
    }

    /** 同一条的同一个动作没回来之前不重复发 */
    private fun run(key: String, failed: () -> Unit = {}, work: suspend () -> Unit) {
        if (!busy.add(key)) return
        scope.launch {
            try { work() } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                android.util.Log.w("GuoDuo", "弹幕操作失败 ${key.substringBefore('-')}：${e.message}")
                failed(); flash(e.readable(), 3000, true)
            } finally { busy.remove(key) }
        }
    }

    fun isLiked(b: Bullet) = liked[b.id] ?: b.liked

    fun like(b: Bullet) {
        val at = place() ?: return
        if ("like-${b.id}" in busy || !signedIn()) return
        val on = !isLiked(b)
        liked[b.id] = on
        closeSoon(800)
        run("like-${b.id}", failed = { liked[b.id] = !on }) { Api.danmakuAct("like", on, b, at.first, at.second) }
    }

    fun addOne(b: Bullet) {
        val at = place() ?: return
        close()
        if (!signedIn()) return
        val ms = holder.player.currentPosition
        run("addone-${b.id}") {
            val (id, _) = Api.sendDanmaku(at.first, at.second, b.text, ms, addOneParent = b.id)
            showMine(b.text, id, at.second)
            flash("已加一", 1400, false)
            // 弹幕已经发出去了，给原弹幕记数失败不算加一失败
            try { Api.danmakuAct("addOne", true, b, at.first, at.second, mapOf("mineId" to id)) }
            catch (e: CancellationException) { throw e } catch (e: Throwable) { android.util.Log.w("GuoDuo", "弹幕加一记数失败：${e.message}") }
        }
    }

    fun dislike(b: Bullet) {
        val at = place() ?: return
        close()
        if (!signedIn()) return
        run("dislike-${b.id}") { Api.danmakuAct("dislike", true, b, at.first, at.second); hide(b.id); flash("这条弹幕不再显示", 1400, false) }
    }

    fun report(b: Bullet, reason: Pair<Int, String>) {
        val at = place() ?: return
        if (!signedIn()) return
        run("report-${b.id}") {
            Api.danmakuAct("report", true, b, at.first, at.second, mapOf("reasonId" to reason.first, "reason" to reason.second))
            hide(b.id); flash("已举报，这条弹幕不再显示", 2000, false)
        }
    }

    fun openReply(b: Bullet) { close(); if (signedIn()) { replyDraft.clear(); replyTo = b } }

    /** 发弹幕要登录红果账号；没登录先说清去哪登 */
    fun openComposer() {
        close()
        when {
            OtherSources.`is`(holder.current?.seriesId) -> flash("这个来源不支持发弹幕", 1400, false)
            !Session.loggedIn() -> flash("登录红果账号后才能发弹幕（我的 → 登录）", 3000, true)
            else -> composing = true
        }
    }

    /** 发到这一集现在放到的位置；发出去后自己屏上马上出一次 */
    fun send() {
        val text = draft.trimmed
        val at = place()
        if (at == null) { flash("这一集还没加载好，稍后再发", 2000, false); return }
        if (text.isEmpty()) return
        val ms = holder.player.currentPosition
        run("send") {
            val (id, status) = Api.sendDanmaku(at.first, at.second, text, ms)
            draft.clear()
            showMine(text, id, at.second)
            // 刚发出时红果回 2 是初始状态，过后会转成公开，不能当成别人看不到
            when (status) {
                1 -> flash("弹幕已发出", 1400, false)
                2 -> flash("弹幕已发出，红果处理后别人就能看到", 3000, false)
                else -> flash("弹幕已提交", 2000, false)
            }
        }
    }

    fun sendReply(b: Bullet) {
        val text = replyDraft.trimmed
        val at = place() ?: return
        if (text.isEmpty()) return
        val ms = holder.player.currentPosition
        run("reply-${b.id}") {
            Api.danmakuAct("reply", true, b, at.first, at.second, mapOf("text" to text, "offsetMs" to ms))
            replyDraft.clear()
            showMine(text, "", at.second)
            flash("已回复", 1400, false)
        }
    }

    private fun place(): Pair<String, String>? {
        val id = holder.current?.seriesId ?: return null
        return id to (holder.vid?.takeIf { it.isNotEmpty() } ?: return null)
    }

    private fun showMine(text: String, id: String, vid: String) {
        if (holder.vid == vid) port?.add?.invoke(Bullet(text, holder.player.currentPosition + 300, id, mine = true))
    }

    private fun hide(id: String) { DanmakuHidden.add(id); port?.drop?.invoke(id) }

    companion object {
        val REASONS = listOf(
            59 to "侵害未成年人", 50 to "垃圾广告", 51 to "涉黄低俗", 52 to "攻击谩骂", 53 to "违法有害",
            54 to "不实信息", 55 to "恶意催更", 56 to "恶意灌水", 57 to "恶意剧透", 58 to "其他问题",
        )
    }
}

/** 点中弹幕弹出的菜单，跟弹幕画在同一层，坐标一致 */
@Composable
internal fun DanmakuMenu(deck: DanmakuDeck) {
    val b = deck.item ?: return
    LaunchedEffect(deck.closeAt) { delay((deck.closeAt - System.currentTimeMillis()).coerceAtLeast(0)); deck.close() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val dp = constraints.maxWidth / maxWidth.value
        val w = minOf(296f * dp, constraints.maxWidth - 20 * dp); val h = 62 * dp; val tip = 7 * dp
        val x = (deck.touchX - w / 2).coerceIn(10 * dp, maxOf(10 * dp, constraints.maxWidth - w - 10 * dp))
        // 弹幕在上半屏菜单放下面，在下半屏放上面
        val below = deck.rect.center.y < constraints.maxHeight * 0.5f
        val y = if (below) deck.rect.bottom + 9 * dp else deck.rect.top - h - 9 * dp
        val arrow = (deck.touchX - x).coerceIn(18 * dp, w - 18 * dp)
        Box(Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }.size((w / dp).dp, 62.dp).semantics { contentDescription = "弹幕菜单" }) {
            Canvas(Modifier.fillMaxSize()) {
                val fill = GD.panelGlass
                drawRoundRect(fill, cornerRadius = CornerRadius(14 * dp))
                val base = if (below) 0f else size.height; val point = if (below) -tip else size.height + tip
                drawPath(Path().apply { moveTo(arrow - 8 * dp, base); lineTo(arrow, point); lineTo(arrow + 8 * dp, base); close() }, fill)
            }
            val on = deck.isLiked(b)
            val likes = b.likes + (if (on) 1 else 0) - (if (b.liked) 1 else 0)
            Row(Modifier.fillMaxSize().padding(horizontal = 6.dp)) {
                MenuKey(if (on) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (likes > 0) "点赞 ${countText(likes)}" else "点赞", if (on) GD.accent else GD.onMedia) { deck.like(b) }
                MenuKey(Icons.Outlined.ChatBubbleOutline, "回复") { deck.openReply(b) }
                MenuKey(Icons.Outlined.AddComment, "加一") { deck.addOne(b) }
                MenuKey(Icons.Filled.HeartBroken, "不喜欢") { deck.dislike(b) }
                MenuKey(Icons.Filled.MoreHoriz, "更多") { deck.close(); deck.moreFor = b }
            }
        }
    }
}

@Composable
private fun RowScope.MenuKey(icon: ImageVector, title: String, tint: Color = GD.onMedia, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
        Text(title, color = GD.onMedia, fontSize = 12.sp, lineHeight = 14.sp, maxLines = 1, softWrap = false)
    }
}

/** 剧名上方的「弹」按钮 */
@Composable
fun DanmakuEntryButton(onClick: () -> Unit) {
    Box(
        Modifier.size(34.dp).clip(CircleShape).background(GD.glass).border(0.5.dp, GD.glassStroke, CircleShape).clickable(onClick = onClick).semantics { contentDescription = "发弹幕" },
        contentAlignment = Alignment.Center,
    ) { Text("弹", color = GD.onMedia, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
}

/** 输入栏、「更多」和举报：各自单独一层，键盘起落不顶动底下的播放页 */
@Composable
fun DanmakuDialogs(deck: DanmakuDeck, flash: (String) -> Unit) {
    val context = LocalContext.current
    if (deck.composing) DanmakuComposer(deck.draft, "发条友善的弹幕吧", toggle = true, onClose = { deck.composing = false }) { deck.composing = false; deck.send() }
    deck.replyTo?.let { b -> DanmakuComposer(deck.replyDraft, "回复：${b.text}", toggle = false, onClose = { deck.replyTo = null }) { deck.replyTo = null; deck.sendReply(b) } }
    deck.moreFor?.let { b ->
        ChoiceDialog(b.text, listOf("复制", "举报"), onClose = { deck.moreFor = null }) { i ->
            deck.moreFor = null
            if (i == 0) {
                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("弹幕", b.text))
                flash("已复制")
            } else deck.reportFor = b
        }
    }
    deck.reportFor?.let { b ->
        ChoiceDialog("举报这条弹幕", DanmakuDeck.REASONS.map { it.second }, onClose = { deck.reportFor = null }) { i -> deck.reportFor = null; deck.report(b, DanmakuDeck.REASONS[i]) }
    }
}

@Composable
private fun ChoiceDialog(title: String, options: List<String>, onClose: () -> Unit, onPick: (Int) -> Unit) {
    Dialog(onClose) {
        Column(Modifier.widthIn(max = 320.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(GD.panel).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
            Text(title, color = GD.text2, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
            options.forEachIndexed { i, name ->
                Text(name, color = GD.text, fontSize = 16.sp, modifier = Modifier.fillMaxWidth().clickable { onPick(i) }.padding(horizontal = 20.dp, vertical = 13.dp))
            }
        }
    }
}

/** 贴着键盘的一层：点上面空白处收起。弹幕和评论的输入栏共用 */
@Composable
fun BottomInput(onClose: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        LaunchedEffect(window) { window?.setDimAmount(0f) }
        Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClose)) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)).background(GD.surface)
                    .clickable(remember { MutableInteractionSource() }, indication = null) { }
                    .then(SideSafe).navigationBarsPadding().imePadding().padding(horizontal = 14.dp, vertical = 12.dp),
            ) { content() }
        }
    }
}

@Composable
private fun DanmakuComposer(input: EmojiInput, hint: String, toggle: Boolean, onClose: () -> Unit, onSend: () -> Unit) {
    BottomInput(onClose) { ComposerBody(input, hint, limit = 100, onSend = onSend, leading = if (!toggle) null else ({
        val on = DanmakuPrefs.on
        Box(Modifier.size(34.dp, 40.dp).clickable { DanmakuPrefs.on = !on }.semantics { contentDescription = if (on) "关闭弹幕" else "打开弹幕" }, contentAlignment = Alignment.Center) {
            Text("弹", color = if (on) GD.text else GD.text3, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Icon(if (on) Icons.Filled.CheckCircle else Icons.Filled.Cancel, contentDescription = null, tint = if (on) GD.accent else GD.text3,
                modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 5.dp).size(13.dp).background(GD.surface, CircleShape))
        }
    })) }
}

/** 输入框 + 表情 + 发表。emojiFirst = 一打开就展开表情 */
@Composable
fun ComposerBody(
    input: EmojiInput, hint: String, limit: Int, emojiFirst: Boolean = false, hasExtra: Boolean = false,
    leading: (@Composable () -> Unit)? = null, above: (@Composable () -> Unit)? = null, onSend: () -> Unit,
) {
    var emoji by remember { mutableStateOf(emojiFirst) }
    val count = input.trimmed.let { it.codePointCount(0, it.length) }
    val can = (count > 0 || hasExtra) && count <= limit
    val send = { if (can) onSend() }
    LaunchedEffect(input.focused) { if (input.focused) emoji = false }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        above?.invoke()
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            leading?.invoke()
            Row(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(GD.tileOff).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.Bottom) {
                EmojiField(input, hint, Modifier.weight(1f).heightIn(min = 40.dp), autoFocus = !emojiFirst, onSend = send)
                if (count > limit) Text("$count/$limit", color = GD.accent, fontSize = 11.sp, modifier = Modifier.padding(bottom = 13.dp))
                Box(Modifier.size(38.dp, 40.dp).clickable { if (emoji) input.focus() else { emoji = true; input.blur() } }, contentAlignment = Alignment.Center) {
                    Icon(if (emoji) Icons.Filled.Keyboard else Icons.Outlined.EmojiEmotions, contentDescription = if (emoji) "键盘" else "表情", tint = GD.text, modifier = Modifier.size(23.dp))
                }
            }
            Box(Modifier.height(40.dp), contentAlignment = Alignment.Center) {
                Text(
                    "发表", color = GD.onMedia, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(GD.accent.copy(alpha = if (can) 1f else 0.35f)).clickable(enabled = can, onClick = send).padding(horizontal = 15.dp, vertical = 7.dp),
                )
            }
        }
        EmojiQuickRow(input)
        if (emoji) EmojiPanel(input)
    }
}
