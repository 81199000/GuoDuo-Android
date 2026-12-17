package me.rrmm.guoduo

import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import me.rrmm.guoduo.ui.AppRoot
import me.rrmm.guoduo.ui.GuoDuoTheme
import me.rrmm.guoduo.ui.Pip
import ink.pengfei.lvguo.core.CoreUpdateManager
import me.rrmm.guoduo.update.Updater

class MainActivity : ComponentActivity() {
    private companion object { var lastCoreCheck = 0L }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent { GuoDuoTheme { AppRoot(this) } }
        Updater.cleanup(this)
        // 同 iOS：打开 App 时拉一次反馈进度，有新回复「我的」页会提示
        lifecycleScope.launch { me.rrmm.guoduo.data.Feedback.refresh() }
    }

    override fun onResume() {
        super.onResume()
        Updater.onResume(this)
        // 播放核心热更新：回前台时（最多每小时一次）查自家下载站的核心清单，有新核心就后台下好，下次启动生效
        val now = System.currentTimeMillis()
        if (now - lastCoreCheck > 3_600_000L) {
            lastCoreCheck = now
            CoreUpdateManager.onHomeResume(this)
        }
    }

    override fun onPause() {
        Updater.onPause(this)
        super.onPause()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        Pip.active = isInPictureInPictureMode
    }
}
