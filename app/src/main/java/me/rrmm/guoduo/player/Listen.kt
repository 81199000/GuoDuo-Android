package me.rrmm.guoduo.player

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import ink.pengfei.lvguo.App

/**
 * 听书模式（同 iOS 设置里的「听书模式」）：退出 App 后继续放声音，锁屏和通知栏有播放控制。
 * 开关存在 `bg_play`，默认关；没开时切后台照旧暂停。
 *
 * 做法：退到后台时把播放页的播放器交给 [ListenService]（Media3 的媒体会话服务），再连一个 MediaController 把服务拉起来，
 * 服务在播放时自己变成前台服务、挂通知；回前台或离开播放页就撤掉。
 */
object Listen {
    const val KEY = "bg_play"

    val on: Boolean get() = App.prefs().getBoolean(KEY, false)

    /** 「锁屏播放卡片」开关（同 iOS，默认开）：关掉后锁屏和通知栏不出播放控制，耳机按键也不管播放 */
    const val CARD_KEY = "now_playing_card"
    val card: Boolean get() = App.prefs().getBoolean(CARD_KEY, true)

    /** 服务从这里拿播放器；只有退到后台的那段时间才有 */
    @Volatile internal var player: Player? = null
    private var controller: ListenableFuture<MediaController>? = null
    private var appContext: Context? = null

    /** 现在是不是在后台听（服务挂着） */
    val active: Boolean get() = controller != null

    /** 后台自己换过集、页码还没跟上：回前台时 UI 据此追页而不是重播 */
    @Volatile var autoAdvanced = false

    fun attach(context: Context, p: Player) {
        if (controller != null) return
        val app = context.applicationContext
        appContext = app
        player = p
        val token = SessionToken(app, ComponentName(app, ListenService::class.java))
        controller = MediaController.Builder(app, token).buildAsync().also { it.addListener({}, MoreExecutors.directExecutor()) }
    }

    /** 撤掉：断开控制器，再把服务停掉（服务自己不会因为控制器断开而退出） */
    fun detach() {
        val c = controller ?: return
        controller = null
        MediaController.releaseFuture(c)
        player = null
        appContext?.let { it.stopService(android.content.Intent(it, ListenService::class.java)) }
    }
}
