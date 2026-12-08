package me.rrmm.guoduo.ui

import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.data.PlayItem
import me.rrmm.guoduo.data.SeriesRef
import me.rrmm.guoduo.data.readable
import me.rrmm.guoduo.player.PlayerHolder

// MARK: 入口一：一部剧的播放页（上下滑切集）

@Composable
fun SeriesPlayerScreen(route: Route.Player) {
    val nav = LocalNav.current
    var items by remember { mutableStateOf<List<PlayItem>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(route.ref.id, attempt) {
        error = null
        try {
            val detail = Api.detail(route.ref.id)
            if (detail.episodes.isEmpty()) throw java.io.IOException("这部剧暂时没有可播放的分集")
            val title = detail.title.takeIf { it.isNotEmpty() } ?: route.ref.title
            val cover = route.ref.cover.takeIf { it.isNotEmpty() } ?: detail.cover
            items = detail.episodes.mapIndexed { i, e ->
                PlayItem(route.ref.id, title, cover, i, e.index.takeIf { it > 0 } ?: (i + 1), e.vid, detail.episodes.size, track = true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e.readable()
        }
    }

    val list = items
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            list != null -> PlayerPager(
                items = list,
                startPage = route.index.coerceIn(0, list.lastIndex),
                startMs = route.positionMs,
                series = true,
                onBack = { nav.back() },
            )
            error != null -> {
                ErrorBox(error ?: "") { attempt++ }
                BackButton(Modifier.statusBarsPadding()) { nav.back() }
            }
            else -> {
                Loading()
                BackButton(Modifier.statusBarsPadding()) { nav.back() }
            }
        }
    }
}

// MARK: 入口二：推荐流（上下滑换剧）

object FeedModel {
    val items = mutableStateListOf<PlayItem>()
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    /** 离开推荐时停在哪一屏、播到哪 */
    var page = 0
    var positionMs = 0L
    private var offset = 0
    private var more = true

    suspend fun more() {
        if (loading || !more) return
        loading = true; error = null
        try {
            val result = Api.feed(offset, first = items.isEmpty())
            offset = result.next
            val known = items.mapTo(HashSet()) { it.seriesId }
            val fresh = result.items.filter { !it.seriesId.isNullOrEmpty() && known.add(it.seriesId) }.map {
                PlayItem(it.seriesId, it.title ?: "", it.cover ?: "", 0, 1, it.firstVid, it.episodeCount, track = false, intro = it.intro ?: "")
            }
            items.addAll(fresh)
            more = result.more || fresh.isNotEmpty()
            if (items.isEmpty()) error = "推荐暂时是空的"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e.readable()
        } finally {
            loading = false
        }
    }
}

@Composable
fun FeedScreen() {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { if (FeedModel.items.isEmpty()) FeedModel.more() }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            FeedModel.items.isNotEmpty() -> PlayerPager(
                items = FeedModel.items,
                startPage = FeedModel.page.coerceIn(0, FeedModel.items.lastIndex),
                startMs = FeedModel.positionMs,
                series = false,
                onBack = null,
                onNearEnd = { scope.launch { FeedModel.more() } },
                onOpenSeries = { nav.open(SeriesRef(it.seriesId, it.title, it.cover)) },
                onLeave = { page, position -> FeedModel.page = page; FeedModel.positionMs = position },
            )
            FeedModel.error != null -> ErrorBox(FeedModel.error ?: "") { scope.launch { FeedModel.more() } }
            else -> Loading()
        }
    }
}

