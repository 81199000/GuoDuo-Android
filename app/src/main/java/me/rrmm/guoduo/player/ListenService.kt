package me.rrmm.guoduo.player

import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/** 听书模式的前台服务：把播放页的播放器挂成媒体会话。没有播放器（播放页已关）就不建会话。 */
class ListenService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        Listen.player?.let { session = MediaSession.Builder(this, it).build() }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        session?.release()
        session = null
        super.onDestroy()
    }
}
