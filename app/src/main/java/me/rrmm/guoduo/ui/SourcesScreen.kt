package me.rrmm.guoduo.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import ink.pengfei.lvguo.App
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.Jellyfin
import me.rrmm.guoduo.data.LiveChannel
import me.rrmm.guoduo.data.LiveSource
import me.rrmm.guoduo.data.LiveStore
import me.rrmm.guoduo.data.NasHttp
import me.rrmm.guoduo.data.NasItem
import me.rrmm.guoduo.data.ShelfSources
import me.rrmm.guoduo.data.SourceDetector
import me.rrmm.guoduo.data.SourceFound
import me.rrmm.guoduo.data.VodStore
import me.rrmm.guoduo.data.sourceError
import me.rrmm.guoduo.player.ExternalPlayback

/** 我的 → 我的片源（同 iOS HGSourcesScreen）：自己添加的影视接口、直播源 + 家里 NAS 的影库。果多不自带、不推荐任何源。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SourcesScreen() {
    val nav = LocalNav.current
    val clipboard = LocalClipboardManager.current
    var menu by remember { mutableStateOf<String?>(null) }
    var confirmOut by remember { mutableStateOf(false) }
    // 刚连上、还没挑过影库：直接弹出来挑
    var choosing by remember { mutableStateOf(Jellyfin.account != null && ShelfSources.needsChoice) }
    if (choosing) LibraryPicker { choosing = false }
    TvPage("我的片源") {
        Group("添加", footer = "贴地址自动识别：影视接口（苹果CMS）、TVBox 配置、m3u 直播源、Jellyfin。") {
            ActionRow("添加片源") { nav.addLive() }
        }
        if (VodStore.sites.isNotEmpty()) Group("影视", footer = "在首页「专辑」样式里点开底部分类，就能切到这些片源。长按可以删除。") {
            VodStore.sites.forEachIndexed { i, s ->
                if (i > 0) Divider()
                Box(Modifier.combinedClickable(onLongClick = { menu = s.id }) { nav.vodBrowser(s) }) {
                    SettingRow(Icons.Filled.VideoLibrary, if (s.problem == null) GD.settingBlue else GD.settingRed, s.name, s.problem ?: "${s.kinds.size} 个分类") { Chevron() }
                    DropdownMenu(menu == s.id, onDismissRequest = { menu = null }) {
                        DropdownMenuItem({ Text("复制链接") }, onClick = { clipboard.setText(AnnotatedString(s.api)); menu = null })
                        DropdownMenuItem({ Text("删除", color = GD.settingRed) }, onClick = { menu = null; VodStore.remove(s) })
                    }
                }
            }
        }
        if (LiveStore.sources.isNotEmpty()) Group("直播源", footer = "长按可以删除。") {
            LiveStore.sources.forEachIndexed { i, s ->
                if (i > 0) Divider()
                Box(Modifier.combinedClickable(onLongClick = { menu = s.id }) { nav.channels(s) }) {
                    SettingRow(Icons.Filled.LiveTv, GD.settingOrange, s.name, s.host) { Chevron() }
                    DropdownMenu(menu == s.id, onDismissRequest = { menu = null }) {
                        DropdownMenuItem({ Text("复制链接") }, onClick = { clipboard.setText(AnnotatedString(s.url)); menu = null })
                        DropdownMenuItem({ Text("删除", color = GD.settingRed) }, onClick = { menu = null; LiveStore.remove(s) })
                    }
                }
            }
        }
        Group("NAS 影库", footer = "NAS 上要先装好 Jellyfin。手机和 NAS 在同一个 Wi-Fi 下就能看。放到首页的影库，在「专辑」样式的底部分类里选。") {
            val a = Jellyfin.account
            if (a != null) {
                SettingRow(Icons.Filled.Storage, GD.settingBlue, a.server, a.userName, onClick = { nav.nas() }) { Chevron() }
                Divider()
                SettingRow(Icons.Filled.GridView, GD.settingGray, "放到首页的影库", ShelfSources.libraries.joinToString("、") { it.name }.ifEmpty { "不放" }, onClick = { choosing = true }) { Chevron() }
                Divider()
                ActionRow("断开连接", GD.settingRed) { confirmOut = true }
            } else ActionRow("连接 NAS（Jellyfin）") { nav.nasLogin() }
        }
        Text("果多不提供任何直播源和影片。请只添加你有权观看的内容，链接和登录信息只存在这台设备上。",
            color = GD.text3, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 22.dp))
    }
    if (confirmOut) AlertDialog(
        onDismissRequest = { confirmOut = false }, containerColor = GD.surface,
        text = { Text("断开后要重新登录才能看 NAS 上的片", color = GD.text) },
        confirmButton = { TextButton({ confirmOut = false; Jellyfin.signOut(); ShelfSources.forgetNas() }) { Text("断开连接", color = GD.settingRed) } },
        dismissButton = { TextButton({ confirmOut = false }) { Text("取消", color = GD.text2) } },
    )
}

/** 挑哪些 NAS 影库放到首页专辑架；第一次默认全勾上 */
@Composable
private fun LibraryPicker(close: () -> Unit) {
    var rows by remember { mutableStateOf<List<Pair<ShelfSources.Library, Int>>?>(null) }
    var on by remember { mutableStateOf(ShelfSources.libraries.map { it.id }.toSet()) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try {
            val out = Jellyfin.libraries().map { ShelfSources.Library(it.id, it.title) to Jellyfin.items(it.id, "", false, 0).total }.filter { it.second > 0 }
            if (ShelfSources.needsChoice) on = out.map { it.first.id }.toSet()
            rows = out
        } catch (e: CancellationException) { throw e } catch (e: Exception) { error = sourceError(e) }
    }
    AlertDialog(
        onDismissRequest = close, containerColor = GD.surface, title = { Text("放到首页的影库", color = GD.text, fontSize = 18.sp) },
        text = {
            val r = rows
            LazyColumn {
                if (r == null) item { Text(error ?: "正在读取影库…", color = GD.text2) }
                else {
                    items(r) { (l, n) ->
                        fun flip() { on = if (l.id in on) on - l.id else on + l.id }
                        Row(Modifier.fillMaxWidth().clickable { flip() }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) { Text(l.name, color = GD.text, fontSize = 16.sp); Text("$n 部", color = GD.text3, fontSize = 12.sp) }
                            Checkbox(l.id in on, { flip() }, colors = CheckboxDefaults.colors(checkedColor = GD.accent))
                        }
                    }
                    item { Text(if (r.isEmpty()) "NAS 上还没有能看的影片" else "打开的影库会出现在首页专辑架，按题材分类。不想让别人看到的，关掉就行。", color = GD.text3, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp)) }
                }
            }
        },
        confirmButton = { TextButton({ ShelfSources.choose(rows!!.map { it.first }.filter { it.id in on }); close() }, enabled = rows != null) { Text("完成", color = if (rows != null) GD.accent else GD.text3) } },
        dismissButton = { TextButton(close) { Text("取消", color = GD.text2) } },
    )
}

