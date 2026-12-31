package me.rrmm.guoduo.ui

import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.SmartDisplay
import me.rrmm.guoduo.player.Listen
import me.rrmm.guoduo.player.WatchCare
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Leaderboard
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
import androidx.compose.material.icons.filled.Timelapse
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Dashboard
import me.rrmm.guoduo.update.Updater
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Sync
import android.net.Uri
import android.content.Intent
import android.app.Activity
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.ConnectedTv
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.SettingsRemote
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
import androidx.compose.material.icons.filled.NotificationsActive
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

/** 设置的二级页（同 iOS：首页只留常用项和分类入口，细项在各自的页里） */
enum class SettingsGroup(val title: String) { Playback("播放与沉浸"), Danmaku("弹幕"), Menu("菜单与手势"), Tv("电视与壁纸"), Help("反馈与通知") }

@Composable
fun SettingsGroupScreen(group: SettingsGroup) = SettingsPage(group.title, large = false) {
    when (group) {
        SettingsGroup.Playback -> PlaybackSettings()
        SettingsGroup.Danmaku -> DanmakuSettings()
        SettingsGroup.Menu -> MenuSettings()
        SettingsGroup.Tv -> TvSettings()
        SettingsGroup.Help -> HelpSettings()
    }
}

/** 设置首页和二级页的公共外框：返回键 + 标题 + 居中的一列 */
@Composable
private fun SettingsPage(title: String, large: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val nav = LocalNav.current
    Column(Modifier.fillMaxSize().background(GD.bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = GD.text) }
            if (!large) Text(title, color = GD.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        LazyColumn(
            Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        ) {
            item {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                    if (large) Text(title, color = GD.text, fontSize = 32.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
                    content()
                }
            }
        }
    }
}

/**
 * 设置，排法同 iOS HGMineSettings（苹果设置同款分组）：小方块图标 + 标题 + 右边的值 / 开关。
 * 只放安卓版真有的功能。
 */
