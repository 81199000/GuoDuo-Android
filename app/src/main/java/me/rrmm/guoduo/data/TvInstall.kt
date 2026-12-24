package me.rrmm.guoduo.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ink.pengfei.lvguo.App
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.security.MessageDigest

data class AdbTv(val name: String, val host: String, val port: Int = 5555) {
    val id get() = "$host:$port"

    companion object {
        /** `192.168.1.20` 或 `192.168.1.20:5555`；不是合法 IPv4 返回 null */
        fun parse(raw: String): AdbTv? {
            val p = raw.trim().replace('：', ':').replace('。', '.').split(":")
            val oct = p[0].split(".")
            if (p.size > 2 || oct.size != 4 || oct.any { o -> o.isEmpty() || o.length > 3 || !o.all { it in '0'..'9' } || o.toInt() > 255 }) return null
            val port = if (p.size == 2) p[1].toIntOrNull()?.takeIf { it in 1..65535 } ?: return null else 5555
            val host = oct.joinToString(".") { it.toInt().toString() }
            return AdbTv("电视 $host", host, port)
        }
    }
}

/** 在本网段里找开着 5555 端口的电视。电视的广播跑久了会停，所以直接探端口。 */
class AdbScanner(private val context: Context, private val scope: CoroutineScope) {
    val devices = mutableStateListOf<AdbTv>()
    var scanning by mutableStateOf(false); private set
    var noWifi by mutableStateOf(false); private set
    private var job: Job? = null

    fun start() {
        job?.cancel()
        devices.clear(); scanning = true
        job = scope.launch {
            val me = withContext(Dispatchers.IO) { lanAddress() }
            noWifi = me == null
            if (me != null) coroutineScope {
                val net = me.substringBeforeLast('.')
                val own = ownAddresses()
                (1..254).map { "$net.$it" }.filter { it !in own }.map { ip ->
                    async(Dispatchers.IO.limitedParallelism(64)) { if (probe(ip)) withContext(Dispatchers.Main) { devices.add(AdbTv("安卓电视", ip)) } }
                }.awaitAll()
            }
            scanning = false
        }
    }

    fun stop() { job?.cancel(); scanning = false }

    /** 手机自己可能同时有好几个地址，都不算电视 */
    private fun ownAddresses(): Set<String?> = try {
        java.net.NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }.map { it.hostAddress }.toSet()
    } catch (_: Exception) { emptySet() }

    private fun probe(ip: String): Boolean = try { Socket().use { it.connect(InetSocketAddress(ip, 5555), 1200); true } } catch (_: IOException) { false }

    /** Wi-Fi / 网线那一路的本机 IPv4（开着代理、走着流量时默认网络不是它，所以逐个找） */
    @Suppress("DEPRECATION")
    private fun lanAddress(): String? {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        return cm.allNetworks.firstNotNullOfOrNull { n ->
            val c = cm.getNetworkCapabilities(n) ?: return@firstNotNullOfOrNull null
            if (c.hasTransport(NetworkCapabilities.TRANSPORT_VPN) || !(c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) null
            else cm.getLinkProperties(n)?.linkAddresses?.map { it.address }?.firstOrNull { it is Inet4Address && !it.isLinkLocalAddress }?.hostAddress
        }
    }
}

/** 最近连过的 5 台 */
object AdbRecent {
    private const val KEY = "tv_adb_recent_v1"
    fun load(): List<AdbTv> = try {
        JSONArray(App.prefs().getString(KEY, "[]")).let { a -> List(a.length()) { i -> a.getJSONObject(i).let { AdbTv(it.getString("name"), it.getString("host"), it.getInt("port")) } } }
    } catch (_: Exception) { emptyList() }
    fun remember(tv: AdbTv) {
        val a = JSONArray()
        (listOf(tv) + load().filter { it.id != tv.id }).take(5).forEach { a.put(JSONObject().put("name", it.name).put("host", it.host).put("port", it.port)) }
        App.prefs().edit().putString(KEY, a.toString()).apply()
    }
}

/** 能装到电视上的应用。[manifest] 有值就跟随发布地址取最新版，没有就用 [release]（和 latest.json 同样的字段） */
data class TvApp(val id: String, val name: String, val summary: String, val pkg: String, val icon: String, val manifest: String, val release: JSONObject?)

/** 官网后台（oneduo.app/tvapps-admin/）管的清单，同 iOS DTVCatalog。读不到用上次的，从没读到过用内置的 */
object TvCatalog {
    private const val KEY = "tv_catalog_v1"
    private const val URL = "https://oneduo.app/api/tvapps?for=guoduo"
    private val BUILT_IN = listOf(TvApp("guoduo", "果多 TV", "用遥控器看短剧", "me.rrmm.guoduo.tv", "", "https://dl.oneduo.app/guoduo/tv/latest.json", null))
    // 包名要拼进发给电视的命令，只认标准写法
    private val PKG = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
    private val ID = Regex("[a-z0-9]{2,40}")

    suspend fun load(): List<TvApp> = try {
        val raw = siteJson(URL) ?: throw IOException("HTTP 404")
        parse(raw).also { App.prefs().edit().putString(KEY, raw).apply() }
    } catch (e: CancellationException) { throw e } catch (e: Exception) {
        Log.i("GuoDuo", "电视应用清单没读到，用上次的：${e.message}")
        try { App.prefs().getString(KEY, null)?.let(::parse) } catch (_: Exception) { null } ?: BUILT_IN
    }

