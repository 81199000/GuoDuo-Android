@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package me.rrmm.guoduo.ui

import android.content.pm.ActivityInfo
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import me.rrmm.guoduo.BuildConfig
import me.rrmm.guoduo.data.Jellyfin
import me.rrmm.guoduo.data.LiveChannel
import me.rrmm.guoduo.data.LiveStore
import me.rrmm.guoduo.data.NasItem
import me.rrmm.guoduo.data.NasPlay
import me.rrmm.guoduo.data.sourceError
import me.rrmm.guoduo.player.holdFocus

sealed interface SourceTarget {
    data class Live(val channel: LiveChannel) : SourceTarget
    data class Movie(val item: NasItem) : SourceTarget
}

/**
 * 直播台和 NAS 影片的播放页（对应 iOS 的系统全屏播放器）：进度、字幕、音轨、倍速用播放器自带的菜单，另加画中画和横屏。
 * 不走短剧播放页（那边是选集、弹幕、预加载下一集的一整套）。
 */
@Composable
fun SourcePlayerScreen(target: SourceTarget) {
    val nav = LocalNav.current
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember { context.findActivity() }
    val movie = (target as? SourceTarget.Movie)?.item
    var play by remember { mutableStateOf<NasPlay?>(null) }
    var convert by remember { mutableStateOf(false) }
    // 直播地址常常不带 .m3u8（跳转链接），播放器按后缀猜会猜成普通视频：先按 HLS 放，解析不了再让它自己认
    var plain by remember { mutableStateOf((target as? SourceTarget.Live)?.channel?.url?.let { u -> PLAIN.any { android.net.Uri.parse(u).path.orEmpty().endsWith(it, true) } } ?: true) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var controls by remember { mutableStateOf(true) }
    // 换成转码重放、重试时从这里接着
    var resumeAt by remember { mutableLongStateOf(movie?.let { if (it.positionMs > 30_000 && (it.durationMs == 0L || it.positionMs < it.durationMs * 95 / 100)) it.positionMs else 0L } ?: 0L) }

    val player = remember {
        val agent = (target as? SourceTarget.Live)?.channel?.userAgent ?: "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36"
        ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
            .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(DefaultHttpDataSource.Factory().setUserAgent(agent).setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(15_000).setReadTimeoutMs(20_000)))
            .setHandleAudioBecomingNoisy(true).setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(10_000)
            .build().apply { holdFocus(true); playWhenReady = true }
    }
    fun fail(reason: String) { error = reason; (target as? SourceTarget.Live)?.let { LiveStore.dead += it.channel.url } }

    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) {
                Log.w("GuoDuo", "片源播放失败 ${e.errorCodeName}", e)
                if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) { player.seekToDefaultPosition(); player.prepare(); return }
                // 原文件放不了，或只换了封装但手机解不了画面编码：让 NAS 重转成 H.264 再试一次
                if (movie != null && !convert && (play?.direct == true || e.errorCode in 4000..4999)) { resumeAt = maxOf(resumeAt, player.currentPosition); convert = true; return }
                if (!plain && e.errorCode in 3000..3999) { plain = true; return }
                fail("放不出来：" + when (e.errorCode) {
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> "连不上对方服务器"
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "连接超时"
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "对方服务器拒绝了，这个台可能停了或有地区限制"
                    in 3000..3999 -> "不支持这个格式"
                    in 4000..4999 -> "手机解不了这个编码"
                    in 6000..6999 -> "这个台加密了"
                    else -> e.errorCodeName
                })
            }
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_READY) (target as? SourceTarget.Live)?.let { LiveStore.dead -= it.channel.url }; if (state == Player.STATE_ENDED && movie != null && !Pip.active) nav.back() }
            override fun onIsPlayingChanged(on: Boolean) { view.keepScreenOn = on; activity?.let { Pip.update(it, aspect(player.videoSize), on) } }
        }
        player.addListener(l)
        val pip = Pip.listen(context) { if (player.isPlaying) player.pause() else player.play() }
        onDispose {
            context.unregisterReceiver(pip)
            view.keepScreenOn = false
            play?.let { Jellyfin.report(Jellyfin.Report.Stop, it, player.currentPosition, true); if (player.currentPosition > 0) nasProgress(it.itemId, player.currentPosition) }
            player.removeListener(l); player.release()
        }
    }
    LaunchedEffect(convert, plain, retry) {
        error = null
        try {
            val url = when (target) {
                is SourceTarget.Live -> target.channel.url
                is SourceTarget.Movie -> {
                    play?.let { Jellyfin.report(Jellyfin.Report.Stop, it, resumeAt, true) }
                    val p = Jellyfin.play(target.item, convert); play = p
                    Jellyfin.report(Jellyfin.Report.Start, p, resumeAt, false); p.url
                }
            }
            val item = MediaItem.Builder().setUri(url).apply { if (!plain) setMimeType(MimeTypes.APPLICATION_M3U8) }.build()
            if (resumeAt > 0) player.setMediaItem(item, resumeAt) else player.setMediaItem(item)
            player.prepare()
        } catch (e: CancellationException) { throw e } catch (e: Exception) { fail(sourceError(e)); return@LaunchedEffect }
        var n = 0
        while (true) {
            delay(1000); n++
            if (n == 25 && player.playbackState == Player.STATE_BUFFERING && player.videoSize == VideoSize.UNKNOWN && player.currentPosition <= resumeAt) { player.stop(); fail("连接超时，这个地址现在没有响应") }
            if (BuildConfig.DEBUG && n % 3 == 0) Log.i("GDSOURCE", "t=${player.currentPosition} state=${player.playbackState} playing=${player.isPlaying} size=${player.videoSize.width}x${player.videoSize.height} direct=${play?.direct} audio=${player.audioFormat?.sampleMimeType} subs=${player.currentTracks.groups.count { it.type == androidx.media3.common.C.TRACK_TYPE_TEXT }}")
            if (n % 10 == 0 && player.playbackState == Player.STATE_READY) play?.let { Jellyfin.report(Jellyfin.Report.Progress, it, player.currentPosition, !player.isPlaying) }
        }
    }
    @Suppress("DEPRECATION") val life = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(life) {
        // 切到后台、关掉小窗就停；小窗里照常放
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) player.pause() }
        life.addObserver(o); onDispose { life.removeObserver(o) }
    }
    DisposableEffect(Unit) {
        val bars = activity?.let { WindowCompat.getInsetsController(it.window, it.window.decorView) }
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()); activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView({ c ->
            PlayerView(c).apply {
                this.player = player
                setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS); setShowSubtitleButton(true)
                setShowNextButton(false); setShowPreviousButton(false)
                setFullscreenButtonClickListener { full -> activity?.requestedOrientation = if (full) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
                setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { controls = it == android.view.View.VISIBLE })
            }
        }, Modifier.fillMaxSize(), update = { it.useController = !Pip.active && error == null }, onRelease = { it.player = null })
        if (!Pip.active && (controls || error != null)) Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = GD.onMedia) }
            Text(when (target) { is SourceTarget.Live -> target.channel.name; is SourceTarget.Movie -> target.item.title }, color = GD.onMedia, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (error == null && activity != null && Pip.supported(context)) IconButton({ Pip.enter(activity, aspect(player.videoSize), player.isPlaying) }) { Icon(Icons.Filled.PictureInPictureAlt, contentDescription = "小窗", tint = GD.onMedia) }
        }
        error?.let { ErrorBox(it) { retry++ } }
    }
}

/** 一看后缀就知道不是 HLS 的 */
private val PLAIN = listOf(".ts", ".mp4", ".mkv", ".flv", ".mp3", ".aac", ".webm")

private fun aspect(s: VideoSize): Float = if (s.width > 0 && s.height > 0) s.width * s.pixelWidthHeightRatio / s.height else 16f / 9
