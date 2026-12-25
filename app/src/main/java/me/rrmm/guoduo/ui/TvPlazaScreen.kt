package me.rrmm.guoduo.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import coil.compose.AsyncImage
import ink.pengfei.lvguo.App
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rrmm.guoduo.data.Album
import me.rrmm.guoduo.data.DouyinCovers
import me.rrmm.guoduo.data.DouyinLink
import me.rrmm.guoduo.data.DouyinPermit
import me.rrmm.guoduo.data.Plaza
import me.rrmm.guoduo.data.PlazaAuthor
import me.rrmm.guoduo.data.PlazaItem
import me.rrmm.guoduo.data.PlazaList
import me.rrmm.guoduo.data.TvWallpaper
import kotlin.math.roundToInt

/** 设置 →「壁纸广场」（同 iOS HGTVPlazaView）：看大家分享的壁纸，能存到手机，也能传到电视。自己上传的审核通过后公开；分享抖音链接不用审核 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvPlazaScreen() {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val l = PlazaList
    var pulling by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    // 首张放大：只看竖屏、或屏幕够宽（折叠屏展开、平板）时不放大，不然一张就占满一屏
    val hero = l.shape != "tall" && LocalConfiguration.current.screenWidthDp < 600
    LaunchedEffect(l.sort, l.kind, l.shape) { l.show() }
    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding().navigationBarsPadding()) {
        PageBar("壁纸广场") {
            IconButton(onClick = { nav.plazaMine() }) { Icon(Icons.Filled.PhotoLibrary, contentDescription = "我上传的", tint = GD.text) }
            Box {
                IconButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, contentDescription = "添加壁纸", tint = GD.text) }
                DropdownMenu(adding, { adding = false }, containerColor = GD.surfaceHigh) {
                    DropdownMenuItem({ Text("上传图片或视频", color = GD.text) }, { adding = false; nav.plazaUpload() }, leadingIcon = { Icon(Icons.Filled.AddPhotoAlternate, null, tint = GD.text2) })
                    DropdownMenuItem({ Text("分享抖音链接", color = GD.text) }, { adding = false; nav.plazaShare() }, leadingIcon = { Icon(Icons.Filled.Link, null, tint = GD.text2) })
                }
            }
        }
        PullToRefreshBox(isRefreshing = pulling, onRefresh = {
            // 至少转一小会儿：一瞬间就加载完的话，控件收不到变化，图标会卡在半路
            scope.launch { pulling = true; try { l.load(true); delay(400) } finally { pulling = false } }
        }, modifier = Modifier.fillMaxSize()) {
            LazyVerticalGrid(GridCells.Adaptive(160.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 84.dp),     // 底下留给浮条
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(l.items, key = { it.id }, span = { GridItemSpan(if (hero && it.id == l.items.firstOrNull()?.id) maxLineSpan else 1) }) {
                    Cell(it, l.shape == "tall", l.sort == "likes", hero && it.id == l.items.firstOrNull()?.id) { nav.plazaItem(it) }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        val e = l.error
                        when {
                            l.loading -> if (l.items.isEmpty()) CircularProgressIndicator(color = GD.text2, strokeWidth = 2.dp)
                            e != null -> {
                                Text(e, color = GD.accent, fontSize = 14.sp, textAlign = TextAlign.Center)
                                TextButton(onClick = { scope.launch { l.load(l.items.isEmpty()) } }) { Text("重试", color = GD.accent) }
                            }
                            l.items.isEmpty() -> Text(if (l.kind.isEmpty() && l.shape.isEmpty()) "还没有壁纸，来传第一张吧" else "这个分类还没有壁纸", color = GD.text2, fontSize = 14.sp)
                            l.more -> TextButton(onClick = { scope.launch { l.load(false) } }) { Text("加载更多", color = GD.accent) }
                        }
                    }
                }
            }
            Dock(l, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
        }
    }
}

/** 封面。只有链接的作品由本机找抖音取；地址过期加载不出来就重新取一次 */
@Composable
private fun PlazaThumb(i: PlazaItem, modifier: Modifier) {
    if (!i.linkOnly) { AsyncImage(Plaza.url(i.thumb), contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier); return }
    var url by remember(i.id) { mutableStateOf<String?>(null) }
    var stale by remember(i.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(i.id, stale) { url = DouyinCovers.meta(i.link, stale)?.cover?.ifEmpty { null } }
    AsyncImage(url, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier, onError = { if (url != null && stale == null) stale = url })
}

/** 只有链接的作品，标题也由本机取；取到之前先显示「抖音视频」 */
@Composable
private fun plazaName(i: PlazaItem): String {
    if (!i.linkOnly) return i.name
    val title by produceState("", i.id) { value = DouyinCovers.meta(i.link)?.title.orEmpty() }
    return title.ifEmpty { i.name }
}

/** 浮在底部（同 iOS）：类型直接点，排序和横竖收进「更多」；选过别的「更多」会点亮 */
@Composable
private fun Dock(l: PlazaList, modifier: Modifier) =
    Row(modifier.padding(horizontal = 16.dp).shadow(8.dp, CircleShape).background(GD.surface, CircleShape).border(1.dp, GD.text3.copy(alpha = 0.3f), CircleShape)
        .clip(CircleShape).horizontalScroll(rememberScrollState()).padding(5.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf("" to "全部", "photo" to "图片", "video" to "视频", "douyin" to "抖音").forEach { (id, name) -> Chip(name, l.kind == id) { l.kind = id } }
        var open by remember { mutableStateOf(false) }
        Box {
            Chip("更多", l.sort != "new" || l.shape.isNotEmpty(), arrow = true) { open = true }
            DropdownMenu(open, { open = false }, containerColor = GD.surfaceHigh) {
                Choices("排序", listOf("new" to "最新", "downloads" to "最多使用", "likes" to "最多赞"), l.sort) { l.sort = it; open = false }
                Choices("横竖", listOf("" to "横竖都看", "wide" to "横屏", "tall" to "竖屏"), l.shape) { l.shape = it; open = false }
            }
        }
    }

@Composable
private fun Choices(title: String, options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
    Text(title, color = GD.text2, fontSize = 12.sp, modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 2.dp))
    options.forEach { (id, n) -> DropdownMenuItem({ Text(n, color = if (id == selected) GD.accent else GD.text) }, { onPick(id) }) }
}

@Composable
private fun Chip(name: String, on: Boolean, arrow: Boolean = false, onClick: () -> Unit) =
    Row(Modifier.clip(CircleShape).background(if (on) GD.text else Color.Transparent).clickable(onClick = onClick)
        .padding(start = 14.dp, end = if (arrow) 8.dp else 14.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        val tint = if (on) GD.bg else GD.text
        Text(name, color = tint, fontSize = 14.sp, maxLines = 1, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
        if (arrow) Icon(Icons.Filled.ArrowDropUp, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
    }

/** 名字和次数压在封面上，作者进详情看；按「最多赞」排时次数换成赞。tall：只看竖屏时格子也用竖的，不然封面只剩中间一条 */
@Composable
private fun Cell(i: PlazaItem, tall: Boolean, byLikes: Boolean, big: Boolean, onClick: () -> Unit) =
    Box(Modifier.clip(RoundedCornerShape(GD.radius)).background(GD.surfaceHigh).clickable(onClick = onClick)) {
        PlazaThumb(i, Modifier.fillMaxWidth().aspectRatio(if (tall) 9f / 16 else 16f / 9))
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
            .padding(start = 10.dp, end = 10.dp, top = 26.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(plazaName(i), color = GD.onMedia, fontSize = if (big) 17.sp else 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(6.dp))
            if (byLikes) Icon(if (i.liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, contentDescription = "赞", tint = GD.onMedia, modifier = Modifier.padding(end = 3.dp).size(13.dp))
            Text(if (byLikes) "${i.likes}" else "用过 ${i.downloads}", color = GD.onMedia.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 1)
        }
        if (i.isDouyin) Badge("抖音", Modifier.align(Alignment.TopStart))
        if (i.isVideo) Badge(if (i.duration > 0) "${i.duration.roundToInt()} 秒" else "视频", Modifier.align(Alignment.TopEnd))
    }

@Composable
private fun Badge(text: String, modifier: Modifier) = Text(text, color = GD.onMedia, fontSize = 11.sp,
    modifier = modifier.padding(6.dp).background(GD.scrim, CircleShape).padding(horizontal = 7.dp, vertical = 2.dp))

// MARK: 署名

/** 记住上次的选择；默认匿名 */
private object PlazaSign {
    private var on_ by mutableStateOf(App.prefs().getBoolean("plaza_sign", false))
    var on: Boolean get() = on_; set(v) { on_ = v; App.prefs().edit().putBoolean("plaza_sign", v).apply() }
    fun author() = if (on) PlazaAuthor.current() else null
}

@Composable
private fun SignGroup(enabled: Boolean) {
    val me = remember { PlazaAuthor.current() }
    Group("署名", footer = if (me != null) "选红果账号后，所有人都能看到你的昵称和头像。" else "登录红果账号后，可以选择显示自己的昵称和头像。") {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Segments(listOf("" to "匿名") + if (me != null) listOf("me" to "红果 · ${me.name.take(10)}") else emptyList(), if (PlazaSign.on && me != null) "me" else "") { if (enabled) PlazaSign.on = it == "me" }
        }
    }
}

// MARK: 详情

@Composable
fun TvPlazaItemScreen(first: PlazaItem) {
    val context = LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val m = TvWallpaper
    val item = PlazaList.items.firstOrNull { it.id == first.id } ?: first
    var note by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf(false) }
    // 抖音条目：打开时由手机现取
    var work by remember { mutableStateOf<DouyinLink.Work?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var again by remember { mutableIntStateOf(0) }
    /** 预览播放失败；作品信息还在，作者照常显示 */
    var broken by remember { mutableStateOf(false) }
    LaunchedEffect(item.link, again) {
        if (!item.isDouyin || work != null) return@LaunchedEffect
        loadError = null
        try { work = withContext(Dispatchers.IO) { DouyinLink.work(item.link) } } catch (e: CancellationException) { throw e } catch (e: Exception) { loadError = m.why(e) }
    }
    fun act(job: () -> Unit) { scope.launch { try { withContext(Dispatchers.IO) { job() }; error = null } catch (e: CancellationException) { throw e } catch (e: Exception) { error = m.why(e) } } }
    DisposableEffect(Unit) { m.clearNote(); m.open(null); onDispose { m.clearNote() } }
    KeepAwake(m.sending != null)
    val save = { note = null; error = null; m.savePlaza(context.applicationContext, item) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) save() else error = "没有存储权限，到系统设置里允许果多访问存储" }

    TvPage(plazaName(item)) {
        // 竖屏作品限高，不然一屏只剩画面，看不到下面的按钮
        val shape = Modifier.heightIn(max = 440.dp).aspectRatio(work?.takeIf { item.linkOnly && it.w > 0 && it.h > 0 }?.let { it.w.toFloat() / it.h } ?: item.ratio).clip(RoundedCornerShape(GD.radius)).background(GD.surfaceHigh)
        val url = if (broken) null else if (item.isDouyin) work?.let { it.video ?: it.images.firstOrNull() } else Plaza.url(item.file)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            PlazaThumb(item, shape)
            if (url == null) { if (loadError == null) CircularProgressIndicator(color = GD.onMedia, strokeWidth = 2.dp) }
            else if (item.isVideo) LoopVideo(url, shape) { loadError = "视频播放不了，稍后再试"; broken = true }
            else AsyncImage(url, contentDescription = item.name, contentScale = ContentScale.Fit, modifier = shape)
        }
        loadError?.let { e -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(e, color = GD.accent, fontSize = 13.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { work = null; broken = false; loadError = null; again++ }) { Text("重试", color = GD.accent) }
        } }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { act { val n = Plaza.like(item); PlazaList.replace(n) } }) {
                Icon(if (item.liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, contentDescription = "赞", tint = if (item.liked) GD.accent else GD.text)
            }
            Text("${item.likes}", color = GD.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(item.info, color = GD.text2, fontSize = 13.sp)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (item.isDouyin) "分享者" else "上传者", color = GD.text2, fontSize = 14.sp, modifier = Modifier.weight(1f))
            if (item.avatar.isNotEmpty()) AsyncImage(Plaza.url(item.avatar), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(24.dp).clip(CircleShape).background(GD.surfaceHigh))
            Text(item.author.ifEmpty { "匿名" }, color = GD.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (item.author.isNotEmpty()) Text(item.authorFrom, color = GD.text2, fontSize = 12.sp)
        }
        if (item.isDouyin) SourceGroup(item.link, work, loadError != null)
        Group("保存") {
            ActionRow("下载到手机", enabled = m.sending == null) { if (Album.needsPermission) ask.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) else save() }
            m.saving?.let { j ->
                m.sending?.let { WorkRow(it.text, it.progress) }
                ActionRow("取消下载", GD.text2) { j.cancel() }
            }
            if (m.saving == null && m.sending == null) {
                m.note?.takeIf { "相册" in it }?.let { ResultRow(it, true) }
                m.error?.takeIf { it.startsWith("没下载成功") }?.let { ResultRow(it, false) }
            }
        }
        Group("传到电视", footer = when {
            m.link == null -> "电视要先装好 Aerial 桌面，扫一次码就能连上。"
            item.isDouyin -> "作品由手机直接从抖音读取，不经过我们的服务器。作者删除或设为私密后就看不了了。"
            else -> null
        }) {
            if (m.link == null) ActionRow("先连接电视") { nav.tvWallpaper() }
            else {
                m.links.forEach { t -> TvRow(t, t == m.link, m.sending == null) { m.pick(t) }; Divider() }
                ActionRow("传到电视", enabled = m.sending == null) { note = null; error = null; m.sendPlaza(context.applicationContext, item, WallPrefs.use, WallPrefs.whole) }
                Divider()
                SwitchRow("传完直接设为壁纸", WallPrefs.use) { WallPrefs.use = it }
                if (item.isDouyin || item.shape == "tall") { Divider(); SwitchRow("竖屏作品完整显示", WallPrefs.whole) { WallPrefs.whole = it } }
            }
            if (m.saving == null) m.sending?.let { WorkRow(it.text, it.progress) }
            (note ?: m.note?.takeIf { "相册" !in it })?.let { ResultRow(it, true) }
            (error ?: m.error?.takeIf { !it.startsWith("没下载成功") })?.let { ResultRow(it, false) }
        }
        Text((if (item.isDouyin) "作品来自抖音，版权归原作者所有。" else "作品由用户上传，版权归原作者所有。") + "下载仅供个人欣赏，请勿转载或商用。如有侵权，请点「举报」，核实后会下架。",
            color = GD.text3, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp))
        TextButton(onClick = { asking = true }) { Text("举报", color = GD.text2, fontSize = 13.sp) }
    }
    if (asking) Ask("举报这张壁纸？", null, listOf(true to "侵犯版权或肖像", false to "违规、广告或其他").map { (c, t) -> t to { act { Plaza.report(item.id, c); note = "已举报，我们会尽快处理" } } }) { asking = false }
}

