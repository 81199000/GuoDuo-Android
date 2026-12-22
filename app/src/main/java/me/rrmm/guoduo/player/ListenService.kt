@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package me.rrmm.guoduo.player

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import me.rrmm.guoduo.MainActivity

/** 听书模式的前台服务：把播放页的播放器挂成媒体会话。没有播放器（播放页已关）就不建会话。 */
class ListenService : MediaSessionService() {
    private var session: MediaSession? = null
    private val card = Listen.card

    override fun onCreate() {
        super.onCreate()
        Listen.player?.let { p ->
            val b = MediaSession.Builder(this, p)
            // 关了卡片：耳机按键收下但不处理
            if (!card) b.setCallback(object : MediaSession.Callback {
                override fun onMediaButtonEvent(session: MediaSession, controllerInfo: MediaSession.ControllerInfo, intent: Intent) = true
            })
            session = b.build()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** 系统要求后台播放必须挂一条通知：关了卡片就挂一条普通的，不带封面和按键，锁屏上不显示 */
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        if (card) { super.onUpdateNotification(session, startInForegroundRequired); return }
        if (!startInForegroundRequired) { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE); return }
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "后台播放", NotificationManager.IMPORTANCE_MIN))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(androidx.media3.session.R.drawable.media3_notification_small_icon)
            .setContentTitle("果多正在后台播放").setContentIntent(open).setOngoing(true).setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET).build()
        ServiceCompat.startForeground(this, NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
    }

    override fun onDestroy() {
        session?.release()
        session = null
        super.onDestroy()
    }

    private companion object { const val CHANNEL = "listen_plain"; const val NOTE_ID = 1102 }
}
