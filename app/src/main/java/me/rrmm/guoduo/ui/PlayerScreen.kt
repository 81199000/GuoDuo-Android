package me.rrmm.guoduo.ui

import androidx.compose.runtime.key
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.height
import ink.pengfei.lvguo.net.Browse
import ink.pengfei.lvguo.net.OtherSources
import ink.pengfei.lvguo.net.Session
import me.rrmm.guoduo.player.Listen
import me.rrmm.guoduo.data.RemoteTv
import me.rrmm.guoduo.data.TvLink
import me.rrmm.guoduo.data.CastSession
import me.rrmm.guoduo.data.CastTarget
import me.rrmm.guoduo.data.TvStore
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import ink.pengfei.lvguo.App
import ink.pengfei.lvguo.net.Repo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.data.PlayItem
import me.rrmm.guoduo.data.SeriesRef
import me.rrmm.guoduo.data.readable
import me.rrmm.guoduo.player.PlayerHolder
import me.rrmm.guoduo.player.PlayerRelay
import me.rrmm.guoduo.player.ExternalPlayback
import me.rrmm.guoduo.player.SleepTimer
import me.rrmm.guoduo.player.WatchCare

// MARK: 入口一：一部剧的播放页（上下滑切集）

@Composable
fun SeriesPlayerScreen(route: Route.Player) {
    val nav = LocalNav.current
    var items by remember { mutableStateOf<List<PlayItem>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    // 去详情再回来时接着刚才那一集那一秒（这页在导航栈里时一直记着）
    var page by rememberSaveable { mutableIntStateOf(route.index) }
    var positionMs by rememberSaveable { mutableLongStateOf(route.positionMs) }

    // 现在放的是哪一季：播完自动接季、选集里换季都会变，去详情再回来还停在换过去的那季
    var seriesId by rememberSaveable { mutableStateOf(route.ref.id) }
    var seasons by remember { mutableStateOf<List<Repo.Season>>(emptyList()) }

    suspend fun load(ref: SeriesRef): List<PlayItem> {
        val detail = Api.detail(ref.id)
        if (detail.episodes.isEmpty()) throw java.io.IOException("这部剧暂时没有可播放的分集")
        val title = detail.title.takeIf { it.isNotEmpty() } ?: ref.title
        val cover = ref.cover.takeIf { it.isNotEmpty() } ?: detail.cover
        return detail.episodes.mapIndexed { i, e ->
            PlayItem(ref.id, title, cover, i, e.index.takeIf { it > 0 } ?: (i + 1), e.vid, detail.episodes.size, track = true, intro = detail.intro ?: "")
        }
    }
    /** 同系列各季（按季号排）；偶尔失败，隔 2 秒再试 */
    suspend fun findSeasons(id: String): List<Repo.Season> {
        if (seasons.any { it.id == id }) return seasons
        for (n in 0 until 3) {
            if (n > 0) delay(2000)
            val found = try { Api.seasons(id) } catch (e: CancellationException) { throw e } catch (_: Throwable) { continue }
            seasons = found.sortedBy { it.number }
            break
        }
        return seasons
    }
    LaunchedEffect(seriesId) { findSeasons(seriesId) }

    LaunchedEffect(route.ref.id, attempt) {
        error = null
        try {
            items = load(if (seriesId == route.ref.id) route.ref else SeriesRef(seriesId, "", ""))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e.readable()
        }
    }

    // 详情还没拉到就退出了：盒面交过来的播放器没人接，关掉
    DisposableEffect(Unit) { onDispose { if (items == null) PlayerRelay.drop() } }
    val list = items
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            list != null -> PlayerPager(
                items = list,
                startPage = page.coerceIn(0, list.lastIndex),
                startMs = positionMs,
                series = true,
                onBack = { nav.back() },
                onDetail = { nav.detailFromPlayer(SeriesRef(it.seriesId, it.title, it.cover)) },
                onLeave = { p, ms -> page = p; positionMs = ms },
                seasons = seasons,
                nextSeason = { id ->
                    val all = findSeasons(id)
                    all.firstOrNull { it.id == id }?.let { now -> all.firstOrNull { it.number > now.number && it.episodes > 0 } }
                },
                loadSeason = { s -> load(SeriesRef(s.id, s.title ?: "", s.cover ?: "")) },
                onSeries = { fresh -> seriesId = fresh.first().seriesId; items = fresh },
            )
            error != null -> {
                ErrorBox(error ?: "") { attempt++ }
                GlassCircle(Icons.Filled.ChevronLeft, "返回", Modifier.statusBarsPadding().then(SideSafe).padding(12.dp)) { nav.back() }
            }
            else -> {
                Loading()
                GlassCircle(Icons.Filled.ChevronLeft, "返回", Modifier.statusBarsPadding().then(SideSafe).padding(12.dp)) { nav.back() }
            }
        }
    }
}

/** 我的片源（NAS 影片、影视接口）的播放页：跟短剧同一套手势和菜单 */
@Composable
fun ExternalPlayerScreen(external: ExternalPlayback) {
    val nav = LocalNav.current
    var page by rememberSaveable { mutableIntStateOf(external.startIndex) }
    var positionMs by rememberSaveable { mutableLongStateOf(external.startMs) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        PlayerPager(
            items = external.items, startPage = page, startMs = positionMs, series = true,
            onBack = { nav.back() }, onDetail = {}, onLeave = { p, ms -> page = p; positionMs = ms }, external = external,
        )
    }
}

// MARK: 入口二：推荐流（上下滑换剧）

object FeedModel {
    /** 顶部频道（同 iOS）：服务端频道号；album = 系列剧推荐榜 */
    val CHANNELS = listOf("45" to "关注", "album" to "合集", "36" to "漫剧", "39" to "真人剧", Browse.CH_RECOMMEND to "推荐")
    var channel by mutableStateOf(App.prefs().getString("feed_channel", null)?.takeIf { c -> CHANNELS.any { it.first == c } } ?: Browse.CH_RECOMMEND)
        private set
    /** 换频道的代次：旧频道晚回来的数据直接丢，播放层也按它整个重建 */
    var gen by mutableIntStateOf(0); private set
    /** 每换一次频道就是一个新列表，正在退场的旧播放层还拿着旧的 */
    var items by mutableStateOf(mutableStateListOf<PlayItem>()); private set
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    /** 离开推荐时停在哪一屏、播到哪 */
    var page = 0
    var positionMs = 0L
    private var offset = 0
    private var session = ""
    private var more = true

    fun pick(c: String) {
        if (c == channel) return
        channel = c
        App.prefs().edit().putString("feed_channel", c).apply()
        gen += 1
        items = mutableStateListOf()
        loading = false; error = null
        page = 0; positionMs = 0L; offset = 0; session = ""; more = true
    }

