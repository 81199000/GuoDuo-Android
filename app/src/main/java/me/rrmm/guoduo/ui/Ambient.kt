package me.rrmm.guoduo.ui

import android.view.TextureView
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import ink.pengfei.lvguo.App

/** 环境光档位（关 / 亮 / 中 / 暗），存的键和档位同果多 TV：`ambient_level`，默认「中」。 */
object AmbientPrefs {
    val LABELS = AmbientLight.LABELS.toList()
    private val state = mutableIntStateOf(AmbientLight.level())
    var level: Int
        get() = state.intValue
        set(v) {
            state.intValue = v.coerceIn(0, LABELS.lastIndex)
            App.prefs().edit().putInt(AmbientLight.KEY, state.intValue).apply()
        }
}

/** 垫在视频背后：画面没铺满、左右有黑边时，把画面边缘实时延展到两侧。[video] 是视频那块 TextureView。 */
@androidx.compose.runtime.Composable
fun AmbientBackdrop(video: TextureView?, letterboxed: Boolean, modifier: Modifier = Modifier) {
    val level = AmbientPrefs.level   // 读一下，档位变了这里会重组
    AndroidView(
        factory = { AmbientLight(it) },
        modifier = modifier,
        update = { v ->
            v.attach(video)
            v.applyLevel()
            v.setLetterboxed(letterboxed && level > 0)
        },
        onRelease = { it.stop() },
    )
}
