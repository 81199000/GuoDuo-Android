package me.rrmm.guoduo.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import ink.pengfei.lvguo.App
import ink.pengfei.lvguo.net.Repo
import ink.pengfei.lvguo.store.Store
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.data.PlayItem
import me.rrmm.guoduo.data.readable

/**
 * 一个播放页只有这一个播放器：翻到哪一屏就给哪一屏换源。
 * 播放地址是取源核心在本机起的解密服务（127.0.0.1），所以这里按普通 MP4 播。
 */
/** 设置里的「默认倍速」：每次进播放页从这个倍速起播 */
const val DEFAULT_RATE_KEY = "default_rate"

class PlayerHolder(context: Context, private val scope: CoroutineScope, relay: Handoff? = null) {
    private companion object {
        /** 拖进度条到离结尾这么近，就算这集看完 */
        const val END_SNAP_MS = 1000L
        val AUTO_RETRY_CODES = setOf(
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        )
    }

    var current by mutableStateOf<PlayItem?>(null); private set
    var playing by mutableStateOf(false); private set
    var buffering by mutableStateOf(true); private set
    var firstFrame by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var aspect by mutableFloatStateOf(9f / 16f); private set
    var positionMs by mutableLongStateOf(0L); private set
    var durationMs by mutableLongStateOf(0L); private set
    var definition by mutableStateOf(""); private set
    /** 手选的倍速 */
    var rate by mutableFloatStateOf(App.prefs().getFloat(DEFAULT_RATE_KEY, 1f)); private set
    /** 长按 2 倍速；锁定后松手也保持 */
    var boost by mutableStateOf(false); private set
    var boostLocked by mutableStateOf(false); private set
    /** 这一集本机能播的清晰度 */
    var definitions by mutableStateOf<List<String>>(emptyList()); private set
    /** 取到播放地址后的分集 id（评论按它查） */
    var vid by mutableStateOf<String?>(null); private set
    /** 是用户自己按的暂停（不是缓冲、切后台） */
    val userPaused: Boolean get() = !wantPlay
    /** 这一集自然播完 */
    var onEnded: (() -> Unit)? = null

    private var loadJob: Job? = null
    private var playStartedAt = 0L
    /** 这一集已经自动重试过一次了（再出错就交给用户点「重试」） */
    private var autoRetried: PlayItem? = null
    private var warm = false
    private var preloadJob: Job? = null
    private var preloadKey: String? = null
    private var preloadWriter: androidx.media3.datasource.cache.CacheWriter? = null
    private val appContext = context.applicationContext
    private var wantPlay by mutableStateOf(true)
    private var released = false

    /** 从专辑架盒面接过来的那台，等第一次 play() 对上号就直接接着放 */
    private var relayed: Handoff? = relay
    private var source: me.rrmm.guoduo.data.PlaySource? = null