    suspend fun more() {
        if (loading) return
        // 空着的时候点重试：从头再拉
        if (items.isEmpty()) { offset = 0; session = ""; more = true }
        if (!more) return
        val g = gen; val ch = channel; val list = items
        loading = true; error = null
        try {
            // 一页里全是重复的就接着翻，最多翻几页
            var tries = 0
            while (more && tries++ < 4) {
                val first = list.isEmpty() && tries == 1
                val result = if (ch == "album") Api.rankIn("series_album", "series_album_hot_sc", offset, session) else Api.feed(ch, offset, first)
                if (g != gen) return
                val moved = result.next > offset
                offset = result.next; session = result.session ?: ""
                val known = list.mapTo(HashSet()) { it.seriesId }
                val fresh = result.items.filter { !it.seriesId.isNullOrEmpty() && known.add(it.seriesId) }.map {
                    PlayItem(it.seriesId, it.title ?: "", it.cover ?: "", 0, 1, it.firstVid, it.episodeCount, track = false, intro = it.intro ?: "")
                }
                list.addAll(fresh)
                // 推荐流各频道靠服务端会话续页，next 可能一直是 0，不能拿它判断翻完；合集是榜单，按位置翻
                more = if (ch == "album") result.more && moved else result.more || fresh.isNotEmpty()
                if (fresh.isNotEmpty()) break
            }
            if (list.isEmpty()) error = emptyText(ch)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (g == gen) error = if (ch == "45" && !Session.loggedIn()) emptyText(ch) else e.readable()
        } finally {
            if (g == gen) loading = false
        }
    }

    private fun emptyText(ch: String) = if (ch == "45") "关注的剧还没有更新，或需要先在「我的」登录红果账号" else "推荐暂时是空的"
}

@Composable
fun FeedScreen(onBack: () -> Unit) {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val gen = FeedModel.gen
    LaunchedEffect(gen) { if (FeedModel.items.isEmpty()) FeedModel.more() }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val items = FeedModel.items
        when {
            items.isNotEmpty() -> key(gen) {
                PlayerPager(
                    items = items,
                    startPage = FeedModel.page.coerceIn(0, items.lastIndex),
                    startMs = FeedModel.positionMs,
                    series = false,
                    onBack = onBack,
                    onDetail = { nav.open(SeriesRef(it.seriesId, it.title, it.cover)) },
                    onNearEnd = { scope.launch { FeedModel.more() } },
                    onPlayEpisode = { item, index -> nav.play(SeriesRef(item.seriesId, item.title, item.cover), index) },
                    // 换频道时旧播放层退场，别把它的页码记到新频道上
                    onLeave = { page, position -> if (gen == FeedModel.gen) { FeedModel.page = page; FeedModel.positionMs = position } },
                    topBar = { FeedChannels() },
                )
            }
            FeedModel.error != null -> {
                ErrorBox(FeedModel.error ?: "") { scope.launch { FeedModel.more() } }
                GlassCircle(Icons.Filled.ChevronLeft, "返回", Modifier.statusBarsPadding().then(SideSafe).padding(12.dp), onClick = onBack)
                Box(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 15.dp)) { FeedChannels() }
            }
            else -> {
                Loading()
                Box(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 3.dp)) { FeedChannels() }
            }
        }
    }
}

/** 推荐页顶部频道（同 iOS）：选中的大一号、全白，其余六成白；每个字四周留够 44 高的点击区 */
@Composable
private fun FeedChannels() {
    val shadow = Shadow(Color(0x80000000), Offset(0f, 1f), 3f)
    Row(Modifier.selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
        FeedModel.CHANNELS.forEach { (id, name) ->
            val on = id == FeedModel.channel
            Box(
                Modifier.height(44.dp).selectable(selected = on, role = Role.Tab, interactionSource = remember { MutableInteractionSource() }, indication = null) { FeedModel.pick(id) }.padding(horizontal = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    name, color = if (on) GD.onMedia else GD.onMedia.copy(alpha = 0.6f), maxLines = 1,
                    style = TextStyle(fontSize = if (on) 17.sp else 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, shadow = shadow),
                )
            }
        }
    }
}

// MARK: 播放页的界面状态

/** 沉浸式：设置里的「自动沉浸式」默认开；按钮手动开关过就以按钮为准（本次运行有效）。 */
object Immersive {
    const val DELAY_MS = 5000L
    var override by mutableStateOf<Boolean?>(null)
    /** 推荐页上一部是不是正处在沉浸式：滑到下一部接着沉浸 */
    var lastClean = false
    val auto: Boolean get() = App.prefs().getBoolean("immersive_auto", true)
    val on: Boolean get() = override ?: auto
}

/** 防误触：单击画面不直接暂停，先出暂停 / 播放键，点键才生效。默认关，开过就记住 */
object TapGuard {
    const val HIDE_MS = 3000L
    private val state = mutableStateOf(App.prefs().getBoolean("tap_guard", false))
    var on: Boolean
        get() = state.value
        set(v) { state.value = v; App.prefs().edit().putBoolean("tap_guard", v).apply() }
}

/** 手势提示每次启动只弹一次（同 iOS HGGestureHint，只记在内存里）。 */
object GestureHint {
    var playerShown = false
    var consoleShown = false
}

enum class MoreSub { Quality, Rate, Danmaku, Cast, Sleep, Subtitle, Audio }

