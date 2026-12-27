package me.rrmm.guoduo.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ink.pengfei.lvguo.model.Series
import ink.pengfei.lvguo.net.Authors
import ink.pengfei.lvguo.net.Session
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.data.AuthorRef
import me.rrmm.guoduo.data.readable
import me.rrmm.guoduo.data.ref

private class AuthorModel(val id: String) {
    val items = mutableStateListOf<Series>()
    var profile by mutableStateOf<Authors.Profile?>(null)
    var followed by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var more by mutableStateOf(true)
    private var cursor = ""
    private val seen = HashSet<String>()

    suspend fun load() {
        if (loading || !more) return
        loading = true; error = null
        try {
            // 整页都是重复的就接着翻，最多 3 页
            for (n in 0 until 3) {
                val page = Api.authorWorks(id, cursor)
                cursor = page.cursor; more = page.more
                val added = page.items.filter { !it.seriesId.isNullOrEmpty() && seen.add(it.seriesId) }
                items.addAll(added)
                if (added.isNotEmpty() || !more) break
                if (n == 2) more = false
            }
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { error = e.readable() } finally { loading = false }
    }

    suspend fun refresh() {
        try {
            val p = Api.authorProfile(id)
            profile = p
            if (!busy) followed = p.followed
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { android.util.Log.w("GuoDuo", "作者资料失败：${e.message}") }
    }

    companion object {
        /** 点进作品再返回时列表和位置要还在，留最近几位 */
        private val recent = android.util.LruCache<String, AuthorModel>(4)
        fun of(id: String): AuthorModel = recent.get(id) ?: AuthorModel(id).also { recent.put(id, it) }
    }
}

/** 作者主页：头像、粉丝、关注，下面是全部作品（滚到底自动翻页） */
@Composable
fun AuthorScreen(author: AuthorRef) {
    val nav = LocalNav.current
    val posture = LocalPosture.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val model = remember(author.id) { AuthorModel.of(author.id) }
    val grid = rememberLazyGridState()
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(model) { model.refresh() }
    LaunchedEffect(model) { if (model.items.isEmpty()) model.load() }

    fun apply(on: Boolean) {
        if (model.busy) return
        model.busy = true
        scope.launch {
            try {
                Api.followAuthor(author.id, on)
                model.followed = on
                Toast.makeText(context, if (on) "已关注" else "已取消关注", Toast.LENGTH_SHORT).show()
            } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                Toast.makeText(context, e.readable(), Toast.LENGTH_SHORT).show()
            } finally { model.busy = false }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false }, containerColor = GD.surface,
        title = { Text("取消关注？", color = GD.text) },
        text = { Text("不再关注「${author.name}」。", color = GD.text2) },
        confirmButton = { TextButton(onClick = { confirm = false; apply(false) }) { Text("取消关注", color = GD.accent) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("再想想", color = GD.text2) } },
    )

    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding().navigationBarsPadding()) {
        IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = GD.text) }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(if (posture.roomy) 132.dp else 104.dp),
            state = grid,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "head", span = { GridItemSpan(maxLineSpan) }) {
                AuthorHeader(author, model) {
                    if (!Session.loggedIn()) {
                        Toast.makeText(context, "登录红果账号后可关注作者", Toast.LENGTH_SHORT).show()
                        nav.login()
                    } else if (model.followed) confirm = true else apply(true)
                }
            }
            itemsIndexed(model.items, key = { _, s -> s.seriesId }) { i, s ->
                if (i >= model.items.size - 6) LaunchedEffect(model.items.size) { scope.launch { model.load() } }
                BoxWithPoster(s) { nav.open(s.ref()) }
            }
            val failure = model.error
            item(key = "foot", span = { GridItemSpan(maxLineSpan) }) {
                when {
                    model.loading -> Box(Modifier.height(64.dp)) { Loading() }
                    failure != null -> Box(Modifier.height(120.dp)) { ErrorBox(failure) { scope.launch { model.load() } } }
                    model.items.isEmpty() && !model.more -> Box(Modifier.height(96.dp)) { ErrorBox("这位作者暂时没有作品") }
                }
            }
        }
    }
}

private fun bigCount(n: Long): String = if (n >= 100_000_000) "%.1f亿".format(n / 1e8) else countText(n)

@Composable
private fun AuthorHeader(author: AuthorRef, model: AuthorModel, onFollow: () -> Unit) {
    val p = model.profile
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Cover(author.avatar.ifEmpty { p?.avatar ?: "" }, Modifier.size(68.dp).clip(CircleShape), requestWidthPx = 240)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(author.name, color = GD.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (p != null) {
                    Spacer(Modifier.height(4.dp))
                    Text("${bigCount(p.fans)} 粉丝 · ${bigCount(p.likes)} 获赞", color = GD.text2, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier.height(36.dp).clip(RoundedCornerShape(50)).background(if (model.followed) GD.surfaceHigh else GD.accent)
                    .clickable(enabled = !model.busy, onClick = onFollow).padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) { Text(if (model.followed) "已关注" else "关注", color = if (model.followed) GD.text2 else GD.onMedia, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
        }
        val intro = p?.intro.orEmpty()
        if (intro.isNotEmpty()) {
            var open by remember { mutableStateOf(false) }
            Text(intro, color = GD.text2, fontSize = 13.sp, lineHeight = 19.sp, maxLines = if (open) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().clickable { open = !open })
        }
        Text(if (!model.more && model.items.isNotEmpty()) "作品 ${model.items.size}" else "作品", color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}
