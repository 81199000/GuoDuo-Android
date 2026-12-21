package me.rrmm.guoduo.ui

import me.rrmm.guoduo.player.Listen
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.ViewSidebar
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Dashboard
import me.rrmm.guoduo.update.Updater
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Sync
import android.net.Uri
import android.content.Intent
import android.app.Activity
import androidx.compose.material.icons.filled.Tv
import me.rrmm.guoduo.data.TvStore
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import me.rrmm.guoduo.player.DEFAULT_RATE_KEY
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material.icons.automirrored.filled.Logout
import ink.pengfei.lvguo.net.Session
import ink.pengfei.lvguo.net.Account
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ink.pengfei.lvguo.App
import ink.pengfei.lvguo.core.CoreBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.rrmm.guoduo.BuildConfig
import me.rrmm.guoduo.data.Api

private val qualities = listOf("auto" to "自动", "1080p" to "1080P", "720p" to "720P", "480p" to "480P", "360p" to "360P")

/**
 * 设置，排法同 iOS HGMineSettings（苹果设置同款分组）：小方块图标 + 标题 + 右边的值 / 开关。
 * 只放安卓版真有的功能；外观这组等对应功能做了再加。
 */
@Composable
fun SettingsScreen() {
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { App.prefs() }
    var quality by remember { mutableStateOf(prefs.getString("quality", "720p") ?: "720p") }
    var fill by remember { mutableStateOf(prefs.getBoolean("fill_width", true)) }
    var defaultRate by remember { mutableStateOf(prefs.getFloat(DEFAULT_RATE_KEY, 1f)) }
    var autoImmersive by remember { mutableStateOf(prefs.getBoolean("immersive_auto", true)) }
    var listen by remember { mutableStateOf(Listen.on) }
    val notifyPermission = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    var cache by remember { mutableStateOf<Long?>(null) }
    var cacheVersion by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    var loggedIn by remember { mutableStateOf(Session.loggedIn()) }
    DisposableEffect(Unit) {
        val watcher = Runnable { loggedIn = Session.loggedIn() }
        Session.listen(watcher)
        onDispose { Session.unlisten(watcher) }
    }
    var qualityMenu by remember { mutableStateOf(false) }
    var gestureGuide by remember { mutableStateOf(false) }
    var tintPicker by remember { mutableStateOf(false) }

    LaunchedEffect(cacheVersion) {
        cache = try { Api.cacheBytes(context) } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
    }

    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = GD.text) }
        }
        LazyColumn(
            Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        ) {
            item {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                    Text("设置", color = GD.text, fontSize = 32.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
                    Group("首页") {
                        SettingRow(Icons.Filled.Dashboard, GD.settingBlue, "首页样式", if (HomeStyle.shelf) "影碟盒架：左右翻盒子，点盒子直接播" else null) {
                            MenuValue(listOf("奈飞", "专辑"), if (HomeStyle.shelf) 1 else 0) { HomeStyle.set(it == 1) }
                        }
                    }
                    Group("播放", footer = "手势：上下滑切集，左右滑快进快退，长按 2 倍速，双击点赞，双指捏合切铺满，双指左滑详情、右滑返回，双指上 / 下滑按上面设置。") {
                        SettingRow(Icons.Filled.Hd, GD.settingOrange, "默认清晰度", "这台设备播不了的档位会自动降", onClick = { qualityMenu = true }) {
                            Box {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(qualities.firstOrNull { it.first == quality }?.second ?: quality.uppercase(), color = GD.text2, fontSize = 15.sp)
                                    Icon(Icons.Filled.UnfoldMore, contentDescription = null, tint = GD.text3, modifier = Modifier.size(18.dp))
                                }
                                DropdownMenu(expanded = qualityMenu, onDismissRequest = { qualityMenu = false }, containerColor = GD.surfaceHigh) {
                                    qualities.forEach { (id, name) ->
                                        DropdownMenuItem(
                                            text = { Text(name, color = if (id == quality) GD.accent else GD.text) },
                                            onClick = { quality = id; prefs.edit().putString("quality", id).apply(); qualityMenu = false },
                                        )
                                    }
                                }
                            }
                        }
                        Divider()
                        SettingRow(Icons.Filled.Speed, GD.settingOrange, "默认倍速", "每次打开播放页都从这个倍速起播") {
                            MenuValue(RATES.map { rateText(it) }, RATES.indexOf(defaultRate).coerceAtLeast(0)) {
                                defaultRate = RATES[it]; prefs.edit().putFloat(DEFAULT_RATE_KEY, RATES[it]).apply()
                            }
                        }
                        Divider()
                        SettingRow(Icons.Filled.AspectRatio, GD.settingOrange, "铺满全屏", "竖版剧放大到屏幕宽度，关了是完整画面") {
                            Toggle("铺满全屏", fill) { fill = it; prefs.edit().putBoolean("fill_width", it).apply() }
                        }
                        Divider()
                        SettingRow(Icons.Filled.AutoAwesome, GD.settingOrange, "环境光", "竖屏剧把画面边缘实时延展到两侧，整屏像一块横屏") {
                            MenuValue(AmbientPrefs.LABELS, AmbientPrefs.level) { AmbientPrefs.level = it }
                        }
                        Divider()
                        SettingRow(Icons.Filled.Headphones, GD.settingOrange, "听书模式", "退出 App 后继续播放声音") {
                            Toggle("听书模式", listen) {
                                listen = it; prefs.edit().putBoolean(Listen.KEY, it).apply()
                                // 第一次打开时要通知权限，通知栏才有播放控制（Android 13+）
                                if (it && android.os.Build.VERSION.SDK_INT >= 33) notifyPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                        Divider()
                        SettingRow(Icons.Filled.CloseFullscreen, GD.settingOrange, "自动沉浸式", "播放 5 秒自动隐藏菜单，暂停时显示") {
                            Toggle("自动沉浸式", autoImmersive) {
                                autoImmersive = it; prefs.edit().putBoolean("immersive_auto", it).apply(); Immersive.override = null
                            }
                        }
                        Divider()
                        SettingRow(Icons.Filled.DonutLarge, GD.settingOrange, "灵动岛进度圈", "沉浸式播放时，进度绕着前摄挖孔画一圈") {
                            Toggle("灵动岛进度圈", NavPrefs.cameraRing) { NavPrefs.cameraRing = it }
                        }
                    }
                    Group("播放菜单", footer = "菜单是一根竖胶囊，按住上下滑有放大镜，松手就点；点「…」弹出更多。灵动岛开关在上面「灵动岛进度圈」。") {
                        SettingRow(Icons.Filled.Palette, GD.settingOrange, "菜单胶囊颜色", onClick = { tintPicker = true }) {
                            Text(NavPrefs.tint.title, color = GD.text2, fontSize = 15.sp); Chevron()
                        }
                        Divider()
                        SettingRow(Icons.Filled.ViewSidebar, GD.settingOrange, "菜单栏位置") {
                            MenuValue(listOf("右下", "左下"), if (NavPrefs.left) 1 else 0) { NavPrefs.left = it == 1 }
                        }
                        Divider()
                        // 展开 / 直板机竖屏时右侧状态图标会压住下胶囊：往里收一点
                        SettingRow(Icons.Filled.FirstPage, GD.settingOrange, "下胶囊离边") {
                            Slider(
                                value = NavPrefs.extraInset, onValueChange = { NavPrefs.extraInset = it }, valueRange = 0f..60f, steps = 29,
                                colors = SliderDefaults.colors(thumbColor = GD.onMedia, activeTrackColor = GD.toggleOn, inactiveTrackColor = GD.surfaceHigh),
                                modifier = Modifier.width(120.dp).semantics { contentDescription = "下胶囊离边" },
                            )
                            Text("${NavPrefs.extraInset.toInt()}", color = GD.text2, fontSize = 15.sp, modifier = Modifier.width(26.dp))
                        }
                        Divider()
                        SettingRow(Icons.AutoMirrored.Filled.HelpOutline, GD.settingOrange, "手势说明", onClick = { gestureGuide = true }) { Chevron() }
                        Divider()
                        SettingRow(Icons.Filled.Swipe, GD.settingOrange, "双指上滑") {
                            MenuValue(TwoFingerChoice.entries.map { it.title }, NavPrefs.up.ordinal) { NavPrefs.up = TwoFingerChoice.entries[it] }
                        }
                        Divider()
                        SettingRow(Icons.Filled.Swipe, GD.settingOrange, "双指下滑") {
                            MenuValue(TwoFingerChoice.entries.map { it.title }, NavPrefs.down.ordinal) { NavPrefs.down = TwoFingerChoice.entries[it] }
                        }
                    }
                    Group("弹幕", footer = "密度、透明度、字号在播放页「更多 → 弹幕」里调。西饭 / 河马片源没有弹幕。") {
                        SettingRow(Icons.Filled.Subtitles, GD.settingOrange, "弹幕") {
                            Toggle("弹幕", DanmakuPrefs.on) { DanmakuPrefs.on = it }
                        }
                        Divider()
                        SettingRow(Icons.Filled.FormatListNumbered, GD.settingOrange, "弹幕显示行数") {
                            MenuValue(DanmakuPrefs.LINES, DanmakuPrefs.lines) { DanmakuPrefs.lines = it }
                        }
                        Divider()
                        SettingRow(Icons.Filled.SwapVert, GD.settingOrange, "弹幕显示位置") {
                            MenuValue(DanmakuPrefs.PLACES, DanmakuPrefs.place) { DanmakuPrefs.place = it }
                        }
                    }
                    Group("连电视", footer = "在播放页「更多 → 投到电视」里连接果多 TV。移除后要重新连接才能再投。") {
                        val tvs = TvStore.devices
                        if (tvs.isEmpty()) SettingRow(Icons.Filled.Tv, GD.settingBlue, "还没有绑定电视") { }
                        tvs.forEachIndexed { i, tv ->
                            if (i > 0) Divider()
                            SettingRow(Icons.Filled.Tv, GD.settingBlue, tv.name) {
                                Text("移除", color = GD.accent, fontSize = 15.sp, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { TvStore.forget(tv) }.padding(vertical = 4.dp, horizontal = 4.dp))
                            }
                        }
                    }
                    if (loggedIn) Group("账号", footer = "退出后观看记录和收藏仍保留在这台设备，云端的不受影响。") {
                        SettingRow(Icons.AutoMirrored.Filled.Logout, GD.settingRed, "退出登录", Session.profile().name.ifEmpty { null }, onClick = { confirmLogout = true }) { Chevron() }
                    }
                    Group("反馈") {
                        SettingRow(Icons.Filled.Feedback, GD.settingBlue, "问题反馈", "遇到 Bug 或有建议，告诉我们", onClick = { nav.feedback() }) { Chevron() }
                        Divider()
                        SettingRow(Icons.Filled.Inbox, GD.settingBlue, "我的反馈", "查看处理进度和开发者回复", onClick = { nav.myFeedback() }) {
                            val unread = me.rrmm.guoduo.data.Feedback.unreadCount
                            if (unread > 0) Text("$unread", color = GD.onMedia, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(GD.accent).padding(horizontal = 7.dp, vertical = 1.dp))
                            Chevron()
                        }
                    }
                    Group("存储") {
                        SettingRow(Icons.Filled.Storage, GD.settingGreen, "清理缓存", "封面缓存，清了不影响观看记录", onClick = { confirmClear = true }) {
                            Text(cache?.let { bytesText(it) } ?: "…", color = GD.text2, fontSize = 15.sp)
                            Chevron()
                        }
                    }
                    Group("关于", footer = "果多是自由软件，按 GPL-3.0 协议发布：拿到安装包的人有权拿到对应源码。源码和安装包放在同一个下载地址，第三方声明在源码包里。") {
                        SettingRow(Icons.Filled.Info, GD.settingGray, "果多") {
                            Text("v${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）", color = GD.text2, fontSize = 15.sp)
                        }
                        Divider()
                        SettingRow(Icons.Filled.Sync, GD.settingGray, "检查更新", onClick = { (context as? Activity)?.let { Updater.onSettingsClick(it) } }) {
                            Text(Updater.label(), color = if (Updater.phase == Updater.Phase.Idle) GD.text2 else GD.accent, fontSize = 15.sp)
                            Chevron()
                        }
                        Divider()
                        SettingRow(Icons.Filled.Download, GD.settingGray, "这一版的源码", "跟安装包放在一起，点了用浏览器下载", onClick = {
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://dl.oneduo.app/guoduo/android/v${BuildConfig.VERSION_NAME}/guoduo-android-${BuildConfig.VERSION_NAME}-src.tar.gz")))
                            } catch (_: Throwable) { }
                        }) { Chevron() }
                        Divider()
                        SettingRow(Icons.Filled.Memory, GD.settingGray, "取源核心", "hongguo-drama · GPL-3.0") {
                            Text(CoreBridge.version().ifEmpty { "未启动" }, color = GD.text2, fontSize = 15.sp)
                        }
                        Divider()
                        SettingRow(Icons.Filled.Code, GD.settingGray, "开源致谢", "绿果TV（取源、播放、存储）· Media3 · Coil · Jetpack Compose") { }
                    }
                    BrandFooter(Modifier.padding(top = 28.dp))
                }
            }
        }
    }

    if (confirmLogout) AlertDialog(
        onDismissRequest = { confirmLogout = false },
        containerColor = GD.surfaceHigh,
        title = { Text("退出登录？", color = GD.text) },
        text = { Text("退出后需重新登录才能同步观看记录和收藏。", color = GD.text2) },
        confirmButton = {
            TextButton(onClick = {
                confirmLogout = false
                scope.launch(kotlinx.coroutines.Dispatchers.IO) { try { Account.logoutRemote(""); Session.logout() } catch (e: CancellationException) { throw e } catch (_: Throwable) { } }
            }) { Text("退出登录", color = GD.accent) }
        },
        dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("取消", color = GD.text2) } },
    )

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        containerColor = GD.surfaceHigh,
        title = { Text("清理缓存", color = GD.text) },
        text = { Text("清掉封面缓存${cache?.let { "（${bytesText(it)}）" } ?: ""}。观看记录、收藏、点赞不受影响。", color = GD.text2) },
        confirmButton = {
            TextButton(onClick = {
                confirmClear = false
                scope.launch { try { Api.clearCache(context) } catch (e: CancellationException) { throw e } catch (_: Throwable) { }; cacheVersion++ }
            }) { Text("清理", color = GD.accent) }
        },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消", color = GD.text2) } },
    )

    // 菜单胶囊颜色（同 iOS DYNavTint：十五档，自定义填 #RRGGBB）
    if (tintPicker) AlertDialog(
        onDismissRequest = { tintPicker = false },
        containerColor = GD.surfaceHigh,
        title = { Text("菜单胶囊颜色", color = GD.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                NavTint.entries.forEach { t ->
                    Row(
                        Modifier.fillMaxWidth().clickable { NavPrefs.tint = t }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.size(24.dp).navGlass(t, NavPrefs.custom))
                        Text(t.title, color = GD.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
                        if (NavPrefs.tint == t) Icon(Icons.Filled.Check, contentDescription = "已选", tint = GD.accent)
                    }
                }
                if (NavPrefs.tint == NavTint.Custom) {
                    var hex by remember { mutableStateOf(NavPrefs.custom) }
                    OutlinedTextField(
                        hex, { hex = it; if (NavTint.color(it) != null) NavPrefs.custom = it.trim().let { s -> if (s.startsWith("#")) s else "#$s" } },
                        label = { Text("自定义 #RRGGBB") }, singleLine = true,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { tintPicker = false }) { Text("完成", color = GD.accent) } },
    )

    if (gestureGuide) Dialog(onDismissRequest = { gestureGuide = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        GestureGuideCard { gestureGuide = false }
    }
}

/** 一组：灰色小标题 + 圆角卡片 + 灰色说明 */
@Composable
private fun Group(title: String, footer: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Text(title, color = GD.text2, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, top = 22.dp, bottom = 7.dp))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(GD.surface), content = content)
    if (footer != null) Text(footer, color = GD.text3, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp))
}

