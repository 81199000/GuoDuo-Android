package me.rrmm.guoduo.ui

import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.client.android.Intents
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import ink.pengfei.lvguo.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.rrmm.guoduo.data.AerialClient
import me.rrmm.guoduo.data.AerialItem
import me.rrmm.guoduo.data.AerialLink
import me.rrmm.guoduo.data.TvWallpaper

/** 壁纸相关的开关，壁纸页和广场共用 */
internal object WallPrefs {
    private var use_ by mutableStateOf(App.prefs().getBoolean("tv_wall_use", true))
    private var whole_ by mutableStateOf(App.prefs().getBoolean("tv_wall_whole", true))
    /** 传完直接设为壁纸 */
    var use: Boolean get() = use_; set(v) { use_ = v; App.prefs().edit().putBoolean("tv_wall_use", v).apply() }
    /** 抖音竖屏作品完整显示 */
    var whole: Boolean get() = whole_; set(v) { whole_ = v; App.prefs().edit().putBoolean("tv_wall_whole", v).apply() }
}

/** 设置 →「电视壁纸」（同 iOS HGTVWallpaperView）：扫一次 Aerial 的二维码，之后从相册或抖音链接直接传到电视 */
@Composable
fun TvWallpaperScreen(host: String? = null) {
    val context = LocalContext.current
    val m = TvWallpaper
    var address by remember { mutableStateOf("") }
    /** 已经连了电视，还要再连一台 */
    var adding by remember { mutableStateOf(false) }
    var noCamera by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<AerialItem?>(null) }
    val scanner = rememberLauncherForActivityResult(ScanContract()) { r ->
        noCamera = r.originalIntent?.hasExtra(Intents.Scan.MISSING_CAMERA_PERMISSION) == true
        r.contents?.let { m.connect(it) { adding = false } }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { m.send(context.applicationContext, it, WallPrefs.use) }
    fun scan() = scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt("对准电视上的二维码").setBeepEnabled(false).setOrientationLocked(false))

    DisposableEffect(host) { m.open(host); onDispose { m.clearNote() } }
    KeepAwake(m.sending != null)

    val link = m.link
    TvPage("电视壁纸", trailing = { if (link != null) IconButton(onClick = { m.refresh() }) { Icon(Icons.Filled.Refresh, contentDescription = "刷新", tint = GD.text) } }) {
        if (link != null) Group("传到哪台电视") {
            val list = if (m.target == null) m.links else listOf(link)
            list.forEachIndexed { i, l -> if (i > 0) Divider(); TvRow(l, l == link, m.sending == null) { m.pick(l) } }
            if (m.target == null) { Divider(); ActionRow(if (adding) "先不连了" else "连接另一台电视", enabled = m.sending == null) { adding = !adding } }
        }
        if (link == null || adding) {
            m.target?.takeIf { link == null }?.let { ResultRow("$it 这台电视还没连接。请扫这台电视上的二维码。", false) }
            Group("连接电视", footer = "只需扫一次，不用开 ADB。电视要先装好 Aerial 桌面，手机和电视在同一个 Wi-Fi。如果电视上没显示二维码，可能是 HaloTV 占用了端口，先退出它再重新打开「个性化」。") {
                SettingRow(Icons.Filled.QrCodeScanner, GD.settingBlue, "扫电视上的二维码", "电视：Aerial 控制中心 → 个性化", onClick = { scan() }) { Chevron() }
                if (m.loading) WorkRow("正在连接…", null)
                if (noCamera) ResultRow("没有相机权限，可以在系统设置里打开，或在下面手动输入", false)
                m.error?.let { ResultRow(it, false) }
            }
            Text("手动输入", color = GD.text2, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, top = 22.dp, bottom = 7.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PlainField(address, { address = it }, "http://192.168.1.20:8790/…", Modifier.weight(1f))
                Pill("连接") { m.connect(address) { adding = false; address = "" } }
            }
        }
        if (link == null) return@TvPage

        val ready = m.sending == null && m.state != null
        Group("添加壁纸", footer = "视频会静音循环播放。竖屏作品完整显示时，两侧用虚化画面补满；关掉则放大铺满，上下会被裁掉。") {
            SettingRow(Icons.Filled.AddPhotoAlternate, GD.settingGreen, "从相册选图片或视频", "一次最多 10 个，横屏效果最好",
                onClick = if (ready) ({ picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }) else null) { Chevron() }
            Divider()
            SettingRow(Icons.Filled.Link, GD.settingBlue, "抖音链接", "在抖音或抖多里复制链接，点右边粘贴") {
                Pill("粘贴") { if (ready) m.sendDouyin(context.applicationContext, clipboard(context), WallPrefs.use, WallPrefs.whole) }
            }
            Divider()
            SwitchRow("传完直接设为壁纸", WallPrefs.use) { WallPrefs.use = it }
            Divider()
            SwitchRow("抖音竖屏作品完整显示", WallPrefs.whole) { WallPrefs.whole = it }
            m.sending?.let { WorkRow(it.text, it.progress) }
            m.note?.let { ResultRow(it, true) }
            if (!adding) m.error?.let { ResultRow(it, false) }
        }

        val all = m.state?.wallpapers.orEmpty()
        if (m.state == null && m.loading) WorkRow("正在读取电视上的壁纸…", null)
        for ((name, list) in listOf("我传的" to all.filter { it.mine }, "Aerial 自带" to all.filter { !it.mine })) if (list.isNotEmpty()) Group(name) {
            list.forEachIndexed { i, item -> key(item.id) {
                if (i > 0) Divider()
                WallRow(link, item, item.id == m.state?.selected, ready, onDelete = if (item.mine) ({ removing = item }) else null) { m.use(item) }
            } }
        }
        Group("连接") {
            ActionRow("重新扫码", enabled = m.sending == null) { scan() }
            Divider(); ActionRow("断开这台电视", enabled = m.sending == null) { m.forget() }
        }
    }

    removing?.let { r -> Ask("从电视上删除「${r.title}」？", null, listOf("删除" to { m.delete(r) })) { removing = null } }
}

internal fun clipboard(context: Context): String =
    context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()

/** 选传到哪台电视，壁纸页和广场共用 */
@Composable
internal fun TvRow(link: AerialLink, on: Boolean, enabled: Boolean, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Filled.Tv, contentDescription = null, tint = GD.text2)
        Text(remember(link) { link.label }, color = GD.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
        if (on) Icon(Icons.Filled.Check, contentDescription = "已选中", tint = GD.accent)
    }

@Composable
private fun WallRow(link: AerialLink, item: AerialItem, on: Boolean, enabled: Boolean, onDelete: (() -> Unit)?, onUse: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onUse).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val shot by produceState<ImageBitmap?>(null, link, item.id) {
            value = withContext(thumbs) { AerialClient(link).thumbnail(item.id)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap() }
        }
        Box(Modifier.size(80.dp, 45.dp).clip(RoundedCornerShape(GD.radiusSmall)).background(GD.surfaceHigh)) {
            shot?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        }
        Text(item.title, color = GD.text, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (on) Icon(Icons.Filled.Check, contentDescription = "正在使用", tint = GD.accent)
        if (onDelete != null) IconButton(onClick = onDelete, enabled = enabled) { Icon(Icons.Filled.DeleteOutline, contentDescription = "删除 ${item.title}", tint = GD.text3) }
    }
}

/** 缩略图一次最多要 3 张，电视那头是个很小的服务 */
private val thumbs = Dispatchers.IO.limitedParallelism(3)
