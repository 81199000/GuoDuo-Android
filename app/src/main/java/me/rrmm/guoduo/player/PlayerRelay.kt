@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package me.rrmm.guoduo.player

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import ink.pengfei.lvguo.media.PlaybackCompatibility
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.PlayItem
import me.rrmm.guoduo.data.PlaySource

private val movieAudio = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()

/** 要不要占音频焦点：播放页占（别的 App 出声时让位），盒面片段不占（静音预览不能打断别人的音乐） */
fun ExoPlayer.holdFocus(on: Boolean) = setAudioAttributes(movieAudio, on)

/** 播放页和专辑架盒面用同一种配置的播放器，这样才能整台交接 */
/** cached = false：我的片源，一部电影几个 G，不写进短剧的缓存 */
fun newPlayer(context: Context, focus: Boolean, cached: Boolean = true): ExoPlayer {
    val renderers = DefaultRenderersFactory(context)
        .setEnableDecoderFallback(true)
        // 同果多 TV：H.265 先用硬解，机器上没有硬解才让系统软解上
        .setMediaCodecSelector { mime, secure, tunneling ->
            val all = MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling)
            if (mime != MimeTypes.VIDEO_H265) all
            else all.filter { it.hardwareAccelerated && !it.softwareOnly && !PlaybackCompatibility.isSoftware(it.name) }.ifEmpty { all }
        }
    // 走磁盘缓存：下一集预加载进去的开头，切过去直接从本地读
    return ExoPlayer.Builder(context, renderers)
        .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(if (cached) MediaCache.factory(context) else MediaCache.direct(context)))
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(5000, 20000, 500, 1000).build())
        // 听书模式要的：别的 App 出声时让位、拔耳机 / 断蓝牙就暂停
        .setAudioAttributes(movieAudio, focus)
        .setHandleAudioBecomingNoisy(true)
        .build()
}

fun mediaItem(item: PlayItem, source: PlaySource): MediaItem = MediaItem.Builder().setUri(source.url).setMediaMetadata(
    MediaMetadata.Builder().setTitle(item.title).setArtist("第 ${item.number} 集")
        .setArtworkUri(item.cover.takeIf { it.startsWith("http") }?.let(android.net.Uri::parse)).build(),
).build()

/** 一台正在放的播放器，连同它放的是哪部哪集 */
class Handoff(val player: ExoPlayer, val seriesId: String, val index: Int, val source: PlaySource) {
    /** 还能接着放（没出错、没停、没播完） */
    val alive: Boolean get() = player.playerError == null && (player.playbackState == ExoPlayer.STATE_READY || player.playbackState == ExoPlayer.STATE_BUFFERING)
}

/**
 * 专辑架盒面 ↔ 播放页交接同一台播放器（同 iOS）：点进去、退回来声音和画面都不断，不用重新取地址缓冲。
 * 放在这里的播放器暂时没有主人：对方几秒内没来接就关掉，不会在后台一直响。
 */
object PlayerRelay {
    private const val WAIT_PAGE_MS = 15_000L
    private const val WAIT_SHELF_MS = 3_000L
    private val scope = MainScope()
    private var waiting: Handoff? = null
    private var toPage = false
    private var timer: Job? = null

    fun toPage(h: Handoff) = put(h, true, WAIT_PAGE_MS)
    fun toShelf(h: Handoff) = put(h, false, WAIT_SHELF_MS)

    private fun put(h: Handoff, page: Boolean, wait: Long) {
        drop()
        waiting = h; toPage = page
        timer = scope.launch { delay(wait); drop() }
    }

    fun takeForPage(seriesId: String, index: Int): Handoff? = take(true) { it.seriesId == seriesId && it.index == index }
    fun takeForShelf(seriesId: String): Handoff? = take(false) { it.seriesId == seriesId }

    /** 对不上号的直接关掉 */
    private fun take(page: Boolean, match: (Handoff) -> Boolean): Handoff? {
        val h = waiting ?: return null
        if (toPage != page || !h.alive || !match(h)) { drop(); return null }
        waiting = null; timer?.cancel(); timer = null
        return h
    }

    fun drop() {
        timer?.cancel(); timer = null
        waiting?.player?.release(); waiting = null
    }
}