class PlayerUi(val holder: PlayerHolder, private val scope: CoroutineScope) {
    /** 弹幕的点按菜单和发送 */
    val danmaku = DanmakuDeck(holder, scope) { text, ms, solid -> flash(text, ms, solid) }
    /** 沉浸式藏菜单中 */
    var clean by mutableStateOf(Immersive.on && Immersive.lastClean)
    var more by mutableStateOf(false)
    var sub by mutableStateOf<MoreSub?>(null)
    var comments by mutableStateOf(false)
    var episodes by mutableStateOf(false)
    /** 正在放我的片源（NAS / 影视接口）：没有点赞、收藏、评论、弹幕、投屏 */
    val external get() = holder.external
    // 电影多是横屏，默认完整显示，跟短剧分开记
    private val fillKey = if (holder.external == null) "fill_width" else "fill_width_external"
    var fill by mutableStateOf(App.prefs().getBoolean(fillKey, holder.external == null)); private set
    var quality by mutableStateOf(me.rrmm.guoduo.data.Quality.current); private set
    /** 极简模式（同 iOS hg.minimal）：剧名 / 集数 / 简介平时不显示，暂停时才出来；底排和胶囊不变 */
    var minimal by mutableStateOf(App.prefs().getBoolean("minimal", false)); private set
    var toast by mutableStateOf<String?>(null); private set
    /** 这条提示要垫实底：会停好几秒、得让人读完的那种，弹幕从底下过时不能透上来 */
    var toastSolid by mutableStateOf(false); private set
    var seeking by mutableStateOf(false)
    var seekMs by mutableLongStateOf(0L)
    var heart by mutableStateOf(false); private set
    var liked by mutableStateOf(false)
    var favorite by mutableStateOf(false)
    /** 官方点赞数 / 评论数（App 详情接口）；null = 没拿到，按钮只写字 */
    var likeCount by mutableStateOf<Long?>(null)
    var commentCount by mutableStateOf<Long?>(null)
    /** 点赞键上的数：官方数 + 自己这一下（同 iOS；点赞只记本机，官方数里没有自己） */
    /** 西饭 / 河马没有点赞和评论 */
    val social: Boolean get() = external == null && !OtherSources.`is`(holder.current?.seriesId)
    val likeLabel: String get() = likeCount?.let { countText(it + if (liked) 1 else 0) } ?: if (liked) "已点赞" else "点赞"
    val commentLabel: String get() = commentCount?.takeIf { it > 0 }?.let { countText(it) } ?: "评论"
    var hint by mutableStateOf(false)
    /** 双指按在画面上：锁住上下翻页，双指竖滑不带着翻集 */
    var twoFingers by mutableStateOf(false)
    /** 这台机器能不能画中画；进小窗的动作由播放页接上（要拿 Activity） */
    var pipSupported by mutableStateOf(false)
    var enterPip: () -> Unit = {}
    /** 「投到电视」面板开着 */
    var cast by mutableStateOf(false)
    /** 「更多 → 横屏」：手机开了方向锁也能横过来看（同 iOS）；离开播放页还给系统 */
    var landscape by mutableStateOf(false); private set
    var activity: android.app.Activity? = null

    fun landscape(on: Boolean, say: Boolean = true) {
        val a = activity ?: return
        landscape = on
        a.requestedOrientation = if (on) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (say) flash(if (on) "已横屏" else "已恢复竖屏")
    }

    /** 只绑过一台就直接投；没绑过或者不止一台，打开面板选 */
    fun openCast(inMenu: Boolean = false) {
        comments = false; episodes = false
        if (CastSession.target != null) { more = false; sub = null; stopCast(); return }   // 投着的时候点它就是停
        val tvs = TvStore.devices
        if (inMenu && tvs.size != 1) { sub = MoreSub.Cast; return }   // 在气泡里接着选
        more = false; sub = null
        if (tvs.size == 1) castTo(tvs[0]) else cast = true
    }

    /** 投出去的这集手机先停（不跟电视双声道），电视开播同一集并接上进度 */
    fun castTo(tv: RemoteTv) {
        val item = holder.current ?: return
        val position = holder.player.currentPosition
        if (!holder.userPaused) holder.toggle()
        flash("正在投到 ${tv.name}…")
        scope.launch {
            val text = try { TvLink.handoff(tv, item.seriesId, item.index, item.cover ?: "", position); "${tv.name} 在放了" }
            catch (e: CancellationException) { throw e }
            catch (e: Throwable) { "投屏失败：${e.message ?: "电视没有回应"}" }
            flash(text)
        }
    }

    /** 普通投屏：手机当片源推给电视。手机这集先停，可以接着划别的 */
    fun startCast(context: android.content.Context, to: CastTarget) {
        val item = holder.current ?: return
        val position = holder.player.currentPosition
        if (!holder.userPaused) holder.toggle()
        scope.launch {
            val text = try { CastSession.cast(context.applicationContext, item, position, to); "电视在放了" }
            catch (e: CancellationException) { throw e }
            catch (e: Throwable) { android.util.Log.i("GuoDuo", "cast 失败 $e"); "投屏失败：${e.message ?: "电视没有回应"}" }
            flash(text, 3000)
        }
    }

    /** 停止投屏：手机正停在电视放的那集就从电视的进度接着放；已经划走就只关电视，不动手机 */
    fun stopCast() {
        val casting = CastSession.key
        scope.launch {
            val at = CastSession.stop()
            if (casting == null || holder.current?.key != casting) { flash("已停止投屏"); return@launch }
            if (at != null && at > 1000) holder.seek(at)
            if (holder.userPaused) holder.toggle()
            flash("已收回手机")
        }
    }
    private var anchor = 0L

    /** 防误触：单击后画面中间的暂停键正露着 */
    var tapButton by mutableStateOf(false)

    /** 单击画面 / 触控板。防误触开着只管露出、收起按钮；暂停时按钮本来就一直在，点别处不动 */
    fun tap() {
        when {
            !TapGuard.on -> holder.toggle()
            !holder.userPaused -> tapButton = !tapButton
        }
    }

    fun pressPlayKey() { holder.toggle(); tapButton = false }

    fun toggleTapGuard() {
        more = false; tapButton = false
        TapGuard.on = !TapGuard.on
        flash(if (TapGuard.on) "防误触：单击出按钮，点按钮才暂停" else "已关闭防误触")
    }

    fun flash(text: String, ms: Long = 1400, solid: Boolean = false) {
        toast = text; toastSolid = solid
        scope.launch { delay(ms); if (toast == text) toast = null }
    }

    private fun safely(block: suspend () -> Unit) {
        scope.launch { try { block() } catch (e: CancellationException) { throw e } catch (_: Throwable) { } }
    }

    fun toggleLike() { holder.current?.let { item -> safely { liked = Api.toggleLike(item) } } }

    /** 双击：点赞（已经赞过不取消）+ 画面中间冒一个心 */
    fun doubleTapLike() {
        if (external != null) return
        holder.current?.let { item -> if (!liked) safely { liked = Api.toggleLike(item) } }
        heart = true
        scope.launch { delay(650); heart = false }
    }

    fun toggleFavorite() {
        holder.current?.let { item -> safely { favorite = Api.toggleFavorite(SeriesRef(item.seriesId, item.title, item.cover), item.vid) } }
    }

    fun fill(value: Boolean, say: Boolean = true) {
        if (fill != value) { fill = value; App.prefs().edit().putBoolean(fillKey, value).apply() }
        if (say) flash(if (value) "铺满全屏" else "完整画面")
    }

    /** 右侧栏 /「更多」里的「沉浸式」：没开 → 开并立刻藏菜单；开着（菜单露着）→ 关掉 */
    fun toggleImmersive() {
        more = false
        if (Immersive.on && !clean) {
            Immersive.override = false
            flash(if (Immersive.auto) "已关闭沉浸式（自动沉浸式可在设置里关）" else "已退出沉浸式")
        } else {
            Immersive.override = true
            clean = true
            flash("沉浸式：暂停时显示菜单，播放 5 秒后自动隐藏")
        }
    }