    private fun parse(raw: String): List<TvApp> {
        val a = JSONObject(raw).getJSONArray("items")
        return List(a.length()) { i -> a.getJSONObject(i).let { TvApp(it.text("id"), it.text("name"), it.text("summary"), it.text("package"), it.text("icon"), it.text("manifest"), it.optJSONObject("release")) } }
            .filter { PKG.matches(it.pkg) && ID.matches(it.id) && (it.manifest.isNotEmpty() || it.release != null) }
    }
}

/** 「安装到电视」整条流程：连电视 → 等授权 → 下载安装包并校验 → 推过去装 → 打开 */
class TvInstaller(private val context: Context, private val scope: CoroutineScope) {
    sealed interface Phase {
        data object Idle : Phase
        data object Connecting : Phase
        data object Approving : Phase
        data class Downloading(val p: Float) : Phase
        data class Installing(val p: Float) : Phase
        data object Done : Phase
        data class Failed(val why: String) : Phase
    }

    var phase by mutableStateOf<Phase>(Phase.Idle); private set
    var title by mutableStateOf(""); private set
    var before by mutableStateOf<String?>(null); private set
    var version by mutableStateOf(""); private set
    /** 安装包多大，下载时显示下了多少 */
    var size by mutableStateOf(0L); private set
    var launched by mutableStateOf(false); private set
    val busy get() = when (phase) { Phase.Idle, Phase.Done, is Phase.Failed -> false; else -> true }
    private var job: Job? = null
    @Volatile private var session: AdbSession? = null

    fun reset() { if (!busy) phase = Phase.Idle }

    fun cancel() { job?.cancel(); session?.close(); phase = Phase.Idle }

    fun start(tv: AdbTv, app: TvApp) {
        if (busy) return
        phase = Phase.Connecting; title = ""; before = null; version = ""; launched = false
        job = scope.launch {
            val s = AdbSession(tv.host, tv.port)
            session = s
            // 进度从 IO 线程回来；已经取消的不再改界面
            fun show(p: Phase) { launch(Dispatchers.Main) { if (busy) phase = p } }
            try {
                withContext(Dispatchers.IO) {
                    s.connect { show(Phase.Approving) }
                    val old = Regex("versionName=(\\S+)").find(s.shell("dumpsys package ${app.pkg} | grep versionName"))?.groupValues?.get(1)
                    withContext(Dispatchers.Main) { title = s.title; before = old; phase = Phase.Downloading(0f) }
                    val apk = fetch(app, ::ensureActive) { show(Phase.Downloading(it)) }
                    withContext(Dispatchers.Main) { phase = Phase.Installing(0f) }
                    s.install(apk) { ensureActive(); show(Phase.Installing(it)) }
                    AdbRecent.remember(tv.copy(name = s.title.ifEmpty { tv.name }))
                    // 顺手打开（先按电视应用，没有电视入口的按普通应用）；打不开不算安装失败
                    val open = listOf("LEANBACK_LAUNCHER", "LAUNCHER").any { try { "Events injected" in s.shell("monkey -p ${app.pkg} -c android.intent.category.$it --pct-syskeys 0 1") } catch (_: IOException) { false } }
                    withContext(Dispatchers.Main) { launched = open }
                }
                phase = Phase.Done
                Log.i("GuoDuo", "装电视 完成 ${app.name} ${s.title} ${before ?: "新装"} → $version 打开=$launched")
            } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                Log.i("GuoDuo", "装电视 失败 ${e.javaClass.simpleName}: ${e.message}")
                ensureActive()
                phase = Phase.Failed(if (e is AdbError) e.message.orEmpty() else "出错了：${e.message ?: e.javaClass.simpleName}")
            } finally { s.close(); session = null }
        }
    }

    private suspend fun fetch(app: TvApp, alive: () -> Unit, progress: (Float) -> Unit): File {
        val m = try { if (app.manifest.isEmpty()) app.release else siteJson(app.manifest)?.let { JSONObject(it) } } catch (e: CancellationException) { throw e } catch (_: Exception) { throw AdbError("获取${app.name}安装包信息失败，请检查手机网络") }
            ?: throw AdbError("${app.name}安装包还没有发布，请稍后再试")
        val ver = m.text("version"); val url = m.text("url"); val sha = m.text("sha256").lowercase(); val size = m.optLong("size")
        if (!url.startsWith("https://") || sha.length != 64 || size <= 0) throw AdbError("${app.name}安装包信息不完整，请稍后再试")
        withContext(Dispatchers.Main) { version = ver; this@TvInstaller.size = size }
        val dir = File(context.cacheDir, "tv").apply { mkdirs() }
        val out = File(dir, "${app.id}-tv-$sha.apk")
        dir.listFiles()?.forEach { if (it != out) it.delete() }
        if (out.isFile && out.length() == size && digest(out) == sha) { progress(1f); return out }
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000; c.readTimeout = 20_000
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            var got = 0L; var tick = 0L
            c.inputStream.use { i -> out.outputStream().use { o ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    alive()
                    val n = i.read(buf); if (n <= 0) break
                    o.write(buf, 0, n); got += n
                    if (got - tick > size / 100) { tick = got; progress((got.toFloat() / size).coerceAtMost(1f)) }
                }
            } }
        } catch (_: IOException) { out.delete(); throw AdbError("下载${app.name}安装包失败，请检查手机网络") } finally { c.disconnect() }
        if (out.length() != size || digest(out) != sha) { out.delete(); throw AdbError("安装包校验没通过，请重试") }
        progress(1f)
        return out
    }

    private fun digest(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n <= 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