    val player: ExoPlayer = relay?.player?.also {
        it.repeatMode = Player.REPEAT_MODE_OFF
        it.volume = 1f
        it.holdFocus(true)
    } ?: newPlayer(context, focus = true)

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            buffering = state == Player.STATE_BUFFERING
            if (state == Player.STATE_READY) durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L
            if (state == Player.STATE_ENDED) ended()
        }
        override fun onRenderedFirstFrame() {
            if (!firstFrame && playStartedAt > 0) android.util.Log.i("GuoDuo", "首帧 第${current?.number}集 ${android.os.SystemClock.elapsedRealtime() - playStartedAt}ms 预加载=${if (warm) "命中" else "无"}")
            firstFrame = true
        }
        // 听书时在后台换集：没有画布，首帧事件不会来；一开始放（READY + 在放）就当已出首帧，回前台画布一挂上画面就是活的
        override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying; if (isPlaying && Listen.active) firstFrame = true }
        override fun onVideoSizeChanged(size: VideoSize) {
            if (size.width > 0 && size.height > 0) aspect = size.width * size.pixelWidthHeightRatio / size.height
        }
        override fun onPlayerError(e: PlaybackException) {
            // 取片服务偶尔回 502（上游地址过期 / 抖一下）：先自己换个新地址重试一次，不让用户一遍遍点「重试」
            val item = current
            if (item != null && autoRetried !== item && e.errorCode in AUTO_RETRY_CODES) {
                autoRetried = item
                android.util.Log.i("GuoDuo", "播放出错 ${e.errorCodeName}，自动换地址重试 第${item.number}集")
                retry()
                return
            }
            buffering = false
            error = "播放失败：${e.errorCodeName}"
        }
    }

    init {
        player.addListener(listener)
        scope.launch {
            var tick = 0
            while (true) {
                delay(500)
                if (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING) {
                    positionMs = player.currentPosition
                    if (++tick % 10 == 0 && player.isPlaying) saveProgress()
                }
            }
        }
    }

    private var videoView: android.view.TextureView? = null
    fun attachVideo(v: android.view.TextureView) { videoView = v; player.setVideoTextureView(v) }
    fun detachVideo(v: android.view.TextureView) { if (videoView !== v) return; videoView = null; player.clearVideoTextureView(v) }
    /** 听书的媒体会话撤掉后视频面会被清掉，重新挂回当前这块画布 */
    fun reattachVideo() { videoView?.let { player.clearVideoTextureView(it); player.setVideoTextureView(it) } }

    fun play(item: PlayItem, startMs: Long = 0L) {
        if (released) return
        relayed?.let { h ->
            relayed = null
            if (h.alive && h.seriesId == item.seriesId && h.index == item.index) { adopt(item, h.source); return }
        }
        saveProgress()
        if (preloadKey != item.key) cancelPreload()
        loadJob?.cancel()
        player.stop()
        player.clearMediaItems()
        boost = false; boostLocked = false
        player.setPlaybackSpeed(rate)
        current = item; vid = null; source = null; wantPlay = true; endedFor = null
        playStartedAt = android.os.SystemClock.elapsedRealtime()
        firstFrame = false; buffering = true; error = null
        positionMs = startMs; durationMs = 0L; definition = ""
        loadJob = scope.launch {
            try {
                val source = Api.source(item)
                this@PlayerHolder.source = source
                MediaCache.markPlaying(source.url)
                App.io().execute { try { MediaCache.enforce(appContext) } catch (_: Throwable) { } }
                warm = MediaCache.preloadable(source.url) && MediaCache.cachedBytes(appContext, source.url) > 0
                vid = source.vid; definition = source.definition; definitions = source.available
                player.setMediaItem(mediaItem(item, source))
                player.prepare()
                if (startMs > 0) player.seekTo(startMs)
                android.util.Log.i("GuoDuo", "播放页起播 第${item.number}集 从${startMs}ms")
                player.playWhenReady = wantPlay
                if (item.track) Api.markHistory(item, source.vid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                buffering = false
                error = e.readable()
            }
        }
    }

    /** 盒面正放着的这一集原样接过来：不停、不换源，只把界面状态对上 */
    private fun adopt(item: PlayItem, from: me.rrmm.guoduo.data.PlaySource) {
        current = item; wantPlay = true; endedFor = null; error = null
        source = from; vid = from.vid; definition = from.definition; definitions = from.available
        playStartedAt = android.os.SystemClock.elapsedRealtime()
        buffering = player.playbackState == Player.STATE_BUFFERING
        playing = player.isPlaying
        positionMs = player.currentPosition
        durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        listener.onVideoSizeChanged(player.videoSize)
        player.setPlaybackSpeed(rate)
        player.playWhenReady = true
        MediaCache.markPlaying(from.url)
        App.io().execute { try { MediaCache.enforce(appContext) } catch (_: Throwable) { } }
        android.util.Log.i("GuoDuo", "接过盒面播放器 第${item.number}集 ${positionMs}ms")
        if (item.track) scope.launch { try { Api.markHistory(item, from.vid) } catch (e: CancellationException) { throw e } catch (_: Throwable) { } }
    }

    /** 出错后重试：丢掉缓存的播放地址重新取 */
    fun retry() {
        val item = current ?: return
        vid?.let { Repo.invalidatePlay(it) }
        play(item, positionMs)
    }

    fun toggle() {
        if (error != null) return
        wantPlay = !player.playWhenReady
        player.playWhenReady = wantPlay
    }

    fun seek(ms: Long) {
        if (durationMs <= 0) return
        val to = ms.coerceIn(0L, durationMs)
        positionMs = to
        player.seekTo(to)
        // 拖到最后一秒：当成这集看完了，直接换下一集（暂停着拖过去也一样，播放器自己不会报「播完」）
        if (durationMs - to <= END_SNAP_MS) ended()
    }

    /**
     * 下一集预加载（同 iOS / 电视版）：先取好播放地址，再把开头 [MediaCache.PRELOAD_BYTES] 拉进磁盘缓存。
     * 同一集只预加载一次；换集时没用上的预加载会被取消。
     */
    fun preload(next: PlayItem) {
        if (released || preloadKey == next.key || current?.key == next.key) return
        cancelPreload()
        preloadKey = next.key
        preloadJob = scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val started = android.os.SystemClock.elapsedRealtime()
            try {
                val source = Api.source(next)
                if (!MediaCache.preloadable(source.url)) return@launch
                MediaCache.markNext(source.url)
                if (MediaCache.cachedBytes(appContext, source.url) >= MediaCache.PRELOAD_BYTES) return@launch
                val writer = MediaCache.writer(appContext, source.url)
                preloadWriter = writer
                writer.cache()
                android.util.Log.i("GuoDuo", "预加载 第${next.number}集 ${source.definition} ${MediaCache.cachedBytes(appContext, source.url) / 1024}KB ${android.os.SystemClock.elapsedRealtime() - started}ms")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                android.util.Log.i("GuoDuo", "预加载 第${next.number}集 没成：${e.readable()}")
            } finally {
                preloadWriter = null
            }
        }
    }

    /** 一集只报一次「播完」：拖到末尾已经报过，播放器随后自己播到头不再报，免得一下翻两集 */
    private var endedFor: PlayItem? = null
    private fun ended() {
        val item = current ?: return
        if (endedFor === item) return
        endedFor = item
        saveProgress(); onEnded?.invoke()
    }

    private fun cancelPreload() {
        preloadWriter?.cancel()
        preloadJob?.cancel()
        preloadJob = null; preloadWriter = null; preloadKey = null
    }

    /** 换倍速（「更多」里选的） */
    fun rate(value: Float) { rate = value; applySpeed() }

    /** 长按 2 倍速：按下开，松手关；锁定了松手不关 */
    fun boost(on: Boolean) {
        if (!on && boostLocked) return
        boost = on; applySpeed()
    }
    fun lockBoost() { boostLocked = true; boost = true; applySpeed() }
    fun unlockBoost() { boostLocked = false }

    private fun applySpeed() { player.setPlaybackSpeed(if (boost) 2f else rate) }

    /** 换清晰度：从当前位置重新取这一集 */
    fun reload() { current?.let { play(it, positionMs) } }

    /** 退后台时整个停掉了（不是听书 / 画中画）：回前台要重新 prepare */
    private var stoppedInBackground = false

    /**
     * 切到后台：退出即关（同 iOS）——没开听书、也不在画中画就立刻停播并 stop()：
     * 播放器回到 IDLE 会交还音频焦点、解码器也放掉，系统不会留「正在播放」；回来：接着之前的状态
     */
    fun background(hidden: Boolean) {
        if (released) return
        if (hidden) {
            saveProgress()
            // 听书模式开着、而且本来在放：声音接着放；否则立刻停
            if (!(Listen.on && wantPlay)) {
                player.playWhenReady = false
                if (!Listen.on) { player.stop(); stoppedInBackground = true }
            }
        } else {
            if (stoppedInBackground) { stoppedInBackground = false; player.prepare() }
            // 回前台：后台时在通知栏点过暂停 / 播放的话，以通知栏的结果为准
            wantPlay = if (Listen.on) player.playWhenReady else wantPlay
            player.playWhenReady = wantPlay
        }
    }

    private fun saveProgress() {
        val item = current ?: return
        if (!item.track || vid == null || !firstFrame) return
        val position = player.currentPosition
        val duration = player.duration.takeIf { it != C.TIME_UNSET } ?: return
        if (position <= 0) return
        App.io().execute { Store.progress(item.seriesId, item.index, position.toInt(), duration.toInt()) }
    }

    /** toShelf = 正退回专辑架：播放器不关，交给盒面接着放 */
    fun release(toShelf: Boolean = false) {
        if (released) return
        saveProgress()
        // 退出播放页时放到哪：专辑架盒面从这里接着放（不回退到旧断点）
        current?.let { if (firstFrame) LastPlayed.set(it.seriesId, it.index, player.currentPosition) }
        released = true
        loadJob?.cancel()
        cancelPreload()
        val item = current; val from = source
        val h = if (toShelf && item != null && from != null && firstFrame) Handoff(player, item.seriesId, item.index, from) else null
        if (h == null || !h.alive) { player.release(); return }
        player.removeListener(listener)
        videoView = null
        player.volume = if (App.prefs().getBoolean("shelf.sound", true)) 1f else 0f
        player.setPlaybackSpeed(1f)
        player.repeatMode = Player.REPEAT_MODE_ONE
        player.holdFocus(false)
        PlayerRelay.toShelf(h)
    }
}

/** 最近一次关掉播放页时停在哪（专辑架盒面接着放用） */
object LastPlayed {
    var seriesId: String? = null; private set
    var index = 0; private set
    var positionMs = 0L; private set
    private var at = 0L
    fun set(seriesId: String, index: Int, positionMs: Long) {
        this.seriesId = seriesId; this.index = index; this.positionMs = positionMs
        at = android.os.SystemClock.elapsedRealtime()
    }
    /** 这部剧刚从播放页退出来（多少毫秒内） */
    fun fresh(seriesId: String, withinMs: Long): Boolean =
        this.seriesId == seriesId && android.os.SystemClock.elapsedRealtime() - at < withinMs
}