    fun toggleMinimal() {
        more = false
        minimal = !minimal
        App.prefs().edit().putBoolean("minimal", minimal).apply()
        flash(if (minimal) "极简模式：暂停时显示详情" else "已退出极简")
    }

    /** 触控板上的「沉浸式」键 */
    fun toggleConsoleImmersive() {
        if (clean) {
            Immersive.override = false; clean = false
            flash("已退出沉浸式")
        } else {
            Immersive.override = true; more = false; clean = true
            flash("沉浸式：播放时藏按钮，暂停显示")
        }
    }

    /** 双指上 / 下滑：照设置里选的动作（同 iOS runTwoFinger） */
    fun twoFinger(choice: TwoFingerChoice, onEpisodes: () -> Unit) {
        when (choice) {
            TwoFingerChoice.More -> { if (clean) clean = false; sub = null; more = !more }
            TwoFingerChoice.Immersive -> { more = false; toggleConsoleImmersive() }
            TwoFingerChoice.Episodes -> onEpisodes()
            TwoFingerChoice.None -> Unit
        }
    }

    fun seekStart() { anchor = holder.positionMs; seekMs = anchor; seeking = true }
    fun seekBy(dx: Float, width: Float) {
        val duration = holder.durationMs
        if (duration <= 0) return
        seekMs = (anchor + (dx / width.coerceAtLeast(1f) * duration * 0.9f).toLong()).coerceIn(0L, duration)
    }
    fun seekEnd(cancelled: Boolean) {
        if (seeking && !cancelled) holder.seek(seekMs)
        seeking = false
    }

    fun pickQuality(value: String) {
        if (value == quality) return
        quality = value
        me.rrmm.guoduo.data.Quality.set(value)
        holder.reload()
        flash(if (value == "auto") "清晰度：自动" else "清晰度：$value")
    }

    /** 选了就一直记住（同 iOS），设置里的默认倍速是同一个值 */
    fun pickRate(value: Float) { holder.rate(value); App.prefs().edit().putFloat(me.rrmm.guoduo.player.DEFAULT_RATE_KEY, value).apply(); flash("倍速：${rateText(value)}") }
}

fun rateText(rate: Float): String = (if (rate % 1f == 0f) rate.toInt().toString() else rate.toString()) + "×"

fun clock(ms: Long): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    return "%02d:%02d".format(seconds / 60, seconds % 60)
}

// MARK: 共用：一屏一个视频的竖向翻页

/**
 * 排法照 iOS 版在 Duo 上的三种姿态：
 * 常规（直板机、外屏、摊平的内屏）= 整屏画面 + 右侧栏；评论在够宽的屏上开在右边一栏，否则从底下弹；
 * 书本姿态（竖着半折叠）= 左画面、右半屏常驻选集，点评论临时换成评论；
 * 桌面姿态（横着半折叠）= 上画面、下半屏是触控板。
 */