@Composable
private fun Divider() {
    // 分隔线从标题那一列开始，不顶到图标下面（同苹果设置）
    Box(Modifier.padding(start = 59.dp).fillMaxWidth().height(0.5.dp).background(GD.surfaceHigh))
}

@Composable
private fun SettingRow(
    icon: ImageVector, tint: Color, title: String, subtitle: String? = null,
    onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(29.dp).background(tint, RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = GD.onMedia, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = GD.text, fontSize = 16.sp)
            if (subtitle != null) Text(subtitle, color = GD.text2, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) { trailing() }
    }
}

/** 右边的「当前值 ↕」，点了弹菜单选 */
@Composable
private fun MenuValue(options: List<String>, selected: Int, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable { open = true }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(options.getOrElse(selected) { "" }, color = GD.text2, fontSize = 15.sp)
            Icon(Icons.Filled.UnfoldMore, contentDescription = null, tint = GD.text3, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = GD.surfaceHigh) {
            options.forEachIndexed { i, name ->
                DropdownMenuItem(text = { Text(name, color = if (i == selected) GD.accent else GD.text) }, onClick = { onPick(i); open = false })
            }
        }
    }
}

@Composable
private fun Chevron() {
    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = GD.text3, modifier = Modifier.size(20.dp))
}

@Composable
private fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Switch(
        checked = checked, onCheckedChange = onChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = GD.onMedia, checkedTrackColor = GD.toggleOn, checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = GD.onMedia, uncheckedTrackColor = GD.surfaceHigh, uncheckedBorderColor = Color.Transparent,
        ),
        modifier = Modifier.semantics { contentDescription = label + if (checked) " 开" else " 关" },
    )
}
