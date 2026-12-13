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
import me.rrmm.guoduo.update.Updater

class MainActivity : ComponentActivity() {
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