@Composable
fun PlayerPager(
    items: List<PlayItem>,
    startPage: Int,
    startMs: Long,
    series: Boolean,
    onBack: () -> Unit,
    onDetail: (PlayItem) -> Unit,
    onNearEnd: () -> Unit = {},
    /** 推荐流里在选集上点了某一集 */
    onPlayEpisode: (PlayItem, Int) -> Unit = { _, _ -> },
    onLeave: (page: Int, positionMs: Long) -> Unit = { _, _ -> },
    /** 同系列各季（选集面板里换季用）；下面三个只有剧集页给 */
    seasons: List<Repo.Season> = emptyList(),
    nextSeason: suspend (seriesId: String) -> Repo.Season? = { null },
    loadSeason: suspend (Repo.Season) -> List<PlayItem> = { emptyList() },
    onSeries: (List<PlayItem>) -> Unit = {},
    /** 画面顶上正中的一排（推荐页的频道），跟菜单一起出、一起藏 */
    topBar: (@Composable () -> Unit)? = null,
    /** 放的是我的片源 */
    external: ExternalPlayback? = null,
) {
    val context = LocalContext.current
    val posture = LocalPosture.current
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(initialPage = startPage) { items.size }
    val nav = LocalNav.current
    val holder = remember {
        val first = items.getOrNull(startPage)
        val relay = if (series && external == null && first != null) PlayerRelay.takeForPage(first.seriesId, first.index) else null
        PlayerHolder(context.applicationContext, scope, relay, external)
    }
    val ui = remember { PlayerUi(holder, scope) }
    var started by remember { mutableStateOf(false) }
    val leave by rememberUpdatedState(onLeave)
    val nearEnd by rememberUpdatedState(onNearEnd)
    // 现在的分集列表。退到后台时界面不重组，换季后靠界面更新会一直是旧的，所以换季时直接写这里
    var itemsLatest by remember { mutableStateOf(items) }
    LaunchedEffect(items) { itemsLatest = items }
    val findNext by rememberUpdatedState(nextSeason)
    val fetchSeason by rememberUpdatedState(loadSeason)
    val swapSeries by rememberUpdatedState(onSeries)
    // 换季途中：播放器已经在放新一季的这一集，等列表换好、页码跳过去之前，翻页逻辑不许插手
    var pendingKey by remember { mutableStateOf<String?>(null) }
    var switching by remember { mutableStateOf(false) }

    /** 换到另一季。auto = 本季播完自动接（从第 1 集放）；手动选的接着上次看到的地方 */
    suspend fun switchSeason(season: Repo.Season, auto: Boolean) {
        if (switching) return
        switching = true
        try {
            val old = holder.current
            ui.flash(if (auto) "本季已播完 · 正在加载第 ${season.number} 季" else "正在加载第 ${season.number} 季")
            var list: List<PlayItem> = emptyList()
            for (n in 0 until 3) {
                if (n > 0) delay(2000)
                list = try { fetchSeason(season) } catch (e: CancellationException) { throw e } catch (_: Throwable) { emptyList() }
                if (list.isNotEmpty()) break
            }
            if (list.isEmpty()) { ui.flash("第 ${season.number} 季加载失败"); return }
            // 加载这会儿用户自己翻走 / 拖回去接着看了：不抢
            if (holder.current !== old || (auto && holder.playing)) return
            val seen = if (auto) null else try { Api.watched(season.id) } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
            val target = seen?.episodeIndex?.let { list.getOrNull(it) } ?: list.first()
            android.util.Log.i("GuoDuo", "换到第${season.number}季 第${target.number}集 ${if (auto) "自动" else "手动"}")
            pendingKey = target.key
            if (Listen.active) Listen.autoAdvanced = true
            itemsLatest = list
            holder.play(target, if (seen != null && target.index == seen.episodeIndex) seen.resumeMs() else 0L)
            swapSeries(list)
        } finally { switching = false }
    }

    val split = posture.split?.takeIf { it.separating }
    val tabletop = split != null && !split.vertical
    val book = split != null && split.vertical
    val sidePane = split == null && posture.width >= 700.dp

    DisposableEffect(Unit) {
        holder.onEnded = {
            scope.launch {
                // 按正在放的那集算下一集，不看页码：听书在后台换过集后页码还停在原处
                val playing = holder.current ?: return@launch
                val at = itemsLatest.indexOfFirst { it.key == playing.key }
                val next = (if (at >= 0) at else pager.currentPage) + 1
                // 定时关闭「看完几集」到数：有下一集就换过去停着，没有（或推荐流）就回到这集开头停着，同 iOS
                if (SleepTimer.episodeEnded()) {
                    val waiting = if (series) itemsLatest.getOrNull(next) else null
                    if (waiting == null) { holder.rewindForSleep(); return@launch }
                    if (Listen.active) { Listen.autoAdvanced = true; holder.play(waiting); holder.holdForSleep() }
                    else { holder.playNext(waiting); holder.holdForSleep(); pager.scrollToPage(next) }
                    return@launch
                }
                if (next >= itemsLatest.size) {
                    if (series) findNext(playing.seriesId)?.let { switchSeason(it, auto = true) }
                    return@launch
                }
                // 退到后台（听书）时 Compose 不出帧，翻页动画会一直挂着：直接给播放器换下一集，回前台再让页码追上来
                val target = itemsLatest.getOrNull(next) ?: return@launch
                if (Listen.active) {
                    Listen.autoAdvanced = true
                    holder.play(target)
                } else {
                    // 自动接下一集：先让播放器换上（预加载过的几十毫秒就出画面），页码直接跳过去，
                    // 不走翻页动画——动画那半秒滑进来的是下一集的封面，看着像「跳一下封面」。
                    // 新画面出来之前定住上一集最后一帧，加载慢也不垫封面
                    holder.playNext(target)
                    pager.scrollToPage(next)
                }
            }
        }
        onDispose { Immersive.lastClean = ui.clean; leave(pager.currentPage, holder.positionMs); Listen.detach(); holder.release(toShelf = series && nav.atHome && HomeStyle.shelf && App.prefs().getBoolean("shelf.autoplay", true)); ui.landscape(false, say = false) }
    }
    // 画中画：小窗只算「暂停」不算「停止」，画面接着播；把小窗关掉才会走到下面的 ON_STOP 停下
    val activity = remember(context) { context.findActivity() }
    val pip = Pip.active
    DisposableEffect(activity) {
        ui.activity = activity
        ui.pipSupported = activity != null && Pip.supported(context)
        ui.enterPip = {
            ui.more = false; ui.sub = null; ui.comments = false; ui.episodes = false
            if (activity == null || !Pip.enter(activity, holder.aspect, holder.playing)) ui.flash("这台设备进不了画中画")
        }
        val receiver = Pip.listen(context.applicationContext) { holder.toggle() }
        onDispose { ui.enterPip = {}; try { context.applicationContext.unregisterReceiver(receiver) } catch (_: Throwable) { } }
    }
    LaunchedEffect(pip, holder.playing, holder.aspect) { if (pip && activity != null) Pip.update(activity, holder.aspect, holder.playing) }
    // 横屏看剧：藏掉状态栏和导航栏（边缘一划临时出来）；转回竖屏或离开播放页还回来
    val wideScreen = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    DisposableEffect(activity, wideScreen) {
        val window = activity?.window
        val bars = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, it.decorView) }
        if (bars != null) {
            if (wideScreen) {
                bars.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                bars.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            } else bars.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
        onDispose { bars?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars()) }
    }
    // 听书模式：退到后台前把播放器交给媒体会话服务（锁屏 / 通知栏的控制 + 前台服务保活）
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (Listen.on && !Pip.active) Listen.attach(context.applicationContext, holder.player)
        // 没开听书：媒体会话服务一律撤掉，通知栏 / 锁屏不留播放卡片
        else Listen.detach()
        holder.background(true)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        val wasListening = Listen.active
        holder.background(false)
        Listen.detach()
        // 服务撤掉时媒体会话会把播放器的视频面清掉：回前台要把画面重新接上
        if (wasListening || holder.videoOff) holder.reattachVideo()
    }
    // 听书时后台自己换了集（播放器已在放下一集，页码还停在上一集）：回前台把页码追上去。
    // 只认 Listen.autoAdvanced：它由"后台自动换集"置位，追完页清掉，普通翻页不会碰它
    val resumed = remember { mutableStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumed.value++ }
    LaunchedEffect(resumed.value, holder.current?.key) {
        if (!Listen.autoAdvanced) return@LaunchedEffect
        val key = holder.current?.key ?: return@LaunchedEffect
        val idx = items.indexOfFirst { it.key == key }
        if (idx >= 0 && idx != pager.currentPage) pager.scrollToPage(idx)
        if (idx >= 0) {
            Listen.autoAdvanced = false
            // 新页的画布是在后台建的，回前台才布局完：等一下再把播放器的画面重新挂上去
            delay(250)
            holder.reattachVideo()
        }
    }


    // 换季：新列表到了就把页码跳到播放器正在放的那集
    LaunchedEffect(items, pendingKey) {
        val key = pendingKey ?: return@LaunchedEffect
        val idx = items.indexOfFirst { it.key == key }
        if (idx < 0) return@LaunchedEffect
        pager.scrollToPage(idx)
        pendingKey = null
    }

    // 翻到哪一屏就播哪一屏
    LaunchedEffect(pager.settledPage, items.size, pendingKey) {
        if (pendingKey != null) return@LaunchedEffect
        val item = items.getOrNull(pager.settledPage) ?: return@LaunchedEffect
        if (Listen.autoAdvanced) return@LaunchedEffect
        if (holder.current?.key != item.key) {
            holder.play(item, if (started) 0L else startMs)
            started = true
        }
        if (pager.settledPage >= items.size - 3) nearEnd()
    }
    // 这一集出画面 2 秒后，预加载下一屏（同 iOS / 电视版）；先让当前这集把开头缓冲够，不跟它抢网速
    LaunchedEffect(holder.firstFrame, holder.current?.key) {
        if (!holder.firstFrame) return@LaunchedEffect
        val key = holder.current?.key ?: return@LaunchedEffect
        delay(2000)
        val idx = itemsLatest.indexOfFirst { it.key == key }
        if (idx >= 0) itemsLatest.getOrNull(idx + 1)?.let { holder.preload(it) }
    }
    val current = holder.current
    LaunchedEffect(current?.key) {
        ui.comments = false; ui.sub = null; ui.tapButton = false
        if (external != null) return@LaunchedEffect
        ui.favorite = try { current?.let { Api.isFavorite(it.seriesId) } ?: false } catch (e: CancellationException) { throw e } catch (_: Throwable) { false }
        ui.liked = try { current?.let { Api.isLiked(it) } ?: false } catch (e: CancellationException) { throw e } catch (_: Throwable) { false }
        ui.likeCount = null; ui.commentCount = null
        val stats = try { current?.let { Api.episodeStats(it) } } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
        ui.likeCount = stats?.first; ui.commentCount = stats?.second
    }

    // 沉浸式：播 5 秒藏菜单；面板开着、拖进度时不计时
    val userPaused = holder.userPaused
    val wantsClean = Immersive.on && !ui.clean && holder.playing && !userPaused && !ui.seeking && !ui.more && !ui.comments && !ui.episodes
    LaunchedEffect(wantsClean) { if (wantsClean) { delay(Immersive.DELAY_MS); ui.clean = true } }
    // 常规模式暂停立刻出菜单；半折叠暂停不退出，只让触控板按钮出来
    LaunchedEffect(userPaused, tabletop) { if (userPaused && !tabletop) ui.clean = false }
    // 触控板手势提示：每次启动第一次进桌面姿态弹一次（画面上的旧 4 秒提示已换成手势说明卡）
    LaunchedEffect(holder.firstFrame, tabletop) {
        if (holder.firstFrame && tabletop && !GestureHint.consoleShown) { GestureHint.consoleShown = true; ui.hint = true }
    }
    LaunchedEffect(ui.tapButton) { if (ui.tapButton) { delay(TapGuard.HIDE_MS); ui.tapButton = false } }
    // 定时关闭触发：提示一下。只认进页面之后的那次
    val firedAtOpen = remember { SleepTimer.fired }
    LaunchedEffect(SleepTimer.fired) { if (SleepTimer.fired != firedAtOpen) ui.flash("定时关闭：已暂停", 3000) }
    // 久看提醒：不暂停，只在顶上提示一下。小窗里放不下这行字，等回到全屏再出
    var careSeen by remember { mutableIntStateOf(WatchCare.fired) }
    LaunchedEffect(WatchCare.fired, Pip.active) {
        if (WatchCare.fired != careSeen && !Pip.active) { careSeen = WatchCare.fired; ui.flash(WatchCare.message, 5000, solid = true) }
    }
    LaunchedEffect(ui.hint) { if (ui.hint) { delay(6000); ui.hint = false } }

    // 收起动画放完再清二级页，不然收的时候会闪一下格子
    LaunchedEffect(ui.more) { if (!ui.more) { delay(200); ui.sub = null } }
    LaunchedEffect(tabletop) { ui.more = false; ui.sub = null }
    BackHandler(ui.more || ui.comments || ui.episodes || ui.sub != null || ui.cast) {
        when {
            ui.cast -> ui.cast = false
            ui.sub != null -> ui.sub = null
            ui.more -> ui.more = false
            ui.comments -> ui.comments = false
            else -> ui.episodes = false
        }
    }

    val item = current ?: items.getOrNull(pager.currentPage)
    // 我的片源没有详情页：多集的打开选集
    val detail: () -> Unit = { if (external == null) item?.let(onDetail) else if (items.size > 1) { ui.more = false; ui.episodes = true } }
    val step: (Int) -> Unit = { delta ->
        val to = pager.currentPage + delta
        when {
            to < 0 -> ui.flash(if (series) "已经是第一集" else "已经是第一部")
            to >= items.size -> ui.flash(if (series) "已经是最后一集" else "后面没有了")
            else -> scope.launch { pager.animateScrollToPage(to) }
        }
    }
    val pick: (Int) -> Unit = { index ->
        if (series) scope.launch { pager.scrollToPage(index) } else item?.let { onPlayEpisode(it, index) }
    }

    val pickSeason: (Repo.Season) -> Unit = { s -> ui.episodes = false; scope.launch { switchSeason(s, auto = false) } }

    // 选集：剧集页打开选集，推荐流里是「看全集」= 这部剧的详情（同 iOS openAllEpisodes）
    val episodes: () -> Unit = { ui.more = false; if (external != null && items.size < 2) Unit else if (series) ui.episodes = true else detail() }
    val video: @Composable (Boolean) -> Unit = { console ->
        VideoArea(items, pager, ui, series, console, onBack, detail, episodes, topBar)
    }
    val commentsPane: @Composable () -> Unit = {
        if (item != null) CommentPanel(item, holder.vid, fillsPane = true, atTop = !tabletop) { ui.comments = false }
    }

    Box(Modifier.fillMaxSize()) {
    when {
        // 小窗：只留画面，菜单、选集、评论、触控板都不画
        pip -> video(true)
        // 半折叠两半各放各的：整块照旧让开挖孔
        tabletop -> TwoPane(modifier = SideSafe,
            first = { video(true) },
            second = {
                when {
                    ui.cast -> CastPanel(ui, Modifier.fillMaxSize().background(GD.bg).padding(top = 12.dp)) { ui.cast = false }
                    ui.comments -> commentsPane()
                    ui.episodes && item != null -> EpisodePane(item, series, items, onClose = { ui.episodes = false }, onPick = { ui.episodes = false; pick(it) }, seasons = seasons, onSeason = pickSeason)
                    else -> ConsolePane(
                        ui = ui, item = item,
                        onBack = onBack,
                        onEpisodes = episodes,
                        onDetail = detail,
                        onNext = { step(1) }, onPrevious = { step(-1) },
                    )
                }
            },
        )
        book -> TwoPane(
            modifier = SideSafe,
            first = { video(false) },
            second = {
                if (ui.comments) commentsPane()
                else if (item != null) EpisodePane(item, series, items, onClose = null, onPick = pick, seasons = seasons, onSeason = pickSeason)
            },
        )
        sidePane -> Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight()) { video(false) }
            if (ui.comments) Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End)).width(min(380.dp, posture.width * 0.42f)).fillMaxHeight()) { commentsPane() }
        }
        // 窄屏同 iOS：评论从底下弹出来盖住下面 62%，画面不动
        else -> {
            video(false)
            if (ui.comments && item != null) CommentSheet(item, holder.vid) { ui.comments = false }
        }
    }
    val chrome = !(ui.clean && !holder.userPaused)
    // 下胶囊：跟首页同一根、同一个固定位置；「更多」= 播放菜单。沉浸时收起，进度改画到挖孔外一圈
    if (!tabletop && !pip) {
        androidx.compose.animation.AnimatedVisibility(chrome, Modifier.matchParentSize(), enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize()) {
                NavPlaced {
                    NavCapsule(
                        LocalNavTabs.current.entries(), onMore = { ui.sub = null; ui.more = !ui.more }, moreSelected = ui.more,
                        holder = holder, seeking = ui.seeking, seekMs = ui.seekMs,
                    )
                }
            }
        }
        if (!chrome && NavPrefs.cameraRing) CameraRing(holder)
        // 选集（窄屏 / 常规）：从底下弹出来，盖住下面 62%
        if (ui.episodes && item != null && !book) Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { ui.episodes = false })
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.62f).clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).border(0.5.dp, GD.glassStroke, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))) {
                EpisodePane(item, series, items, onClose = { ui.episodes = false }, onPick = { ui.episodes = false; pick(it) }, seasons = seasons, onSeason = pickSeason, glass = true)
            }
        }
    }
    // 「更多」：胶囊旁边的对话框（同 iOS），盖在剧名/简介等所有图层上面；点外面任何地方收起
    if (item != null && !tabletop && !pip) Box(Modifier.fillMaxSize()) {
        NavMorePanel(ui.more && chrome, item.title, moreItems(ui, series, onDetail = { detail() }, onEpisodes = episodes),
            subTitle = ui.sub?.title, onBack = { ui.sub = null }, sub = { ui.sub?.let { MenuSub(ui, it) } }) { ui.more = false }
    }
    // 手势说明：第一次进播放页 1.2 秒后弹一次
    GestureGuideHost(eligible = holder.firstFrame && !tabletop && !pip)
    }
    if (ui.cast && !tabletop && !pip) CastSheet(ui)
    if (!pip) DanmakuDialogs(ui.danmaku) { ui.flash(it) }
}