/** 抖音作品的出处：原作者、原链接 */
@Composable
private fun SourceGroup(link: String, work: DouyinLink.Work?, failed: Boolean) {
    val context = LocalContext.current
    var copied by remember { mutableIntStateOf(0) }
    LaunchedEffect(copied) { if (copied > 0) { delay(2000); copied = 0 } }
    Group("作品出处") {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("原作者", color = GD.text2, fontSize = 14.sp)
            Text(when { work == null -> if (failed) "没读到" else "正在读取…"; work.author.isEmpty() -> "抖音没有提供"; else -> "@${work.author}" },
                color = if (work == null) GD.text2 else GD.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            if (!work?.avatar.isNullOrEmpty()) AsyncImage(work?.avatar, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(24.dp).clip(CircleShape).background(GD.surfaceHigh))
        }
        Divider()
        Row(Modifier.fillMaxWidth().clickable {
            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("抖音链接", link))
            copied++
        }.padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(link.removePrefix("https://"), color = GD.text2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(if (copied > 0) "已复制" else "复制链接", color = GD.accent, fontSize = 14.sp)
        }
    }
}

/** 静音循环播放；切到后台就停。浏览器标识和下载时一样，抖音才给 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun LoopVideo(url: String, modifier: Modifier, onError: () -> Unit) {
    val context = LocalContext.current
    val player = remember(url) { ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultHttpDataSource.Factory().setUserAgent(DouyinLink.UA).setAllowCrossProtocolRedirects(true))).build().apply {
        addListener(object : Player.Listener { override fun onPlayerError(e: androidx.media3.common.PlaybackException) = onError() })
        // 预览不出声，音轨不解码
        trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_AUDIO, true).build()
        volume = 0f; repeatMode = Player.REPEAT_MODE_ONE; setMediaItem(MediaItem.fromUri(url)); prepare() } }
    @Suppress("DEPRECATION") val life = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(player) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) player.play() else if (e == Lifecycle.Event.ON_PAUSE) player.pause() }
        life.addObserver(o)
        onDispose { life.removeObserver(o); player.release() }
    }
    AndroidView({ TextureView(it).apply { isOpaque = false } }, modifier, update = { player.setVideoTextureView(it) })
}

// MARK: 分享抖音链接

@Composable
fun TvPlazaShareScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var shared by remember { mutableStateOf<Pair<PlazaItem, Boolean>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    fun share() {
        if (working) return
        val text = clipboard(context)
        if (DouyinLink.target(text) == null) { shared = null; error = "剪贴板里没有抖音作品链接，先在抖音或抖多里点「复制链接」"; return }
        working = true; error = null; shared = null
        val by = PlazaSign.author()
        scope.launch {
            try { shared = withContext(Dispatchers.IO) {
                // 手机先读一遍：确认作品能看，也分清是视频还是图文
                val w = DouyinLink.work(text)
                Plaza.share(text, w.video != null, by, PlazaItem.shapeOf(w.w, w.h))
            }; PlazaList.load(true) }
            catch (e: CancellationException) { throw e } catch (e: Exception) { error = TvWallpaper.why(e) } finally { working = false }
        }
    }
    DouyinChallenge()
    TvPage("分享抖音链接") {
        Group("粘贴链接", footer = "只能分享作者开放了下载的作品，AI 作品也一样。不用审核，分享后所有人都能看到。服务器只保存链接，封面和视频由观看的手机直接从抖音读取。请只分享公开且适合当壁纸的作品。如涉及侵权或违规，我们会下架。") {
            SettingRow(Icons.Filled.Link, GD.settingBlue, "抖音链接", "在抖音或抖多里复制链接，点右边粘贴") { Pill("粘贴") { share() } }
            if (working) WorkRow("正在确认作者是否开放下载并分享…", null)
            error?.let { ResultRow(it, false) }
        }
        SignGroup(!working)
        shared?.let { (i, existed) ->
            Group("广场") {
                PlazaThumb(i, Modifier.fillMaxWidth().aspectRatio(16f / 9).background(GD.surfaceHigh))
                Text(plazaName(i), color = GD.text, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                ResultRow(if (existed) "广场里已经有这个作品了" else "已分享到广场", true)
            }
        }
    }
}

/** 抖音要人机验证时弹出来，用户自己做完会自动继续 */
@Composable
internal fun DouyinChallenge() {
    val web = DouyinPermit.challenge ?: return
    Dialog(onDismissRequest = { DouyinPermit.giveUp() }, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Column(Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(14.dp)).background(GD.surface)) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("抖音要先验证一下，做完会自动继续", color = GD.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { DouyinPermit.giveUp() }) { Text("取消", color = GD.accent) }
            }
            AndroidView({ (web.parent as? android.view.ViewGroup)?.removeView(web); web }, Modifier.fillMaxWidth().height(480.dp))
        }
    }
}

