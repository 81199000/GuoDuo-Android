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
        preferHighRefreshRate()
        Updater.cleanup(this)
        // 同 iOS：打开 App 时拉一次反馈进度，有新回复「我的」页会提示
        lifecycleScope.launch { me.rrmm.guoduo.data.Feedback.refresh() }
    }

    /**
     * 平板 / 高刷手机：系统默认给普通 App 60Hz（华为、荣耀平板尤其如此），红果是主动要了 120Hz。
     * 在同分辨率的显示模式里挑刷新率最高的那个，滑动和播放界面才跟得上屏幕。
     */
    private fun preferHighRefreshRate() {
        try {
            val display = if (android.os.Build.VERSION.SDK_INT >= 30) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
            display ?: return
            val now = display.mode
            val best = display.supportedModes
                .filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }
                .maxByOrNull { it.refreshRate } ?: return
            if (best.refreshRate > now.refreshRate + 1f || window.attributes.preferredDisplayModeId != best.modeId) {
                window.attributes = window.attributes.also { it.preferredDisplayModeId = best.modeId }
                android.util.Log.i("GuoDuo", "刷新率 当前 ${now.refreshRate.toInt()}Hz → 申请 ${best.refreshRate.toInt()}Hz")
            }
        } catch (_: Throwable) { }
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
