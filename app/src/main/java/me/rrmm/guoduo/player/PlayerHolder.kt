package me.rrmm.guoduo.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import ink.pengfei.lvguo.App
import ink.pengfei.lvguo.media.PlaybackCompatibility
import ink.pengfei.lvguo.net.RedFruitUserAgent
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
class PlayerHolder(context: Context, private val scope: CoroutineScope) {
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
    var rate by mutableFloatStateOf(1f); private set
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
    private var wantPlay by mutableStateOf(true)
    private var released = false

    val player: ExoPlayer = run {
        val renderers = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
            // 同果多 TV：H.265 先用硬解，机器上没有硬解才让系统软解上
            .setMediaCodecSelector { mime, secure, tunneling ->
                val all = MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling)
                if (mime != MimeTypes.VIDEO_H265) all
                else all.filter { it.hardwareAccelerated && !it.softwareOnly && !PlaybackCompatibility.isSoftware(it.name) }.ifEmpty { all }
            }
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(RedFruitUserAgent.video())
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8000)
            .setReadTimeoutMs(12000)
        ExoPlayer.Builder(context, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(DefaultDataSource.Factory(context, http)))
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(5000, 20000, 500, 1000).build())
            .build()
    }

    init {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L
                if (state == Player.STATE_ENDED) { saveProgress(); onEnded?.invoke() }
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onRenderedFirstFrame() { firstFrame = true }
            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) aspect = size.width * size.pixelWidthHeightRatio / size.height
            }
            override fun onPlayerError(e: PlaybackException) {
                buffering = false
                error = "播放失败：${e.errorCodeName}"
            }
        })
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

    fun play(item: PlayItem, startMs: Long = 0L) {
        if (released) return
        saveProgress()
        loadJob?.cancel()
        player.stop()
        player.clearMediaItems()
        boost = false; boostLocked = false
        player.setPlaybackSpeed(rate)
        current = item; vid = null; wantPlay = true
        firstFrame = false; buffering = true; error = null
        positionMs = startMs; durationMs = 0L; definition = ""
        loadJob = scope.launch {
            try {
                val source = Api.source(item)
                vid = source.vid; definition = source.definition; definitions = source.available
                player.setMediaItem(MediaItem.fromUri(source.url))
                player.prepare()
                if (startMs > 0) player.seekTo(startMs)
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

    /** 切到后台：停；回来：接着之前的状态 */
    fun background(hidden: Boolean) {
        if (released) return
        if (hidden) { saveProgress(); player.playWhenReady = false } else player.playWhenReady = wantPlay
    }

    private fun saveProgress() {
        val item = current ?: return
        if (!item.track || vid == null || !firstFrame) return
        val position = player.currentPosition
        val duration = player.duration.takeIf { it != C.TIME_UNSET } ?: return
        if (position <= 0) return
        App.io().execute { Store.progress(item.seriesId, item.index, position.toInt(), duration.toInt()) }
    }

    fun release() {
        if (released) return
        saveProgress()
        released = true
        loadJob?.cancel()
        player.release()
    }
}
