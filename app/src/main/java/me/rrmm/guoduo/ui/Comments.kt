package me.rrmm.guoduo.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ink.pengfei.lvguo.net.Session
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.data.Comment
import me.rrmm.guoduo.data.CommentImage
import me.rrmm.guoduo.data.PlayItem
import me.rrmm.guoduo.data.ReplyTarget
import me.rrmm.guoduo.data.readable
import java.io.ByteArrayOutputStream
import java.io.IOException

/** 正文里的表情记号显示成图 */
@Composable
fun EmojiText(text: String, color: Color, fontSize: TextUnit, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    val used = remember(text) { Emoji.TOKEN.findAll(text).map { it.value }.filter { it in Emoji.IDS }.toSet() }
    val shown = remember(text) {
        buildAnnotatedString {
            var at = 0
            for (m in Emoji.TOKEN.findAll(text)) {
                if (m.value !in used) continue
                append(text.substring(at, m.range.first)); appendInlineContent(m.value, m.value); at = m.range.last + 1
            }
            append(text.substring(at))
        }
    }
    val inline = used.associateWith { token ->
        InlineTextContent(Placeholder(fontSize * 1.3f, fontSize * 1.3f, PlaceholderVerticalAlign.TextCenter)) {
            androidx.compose.foundation.Image(painterResource(Emoji.IDS.getValue(token)), contentDescription = null, modifier = Modifier.fillMaxSize())
        }
    }
    Text(shown, color = color, fontSize = fontSize, lineHeight = fontSize * 1.4f, inlineContent = inline, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

private class CommentThread(val items: List<Comment> = emptyList(), val cursor: String = "", val more: Boolean = true, val open: Boolean = false, val loading: Boolean = false)

private class CommentStore(private val series: String, private val vid: String?, private val scope: CoroutineScope) {
    val rows = mutableStateListOf<Comment>()
    val threads = mutableStateMapOf<String, CommentThread>()
    var total by mutableStateOf(0L); private set
    var cursor by mutableStateOf(""); private set
    var more by mutableStateOf(false); private set
    var loaded by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var sending by mutableStateOf(false); private set
    var failure by mutableStateOf<String?>(null)
    private var loading = false

    suspend fun load() {
        if (loading) return
        loading = true; error = null
        try {
            val page = Api.comments(series, vid, cursor)
            val known = rows.mapTo(HashSet()) { it.id }
            rows.addAll(page.items.filter { known.add(it.id) })
            if (page.total > 0) total = page.total
            more = page.more && page.next.isNotEmpty() && page.next != cursor && page.items.isNotEmpty()
            cursor = page.next; loaded = true
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { error = e.readable() } finally { loading = false }
    }

    fun collapse(id: String) { threads[id]?.let { threads[id] = CommentThread(it.items, it.cursor, it.more) } }

    fun expand(id: String) {
        val t = threads[id] ?: CommentThread()
        if (t.loading) return
        // 收起过的直接再打开，不重拉
        if (!t.open && t.items.isNotEmpty()) { threads[id] = CommentThread(t.items, t.cursor, t.more, open = true); return }
        threads[id] = CommentThread(t.items, t.cursor, t.more, open = true, loading = true)
        scope.launch {
            try {
                val page = Api.commentReplies(series, vid, id, t.cursor)
                val now = threads[id]?.items ?: t.items
                val known = now.mapTo(HashSet()) { it.id }
                threads[id] = CommentThread(now + page.items.filter { known.add(it.id) }, page.next, page.more && page.next.isNotEmpty() && page.items.isNotEmpty(), open = true)
            } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                threads[id] = CommentThread(t.items, t.cursor, t.more, open = t.items.isNotEmpty())
                failure = e.readable()
            }
        }
    }

    fun toggleLike(c: Comment, parent: String?) {
        val on = !c.liked
        flip(c.id, parent, on)
        scope.launch {
            try { Api.likeComment(c.id, on, isReply = parent != null) }
            catch (e: CancellationException) { throw e } catch (e: Throwable) { flip(c.id, parent, !on); failure = e.readable() }
        }
    }

    private fun flip(id: String, parent: String?, on: Boolean) {
        fun Comment.set() = if (id != this.id || liked == on) this else copy(liked = on, likes = (likes + if (on) 1 else -1).coerceAtLeast(0))
        if (parent == null) { val i = rows.indexOfFirst { it.id == id }; if (i >= 0) rows[i] = rows[i].set() }
        else threads[parent]?.let { t -> threads[parent] = CommentThread(t.items.map { it.set() }, t.cursor, t.more, t.open, t.loading) }
    }

    fun send(context: Context, text: String, picture: Uri?, to: ReplyTarget?, done: () -> Unit) {
        if (sending) return
        sending = true
        scope.launch {
            try {
                val jpeg = picture?.let { withContext(Dispatchers.IO) { jpeg(context, it) } }
                var c = Api.sendComment(series, vid, text, jpeg, to)
                if (c.user.isEmpty()) c = c.copy(user = "我")
                if (c.text.isEmpty()) c = c.copy(text = text)
                if (c.id.isEmpty()) c = c.copy(id = "mine-${System.currentTimeMillis()}")
                total += 1
                if (to == null) rows.add(0, c) else {
                    if (to.reply != null && c.replyTo.isEmpty()) c = c.copy(replyTo = to.name)
                    val i = rows.indexOfFirst { it.id == to.comment }
                    val known = rows.getOrNull(i)?.replies ?: 0
                    val t = threads[to.comment] ?: CommentThread()
                    threads[to.comment] = CommentThread(t.items + c, t.cursor, t.more && !(t.items.isEmpty() && known == 0), open = true)
                    if (i >= 0) rows[i] = rows[i].copy(replies = known + 1)
                }
                done()
            } catch (e: CancellationException) { throw e } catch (e: Throwable) { failure = e.readable() } finally { sending = false }
        }
    }

    /** 长边压到 2048，再转 JPEG */
    private fun jpeg(context: Context, uri: Uri): ByteArray {
        val bitmap = try {
            if (android.os.Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val k = 2048f / maxOf(info.size.width, info.size.height)
                if (k < 1f) d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
            } else {
                @Suppress("DEPRECATION") val full = android.provider.MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                val k = 2048f / maxOf(full.width, full.height)
                if (k < 1f) Bitmap.createScaledBitmap(full, (full.width * k).toInt().coerceAtLeast(1), (full.height * k).toInt().coerceAtLeast(1), true) else full
            }
        } catch (e: Exception) { throw IOException("这张图片用不了，换一张试试", e) }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
    }
}

private const val HINT = "有趣评论千千万，不如你也来一条？"
private enum class Start { Keyboard, Emoji }

/** 本集评论：点赞、回复、展开回复、发评论（文字、表情、一张图） */
@Composable
fun CommentPanel(item: PlayItem, vid: String?, fillsPane: Boolean, atTop: Boolean = true, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val nav = LocalNav.current
    val id = vid ?: item.vid
    val store = remember(item.key, id) { CommentStore(item.seriesId, id, scope) }
    val draft = remember(item.key) { EmojiInput() }
    var target by remember(item.key) { mutableStateOf<ReplyTarget?>(null) }
    var picture by remember(item.key) { mutableStateOf<Uri?>(null) }
    var composer by remember(item.key) { mutableStateOf<Start?>(null) }
    var viewing by remember { mutableStateOf<String?>(null) }
    val close by rememberUpdatedState(onClose)
    LaunchedEffect(store) { store.load() }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) { picture = uri; composer = Start.Keyboard } }
    val choose = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    val signedIn: (() -> Unit) -> Unit = { then -> if (Session.loggedIn()) then() else nav.login() }
    val aim: (ReplyTarget?) -> Unit = { t -> if (t != target) { target = t; draft.clear(); picture = null } }
    val reply: (Comment, Comment?) -> Unit = { c, parent ->
        if (!store.sending) signedIn { aim(ReplyTarget((parent ?: c).id, if (parent == null) null else c, c.user.ifEmpty { "红果用户" })); composer = Start.Keyboard }
    }

    Column(
        Modifier.fillMaxSize().then(if (fillsPane) Modifier.background(GD.surface) else Modifier)
            // 下半屏（桌面姿态）不挨着状态栏，不用再让一截
            .then(if (fillsPane && atTop) Modifier.statusBarsPadding() else Modifier)
            .twoFingerSwipeClose { close() },
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (store.total > 0) "${countText(store.total)} 条评论" else "评论", color = GD.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "收起评论", tint = GD.text2) }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            items(store.rows, key = { it.id }) { c ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CommentRow(c, small = false, onLike = { signedIn { store.toggleLike(c, null) } }, onReply = { reply(c, null) }, onImage = { viewing = it })
                    val t = store.threads[c.id]
                    val open = t?.open == true
                    val left = (c.replies - if (open) t!!.items.size else 0).coerceAtLeast(0)
                    if (c.real && (open || left > 0)) Column(Modifier.padding(start = 42.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (open) t!!.items.forEach { r -> CommentRow(r, small = true, onLike = { signedIn { store.toggleLike(r, c.id) } }, onReply = { reply(r, c) }, onImage = { viewing = it }) }
                        when {
                            t?.loading == true -> CircularProgressIndicator(color = GD.text2, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            open && !t!!.more -> ThreadButton("收起") { store.collapse(c.id) }
                            else -> ThreadButton(if (open) "展开更多回复" else "展开${left}条回复") { store.expand(c.id) }
                        }
                    }
                }
            }
            item {
                Box(Modifier.fillMaxWidth().heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                    val message = store.error
                    when {
                        message != null -> Text("$message　点这里重试", color = GD.text2, fontSize = 13.sp, modifier = Modifier.clickable { scope.launch { store.load() } })
                        store.loaded && store.rows.isEmpty() -> Text("本集还没有评论", color = GD.text2, fontSize = 13.sp)
                        store.more || !store.loaded -> {
                            CircularProgressIndicator(color = GD.text2, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                            if (store.loaded) LaunchedEffect(store.cursor) { store.load() }
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(GD.surfaceHigh))
        Row(Modifier.fillMaxWidth().then(if (fillsPane) Modifier.navigationBarsPadding() else Modifier).padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(12.dp)).background(GD.tileOff).clickable(enabled = !store.sending) { signedIn { aim(null); composer = Start.Keyboard } }.padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (draft.text.isEmpty() || target != null) Text(HINT, color = GD.text2, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                else EmojiText(draft.text, GD.text, 14.sp, maxLines = 1)
            }
            if (store.sending) Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = GD.text2, strokeWidth = 2.dp, modifier = Modifier.size(20.dp)) }
            else {
                IconButton(onClick = { signedIn { aim(null); choose() } }, Modifier.size(42.dp)) { Icon(Icons.Outlined.Image, contentDescription = "图片", tint = GD.text) }
                IconButton(onClick = { signedIn { aim(null); composer = Start.Emoji } }, Modifier.size(42.dp)) { Icon(Icons.Outlined.EmojiEmotions, contentDescription = "表情", tint = GD.text) }
            }
        }
    }

    composer?.let { start ->
        BottomInput({ composer = null }) {
            ComposerBody(
                draft, target?.let { "回复 ${it.name}" } ?: HINT, limit = 200, emojiFirst = start == Start.Emoji, hasExtra = picture != null,
                leading = { Box(Modifier.size(34.dp, 40.dp).clickable { choose() }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Image, contentDescription = "图片", tint = GD.text, modifier = Modifier.size(23.dp)) } },
                above = picture?.let { uri -> {
                    Box {
                        coil.compose.AsyncImage(uri, contentDescription = "要发的图片", contentScale = ContentScale.Crop, modifier = Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)))
                        Icon(Icons.Filled.Cancel, contentDescription = "去掉图片", tint = GD.onMedia, modifier = Modifier.align(Alignment.TopEnd).size(24.dp).background(GD.scrim, CircleShape).clickable { picture = null })
                    }
                } },
            ) {
                composer = null
                // 没发出去就留着草稿，点开还能接着发
                store.send(context, draft.trimmed, picture, target) { draft.clear(); picture = null; target = null }
            }
        }
    }
    store.failure?.let { text ->
        Dialog({ store.failure = null }) {
            Column(Modifier.clip(RoundedCornerShape(16.dp)).background(GD.panel).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("没有成功", color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(text, color = GD.text2, fontSize = 14.sp)
                Text("好", color = GD.accent, fontSize = 16.sp, modifier = Modifier.align(Alignment.End).clickable { store.failure = null }.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
    }
    viewing?.let { url ->
        Dialog({ viewing = null }, DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(GD.ink).clickable { viewing = null }) { Cover(url, Modifier.fillMaxSize(), requestWidthPx = 0, scale = ContentScale.Fit) }
        }
    }
}

@Composable
private fun ThreadButton(title: String, onClick: () -> Unit) {
    Row(Modifier.heightIn(min = 28.dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.width(22.dp).height(0.5.dp).background(GD.text3))
        Text(title, color = GD.text2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CommentRow(c: Comment, small: Boolean, onLike: () -> Unit, onReply: () -> Unit, onImage: (String) -> Unit) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Cover(c.avatar, Modifier.size(if (small) 24.dp else 32.dp).clip(CircleShape), requestWidthPx = 96)
        Column(
            Modifier.weight(1f).combinedClickable(onLongClick = {
                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("评论", c.text))
                android.widget.Toast.makeText(context, "已复制", android.widget.Toast.LENGTH_SHORT).show()
            }, onClick = { if (c.real) onReply() }),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(c.user.ifEmpty { "红果用户" } + if (c.replyTo.isEmpty()) "" else " 回复 ${c.replyTo}", color = GD.text2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (c.text.isNotEmpty()) EmojiText(c.text, GD.text, 15.sp)
            c.images.forEach { CommentPicture(it, onImage) }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (c.created > 0) Text(ago(c.created), color = GD.text3, fontSize = 11.sp)
                if (c.real) Text("回复", color = GD.text2, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
        }
        Column(Modifier.width(40.dp).heightIn(min = 40.dp).clickable(enabled = c.real, onClick = onLike), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(if (c.liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, contentDescription = if (c.liked) "取消点赞" else "点赞", tint = if (c.liked) GD.accent else GD.text3, modifier = Modifier.size(17.dp))
            Text(countText(c.likes), color = if (c.liked) GD.accent else GD.text3, fontSize = 11.sp)
        }
    }
}

@Composable
private fun CommentPicture(p: CommentImage, onImage: (String) -> Unit) {
    val ratio = if (p.width > 0 && p.height > 0) (p.width.toFloat() / p.height).coerceIn(0.5f, 2f) else 1f
    val size = if (ratio >= 1f) Modifier.size(140.dp, (140 / ratio).dp) else Modifier.size((140 * ratio).dp, 140.dp)
    Cover(p.url, size.clip(RoundedCornerShape(8.dp)).clickable { onImage(p.url) }, requestWidthPx = 0)
}

private fun ago(seconds: Long): String {
    val d = System.currentTimeMillis() / 1000 - seconds
    return when {
        d < 60 -> "刚刚"
        d < 3600 -> "${d / 60}分钟前"
        d < 86_400 -> "${d / 3600}小时前"
        d < 86_400 * 7 -> "${d / 86_400}天前"
        else -> java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA).format(java.util.Date(seconds * 1000))
    }
}

/** 窄屏上评论从底下弹出来，占屏高 62%（同 iOS DYBottomSheetKind.comments），点外面收起 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentSheet(item: PlayItem, vid: String?, onClose: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = GD.surface, scrimColor = Color.Transparent,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.62f)) { CommentPanel(item, vid, fillsPane = false, onClose = onClose) }
    }
}