// MARK: 上传

/** 上传页的状态。放在页面外面：传到一半退出页面也接着传 */
private object PlazaDraft {
    var ready by mutableStateOf<Plaza.Ready?>(null); private set
    var name by mutableStateOf("")
    var own by mutableStateOf(false)
    var working by mutableStateOf<TvWallpaper.Step?>(null); private set
    var error by mutableStateOf<String?>(null); private set
    var done by mutableStateOf(false); private set
    private val scope = MainScope()

    fun leave() { if (working != null) return; ready?.delete(); ready = null; name = ""; own = false; error = null; done = false }

    private fun run(text: String, job: suspend (() -> Unit) -> Unit) {
        if (working != null) return
        error = null; working = TvWallpaper.Step(text, null)
        scope.launch {
            try { withContext(Dispatchers.IO) { job { ensureActive() } } } catch (e: CancellationException) { throw e } catch (e: Exception) { error = TvWallpaper.why(e) } finally { working = null }
        }
    }

    fun pick(context: Context, u: Uri) = run("正在从相册读取…") {
        ready?.delete(); ready = null
        ready = Plaza.prepare(context, u) { t, p -> working = TvWallpaper.Step(t, p) }
    }

    fun submit() { val r = ready ?: return; val by = PlazaSign.author(); run("正在上传…") { alive ->
        Plaza.upload(r, name.trim(), by, alive) { working = TvWallpaper.Step("正在上传…", it) }
        r.delete(); ready = null; done = true
    } }
}