@Composable
internal fun SourceField(value: String, hint: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) = Field(value, hint, modifier, onChange = onChange)

@Composable
private fun Field(value: String, hint: String, modifier: Modifier = Modifier, type: KeyboardType = KeyboardType.Text, secret: Boolean = false, trailing: @Composable () -> Unit = {}, onChange: (String) -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 46.dp).clip(RoundedCornerShape(GD.radius)).background(GD.surfaceHigh).padding(start = 14.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            value, onChange, Modifier.weight(1f).padding(vertical = 12.dp), singleLine = true,
            textStyle = TextStyle(color = GD.text, fontSize = 16.sp), cursorBrush = SolidColor(GD.accent),
            keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = false),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            decorationBox = { inner -> Box { if (value.isEmpty()) Text(hint, color = GD.text3, fontSize = 16.sp, maxLines = 1); inner() } },
        )
        trailing()
    }
}

@Composable
private fun MainButton(text: String, busy: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(46.dp).clip(CircleShape).background(if (enabled) GD.accent else GD.surfaceHigh).clickable(enabled = enabled && !busy, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = GD.onMedia, strokeWidth = 2.dp)
        else Text(text, color = if (enabled) GD.onMedia else GD.text3, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Note(text: String?) { if (text != null) Text(text, color = GD.text2, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }

@Composable
fun AddLiveScreen() {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var url by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }
    TvPage("添加片源") {
        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(url, "粘贴片源地址", type = KeyboardType.Uri, trailing = {
                Text("粘贴", color = GD.accent, fontSize = 15.sp, modifier = Modifier.clip(CircleShape).clickable { clipboard.getText()?.text?.let { url = it.trim() } }.padding(8.dp))
            }) { url = it }
            Field(name, "名称（可不填）") { name = it }
            MainButton(if (done) "完成" else "识别并添加", busy, url.isNotBlank()) {
                if (done) { nav.back(); return@MainButton }
                busy = true; message = null
                scope.launch {
                    try {
                        when (val hit = SourceDetector.detect(url, name.trim()) { message = it }) {
                            is SourceFound.Live -> {
                                LiveStore.add(name, SourceDetector.address(url) ?: url)
                                message = "直播源，${hit.list.channels.size} 个频道，已添加"; done = true
                            }
                            is SourceFound.Vod -> {
                                VodStore.add(hit.sites)
                                val p = hit.sites.singleOrNull()?.problem
                                message = if (p != null) "是影视接口，但现在用不了：$p。已记到列表里，不会出现在首页"
                                    else "影视片源，已添加 ${hit.sites.size} 个站、${hit.sites.sumOf { it.kinds.size }} 个分类" + if (hit.note.isEmpty()) "" else "。${hit.note}"
                                done = true
                            }
                            is SourceFound.Nas -> { App.prefs().edit().putString(Jellyfin.ADDRESS, hit.base).apply(); nav.back(); nav.nasLogin() }
                        }
                    } catch (e: CancellationException) { throw e } catch (e: Exception) { message = sourceError(e) }
                    busy = false
                }
            }
            Note(message)
        }
    }
}

/** 一个直播源里的频道：分组 + 搜索 */
@Composable
fun ChannelsScreen(source: LiveSource) {
    val nav = LocalNav.current
    var list by remember { mutableStateOf(LiveStore.cached(source)) }
    var error by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }
    var group by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(version) {
        if (version == 0 && list != null) return@LaunchedEffect
        error = null
        try { list = LiveStore.playlist(source, version > 0) } catch (e: CancellationException) { throw e } catch (e: Exception) { error = sourceError(e) }
    }
    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding().imePadding()) {
        PageBar(source.name) { IconButton({ list = null; version++ }) { Icon(Icons.Filled.Refresh, contentDescription = "刷新", tint = GD.text) } }
        val now = list
        when {
            now == null && error != null -> ErrorBox(error!!) { version++ }
            now == null -> Loading()
            else -> {
                val shown = remember(now, group, search) { now.channels.filter { (group.isEmpty() || it.group == group) && (search.isBlank() || it.name.contains(search.trim(), true)) } }
                Field(search, "搜频道", Modifier.padding(horizontal = 16.dp)) { search = it }
                if (now.groups.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("") + now.groups) { g ->
                        val on = g == group
                        Text(g.ifEmpty { "全部" }, color = if (on) GD.accent else GD.text2, fontSize = 12.sp,
                            modifier = Modifier.clip(CircleShape).background(if (on) GD.accent.copy(alpha = 0.2f) else GD.surfaceHigh).clickable { group = g }.padding(horizontal = 12.dp, vertical = 7.dp))
                    }
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())) {
                    items(shown) { c -> ChannelRow(c) { nav.watch(SourceTarget.Live(c)) } }
                    item {
                        Text(if (shown.isEmpty()) "没有符合的频道" else "${shown.size} 个频道" + if (now.skipped > 0) "，另有 ${now.skipped} 个格式不支持" else "",
                            color = GD.text3, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelRow(c: LiveChannel, onClick: () -> Unit) {
    val dead = c.url in LiveStore.dead
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(64.dp, 44.dp).clip(RoundedCornerShape(GD.radiusSmall)).background(GD.surfaceHigh), contentAlignment = Alignment.Center) {
            if (c.logo == null) Icon(Icons.Filled.Tv, null, tint = GD.text3)
            else AsyncImage(c.logo, null, Modifier.fillMaxSize().padding(4.dp), contentScale = ContentScale.Fit)
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(c.name, color = if (dead) GD.text3 else GD.text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (dead || c.group.isNotEmpty()) Text(if (dead) "刚才没放出来" else c.group, color = GD.text3, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// MARK: NAS

@Composable
fun NasLoginScreen() {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf(App.prefs().getString(Jellyfin.ADDRESS, "") ?: "") }
    var password by rememberSaveable { mutableStateOf(false) }
    var user by rememberSaveable { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var polling by remember { mutableStateOf<Job?>(null) }

    fun start() {
        polling?.cancel(); busy = true; message = null; code = null
        App.prefs().edit().putString(Jellyfin.ADDRESS, address.trim()).apply()
        polling = scope.launch {
            try {
                if (password) { Jellyfin.signIn(address, user.trim(), secret); nav.back(); return@launch }
                val q = Jellyfin.quickStart(address)
                code = q.code; busy = false
                repeat(150) {
                    delay(2000)
                    try { if (Jellyfin.quickPoll(q)) { nav.back(); return@launch } }
                    catch (e: CancellationException) { throw e } catch (_: NasHttp) { code = null; message = "连接码已过期，请重新获取"; return@launch } catch (_: Exception) { }
                }
                code = null; message = "连接码已过期，请重新获取"
            } catch (e: CancellationException) { throw e } catch (e: Exception) { message = sourceError(e) }
            busy = false
        }
    }

    TvPage("连接 NAS") {
        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Field(address, "NAS 地址，例如 192.168.1.10:8096", type = KeyboardType.Uri) { address = it }
            Row(Modifier.fillMaxWidth().clip(CircleShape).background(GD.surface).padding(3.dp)) {
                listOf("快速连接" to false, "密码登录" to true).forEach { (t, v) ->
                    Text(t, color = if (v == password) GD.text else GD.text2, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f).clip(CircleShape)
                        .background(if (v == password) GD.surfaceHigh else GD.surface).clickable { if (v != password) { password = v; polling?.cancel(); busy = false; code = null; message = null } }.padding(vertical = 8.dp))
                }
            }
            if (password) {
                Field(user, "用户名") { user = it }
                Field(secret, "密码", type = KeyboardType.Password, secret = true) { secret = it }
            } else code?.let {
                Text(it, color = GD.text, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                Note("在已登录的 Jellyfin 网页或 App 里，点右上角头像 → 快速连接，输入这个数字。批准后这里自动登录。")
            }
            MainButton(if (password) "登录" else if (code == null) "获取连接码" else "换一个连接码", busy, address.isNotBlank() && (!password || user.isNotBlank())) { start() }
            Note(message)
            Text("密码不会保存，只在本机留下 Jellyfin 发的登录凭证。", color = GD.text3, fontSize = 11.sp)
        }
    }
}

@Composable
fun NasHomeScreen() {
    val nav = LocalNav.current
    var libraries by remember { mutableStateOf<List<NasItem>?>(null) }
    var resume by remember { mutableStateOf<List<NasItem>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(version) {
        error = null
        try { libraries = Jellyfin.libraries(); resume = Jellyfin.resume() } catch (e: CancellationException) { throw e } catch (e: Exception) { error = sourceError(e) }
    }
    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding()) {
        PageBar(Jellyfin.account?.server ?: "NAS") { IconButton({ version++ }) { Icon(Icons.Filled.Refresh, contentDescription = "刷新", tint = GD.text) } }
        val l = libraries
        if (l == null) { if (error != null) ErrorBox(error!!) { version++ } else Loading(); return@Column }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
            if (resume.isNotEmpty()) item {
                SectionTitle("继续观看")
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(resume, key = { it.id }) { PosterCell(it, Modifier.width(110.dp)) } }
            }
            item {
                SectionTitle("影库")
                Column(Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(GD.radius + 4.dp)).background(GD.surface)) {
                    SettingRow(Icons.Filled.GridView, GD.settingGray, "全部影片", onClick = { nav.nasGrid(null, "全部影片") }) { Chevron() }
                    l.forEach { Divider(); SettingRow(if (it.collection == "tvshows") Icons.Filled.Tv else Icons.Filled.Movie, GD.settingBlue, it.title, onClick = { nav.nasGrid(it.id, it.title) }) { Chevron() } }
                }
            }
        }
    }
}

/** 海报墙的内容：放完片回来不重新加载，还停在原来的位置 */
private class GridModel {
    var items by mutableStateOf<List<NasItem>>(emptyList())
    var total by mutableIntStateOf(Int.MAX_VALUE)
    var error by mutableStateOf<String?>(null)
    var loading by mutableStateOf(false)
    var query: Pair<String, Boolean>? = null
}

@Composable
fun NasGridScreen(library: String?, title: String) {
    var search by rememberSaveable { mutableStateOf("") }
    var byName by rememberSaveable { mutableStateOf(App.prefs().getBoolean("jellyfin_by_name", false)) }
    var menu by remember { mutableStateOf(false) }
    val m = remember { grids.getOrPut("${Jellyfin.account?.base}|$library") { GridModel() } }
    val scope = rememberCoroutineScope()

    suspend fun more() {
        if (m.loading || m.items.size >= m.total) return
        val q = m.query
        m.loading = true; m.error = null
        try {
            val p = Jellyfin.items(library, search.trim(), byName, m.items.size)
            if (q != m.query) return
            val have = m.items.mapTo(HashSet()) { it.id }
            m.items = m.items + p.items.filter { it.id !in have }
            m.total = if (p.items.isEmpty()) m.items.size else p.total
        } catch (e: CancellationException) { throw e } catch (e: Exception) { if (q == m.query) m.error = sourceError(e) }
        finally { if (q == m.query) m.loading = false }
    }
    LaunchedEffect(search, byName) {
        val q = search.trim() to byName
        if (m.query == q && m.items.isNotEmpty()) { m.loading = false; return@LaunchedEffect }
        if (search.isNotEmpty()) delay(400)
        m.query = q; m.items = emptyList(); m.total = Int.MAX_VALUE; m.loading = false
        more()
    }
    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding().imePadding()) {
        PageBar(title) {
            Box {
                IconButton({ menu = true }) { Icon(Icons.Filled.SwapVert, contentDescription = "排序", tint = GD.text) }
                DropdownMenu(menu, { menu = false }) {
                    listOf("最近加入" to false, "按名称" to true).forEach { (t, v) ->
                        DropdownMenuItem({ Text(t, color = if (v == byName) GD.accent else GD.text) }, onClick = { byName = v; menu = false; App.prefs().edit().putBoolean("jellyfin_by_name", v).apply() })
                    }
                }
            }
        }
        Field(search, "搜片名", Modifier.padding(horizontal = 16.dp)) { search = it }
        LazyVerticalGrid(
            GridCells.Adaptive(104.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 14.dp, 16.dp, 40.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            items(m.items, key = { it.id }) { i ->
                if (i.id == m.items.last().id) LaunchedEffect(m.items.size) { scope.launch { more() } }
                PosterCell(i, Modifier.fillMaxWidth())
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().heightIn(min = 60.dp), contentAlignment = Alignment.Center) {
                    val e = m.error
                    if (e != null) TextButton({ scope.launch { more() } }) { Text("$e，点这里重试", color = GD.text2) }
                    else if (m.loading) CircularProgressIndicator(Modifier.size(24.dp), color = GD.text2, strokeWidth = 2.dp)
                    else if (m.items.isEmpty() && m.total != Int.MAX_VALUE) Text("没有找到影片", color = GD.text3, fontSize = 13.sp)
                }
            }
        }
    }
}

private val grids = HashMap<String, GridModel>()

/** 看完回来，海报墙上的进度条跟着变 */
fun nasProgress(id: String, positionMs: Long) = grids.values.forEach { g -> g.items = g.items.map { if (it.id == id) it.copy(positionMs = positionMs) else it } }

/** 一格海报：电影点了就放，剧集进分集页 */
@Composable
private fun PosterCell(i: NasItem, modifier: Modifier) {
    val nav = LocalNav.current
    Column(modifier.clickable { if (i.isSeries) nav.nasEpisodes(i) else nav.external(ExternalPlayback.nas(i).also { it.onNasProgress = ::nasProgress }) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(GD.radius)).background(GD.surfaceHigh), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Movie, null, tint = GD.text3)
            AsyncImage(Jellyfin.poster(i), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (i.positionMs > 0 && i.durationMs > 0) Box(Modifier.align(Alignment.BottomStart).padding(6.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(GD.scrim)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth((i.positionMs.toFloat() / i.durationMs).coerceIn(0f, 1f)).background(GD.accent))
            }
        }
        Text(i.title, color = GD.text, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (i.subtitle.isNotEmpty()) Text(i.subtitle, color = GD.text3, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun NasEpisodesScreen(series: NasItem) {
    val nav = LocalNav.current
    var list by remember { mutableStateOf<List<NasItem>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(version) {
        error = null
        try { list = Jellyfin.episodes(series.id) } catch (e: CancellationException) { throw e } catch (e: Exception) { error = sourceError(e) }
    }
    TvPage(series.title) {
        val l = list
        if (l == null) { Box(Modifier.fillMaxWidth().height(240.dp)) { if (error != null) ErrorBox(error!!) { version++ } else Loading() }; return@TvPage }
        l.groupBy { it.season }.toSortedMap().forEach { (n, rows) ->
            Group(if (n == 0) "特别篇" else "第 $n 季") {
                rows.forEach { e ->
                    Row(Modifier.fillMaxWidth().clickable { nav.external(ExternalPlayback.nas(e, rows, series.title).also { it.onNasProgress = ::nasProgress }) }.padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text((if (e.number > 0) "${e.number}. " else "") + e.title, color = if (e.played) GD.watchedText else GD.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
                        if (e.positionMs > 0 && e.durationMs > 0) Text("看到 ${e.positionMs * 100 / e.durationMs}%", color = GD.text3, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
