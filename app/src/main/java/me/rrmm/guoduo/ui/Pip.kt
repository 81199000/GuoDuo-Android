package me.rrmm.guoduo.ui

import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.util.Rational
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat

/**
 * 画中画：只从「更多 / 触控板」里的按钮进（同 iOS：退出 App 不会自动进画中画）。
 * 小窗里只留画面，带一个 播放 / 暂停 键；点小窗回到全屏接着看。
 */
object Pip {
    /** 现在是不是小窗。MainActivity 收到系统回调时改 */
    var active by mutableStateOf(false)

    private const val ACTION_TOGGLE = "me.rrmm.guoduo.PIP_TOGGLE"

    fun supported(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private fun params(context: Context, aspect: Float, playing: Boolean): PictureInPictureParams {
        // 系统只收 1:2.39 到 2.39:1 之间的比例
        val ratio = Rational((aspect.coerceIn(0.42f, 2.38f) * 1000).toInt(), 1000)
        val intent = PendingIntent.getBroadcast(
            context, 0, Intent(ACTION_TOGGLE).setPackage(context.packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = if (playing) "暂停" else "播放"
        val icon = Icon.createWithResource(context, if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
        return PictureInPictureParams.Builder().setAspectRatio(ratio).setActions(listOf(RemoteAction(icon, title, title, intent))).build()
    }

    fun enter(activity: Activity, aspect: Float, playing: Boolean): Boolean =
        try { activity.enterPictureInPictureMode(params(activity, aspect, playing)) } catch (_: Throwable) { false }

    /** 小窗里换集、暂停后，更新比例和按钮 */
    fun update(activity: Activity, aspect: Float, playing: Boolean) {
        if (!active) return
        try { activity.setPictureInPictureParams(params(activity, aspect, playing)) } catch (_: Throwable) { }
    }

    /** 接小窗上那个 播放 / 暂停 键；返回的东西在离开播放页时拿去注销 */
    fun listen(context: Context, onToggle: () -> Unit): BroadcastReceiver {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) { if (intent?.action == ACTION_TOGGLE) onToggle() }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(ACTION_TOGGLE), ContextCompat.RECEIVER_NOT_EXPORTED)
        return receiver
    }
}

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}