@Composable
fun TvPlazaUploadScreen() {
    val context = LocalContext.current
    val d = PlazaDraft
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) d.pick(context.applicationContext, u) }
    DisposableEffect(Unit) { onDispose { d.leave() } }
    KeepAwake(d.working != null)
    TvPage("上传壁纸") {
        if (d.done) { Group("已提交", footer = "审核通过后会出现在广场里，进度在「我上传的」里看。") { ResultRow("已提交，等待审核", true) }; return@TvPage }
        val idle = d.working == null
        val ready = d.ready
        Group("壁纸", footer = "横屏竖屏都收，长边至少 1280；视频不限时长和大小，按原画质上传，声音也会保留。拍摄地点等信息不会上传。") {
            if (ready != null) {
                val shot = remember(ready) { BitmapFactory.decodeByteArray(ready.thumb, 0, ready.thumb.size).asImageBitmap() }
                Image(shot, contentDescription = null, contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth())
                Text(ready.info, color = GD.text2, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
            }
            ActionRow(if (ready == null) "从相册选图片或视频" else "换一个", enabled = idle) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
        }
        Spacer(Modifier.height(22.dp))
        PlainField(d.name, { d.name = it.take(20) }, "给壁纸起个名字（最多 20 字）", Modifier.fillMaxWidth())
        SignGroup(idle)
        Group("提交", footer = "提交的壁纸会存到果多的服务器，通过后所有人都能看到和使用。") {
            SwitchRow("这是我自己拍的、做的，或已获授权", d.own) { d.own = it }
            Divider()
            ActionRow("提交审核", enabled = idle && ready != null && d.own) { d.submit() }
            d.working?.let { WorkRow(it.text, it.progress) }
            d.error?.let { ResultRow(it, false) }
        }
    }
}