// MARK: 共用：一屏一个视频的竖向翻页

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerPager(
    items: List<PlayItem>,
    startPage: Int,
    startMs: Long,
    series: Boolean,
    onBack: (() -> Unit)?,
    onNearEnd: () -> Unit = {},
    onOpenSeries: (PlayItem) -> Unit = {},
    onLeave: (page: Int, positionMs: Long) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val posture = LocalPosture.current
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(initialPage = startPage) { items.size }
    val holder = remember { PlayerHolder(context.applicationContext, scope) }
    var started by remember { mutableStateOf(false) }
    var favorite by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(false) }
    // 宽屏上可以把操作栏收起来整屏看；半折叠时两半不在一个平面，始终分开放
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    val leave by rememberUpdatedState(onLeave)
    val nearEnd by rememberUpdatedState(onNearEnd)
    val count by rememberUpdatedState(items.size)

    DisposableEffect(Unit) {
        holder.onEnded = { scope.launch { if (pager.currentPage + 1 < count) pager.animateScrollToPage(pager.currentPage + 1) } }
        onDispose { leave(pager.currentPage, holder.positionMs); holder.release() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { holder.background(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { holder.background(false) }

    // 翻到哪一屏就播哪一屏
    LaunchedEffect(pager.settledPage, items.size) {
        val item = items.getOrNull(pager.settledPage) ?: return@LaunchedEffect
        if (holder.current?.key != item.key) {
            holder.play(item, if (started) 0L else startMs)
            started = true
        }
        if (pager.settledPage >= items.size - 3) nearEnd()
    }
    val current = holder.current
    LaunchedEffect(current?.seriesId) {
        favorite = try { current?.let { Api.isFavorite(it.seriesId) } ?: false } catch (e: CancellationException) { throw e } catch (_: Throwable) { false }
    }
    val toggleFavorite: () -> Unit = {
        current?.let { item ->
            scope.launch {
                try { favorite = Api.toggleFavorite(SeriesRef(item.seriesId, item.title, item.cover), item.vid) } catch (e: CancellationException) { throw e } catch (_: Throwable) { }
            }
        }
    }

    // 半折叠、或者展开的大屏：画面一块、操作一块；其余（直板机 / 外屏）整屏画面上叠操作
    val panes = posture.halfOpened || (posture.wide && !fullscreen)
    // 横版的剧在竖着或接近方形的大窗口里（折叠屏展开、竖拿平板）：画面放上面占满宽，比挤在半边大一倍。
    // 只对整部剧这样排（各集比例一样）；推荐流里横竖混着来，跟着变会来回跳。
    val landscapeVideo = holder.aspect > 1.2f
    val stackHeight = if (series && landscapeVideo && !posture.halfOpened && posture.height >= posture.width * 0.8f) {
        minOf(posture.width / holder.aspect, posture.height * 0.55f)
    } else null
    if (panes) {
        TwoPane(
            first = {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    VerticalPager(state = pager, modifier = Modifier.fillMaxSize(), key = { items[it].key }, beyondViewportPageCount = 1) { page ->
                        VideoPage(items[page], holder)
                    }
                    if (onBack != null) BackButton(Modifier.statusBarsPadding(), onBack)
                }
            },
            second = {
                ControlPane(
                    item = current ?: items.getOrNull(pager.currentPage), holder = holder, items = items, series = series, favorite = favorite,
                    tabletop = stackHeight != null || (posture.halfOpened && posture.split?.vertical == false),
                    onFavorite = toggleFavorite, onOpenSeries = onOpenSeries,
                    onPick = { scope.launch { pager.scrollToPage(it) } },
                    onFullscreen = if (posture.halfOpened) null else ({ fullscreen = true }),
                )
            },
            // 横过来的直板机不够高，画面那块给窄一点，操作栏多留地方
            firstWeight = if (landscapeVideo) 0.6f else if (posture.roomy) 0.5f else 0.4f,
            stackFirst = stackHeight,
        )
    } else {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            VerticalPager(state = pager, modifier = Modifier.fillMaxSize(), key = { items[it].key }, beyondViewportPageCount = 1) { page ->
                val item = items[page]
                Box(Modifier.fillMaxSize()) {
                    VideoPage(item, holder)
                    Overlay(
                        item = item, holder = holder, series = series,
                        favorite = favorite && holder.current?.seriesId == item.seriesId,
                        onFavorite = toggleFavorite, onEpisodes = { sheet = true }, onOpenSeries = { onOpenSeries(item) },
                        onSplit = if (posture.wide) ({ fullscreen = false }) else null,
                    )
                }
            }
            if (onBack != null) BackButton(Modifier.statusBarsPadding(), onBack)
        }
        if (sheet && series) {
            ModalBottomSheet(onDismissRequest = { sheet = false }, containerColor = GD.surface) {
                Text("选集 · 全 ${items.size} 集", color = GD.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                EpisodeGrid(items, pager, Modifier.fillMaxWidth().height(320.dp)) { sheet = false; scope.launch { pager.scrollToPage(it) } }
            }
        }
    }
}

/** 一屏：画面（只有当前这一屏接播放器）+ 中间的状态。 */
@Composable
private fun VideoPage(item: PlayItem, holder: PlayerHolder) {
    val isCurrent = holder.current?.key == item.key
    Box(
        Modifier.fillMaxSize().background(Color.Black).pointerInput(isCurrent) {
            if (isCurrent) detectTapGestures(
                onTap = { holder.toggle() },
                onLongPress = { holder.speed(true) },
                onPress = { tryAwaitRelease(); holder.speed(false) },
            )
        },
        contentAlignment = Alignment.Center,
    ) {
        if (isCurrent) {
            AndroidView(
                factory = { TextureView(it).also { view -> view.keepScreenOn = true; holder.player.setVideoTextureView(view) } },
                onRelease = { holder.player.clearVideoTextureView(it) },
                modifier = Modifier.aspectRatio(holder.aspect.coerceIn(0.3f, 3f)),
            )
        }
        // 首帧出来之前垫封面，不闪黑
        if (!isCurrent || !holder.firstFrame) Cover(item.cover, Modifier.fillMaxSize(), requestWidthPx = 720, scale = ContentScale.Fit)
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
                holder.buffering -> CircularProgressIndicator(color = GD.text, strokeWidth = 2.dp, modifier = Modifier.size(36.dp))
                !holder.playing && holder.firstFrame -> Icon(Icons.Filled.PlayArrow, contentDescription = "已暂停", tint = Color(0xCCFFFFFF), modifier = Modifier.size(72.dp))
            }
            if (holder.fast) Text(
                "2 倍速播放中", color = GD.text, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 12.dp).background(GD.scrim, CircleShape).padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}

/** 整屏播放时叠在画面上的信息和按钮（跟着这一屏一起滑走）。 */
@Composable
private fun Overlay(
    item: PlayItem, holder: PlayerHolder, series: Boolean, favorite: Boolean,
    onFavorite: () -> Unit, onEpisodes: () -> Unit, onOpenSeries: () -> Unit, onSplit: (() -> Unit)?,
) {
    val isCurrent = holder.current?.key == item.key
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(220.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB3000000)))))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f).padding(bottom = 4.dp)) {
                    Text(item.title, color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(episodeLine(item, if (isCurrent) holder.definition else ""), color = Color(0xCCFFFFFF), fontSize = 13.sp, modifier = Modifier.padding(top = 3.dp))
                    if (!series && item.intro.isNotEmpty()) Text(item.intro, color = Color(0xB3FFFFFF), fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(start = 12.dp, bottom = 4.dp)) {
                    SideButton(if (favorite) Icons.Filled.Check else Icons.Filled.Add, if (favorite) "已追" else "追剧", onFavorite)
                    if (series) SideButton(Icons.Filled.FormatListBulleted, "选集", onEpisodes)
                    else SideButton(Icons.Filled.FormatListBulleted, "全集", onOpenSeries)
                    if (onSplit != null) SideButton(Icons.Filled.FullscreenExit, "分栏", onSplit)
                }
            }
            if (isCurrent) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Progress(holder, Modifier.weight(1f).height(36.dp))
                Text(timeLine(holder), color = Color(0xCCFFFFFF), fontSize = 11.sp, modifier = Modifier.padding(start = 12.dp))
            } else Spacer(Modifier.height(36.dp))
        }
    }
}