/** 画面这一块：翻页的视频 + 叠在上面的菜单。console = 桌面姿态的上半屏，菜单都在下半屏的触控板上。 */
@Composable
private fun VideoArea(
    items: List<PlayItem>, pager: PagerState, ui: PlayerUi, series: Boolean, console: Boolean,
    onBack: () -> Unit, onDetail: () -> Unit, onEpisodes: () -> Unit, topBar: (@Composable () -> Unit)?,
) {
    val holder = ui.holder
    val chrome = !console && !(ui.clean && !holder.userPaused)
    Box(Modifier.fillMaxSize().background(Color.Black).clipToBounds()) {
        VerticalPager(state = pager, modifier = Modifier.fillMaxSize(), key = { items[it].key }, beyondViewportPageCount = 1, userScrollEnabled = !ui.twoFingers) { page ->
            val item = items[page]
            Box(Modifier.fillMaxSize()) {
                var infoHeight by remember(item.key) { mutableIntStateOf(0) }   // 剧名区从屏幕底边算起有多高，侧边弹幕要让开
                VideoPage(item, ui, console, infoHeight, onBack, onDetail, onEpisodes)
                AnimatedVisibility(chrome && (!ui.minimal || holder.userPaused), Modifier.then(SideSafe), enter = fadeIn(), exit = fadeOut()) {
                    PageInfo(item, series, external = ui.external, onDanmaku = if (DanmakuPrefs.entry && ui.external == null && !OtherSources.`is`(item.seriesId)) ({ ui.danmaku.openComposer() }) else null) { infoHeight = it }
                }
            }
        }
        AnimatedVisibility(chrome, Modifier.then(SideSafe), enter = fadeIn(), exit = fadeOut()) { PlayerChrome(ui, onEpisodes) }
        if (topBar != null) AnimatedVisibility(chrome && !holder.boost, Modifier.align(Alignment.TopCenter).then(SideSafe), enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.statusBarsPadding().padding(top = 3.dp)) { topBar() }
        }
        // 桌面姿态：暂停时左上角出剧名
        val current = holder.current
        if (console && !Pip.active && holder.userPaused && current != null) ConsoleTitle(current, holder)
        if (ui.seeking) SeekBadge(ui, Modifier.align(Alignment.Center))
        if (holder.boost) Text(
            if (holder.boostLocked) "2× 已锁定 · 上滑解锁" else "2× 快进中 · 下滑锁定",
            color = GD.onMedia, fontSize = 12.sp,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 12.dp).background(GD.scrim, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
        )
        AnimatedVisibility(ui.heart, Modifier.align(Alignment.Center), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
            Icon(Icons.Filled.Favorite, contentDescription = null, tint = GD.accent, modifier = Modifier.size(96.dp))
        }
        // 正在投屏的提示条：不跟菜单一起藏，随时能停
        val casting = !Pip.active && (CastSession.target != null || CastSession.note != null)
        if (casting) CastBanner(Modifier.align(Alignment.TopCenter).then(SideSafe).statusBarsPadding().padding(top = 50.dp)) { ui.stopCast() }
        val toast = ui.toast
        if (toast != null) Text(
            toast, color = GD.onMedia, fontSize = 13.sp,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = if (casting) 118.dp else 50.dp, start = 24.dp, end = 24.dp)
                .background(if (ui.toastSolid) GD.panelGlass else GD.scrim, CircleShape).padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

/** 一屏：画面（只有当前这一屏接播放器）+ 中间的状态。 */
@Composable
private fun VideoPage(item: PlayItem, ui: PlayerUi, console: Boolean, infoHeight: Int, onBack: () -> Unit, onDetail: () -> Unit, onEpisodes: () -> Unit) {
    val holder = ui.holder
    val isCurrent = holder.current?.key == item.key
    val back by rememberUpdatedState(onBack)
    val detail by rememberUpdatedState(onDetail)
    val episodes by rememberUpdatedState(onEpisodes)
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color.Black).clipToBounds().then(
            // 桌面姿态手都放在下半屏的触控板上，画面不接手势，只留上下滑翻页
            if (!isCurrent || console) Modifier else Modifier.mediaGestures {
                MediaGestures(
                    onTouch = { ui.danmaku.touch(it) },
                    onTap = { if (!ui.danmaku.tap()) ui.tap() },
                    onDoubleTap = { ui.danmaku.close(); ui.tapButton = false; ui.doubleTapLike() },
                    onHold = { holder.boost(it) },
                    onHoldLock = { down -> if (down) holder.lockBoost() else holder.unlockBoost() },
                    onSeekStart = { ui.seekStart() },
                    onSeek = { dx, width -> ui.seekBy(dx, width) },
                    onSeekEnd = { ui.seekEnd(it) },
                    onTwoSwipe = {
                        when (it) {
                            Swipe.Left -> detail(); Swipe.Right -> back()
                            Swipe.Up -> ui.twoFinger(NavPrefs.up, episodes)
                            Swipe.Down -> ui.twoFinger(NavPrefs.down, episodes)
                        }
                    },
                    // 捏合只切铺满 / 完整画面，画面不跟手缩放
                    onPinch = { ui.fill(it) },
                    onTwoFingers = { ui.twoFingers = it },
                )
            },
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (isCurrent) {
            // 铺满只在画面和屏幕同为竖或同为横时生效（同 iOS DYVideoFit）；否则完整显示
            val (w, h) = videoSize(holder.aspect, ui.fill, maxWidth, maxHeight)
            // 环境光：竖屏剧左右有黑边时，把画面边缘延展到两侧（算法取自果多 TV），垫在视频下面
            var video by remember { mutableStateOf<TextureView?>(null) }
            if (holder.firstFrame) AmbientBackdrop(video, letterboxed = w < maxWidth - 8.dp, modifier = Modifier.fillMaxSize())
            AndroidView(
                factory = { TextureView(it).also { view -> view.keepScreenOn = true; holder.attachVideo(view); video = view } },
                onRelease = { holder.detachVideo(it); video = null },
                modifier = Modifier.requiredSize(w, h),
            )
        }
        // 首帧出来之前垫封面，不闪黑。正在播的这一屏等 0.4 秒还没出画面才垫：预加载命中几十毫秒就出画面，不必闪一下封面
        var slow by remember(item.key, isCurrent) { mutableStateOf(!isCurrent) }
        if (isCurrent) LaunchedEffect(item.key) { delay(400); slow = true }
        // 手滑翻过来的这一屏：翻页时垫着封面，停住后不能先撤掉再 0.4 秒后盖回来（中间露黑、封面闪两次），
        // 要一直垫到首帧出来。首帧事件比画布真正显示早一两帧，晚一点再撤
        val swiped = remember(item.key) { booleanArrayOf(!isCurrent) }
        if (!isCurrent) swiped[0] = true
        var coverUp by remember(item.key, isCurrent) { mutableStateOf(true) }
        if (isCurrent) LaunchedEffect(holder.firstFrame) {
            if (holder.firstFrame) { delay(COVER_DROP_MS); coverUp = false } else coverUp = true
        }
        // 自动接下一集：换集前后两屏都盖上一集最后一帧，页码跳过去的那一下也看不到封面
        val held = holder.held?.takeIf { it.from == item.key || it.to == item.key }
        if (held != null) {
            val (w, h) = videoSize(held.aspect, ui.fill, maxWidth, maxHeight)
            Image(remember(held) { held.image.asImageBitmap() }, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.requiredSize(w, h))
        } else if (!isCurrent || (!holder.firstFrame && (slow || swiped[0])) || (swiped[0] && coverUp)) Cover(item.cover, Modifier.fillMaxSize(), requestWidthPx = 720, scale = ContentScale.Fit)
        // 桌面姿态选了「触控板」：弹幕改画在下半屏（ConsolePane），上半屏不再重复画
        if (isCurrent && holder.cues.isNotEmpty()) AndroidView(
            // 默认字号按整屏高度算，竖屏上会大到压住菜单胶囊：改成固定字号（跟随系统字体大小），画中画窗口小，仍按比例
            factory = { androidx.media3.ui.SubtitleView(it).apply { setUserDefaultStyle() } },
            update = {
                if (Pip.active) it.setFractionalTextSize(androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION) else it.setFixedTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18f)
                it.setCues(holder.cues)
            },
            // 菜单胶囊可左可右，两边都让开，字幕仍居中
            modifier = (console || Pip.active || (ui.clean && !holder.userPaused)).let { bare ->
                Modifier.fillMaxSize().padding(horizontal = if (bare) 12.dp else 64.dp).padding(bottom = if (bare) 12.dp else with(androidx.compose.ui.platform.LocalDensity.current) { infoHeight.toDp() })
            },
        )
        if (isCurrent && ui.external == null && DanmakuPrefs.on && !Pip.active && !(console && DanmakuPrefs.inConsole)) DanmakuLayer(ui.danmaku, holder, item, fullPane = console,
            menu = !console && !(ui.clean && !holder.userPaused) && (!ui.minimal || holder.userPaused),
            capsule = !console && !(ui.clean && !holder.userPaused), infoHeight = infoHeight)
        if (isCurrent) {
            val error = holder.error
            when {
                error != null -> Column(
                    Modifier.background(GD.scrim, RoundedCornerShape(GD.radius)).padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(error, color = GD.text, fontSize = 14.sp)
                    TextButton(onClick = { holder.retry() }) { Text("重试", color = GD.accent) }
                }
                TapGuard.on && !console && !Pip.active && (ui.tapButton || (holder.userPaused && holder.firstFrame && !holder.buffering)) -> PlayKey(ui)
                // 定住画面时头 0.4 秒不转圈：预加载命中马上就出画面，圈会闪一下
                holder.buffering && (held == null || slow) -> CircularProgressIndicator(color = GD.text, strokeWidth = 2.dp, modifier = Modifier.size(36.dp))
                // 防误触开着时触控板上已有能点的播放键，上半屏不再画一个点不动的
                holder.userPaused && holder.firstFrame && !Pip.active && !(console && TapGuard.on) -> Icon(Icons.Filled.PlayArrow, contentDescription = "已暂停", tint = GD.onMedia2, modifier = Modifier.size(72.dp))
            }
        }
    }
}

