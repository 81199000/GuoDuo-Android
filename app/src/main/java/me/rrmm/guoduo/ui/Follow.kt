package me.rrmm.guoduo.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ink.pengfei.lvguo.net.Authors
import ink.pengfei.lvguo.net.Session
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.data.AuthorRef
import me.rrmm.guoduo.data.readable

/** 关注状态：详情页作者、演职员、个人主页共用一份，在哪点了其他地方一起变（只在主线程用） */
object FollowStore {
    private val states = mutableStateMapOf<String, Boolean>()
    /** 用户点关注 / 换号都算一次改动：改动前发出去的查询，回来就作废 */
    private var edits = 0
    private var account = Session.generation()

    private fun sync() { val g = Session.generation(); if (g != account) { account = g; edits++; states.clear() } }
    fun isFollowed(id: String): Boolean = states[id] ?: false
    fun mark(): Int { sync(); return edits }
    /** 查询结果：查询期间没人动过才算数 */
    fun settle(id: String, on: Boolean, mark: Int) { sync(); if (mark == edits) states[id] = on }
    fun edit(id: String, on: Boolean) { sync(); edits++; states[id] = on }

    /** 演职员列表给的关注状态不一定准，逐个用个人资料接口核对，4 个一批 */
    suspend fun verify(people: List<Authors.Person>) {
        val first = mark()
        people.forEach { if (it.followed == true) settle(it.id, true, first) }
        if (!Session.loggedIn()) return
        for (batch in people.chunked(4)) {
            val mark = mark()
            coroutineScope {
                batch.map { p ->
                    async {
                        val real = try { Api.authorProfile(p.id).followed } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
                        android.util.Log.i("GuoDuo", "关注核对 ${p.id} 列表=${p.followed} 资料=$real")
                        if (real != null) settle(p.id, real, mark)
                    }
                }.awaitAll()
            }
        }
    }
}

enum class FollowSize { Small, Row, Large }

/** 关注按钮：没登录先去登录，取消关注要确认，失败提示原因 */
@Composable
fun FollowButton(id: String, name: String, size: FollowSize, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember(id) { mutableStateOf(false) }
    var confirm by remember(id) { mutableStateOf(false) }
    val on = FollowStore.isFollowed(id)

    fun apply(follow: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                Api.followAuthor(id, follow)
                FollowStore.edit(id, follow)
                Toast.makeText(context, if (follow) "已关注" else "已取消关注", Toast.LENGTH_SHORT).show()
            } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                android.util.Log.w("GuoDuo", "关注失败 follow=$follow：${e.message}")
                Toast.makeText(context, e.readable(), Toast.LENGTH_SHORT).show()
            } finally { busy = false }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false }, containerColor = GD.surface,
        title = { Text("取消关注？", color = GD.text) },
        text = { Text("不再关注「$name」。", color = GD.text2) },
        confirmButton = { TextButton(onClick = { confirm = false; apply(false) }) { Text("取消关注", color = GD.accent) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("再想想", color = GD.text2) } },
    )
    val height = when (size) { FollowSize.Small -> 20.dp; FollowSize.Row -> 28.dp; FollowSize.Large -> 36.dp }
    val side = when (size) { FollowSize.Small -> 7.dp; FollowSize.Row -> 12.dp; FollowSize.Large -> 18.dp }
    val font = when (size) { FollowSize.Small -> 10.sp; FollowSize.Row -> 12.sp; FollowSize.Large -> 14.sp }
    Box(
        modifier.height(height).clip(RoundedCornerShape(50)).background(if (on) GD.surfaceHigh else GD.accent)
            .clickable(enabled = !busy) {
                when {
                    !Session.loggedIn() -> { Toast.makeText(context, "登录红果账号后可关注", Toast.LENGTH_SHORT).show(); nav.login() }
                    FollowStore.isFollowed(id) -> confirm = true
                    else -> apply(true)
                }
            }
            .semantics { contentDescription = (if (on) "已关注" else "关注") + name }
            .padding(horizontal = side),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (on) "已关注" else if (size == FollowSize.Small) "+ 关注" else "关注", color = if (on) GD.text2 else GD.onMedia,
            fontSize = font, lineHeight = font, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** 演职员横排：点头像进主页，头像下沿直接关注 */
@Composable
fun CastRow(cast: List<Authors.Person>) {
    val nav = LocalNav.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("演职员", color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            cast.forEach { p ->
                Column(Modifier.width(72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val open = { nav.author(AuthorRef(p.id, p.name, p.avatar)) }
                    Box(Modifier.height(70.dp), contentAlignment = Alignment.TopCenter) {
                        Cover(p.avatar, Modifier.size(60.dp).clip(CircleShape).clickable(onClick = open), requestWidthPx = 200)
                        FollowButton(p.id, p.name, FollowSize.Small, Modifier.offset(y = 50.dp))
                    }
                    Text(p.name, color = GD.text, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 5.dp).clickable(onClick = open))
                    Text(p.role, color = GD.text3, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