/** 半折叠 / 大屏：另一块上的操作台。tabletop = 折痕横着，这块在下半屏。 */
@Composable
private fun ControlPane(
    item: PlayItem?, holder: PlayerHolder, items: List<PlayItem>, series: Boolean, favorite: Boolean, tabletop: Boolean,
    onFavorite: () -> Unit, onOpenSeries: (PlayItem) -> Unit, onPick: (Int) -> Unit, onFullscreen: (() -> Unit)?,
) {
    Column(
        Modifier.fillMaxSize().background(GD.bg)
            .then(if (tabletop) Modifier else Modifier.statusBarsPadding())
            .navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        if (item == null) { Loading(); return@Column }
        Text(item.title, color = GD.text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(episodeLine(item, holder.definition), color = GD.text2, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { holder.toggle() }) {
                Icon(if (holder.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = if (holder.playing) "暂停" else "播放", tint = GD.text, modifier = Modifier.size(30.dp))
            }
            Progress(holder, Modifier.weight(1f).height(36.dp))
            Text(timeLine(holder), color = GD.text2, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton(if (favorite) "已追" else "追剧", if (favorite) Icons.Filled.Check else Icons.Filled.Add, GD.surfaceHigh, Modifier.weight(1f), onClick = onFavorite)
            if (!series) PillButton("看全集", Icons.Filled.FormatListBulleted, GD.accent, Modifier.weight(1f)) { onOpenSeries(item) }
            if (onFullscreen != null) PillButton("全屏", Icons.Filled.Fullscreen, GD.surfaceHigh, Modifier.weight(1f), onClick = onFullscreen)
        }
        if (series) {
            Text("选集 · 全 ${items.size} 集", color = GD.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
            EpisodeGrid(items, null, Modifier.fillMaxWidth().weight(1f), currentKey = item.key, onPick = onPick)
        } else if (item.intro.isNotEmpty()) {
            Text(item.intro, color = GD.text2, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun EpisodeGrid(items: List<PlayItem>, pager: PagerState?, modifier: Modifier, currentKey: String? = null, onPick: (Int) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(52.dp),
        contentPadding = PaddingValues(horizontal = if (pager != null) 16.dp else 0.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        itemsIndexed(items, key = { _, it -> it.key }) { i, it ->
            EpisodeCell(it.number, selected = if (pager != null) pager.currentPage == i else it.key == currentKey) { onPick(i) }
        }
    }
}

/** 进度条：细轨道 + 小圆点，整条都能点和拖。 */
@Composable
private fun Progress(holder: PlayerHolder, modifier: Modifier) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = holder.durationMs
    val fraction = (dragging ?: if (duration > 0) holder.positionMs.toFloat() / duration else 0f).coerceIn(0f, 1f)
    Canvas(
        modifier.pointerInput(duration) {
            if (duration <= 0) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                dragging = (down.position.x / size.width).coerceIn(0f, 1f)
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    change.consume()
                    dragging = (change.position.x / size.width).coerceIn(0f, 1f)
                }
                dragging?.let { holder.seek((it * duration).toLong()) }
                dragging = null
            }
        },
    ) {
        val y = size.height / 2
        val track = (if (dragging != null) 5.dp else 3.dp).toPx()
        drawLine(Color(0x55FFFFFF), Offset(0f, y), Offset(size.width, y), track, StrokeCap.Round)
        if (duration > 0) {
            drawLine(GD.text, Offset(0f, y), Offset(size.width * fraction, y), track, StrokeCap.Round)
            drawCircle(GD.text, (if (dragging != null) 8.dp else 5.dp).toPx(), Offset(size.width * fraction, y))
        }
    }
}

@Composable
private fun SideButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(GD.radius)).clickable(onClick = onClick).padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, contentDescription = label, tint = GD.text, modifier = Modifier.size(30.dp))
        Text(label, color = GD.text, fontSize = 11.sp)
    }
}

@Composable
fun BackButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = modifier.padding(4.dp)) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = GD.text)
    }
}

private fun episodeLine(item: PlayItem, definition: String): String = buildString {
    append("第 ${item.number} 集")
    if (item.total > 0) append(" · 全 ${item.total} 集")
    if (definition.isNotEmpty()) append(" · $definition")
}

private fun timeLine(holder: PlayerHolder): String = "${clock(holder.positionMs)} / ${clock(holder.durationMs)}"

private fun clock(ms: Long): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    return "%02d:%02d".format(seconds / 60, seconds % 60)
}