/** 首帧事件之后再撤封面的毫秒数，要比换集定住的画面撤得早（见 PlayerHolder.HELD_DROP_MS） */
private const val COVER_DROP_MS = 40L

/** 画面在这一屏里画多大：铺满只在画面和屏幕同为竖或同为横时生效 */
private fun videoSize(ratio: Float, fill: Boolean, maxWidth: Dp, maxHeight: Dp): Pair<Dp, Dp> {
    val box = maxWidth / maxHeight
    val aspect = ratio.coerceIn(0.3f, 3f)
    val cover = fill && (aspect < 1f) == (box < 1f)
    val byWidth = (aspect > box) != cover
    return if (byWidth) maxWidth to maxWidth / aspect else maxHeight * aspect to maxHeight
}

/** 防误触的暂停 / 播放键 */
@Composable
fun PlayKey(ui: PlayerUi, modifier: Modifier = Modifier, background: Color = GD.scrim) {
    val paused = ui.holder.userPaused
    Box(
        modifier.size(76.dp).clip(CircleShape).background(background).clickable { ui.pressPlayKey() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, contentDescription = if (paused) "播放" else "暂停", tint = GD.onMedia, modifier = Modifier.size(44.dp))
    }
}

/** 播放页画面铺到挖孔底下，按钮、剧名、返回键这些要点的东西让开左右的挖孔和三键导航 */
val SideSafe: Modifier
    @Composable get() = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
