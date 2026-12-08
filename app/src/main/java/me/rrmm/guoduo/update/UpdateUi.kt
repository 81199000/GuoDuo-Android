package me.rrmm.guoduo.update

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.rrmm.guoduo.BuildConfig
import me.rrmm.guoduo.ui.GD
import me.rrmm.guoduo.ui.LocalPosture
import me.rrmm.guoduo.ui.Pip

/**
 * 更新弹窗（发现新版本 / 下载进度）。挂在 AppRoot 最上层。
 * quiet = 正在看视频：自动发现的新版本先不弹，离开播放页再弹；用户自己点「检查更新」的照常显示。
 * 半折叠时两半不在一个平面，弹窗落在右半屏（书本姿态）或下半屏（桌面姿态），不跨折痕。
 */
@Composable
fun UpdateHost(activity: Activity, quiet: Boolean) {
    val prompt = Updater.prompt
    val info = Updater.info
    if (prompt == Updater.Prompt.None || info == null || Pip.active) return
    if (quiet && !Updater.promptManual) return

    val split = LocalPosture.current.split?.takeIf { it.separating }
    BackHandler { Updater.later() }
    Box(
        Modifier.fillMaxSize().background(GD.scrim).pointerInput(Unit) { detectTapGestures { } },
    ) {
        Box(
            Modifier.fillMaxSize()
                .padding(start = if (split?.vertical == true) split.end else 0.dp, top = if (split?.vertical == false) split.end else 0.dp)
                .systemBarsPadding().padding(horizontal = 28.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.widthIn(max = 360.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(GD.surfaceHigh).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (prompt == Updater.Prompt.Progress) {
                    Text("正在下载 ${info.versionName}", color = GD.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    LinearProgressIndicator(
                        progress = { if (Updater.total > 0) Updater.done.toFloat() / Updater.total else 0f },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                        color = GD.accent, trackColor = GD.tileOff, drawStopIndicator = { },
                    )
                    Text("${Updater.percent}% · ${mb(Updater.done)} / ${mb(Updater.total)} MB", color = GD.text2, fontSize = 13.sp)
                    Buttons("取消", { Updater.cancelDownload() }, "后台下载", { Updater.toBackground(activity) })
                } else {
                    val downloaded = Updater.phase == Updater.Phase.Ready
                    Text(if (downloaded) "新版本已下载" else "发现新版本 ${info.versionName}", color = GD.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text("当前 ${BuildConfig.VERSION_NAME} → 新版 ${info.versionName} · ${mb(info.size)} MB", color = GD.text2, fontSize = 13.sp)
                    if (info.notes.isNotBlank()) Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                        Text(info.notes, color = GD.text, fontSize = 14.sp, lineHeight = 21.sp)
                    }
                    Buttons("以后再说", { Updater.later() }, if (downloaded) "安装" else "立即更新", { Updater.go(activity) })
                }
            }
        }
    }
}

@Composable
private fun Buttons(secondary: String, onSecondary: () -> Unit, primary: String, onPrimary: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Pill(secondary, GD.tileOff, GD.text, Modifier.weight(1f), onSecondary)
        Pill(primary, GD.accent, GD.onMedia, Modifier.weight(1f), onPrimary)
    }
}

@Composable
private fun Pill(text: String, bg: Color, fg: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).background(bg).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = fg, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
}

private fun mb(bytes: Long): String = "%.1f".format(bytes / 1048576.0)
