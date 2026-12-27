package me.rrmm.guoduo.update

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rrmm.guoduo.BuildConfig
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * 应用内更新：查 GitHub 最新 Release 里的清单 → 下载（断点续传 + SHA-256 校验）→ 交给系统安装器。
 * 流程和清单格式同果多 TV（ink.pengfei.lvguo.update），界面换成 Compose（见 UpdateUi.kt）。
 *
 * 更新是锦上添花：断网、清单异常、磁盘满都静默吞掉，不弹错、不挡界面；
 * 只有用户自己点「检查更新」才提示结果。播放中不自动弹，离开播放页再弹。
 */
object Updater {
    /**
     * 发布清单：{version, versionCode, url, sha256, size, notes}，由 scripts/release_android.sh 挂到 GitHub Release。
     * 走的是附件直链，不占 GitHub 接口的次数限制。2.3.0 及更早的版本读 dl.oneduo.app，发版脚本两边都写
     */
    const val MANIFEST = "https://github.com/81199000/GuoDuo-Android/releases/latest/download/latest.json"

    /** 回到前台时自动检查的最短间隔 */
    private const val CHECK_INTERVAL_MS = 10 * 60_000L
    private const val TAG = "GuoDuo"
    private const val MIME_APK = "application/vnd.android.package-archive"
    private val UA = "GuoDuo-Android/${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    enum class Phase { Idle, Available, Downloading, Ready }
    enum class Prompt { None, Found, Progress }

    data class Info(
        val versionName: String, val versionCode: Int, val url: String,
        val sha256: String, val size: Long, val notes: String,
    ) {
        /** 字段齐全、下载地址是 https 才认 */
        val valid: Boolean get() = versionCode > 0 && versionName.isNotEmpty() && url.startsWith("https://") && sha256.length == 64 && size > 0
        val fileName: String get() = "update-$versionCode.apk"
    }

    var phase by mutableStateOf(Phase.Idle); private set
    var info by mutableStateOf<Info?>(null); private set
    var prompt by mutableStateOf(Prompt.None); private set
    /** 这次弹窗是用户自己点出来的（播放中也照样显示） */
    var promptManual by mutableStateOf(false); private set
    var done by mutableLongStateOf(0L); private set
    var total by mutableLongStateOf(0L); private set
    var checking by mutableStateOf(false); private set
    private var checkedLatest by mutableStateOf(false)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var top = WeakReference<Activity>(null)
    private var ready: File? = null
    private var pending: File? = null
    private var lastCheckAt = 0L
    /** 同一个新版本，每次打开 App 只自动提示一次 */
    private var promptedCode = 0
    @Volatile private var cancelled = false

    val percent: Int get() = if (total > 0) (done * 100 / total).coerceIn(0, 100).toInt() else 0

    /** 设置页「检查更新」右边的字 */
    fun label(): String = when {
        phase == Phase.Available -> "发现 ${info?.versionName.orEmpty()}"
        phase == Phase.Downloading -> "下载中 $percent%"
        phase == Phase.Ready -> "可安装 ${info?.versionName.orEmpty()}"
        checking -> "正在检查…"
        checkedLatest -> "已是最新"
        else -> ""
    }

    // ------------------------------------------------------------ 界面调用

    /** 回到前台：冷启动立即查一次，之后按间隔查；去系统设置放行「安装未知应用」回来的，接着装 */
    fun onResume(a: Activity) {
        top = WeakReference(a)
        try {
            val p = pending
            if (p != null && a.packageManager.canRequestPackageInstalls()) {
                pending = null
                if (p.isFile) { ready = p; install(a) }
                return
            }
            if (phase == Phase.Downloading || checking) return
            val now = System.currentTimeMillis()
            if (lastCheckAt > 0 && now - lastCheckAt < CHECK_INTERVAL_MS) return
            runCheck(a.applicationContext, manual = false)
        } catch (e: Throwable) { Log.w(TAG, "更新 onResume", e) }
    }

    fun onPause(a: Activity) { if (top.get() === a) top = WeakReference(null) }

    /** 点设置里的「检查更新」 */
    fun onSettingsClick(a: Activity) {
        when (phase) {
            Phase.Ready -> install(a)
            Phase.Downloading -> { promptManual = true; prompt = Prompt.Progress }
            Phase.Available -> { promptManual = true; prompt = Prompt.Found }
            Phase.Idle -> if (checking) toast(a, "正在检查…") else { toast(a, "正在检查更新…"); runCheck(a.applicationContext, manual = true) }
        }
    }