@Composable
fun SettingsScreen() {
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cache by remember { mutableStateOf<Long?>(null) }
    var confirmLogout by remember { mutableStateOf(false) }
    var loggedIn by remember { mutableStateOf(Session.loggedIn()) }
    DisposableEffect(Unit) {
        val watcher = Runnable { loggedIn = Session.loggedIn() }
        Session.listen(watcher)
        onDispose { Session.unlisten(watcher) }
    }
    LaunchedEffect(Unit) {
        cache = try { Api.cacheBytes(context) } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
    }

    SettingsPage("设置", large = true) {
        val styles = listOf(HomeStyle.NETFLIX, HomeStyle.CLASSIC, HomeStyle.SHELF, HomeStyle.WALL)
        Group("外观", footer = when (HomeStyle.style) {
            HomeStyle.CLASSIC -> "红果：两列瀑布流、榜单按分区排，跟红果 App 一样。"
            HomeStyle.SHELF -> "专辑：一排影碟盒左右翻，点中间那盒播放。专辑架和播放页一直是夜晚色。"
            HomeStyle.WALL -> "片塔：往哪个方向都能滑，上下挑片，左右转分类；停下来自动预览，点封面播放；双指捏合放大缩小，底部胶囊能静音、关自动播放、换分类和片源、看详情。"
            else -> "奈飞：大海报 + 一行一个榜单，横着滑。"
        }) {
            SettingRow(Icons.Filled.Contrast, GD.settingGray, "外观") {
                MenuValue(Appearance.entries.map { it.title }, Appearance.current.ordinal) { Appearance.set(Appearance.entries[it]) }
            }
            Divider()
            SettingRow(Icons.Filled.Dashboard, GD.settingBlue, "首页主题") {
                MenuValue(listOf("奈飞", "红果", "专辑", "片塔"), styles.indexOf(HomeStyle.style).coerceAtLeast(0)) { HomeStyle.set(styles[it]) }
            }
            if (HomeStyle.style == HomeStyle.CLASSIC) {
                Divider()
                SettingRow(Icons.Filled.Leaderboard, GD.settingGray, "推荐榜卡", "真人剧 / 漫剧 / AI剧 顶部的前三名卡片") {
                    Toggle("推荐榜卡", TopCardPrefs.on) { TopCardPrefs.on = it }
                }
            }
        }
        Group("播放") {
            SettingRow(Icons.Filled.SmartDisplay, GD.settingOrange, "播放与沉浸", "清晰度、倍速、环境光、听书、进度圈", onClick = { nav.settings(SettingsGroup.Playback) }) { Chevron() }
            Divider()
            SettingRow(Icons.Filled.Subtitles, GD.settingOrange, "弹幕", "开关、行数、位置", onClick = { nav.settings(SettingsGroup.Danmaku) }) { Chevron() }
            Divider()
            SettingRow(Icons.Filled.Swipe, GD.settingOrange, "菜单与手势", "胶囊颜色和位置、双指滑动、手势说明", onClick = { nav.settings(SettingsGroup.Menu) }) { Chevron() }
        }
        Group("存储") {
            SettingRow(Icons.Filled.Storage, GD.settingGreen, "缓存管理", "占用明细、播放缓存上限、清理", onClick = { nav.storage() }) {
                Text(cache?.let { bytesText(it) } ?: "…", color = GD.text2, fontSize = 15.sp)
                Chevron()
            }
        }
        Group("电视") {
            SettingRow(Icons.Filled.Tv, GD.settingBlue, "电视与壁纸", "遥控器、安装到电视、桌面、壁纸广场", onClick = { nav.settings(SettingsGroup.Tv) }) { Chevron() }
        }
        Group("关于") {
            SettingRow(Icons.Filled.Feedback, GD.settingBlue, "反馈与通知", "问题反馈、处理进度、新功能", onClick = { nav.settings(SettingsGroup.Help) }) {
                UnreadBadge(me.rrmm.guoduo.data.Feedback.unreadCount + me.rrmm.guoduo.data.Notices.unread)
                Chevron()
            }
            Divider()
            SettingRow(Icons.Filled.Info, GD.settingGray, "关于果多", "关注我们、检查更新、历史版本、源码", onClick = { nav.about() }) {
                Text(if (Updater.phase == Updater.Phase.Idle) "v${BuildConfig.VERSION_NAME}" else Updater.label(),
                    color = if (Updater.phase == Updater.Phase.Idle) GD.text2 else GD.accent, fontSize = 15.sp)
                Chevron()
            }
        }
        if (loggedIn) Group("账号", footer = "退出后观看记录和收藏仍保留在这台设备，云端的不受影响。") {
            SettingRow(Icons.AutoMirrored.Filled.Logout, GD.settingRed, "退出登录", Session.profile().name.ifEmpty { null }, onClick = { confirmLogout = true }) { Chevron() }
        }
        BrandFooter(Modifier.padding(top = 28.dp))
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
}

/** 设置 → 播放与沉浸 */
@Composable
private fun PlaybackSettings() {
    val nav = LocalNav.current
    val prefs = remember { App.prefs() }
    var quality by remember { mutableStateOf(me.rrmm.guoduo.data.Quality.current) }
    var qualityMenu by remember { mutableStateOf(false) }
    var fill by remember { mutableStateOf(prefs.getBoolean("fill_width", true)) }
    var defaultRate by remember { mutableStateOf(prefs.getFloat(DEFAULT_RATE_KEY, 1f)) }
    var autoImmersive by remember { mutableStateOf(prefs.getBoolean("immersive_auto", true)) }
    var listen by remember { mutableStateOf(Listen.on) }
    var playCard by remember { mutableStateOf(Listen.card) }
    var watchRemind by remember { mutableStateOf(WatchCare.on) }
    val notifyPermission = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    var ringPicker by remember { mutableStateOf(false) }
    Group("播放") {
        SettingRow(Icons.Filled.Hd, GD.settingOrange, "默认清晰度", "自动按网速选；设备播不了的档位会自动降", onClick = { qualityMenu = true }) {
            Box {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(qualities.firstOrNull { it.first == quality }?.second ?: quality.uppercase(), color = GD.text2, fontSize = 15.sp)
                    Icon(Icons.Filled.UnfoldMore, contentDescription = null, tint = GD.text3, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = qualityMenu, onDismissRequest = { qualityMenu = false }, containerColor = GD.surfaceHigh) {
                    qualities.forEach { (id, name) ->
                        DropdownMenuItem(
                            text = { Text(name, color = if (id == quality) GD.accent else GD.text) },
                            onClick = { quality = id; me.rrmm.guoduo.data.Quality.set(id); qualityMenu = false },
                        )
                    }
                }
            }
        }
        Divider()
        SettingRow(Icons.Filled.Speed, GD.settingOrange, "默认倍速", "在播放页换了倍速，这里也跟着变") {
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
        SettingRow(Icons.Filled.NotificationsActive, GD.settingOrange, "锁屏播放卡片", "听书时在锁屏和通知栏显示播放控制；关闭后只留一条普通通知，耳机按键也不控制播放") {
            Toggle("锁屏播放卡片", playCard) { playCard = it; prefs.edit().putBoolean(Listen.CARD_KEY, it).apply() }
        }
        Divider()
        SettingRow(Icons.Filled.Timelapse, GD.settingOrange, "久看提醒", "连续观看每满 1 小时提示一次，不打断播放") {
            Toggle("久看提醒", watchRemind) { watchRemind = it; WatchCare.on = it }
        }
    }
    Group("沉浸式") {
        SettingRow(Icons.Filled.CloseFullscreen, GD.settingOrange, "自动沉浸式", "播放 5 秒自动隐藏菜单，暂停时显示") {
            Toggle("自动沉浸式", autoImmersive) {
                autoImmersive = it; prefs.edit().putBoolean("immersive_auto", it).apply(); Immersive.override = null
            }
        }
        Divider()
        SettingRow(Icons.Filled.DonutLarge, GD.settingOrange, "灵动岛进度圈", "沉浸式播放时，进度绕着前摄画一圈；没显示或没对准，可以自己调位置") {
            Toggle("灵动岛进度圈", NavPrefs.cameraRing) { NavPrefs.cameraRing = it }
        }
        if (NavPrefs.cameraRing) {
            Divider()
            SettingRow(Icons.Filled.Palette, GD.settingOrange, "进度圈颜色", onClick = { ringPicker = true }) {
                Text(NavPrefs.ringTint.title, color = GD.text2, fontSize = 15.sp); Chevron()
            }
            Divider()
            SettingRow(Icons.Filled.CenterFocusStrong, GD.settingOrange, "进度圈位置和大小", onClick = { nav.ringAdjust() }) {
                val manual = NavPrefs.ringFit(RingScreen.of(androidx.compose.ui.platform.LocalView.current).key) != null
                Text(if (manual) "手动" else "自动", color = GD.text2, fontSize = 15.sp); Chevron()
            }
        }
    }
    if (ringPicker) RingTintDialog { ringPicker = false }
}

/** 设置 → 弹幕 */
@Composable
private fun DanmakuSettings() {
    val note = if (DanmakuPrefs.bubble) "气泡弹幕：不管横屏竖屏，弹幕都从左下角一条条往上顶；横屏看竖屏剧时放在画面左边的空白处。行数选「自动」就按屏幕高度算能放几行。"
        else "顶部飘入：弹幕从画面上方横着飘过。"
    Group("弹幕", footer = note + "行数两种位置各记各的，切过去就换成那一种上次选的行数。\n密度、不透明度、字号在播放页「更多 → 弹幕」里调。西饭 / 河马片源没有弹幕。") {
        SettingRow(Icons.Filled.Subtitles, GD.settingOrange, "弹幕") {
            Toggle("弹幕", DanmakuPrefs.on) { DanmakuPrefs.on = it }
        }
        Divider()
        SettingRow(Icons.Filled.SwapVert, GD.settingOrange, "显示位置") {
            MenuValue(DanmakuPrefs.STYLES, DanmakuPrefs.style) { DanmakuPrefs.style = it }
        }
        Divider()
        SettingRow(Icons.Filled.FormatListNumbered, GD.settingOrange, "显示行数") {
            MenuValue(DanmakuPrefs.lineOptions, DanmakuPrefs.lineIndex) { DanmakuPrefs.lineIndex = it }
        }
        Divider()
        SettingRow(Icons.Filled.ChatBubble, GD.settingOrange, "「弹」按钮", "在剧名上方显示发弹幕按钮") {
            Toggle("「弹」按钮", DanmakuPrefs.entry) { DanmakuPrefs.entry = it }
        }
    }
}

/** 设置 → 菜单与手势 */
@Composable
private fun MenuSettings() {
    var gestureGuide by remember { mutableStateOf(false) }
    var tintPicker by remember { mutableStateOf(false) }
    Group("菜单胶囊", footer = "菜单是一根竖胶囊，按住上下滑有放大镜，松手就点；点「…」弹出更多。") {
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
    }
    Group("手势", footer = "上下滑切集，左右滑快进快退，长按 2 倍速，双击点赞，双指捏合切铺满，双指左滑详情、右滑返回。") {
        SettingRow(Icons.Filled.Swipe, GD.settingOrange, "双指上滑") {
            MenuValue(TwoFingerChoice.entries.map { it.title }, NavPrefs.up.ordinal) { NavPrefs.up = TwoFingerChoice.entries[it] }
        }
        Divider()
        SettingRow(Icons.Filled.Swipe, GD.settingOrange, "双指下滑") {
            MenuValue(TwoFingerChoice.entries.map { it.title }, NavPrefs.down.ordinal) { NavPrefs.down = TwoFingerChoice.entries[it] }
        }
        Divider()
        SettingRow(Icons.AutoMirrored.Filled.HelpOutline, GD.settingOrange, "手势说明", onClick = { gestureGuide = true }) { Chevron() }
    }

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

/** 设置 → 电视与壁纸 */
@Composable
private fun TvSettings() {
    val nav = LocalNav.current
    Group("电视") {
        SettingRow(Icons.Filled.SettingsRemote, GD.settingBlue, "电视遥控器", "局域网连接果多 TV，手机当遥控器", onClick = { nav.remote() }) { Chevron() }
        Divider()
        SettingRow(Icons.Filled.InstallMobile, GD.settingBlue, "安装到电视", "手机直接给安卓电视装应用，不用电脑和 U 盘", onClick = { nav.tvInstall() }) { Chevron() }
        Divider()
        SettingRow(Icons.Filled.ConnectedTv, GD.settingBlue, "电视桌面", "给电视装 Aerial 桌面，随时能恢复", onClick = { nav.tvDesktop() }) { Chevron() }
        Divider()
        SettingRow(Icons.Filled.Wallpaper, GD.settingBlue, "电视壁纸", "把手机里的图片、视频传到 Aerial 桌面", onClick = { nav.tvWallpaper() }) { Chevron() }
        Divider()
        SettingRow(Icons.Filled.PhotoLibrary, GD.settingBlue, "壁纸广场", "大家分享的壁纸，能存到手机，也能传到电视", onClick = { nav.tvPlaza() }) { Chevron() }
    }
    Group("绑过的电视", footer = "在播放页「更多 → 投到电视」里连接果多 TV。移除后要重新连接才能再投。") {
        val tvs = TvStore.devices
        if (tvs.isEmpty()) SettingRow(Icons.Filled.Tv, GD.settingBlue, "还没有绑定电视") { }
        tvs.forEachIndexed { i, tv ->
            if (i > 0) Divider()
            SettingRow(Icons.Filled.Tv, GD.settingBlue, tv.name) {
                Text("移除", color = GD.accent, fontSize = 15.sp, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { TvStore.forget(tv) }.padding(vertical = 4.dp, horizontal = 4.dp))
            }
        }
    }
}

/** 设置 → 反馈与通知 */
@Composable
private fun HelpSettings() {
    val nav = LocalNav.current
    Group("反馈与通知") {
        SettingRow(Icons.Filled.Feedback, GD.settingBlue, "问题反馈", "遇到 Bug 或有建议，告诉我们", onClick = { nav.feedback() }) { Chevron() }
        Divider()
        SettingRow(Icons.Filled.Inbox, GD.settingBlue, "我的反馈", "查看处理进度和开发者回复", onClick = { nav.myFeedback() }) {
            val unread = me.rrmm.guoduo.data.Feedback.unreadCount
            if (unread > 0) Text("$unread", color = GD.onMedia, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(GD.accent).padding(horizontal = 7.dp, vertical = 1.dp))
            Chevron()
        }
        Divider()
        SettingRow(Icons.Filled.NotificationsActive, GD.settingOrange, "通知", "新功能、使用教程", onClick = { nav.notices() }) {
            if (me.rrmm.guoduo.data.Notices.unread > 0) Box(Modifier.size(8.dp).background(GD.accent, RoundedCornerShape(4.dp)))
            Chevron()
        }
    }
}

@Composable
private fun UnreadBadge(count: Int) {
    if (count > 0) Text("$count", color = GD.onMedia, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(GD.accent).padding(horizontal = 7.dp, vertical = 1.dp))
}

/** 一组：灰色小标题 + 圆角卡片 + 灰色说明 */
@Composable
internal fun Group(title: String, footer: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Text(title, color = GD.text2, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, top = 22.dp, bottom = 7.dp))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(GD.surface), content = content)
    if (footer != null) Text(footer, color = GD.text3, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp))
}

@Composable
internal fun Divider() {
    // 分隔线从标题那一列开始，不顶到图标下面（同苹果设置）
    Box(Modifier.padding(start = 59.dp).fillMaxWidth().height(0.5.dp).background(GD.surfaceHigh))
}

@Composable
internal fun SettingRow(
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
internal fun MenuValue(options: List<String>, selected: Int, onPick: (Int) -> Unit) {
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
internal fun Chevron() {
    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = GD.text3, modifier = Modifier.size(20.dp))
}

@Composable
internal fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Switch(
        checked = checked, onCheckedChange = onChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = GD.onMedia, checkedTrackColor = GD.toggleOn, checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = GD.onMedia, uncheckedTrackColor = GD.surfaceHigh, uncheckedBorderColor = Color.Transparent,
        ),
        modifier = Modifier.semantics { contentDescription = label + if (checked) " 开" else " 关" },
    )
}