// MARK: 我上传的

@Composable
fun TvPlazaMineScreen() {
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<PlazaItem>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<PlazaItem?>(null) }
    suspend fun load(before: () -> Unit = { }) {
        try { items = withContext(Dispatchers.IO) { before(); Plaza.mine() }; error = null } catch (e: CancellationException) { throw e } catch (e: Exception) { error = TvWallpaper.why(e) }
    }
    LaunchedEffect(Unit) { load() }
    TvPage("我上传的", trailing = { IconButton(onClick = { scope.launch { load() } }) { Icon(Icons.Filled.Refresh, contentDescription = "刷新", tint = GD.text) } }) {
        error?.let { ResultRow(it, false) }
        val list = items
        if (list == null) { if (error == null) WorkRow("正在读取…", null) }
        else if (list.isEmpty()) Text("还没有上传过", color = GD.text2, fontSize = 14.sp, modifier = Modifier.padding(16.dp))
        else Group("共 ${list.size} 个") {
            list.forEachIndexed { n, i ->
                if (n > 0) Divider()
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(96.dp, 54.dp).clip(RoundedCornerShape(GD.radiusSmall)).background(GD.surfaceHigh), contentAlignment = Alignment.Center) {
                        if (i.status == "live") PlazaThumb(i, Modifier.fillMaxSize())
                        else Icon(if (i.isVideo) Icons.Filled.Movie else Icons.Filled.Photo, contentDescription = null, tint = GD.text3)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(plazaName(i), color = GD.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val why = if (i.reason.isEmpty()) "" else "：" + i.reason
                        Text(when (i.status) {
                            "live" -> "已公开 · 赞 ${i.likes} · 使用 ${i.downloads}"
                            "rejected" -> "没通过$why"
                            "hidden" -> "已下架$why"
                            else -> "等待审核$why"
                        }, color = if (i.status == "live") GD.settingGreen else GD.text2, fontSize = 12.sp)
                    }
                    IconButton(onClick = { removing = i }) { Icon(Icons.Filled.DeleteOutline, contentDescription = "删除 ${i.name}", tint = GD.text3) }
                }
            }
        }
    }
    removing?.let { r -> Ask("删除「${r.name}」？", "已经传到电视上的不受影响。", listOf("从广场删除" to { scope.launch { load { Plaza.remove(r.id) } }; Unit })) { removing = null } }
}