    /** 弹窗的主按钮：没下就下，下好了就装 */
    fun go(a: Activity) {
        val i = info
        when {
            i == null -> prompt = Prompt.None
            phase == Phase.Ready -> { prompt = Prompt.None; install(a) }
            phase == Phase.Downloading -> prompt = Prompt.Progress
            else -> { startDownload(a.applicationContext, i); prompt = Prompt.Progress }
        }
    }

    fun later() { prompt = Prompt.None }

    fun cancelDownload() { cancelled = true; prompt = Prompt.None }

    fun toBackground(c: Context) { prompt = Prompt.None; toast(c, "已转到后台下载，下完会提示安装") }

    /** 启动时清掉已经装上的版本留下的安装包和半成品 */
    fun cleanup(c: Context) {
        val app = c.applicationContext
        scope.launch(Dispatchers.IO) {
            try {
                dir(app).listFiles()?.forEach { f ->
                    val code = Regex("^update-(\\d+)\\.apk(\\.part)?$").find(f.name)?.groupValues?.get(1)?.toIntOrNull() ?: -1
                    if (code <= BuildConfig.VERSION_CODE) f.delete()
                }
            } catch (_: Throwable) { }
        }
    }

    // ------------------------------------------------------------ 检查

    private fun runCheck(app: Context, manual: Boolean) {
        if (checking) return
        checking = true
        scope.launch {
            val (ok, found) = withContext(Dispatchers.IO) { fetchManifest() }
            var have = false
            if (ok) withContext(Dispatchers.IO) {
                purgeExcept(app, found?.versionCode ?: -1)
                have = found != null && File(dir(app), found.fileName).let { it.isFile && verify(it, found) }
            }
            checking = false
            if (ok) { lastCheckAt = System.currentTimeMillis(); checkedLatest = found == null }
            Log.i(TAG, "更新 检查 ok=$ok 新版=${found?.versionName ?: "无"} 当前=${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE})")
            if (found != null) {
                info = found
                if (have) { ready = File(dir(app), found.fileName); phase = Phase.Ready }
                else if (phase != Phase.Downloading) phase = Phase.Available
                if (manual || promptedCode != found.versionCode) {
                    promptedCode = found.versionCode
                    promptManual = manual
                    prompt = if (phase == Phase.Downloading) Prompt.Progress else Prompt.Found
                }
            } else {
                if (ok && phase != Phase.Downloading) { phase = Phase.Idle; info = null; ready = null }
                if (manual) toast(app, if (ok) "已是最新版本" else "连不上 GitHub，稍后重试，或在「关于」点「历史版本」去网页下载")
            }
        }
    }

    /** @return 查没查成、有没有新版本。任何异常都当「没查成」，不往外抛 */
    private fun fetchManifest(): Pair<Boolean, Info?> = try {
        // 每分钟一个新地址，绕过中间缓存
        val h = URL("$MANIFEST?t=${System.currentTimeMillis() / 60000}").openConnection() as HttpURLConnection
        try {
            h.connectTimeout = 10_000
            h.readTimeout = 15_000
            h.setRequestProperty("User-Agent", UA)
            h.setRequestProperty("Accept", "application/json")
            h.setRequestProperty("Cache-Control", "no-cache")
            if (h.responseCode != 200) false to null
            else {
                val bo = ByteArrayOutputStream()
                h.inputStream.use { input ->
                    val buf = ByteArray(4096)
                    while (bo.size() < 65536) { val n = input.read(buf); if (n <= 0) break; bo.write(buf, 0, n) }
                }
                val j = JSONObject(bo.toString("UTF-8"))
                val i = Info(
                    versionName = j.optString("versionName").ifEmpty { j.optString("version") },
                    versionCode = j.optInt("versionCode"),
                    url = j.optString("url"),
                    sha256 = j.optString("sha256").lowercase(),
                    size = j.optLong("size"),
                    notes = j.optString("notes"),
                )
                when {
                    !i.valid -> false to null
                    i.versionCode <= BuildConfig.VERSION_CODE -> true to null
                    else -> true to i
                }
            }
        } finally { h.disconnect() }
    } catch (e: Throwable) {
        false to null
    }

    // ------------------------------------------------------------ 下载

    internal fun dir(c: Context): File = File(c.cacheDir, "updates").apply { mkdirs() }

    private fun startDownload(app: Context, i: Info) {
        if (phase == Phase.Downloading) return
        phase = Phase.Downloading
        done = 0; total = i.size; cancelled = false
        scope.launch {
            val f = withContext(Dispatchers.IO) { download(app, i) }
            Log.i(TAG, "更新 下载${if (f != null) "完成" else if (cancelled) "取消" else "失败"} ${i.versionName}")
            if (f != null) {
                ready = f; phase = Phase.Ready
                val a = top.get()
                // 人还在 App 里：直接进系统安装；不在就留着，下次回来提示
                if (a != null && !a.isFinishing) { prompt = Prompt.None; install(a) }
                else { promptManual = true; prompt = Prompt.Found }
            } else {
                phase = Phase.Available
                val watching = prompt == Prompt.Progress
                if (watching) prompt = Prompt.None
                if (watching && !cancelled) toast(app, "下载失败，可在「关于」重试，或点「历史版本」去 GitHub 下载")
            }
        }
    }

