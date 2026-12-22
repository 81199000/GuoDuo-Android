package me.rrmm.guoduo.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage
import ink.pengfei.lvguo.core.CoreBridge
import me.rrmm.guoduo.BuildConfig
import me.rrmm.guoduo.R
import me.rrmm.guoduo.data.About
import me.rrmm.guoduo.data.AboutItem
import me.rrmm.guoduo.update.Updater

private const val REPO = "81199000/GuoDuo-Android"

private class Credit(val name: String, val repo: String, val license: String, val use: String)
private val CREDITS = listOf(
    Credit("绿果TV", "Amor5207/lvguo-tv", "GPL-3.0", "取源、播放、存储、账号接口"),
    Credit("hongguo-drama", "jackotom/hongguo-drama", "GPL-3.0", "取源核心"),
    Credit("Media3", "androidx/media", "Apache-2.0", "播放器"),
    Credit("Coil", "coil-kt/coil", "Apache-2.0", "图片加载"),
)

/** 设置 →「关于」（同 iOS HGAboutScreen）：关注我们 / 其他 App（官网内容）、版本、源码、致谢、协议 */
@Composable
fun AboutScreen() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { About.refresh() }
    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding().navigationBarsPadding()) {
        PageBar("关于")
        LazyColumn(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp)) {
            item {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Image(painterResource(R.drawable.family_guoduo), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(72.dp).clip(RoundedCornerShape(16.dp)))
                        Text("果多", color = GD.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text("版本 ${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）", color = GD.text2, fontSize = 13.sp)
                    }
                    About.sections.forEach { s ->
                        Group(s.title, footer = s.footer.ifEmpty { null }) {
                            s.items.forEachIndexed { i, item ->
                                if (i > 0) Divider()
                                if (item.kind == "douyin") DouyinRow(item) else LinkRow(item)
                            }
                        }
                    }
                    Group("版本") {
                        SettingRow(Icons.Filled.Sync, GD.settingBlue, "检查更新", onClick = { (context as? Activity)?.let { Updater.onSettingsClick(it) } }) {
                            Text(Updater.label(), color = if (Updater.phase == Updater.Phase.Idle) GD.text2 else GD.accent, fontSize = 15.sp)
                            Chevron()
                        }
                        Divider()
                        SettingRow(Icons.AutoMirrored.Filled.ListAlt, GD.settingBlue, "历史版本与更新说明", onClick = { openLink(context, "https://github.com/$REPO/releases") }) { Out() }
                        Divider()
                        SettingRow(Icons.Filled.Code, GD.settingGray, "果多开源仓库", REPO, onClick = { openLink(context, "https://github.com/$REPO") }) { Out() }
                        Divider()
                        SettingRow(Icons.Filled.Download, GD.settingGray, "这一版的源码", "跟安装包放在一起，点了用浏览器下载", onClick = {
                            openLink(context, "https://dl.oneduo.app/guoduo/android/v${BuildConfig.VERSION_NAME}/guoduo-android-${BuildConfig.VERSION_NAME}-src.tar.gz")
                        }) { Out() }
                        Divider()
                        SettingRow(Icons.Filled.Memory, GD.settingGray, "取源核心", "hongguo-drama · GPL-3.0") {
                            Text(CoreBridge.version().ifEmpty { "未启动" }, color = GD.text2, fontSize = 15.sp)
                        }
                    }
                    Group("开源致谢", footer = "感谢以上项目的原作者和他们致谢的上游贡献者。第三方声明在源码包里。") {
                        CREDITS.forEachIndexed { i, c ->
                            if (i > 0) Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(GD.surfaceHigh))
                            Row(
                                Modifier.fillMaxWidth().then(if (c.repo.isEmpty()) Modifier else Modifier.clickable { openLink(context, "https://github.com/${c.repo}") }).padding(horizontal = 16.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(c.name, color = GD.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                        Text(c.license, color = GD.text2, fontSize = 11.sp, modifier = Modifier.background(GD.surfaceHigh, CircleShape).padding(horizontal = 6.dp, vertical = 1.dp))
                                    }
                                    Text(c.use, color = GD.text2, fontSize = 13.sp)
                                }
                                if (c.repo.isNotEmpty()) Out()
                            }
                        }
                    }
                    Group("协议") {
                        Text("果多是自由软件，按 GPL-3.0 协议发布：拿到安装包的人有权拿到对应源码。本 App 只做第三方播放，内容版权归红果短剧及原作者所有。",
                            color = GD.text2, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(16.dp))
                    }
                }
            }
        }
    }
}

/** 点了会离开 App 的行，右边是斜箭头 */
@Composable
private fun Out() = Icon(Icons.Filled.ArrowOutward, contentDescription = null, tint = GD.text3, modifier = Modifier.size(16.dp))

@Composable
private fun LinkRow(item: AboutItem) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clickable { openLink(context, item.url) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val shape = Modifier.size(29.dp).clip(RoundedCornerShape(7.dp))
        // 官网那四个图标 App 里带着，没网也有图；别的从官网取
        val own = when (item.icon) {
            "yinduo.png" -> R.drawable.family_yinduo
            "douduo.png" -> R.drawable.family_douduo
            "guoduo.png" -> R.drawable.family_guoduo
            "oneduo.png" -> R.drawable.family_oneduo
            else -> 0
        }
        if (own != 0) Image(painterResource(own), contentDescription = null, contentScale = ContentScale.Crop, modifier = shape)
        else AsyncImage(model = item.iconUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = shape.background(GD.surfaceHigh))
        TitleColumn(item.title, item.subtitle, Modifier.weight(1f))
        Out()
    }
}

/** 抖音卡：点整行拉起抖音主页，没装就开网页；长按复制抖音号 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DouyinRow(item: AboutItem) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().combinedClickable(
            onLongClick = {
                if (item.douyinId.isNotEmpty()) {
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("抖音号", item.douyinId))
                    Toast.makeText(context, "抖音号已复制", Toast.LENGTH_SHORT).show()
                }
            },
            onClick = {
                val opened = item.uid.isNotEmpty() && openLink(context, "snssdk1128://user/profile/${item.uid}")
                if (!opened && item.secUid.isNotEmpty()) openLink(context, "https://www.douyin.com/user/${item.secUid}")
            },
        ).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(29.dp).background(GD.ink, RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.MusicNote, contentDescription = null, tint = GD.douyinCyan, modifier = Modifier.size(20.dp).offset((-1).dp, (-1).dp))
            Icon(Icons.Filled.MusicNote, contentDescription = null, tint = GD.douyinRed, modifier = Modifier.size(20.dp).offset(1.dp, 1.dp))
            Icon(Icons.Filled.MusicNote, contentDescription = null, tint = GD.onMedia, modifier = Modifier.size(20.dp))
        }
        TitleColumn(item.title, item.subtitle, Modifier.weight(1f))
        if (item.button.isNotEmpty()) Text(item.button, color = GD.onMedia, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.background(GD.douyinRed, CircleShape).padding(horizontal = 11.dp, vertical = 5.dp))
    }
}

@Composable
private fun TitleColumn(title: String, subtitle: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, color = GD.text, fontSize = 16.sp)
        if (subtitle.isNotEmpty()) Text(subtitle, color = GD.text2, fontSize = 12.sp, lineHeight = 16.sp)
    }
}