    /** 成功返回校验通过的安装包；失败或取消返回 null */
    private fun download(c: Context, i: Info): File? {
        val out = File(dir(c), i.fileName)
        val part = File(dir(c), i.fileName + ".part")
        try {
            if (out.isFile && verify(out, i)) return out
            out.delete()
            var attempt = 0
            while (attempt < 4 && !cancelled) {
                try {
                    fetch(i, part)
                    if (cancelled) return null
                    if (part.length() == i.size && verify(part, i) && part.renameTo(out)) return out
                    part.delete()   // 大小或校验不对：丢掉重来
                } catch (e: Exception) {
                    try { Thread.sleep(1500L * (attempt + 1)) } catch (_: InterruptedException) { return null }
                }
                attempt++
            }
        } catch (_: Throwable) { }
        return null
    }

    private fun fetch(i: Info, part: File) {
        var have = if (part.isFile) part.length() else 0L
        if (have == i.size) return
        if (have > i.size) { part.delete(); have = 0 }
        val h = URL(i.url).openConnection() as HttpURLConnection
        try {
            h.connectTimeout = 10_000
            h.readTimeout = 20_000
            h.setRequestProperty("User-Agent", UA)
            if (have > 0) h.setRequestProperty("Range", "bytes=$have-")
            when (val code = h.responseCode) {
                416 -> { part.delete(); throw IOException("HTTP 416") }
                200 -> have = 0                 // 服务器不支持续传：从头来
                206 -> { }
                else -> throw IOException("HTTP $code")
            }
            h.inputStream.use { input ->
                RandomAccessFile(part, "rw").use { f ->
                    f.setLength(have)
                    f.seek(have)
                    val buf = ByteArray(64 * 1024)
                    var got = have
                    var lastTick = 0L
                    while (!cancelled) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        f.write(buf, 0, n)
                        got += n
                        val now = System.currentTimeMillis()
                        if (now - lastTick > 250) { lastTick = now; done = got }
                    }
                    done = got
                }
            }
        } finally { h.disconnect() }
    }

    private fun verify(f: File, i: Info): Boolean {
        if (f.length() != i.size) return false
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            f.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) { val n = input.read(buf); if (n <= 0) break; md.update(buf, 0, n) }
            }
            md.digest().joinToString("") { "%02x".format(it) } == i.sha256
        } catch (_: Exception) { false }
    }

    /** 服务器已经不提供的版本，留下的安装包不再保留（正在下的不动） */
    private fun purgeExcept(c: Context, keepCode: Int) {
        try {
            if (phase == Phase.Downloading) return
            val keep = if (keepCode > 0) "update-$keepCode.apk" else null
            dir(c).listFiles()?.forEach { f ->
                if (f.name.startsWith("update-") && (keep == null || !f.name.startsWith(keep))) f.delete()
            }
        } catch (_: Throwable) { }
    }

    // ------------------------------------------------------------ 安装

    private fun install(a: Activity) {
        val f = ready
        if (f == null || !f.isFile) { phase = Phase.Available; return }
        if (!a.packageManager.canRequestPackageInstalls()) {
            // 第一次更新：系统要先放行「允许果多安装应用」，放行后回到 App 自动接着装
            pending = f
            toast(a, "请允许果多安装应用，返回后自动继续")
            try {
                a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${a.packageName}")))
            } catch (_: Throwable) {
                pending = null
                toast(a, "打不开系统设置，请在系统设置里允许果多安装应用")
            }
            return
        }
        pending = null
        val uri = UpdateFileProvider.uriFor(a, f)
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK
        val ok = start(a, Intent(Intent.ACTION_VIEW).setDataAndType(uri, MIME_APK).addFlags(flags)) ||
            @Suppress("DEPRECATION") start(a, Intent(Intent.ACTION_INSTALL_PACKAGE).setData(uri).addFlags(flags))
        Log.i(TAG, "更新 调起系统安装 ok=$ok ${f.name}")
        if (!ok) toast(a, "调不起系统安装器，请稍后重试")
    }

    private fun start(a: Activity, intent: Intent): Boolean = try { a.startActivity(intent); true } catch (_: Throwable) { false }

    private fun toast(c: Context, s: String) {
        try { Toast.makeText(c.applicationContext, s, Toast.LENGTH_SHORT).show() } catch (_: Throwable) { }
    }
}
