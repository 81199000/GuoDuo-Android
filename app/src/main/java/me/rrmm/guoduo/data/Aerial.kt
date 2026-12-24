package me.rrmm.guoduo.data

import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL

/** 给人看的失败原因，message 直接显示 */
open class TvFailure(message: String) : IOException(message)

/** 小 HTTP 工具：自己跟跳转（系统那套不跟 https → http），阻塞调用，在 IO 线程上用 */
internal object Http {
    fun open(url: String, ua: String? = null, direct: Boolean = false, timeout: Int = 30_000): HttpURLConnection {
        val u = URL(url)
        val c = (if (direct) u.openConnection(Proxy.NO_PROXY) else u.openConnection()) as HttpURLConnection
        c.connectTimeout = minOf(timeout, 12_000); c.readTimeout = timeout; c.useCaches = false
        c.instanceFollowRedirects = false
        if (ua != null) c.setRequestProperty("User-Agent", ua)
        return c
    }

    /** [stop] 对每个要去的地址先看一眼，返回 true 就停下、返回 null */
    fun get(url: String, ua: String? = null, stop: (String) -> Boolean = { false }): HttpURLConnection? {
        var at = url
        repeat(8) {
            if (stop(at)) return null
            val c = open(at, ua)
            val code = try { c.responseCode } catch (e: IOException) { c.disconnect(); throw e }
            if (code !in 301..308 || code == 304) return c
            val to = c.getHeaderField("Location")
            c.disconnect()
            at = URL(URL(at), to ?: throw IOException("no location")).toString()
        }
        throw IOException("too many redirects")
    }

    fun text(url: String, ua: String? = null): String {
        val c = get(url, ua) ?: throw IOException("stopped")
        try { if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}"); return c.inputStream.use { it.readBytes().decodeToString() } } finally { c.disconnect() }
    }

    /** 下到 [out]；没下完整就删掉并抛错 */
    fun download(url: String, out: File, ua: String? = null, alive: () -> Unit, progress: (Float) -> Unit) {
        val c = get(url, ua) ?: throw IOException("stopped")
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val all = c.contentLengthLong
            var got = 0L; var tick = 0L
            c.inputStream.use { i -> out.outputStream().use { o ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    alive()
                    val n = i.read(buf); if (n < 0) break
                    o.write(buf, 0, n); got += n
                    if (all > 0 && got - tick > all / 100) { tick = got; progress((got.toFloat() / all).coerceAtMost(1f)) }
                }
            } }
            if (all > 0 && got != all) throw IOException("short read")
            progress(1f)
        } catch (e: Throwable) { out.delete(); throw e } finally { c.disconnect() }
    }
}

/**
 * 电视桌面 Aerial（github.com/pengchujin/aerial-tv，MIT）：取官方最新安装包、装到电视、设为默认桌面、恢复原桌面（照 iOS HGAerial）。
 * 果多不打包也不改动它：每次从官网下载，验过官方签名才推给电视。设置 / 恢复步骤对应官方 tools/install.sh、tools/restore.sh，
 * 存在电视上的备份键名也和官方、和 iOS 版一致，几边可以互相还原。
 */
object Aerial {
    const val PACKAGE = "app.orchard.tv"
    const val LITE = "app.orchard.tv.lite"
    const val ACTIVITY = "app.orchard.tv/.MainActivity"
    const val GUARD = "app.orchard.tv/app.orchard.tv.guard.HomeGuardService"
    const val LISTENER = "app.orchard.tv/app.orchard.tv.guard.RevivalListener"
    /** 官方签名证书（2.35 的 standard / guard 和 Lite 1.55 都是这一张） */
    private const val CERT = "e08962dceaab534210f4725ecb71e3d0906d60dc9da9f2c5fa3b1759874d6685"

    enum class Flavor(val id: String, val pkg: String) { Standard("standard", PACKAGE), Guard("guard", PACKAGE), Lite("lite", LITE) }

    /** 安卓 4.x 用 Lite；红米投影 mt5873 装声明了桌面的版本会卡开机（官方 #684），用 guard；其余 standard */
    fun flavor(sdk: Int, model: String) = if (sdk in 1..20) Flavor.Lite else if (model == "mt5873") Flavor.Guard else Flavor.Standard

    /** 官网公布的最新版本号，如 `2.35` */
    fun latestVersion(): String {
        fun clean(s: String): String? = s.trim().trimStart('v').takeIf { v -> v.isNotEmpty() && v.length < 16 && v.all { it in '0'..'9' || it == '.' } }
        try { clean(Http.text("https://aerial.qust.me/download/version.txt"))?.let { return it } } catch (_: IOException) { }
        try { clean(JSONObject(Http.text("https://api.github.com/repos/pengchujin/aerial-tv/releases/latest", "GuoDuo")).optString("tag_name"))?.let { return it } } catch (_: Exception) { }
        throw TvFailure("获取 Aerial 最新版本失败，请检查手机网络")
    }

    /** 官网下载，不行再用 GitHub；每次（包括用缓存）都验官方签名 */
    fun fetch(cacheDir: File, flavor: Flavor, version: String, alive: () -> Unit, progress: (Float) -> Unit): File {
        val dir = File(cacheDir, "aerial").apply { mkdirs() }
        val name = "aerial-${flavor.id}"
        val out = File(dir, "$name-$version.apk")
        if (out.isFile && ApkVerify.ok(out, CERT)) { progress(1f); return out }
        var refused = false
        val tmp = File(dir, "$name.part")
        for (base in listOf("https://aerial.qust.me/download", "https://github.com/pengchujin/aerial-tv/releases/latest/download")) {
            alive()
            try { Http.download("$base/$name.apk", tmp, alive = alive, progress = progress) } catch (_: IOException) { continue }
            if (!ApkVerify.ok(tmp, CERT)) { refused = true; tmp.delete(); continue }
            dir.listFiles()?.forEach { if (it != tmp && it.name.startsWith("$name-")) it.delete() }    // 旧版本
            if (!tmp.renameTo(out)) throw TvFailure("手机存储空间不足")
            return out
        }
        throw TvFailure(if (refused) "下载到的安装包不是 Aerial 官方签名，已停止安装" else "下载 Aerial 失败，请检查手机网络后重试")
    }
}

data class AerialStatus(
    val sdk: Int, val model: String,
    /** 装着的版本（`2.35`、`2.35-guard`），null = 没装 */
    val installed: String?, val lite: Boolean,
    /** 系统默认桌面的组件名 */
    val home: String,
    /** 桌面守护（无障碍服务）正在运行 */
    val guardOn: Boolean,
) {
    val isHome get() = home.startsWith(Aerial.PACKAGE + "/") || home.startsWith(Aerial.LITE + "/")
    val takenOver get() = installed != null && (isHome || guardOn)
}

/** 装 / 设为桌面 / 恢复。全是阻塞调用 */
class AerialSetup(private val s: AdbSession, private val cacheDir: File) {
    /** Home：系统认了；Guard：系统锁死自家桌面，靠桌面守护切回来；Choose：Lite，要用户在电视上按主页键自己选 */
    enum class Takeover { Home, Guard, Choose }

    private fun sh(cmd: String, timeoutMs: Int = 20_000) = s.shell(cmd, timeoutMs).replace("\r", "").trim()
    private fun has(pkg: String) = "package:" in sh("pm path $pkg")
    private fun setting(ns: String, key: String) = sh("settings get $ns $key").let { if (it == "null") "" else it }
    private fun put(ns: String, key: String, v: String) { sh("settings put $ns $key ${quote(v)}") }
    private fun putOrDelete(key: String, v: String) { if (v.isEmpty()) sh("settings delete secure $key") else put("secure", key, v) }

    private fun resolveHome(): String =
        sh("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME -c android.intent.category.DEFAULT")
            .lines().last().trim().takeIf { "/" in it && " " !in it }.orEmpty()

    private fun guardBound() = sh("dumpsys accessibility | grep label=").let { "label=Aerial" in it || "label=app.orchard.tv" in it }
    private fun waitGuard(seconds: Int): Boolean { repeat(seconds) { Thread.sleep(1000); if (guardBound()) return true }; return false }

    private fun version(pkg: String): String? =
        if (!has(pkg)) null else sh("dumpsys package $pkg | grep versionName").substringAfter("versionName=", "").takeWhile { !it.isWhitespace() }

    fun status(): AerialStatus {
        val full = version(Aerial.PACKAGE)
        val lite = if (full == null) version(Aerial.LITE) else null
        return AerialStatus(
            sdk = sh("getprop ro.build.version.sdk").toIntOrNull() ?: 0, model = sh("getprop ro.product.model"),
            installed = full ?: lite, lite = lite != null, home = resolveHome(), guardOn = full != null && guardBound(),
        )
    }

    /** 装官方最新版并打开。只装，不动默认桌面。返回装好后电视上的版本 */
    fun install(st: AerialStatus, latest: String, alive: () -> Unit, onDownload: (Float) -> Unit, onPush: (Float) -> Unit): String {
        var flavor = Aerial.flavor(st.sdk, st.model)
        // 原来装的是 guard 版就继续用 guard
        if (flavor == Aerial.Flavor.Standard && st.installed?.endsWith("-guard") == true) flavor = Aerial.Flavor.Guard
        fun push(f: Aerial.Flavor) = s.installRaw(Aerial.fetch(cacheDir, f, latest, alive, onDownload), onPush)
        var out = push(flavor)
        if ("Success" !in out && flavor == Aerial.Flavor.Standard && refusesLaunchers(out)) { flavor = Aerial.Flavor.Guard; out = push(flavor) }
        if ("Success" !in out) throw TvFailure(
            if (refusesLaunchers(out)) "这台电视不允许从手机安装桌面类应用（TCL 常见）。可以把安装包拷到 U 盘，用电视的文件管理器安装"
            else AdbSession.friendly(out, "Aerial"),
        )
        val v = version(flavor.pkg) ?: throw TvFailure("电视说装好了，但没找到 Aerial，请重试")
        launch(flavor.pkg)
        return v
    }

    private fun refusesLaunchers(out: String) = "VERIFICATION_FAILURE" in out || "has be disabled from pm" in out
    private fun launch(pkg: String) { sh("am start -W -n ${if (pkg == Aerial.LITE) "$pkg/.HomeActivity" else Aerial.ACTIVITY}", 30_000) }

    /** 提前编译，电视上更流畅；要几十秒，不支持就算了 */
    fun optimize() { Thread.sleep(5000); sh("cmd package compile -m speed -f ${Aerial.PACKAGE}", 150_000) }

    private fun grant() {
        val p = Aerial.PACKAGE
        sh("pm grant $p android.permission.WRITE_SECURE_SETTINGS")
        for (op in OPS) sh("appops set $p $op allow")    // 有些只有特定品牌才认，不认就返回报错文字，不影响
        sh("cmd notification allow_listener ${Aerial.LISTENER}")
        val list = setting("secure", "enabled_notification_listeners")   // 安卓 6 / 7 没有 cmd
        if (Aerial.LISTENER !in list) put("secure", "enabled_notification_listeners", adding(Aerial.LISTENER, list))
    }

    fun takeOver(): Takeover {
        val st = status()
        val v = st.installed ?: throw TvFailure("电视上还没装 Aerial，请先安装")
        if (st.lite) { launch(Aerial.LITE); return Takeover.Choose }
        grant()
        if (has("com.tcl.ttvs")) {
            // TCL：开机直接进哪个 App
            val app = setting("system", "boot_app_componentname")
            if (app != Aerial.ACTIVITY) {
                val mode = setting("system", "boot_app_mode")
                put("global", "aerial_boot_app_componentname", app.ifEmpty { "none" })
                put("global", "aerial_boot_app_mode", mode.ifEmpty { "none" })
                if (mode.isEmpty()) put("system", "boot_app_mode", "boot_launcher")
                put("system", "boot_app_componentname", Aerial.ACTIVITY)
            }
        }
        launch(Aerial.PACKAGE)

        if (!v.endsWith("-guard")) {
            val vidaa = has("com.jamdeo.tv.vod")
            // 海信：主页键 / 开机打开哪个桌面写在系统属性里
            val vt = sh("getprop persist.vt.use_home_pkg").ifEmpty { if (vidaa) "-" else "" }
            if (vt.isNotEmpty() && vt != Aerial.PACKAGE) {
                put("global", "aerial_vt_home_pkg", vt)
                sh("setprop persist.vt.use_home_pkg ${Aerial.PACKAGE}")
            }
            if (vidaa && st.sdk >= 30 && sh("getprop persist.sys.boot.source_pkg").isEmpty()) {
                put("global", "aerial_boot_source_pkg", "-")
                sh("setprop persist.sys.boot.source_pkg ${Aerial.PACKAGE}")
            }
            // 小米不走这条：有的固件认了之后按电源键不能待机（官方 #848），直接用桌面守护
            if (!has("com.mitv.tvhome")) {
                if (st.home.isNotEmpty() && !st.isHome) put("global", PREVIOUS_HOME, st.home)
                if ("role-ok" !in sh("cmd role add-role-holder --user 0 android.app.role.HOME ${Aerial.PACKAGE} && echo role-ok")) sh("cmd package set-home-activity --user 0 ${Aerial.ACTIVITY}")
            }
            if (resolveHome().startsWith(Aerial.PACKAGE + "/")) return Takeover.Home
        }

        put("secure", "enabled_accessibility_services", adding(Aerial.GUARD, setting("secure", "enabled_accessibility_services")))
        put("secure", "accessibility_enabled", "1")
        if (waitGuard(6)) return Takeover.Guard
        sh("am force-stop ${Aerial.PACKAGE}")
        Thread.sleep(3000)
        launch(Aerial.PACKAGE)
        if (waitGuard(8)) return Takeover.Guard
        throw TvFailure("Aerial 已打开，但电视没有启动它的桌面守护。请到电视的安全 / 自启动 / 无障碍管理里允许 Aerial，再点一次「设为默认桌面」")
    }

    /** 把桌面还给电视；[uninstall] 顺便卸载。返回恢复后的默认桌面组件名 */
    fun restore(uninstall: Boolean): String {
        val p = Aerial.PACKAGE
        if (has(p)) {
            // 先收回 Aerial 自己打开守护的能力，不然它会马上再打开
            sh("am broadcast -a $p.CONFIG -n $p/.guard.ConfigReceiver --ez keep_adb false --ez own_screensaver false")
            sh("cmd notification disallow_listener ${Aerial.LISTENER}")
            val l = setting("secure", "enabled_notification_listeners")
            if (Aerial.LISTENER in l) putOrDelete("enabled_notification_listeners", removing(listOf(Aerial.LISTENER), l))
            sh("pm revoke $p android.permission.WRITE_SECURE_SETTINGS")
            for (op in OPS) sh("appops set $p $op default")
            sh("am force-stop $p")
        }
        if (setting("secure", "screensaver_components").startsWith("$p/")) put("secure", "screensaver_components", setting("secure", "screensaver_default_component"))
        val cur = setting("secure", "enabled_accessibility_services")
        val rest = removing(listOf(Aerial.GUARD, "$p/.guard.HomeGuardService"), cur)
        if (rest != cur) putOrDelete("enabled_accessibility_services", rest)

        // TCL 开机项
        val bootApp = setting("global", "aerial_boot_app_componentname")
        if (bootApp.isNotEmpty()) {
            val mode = setting("global", "aerial_boot_app_mode")
            put("system", "boot_app_componentname", if (bootApp == "none") "" else bootApp)
            put("system", "boot_app_mode", if (mode == "none") "" else mode)
            sh("settings delete global aerial_boot_app_componentname; settings delete global aerial_boot_app_mode")
        } else if (setting("system", "boot_app_componentname") == Aerial.ACTIVITY) put("system", "boot_app_componentname", "")
        // 海信系统属性
        if (setting("global", "aerial_boot_source_pkg") == "-") sh("setprop persist.sys.boot.source_pkg ''; settings delete global aerial_boot_source_pkg")
        val vt = setting("global", "aerial_vt_home_pkg")
        if (vt.isNotEmpty()) sh("setprop persist.vt.use_home_pkg ${if (vt == "-") "''" else quote(vt)}; settings delete global aerial_vt_home_pkg")
        else if (sh("getprop persist.vt.use_home_pkg") == p && has("com.jamdeo.tv.vod")) sh("setprop persist.vt.use_home_pkg com.jamdeo.tv.vod")

        // 默认桌面还给原来那个
        sh("cmd role remove-role-holder --user 0 android.app.role.HOME $p")
        val previous = setting("global", PREVIOUS_HOME)
        if (previous.isNotEmpty()) {
            if (resolveHome() != previous) sh("cmd package set-home-activity --user 0 ${quote(previous)}")
            sh("settings delete global $PREVIOUS_HOME")
        }
        if (has("com.mitv.tvhome") && resolveHome().startsWith("$p/")) sh("cmd package set-home-activity --user 0 com.mitv.tvhome/.MainActivityUserMode")
        if (uninstall) for (pkg in listOf(p, Aerial.LITE)) if (has(pkg)) {
            val out = sh("pm uninstall $pkg", 60_000)
            if ("Success" !in out) throw TvFailure("原桌面已恢复，但卸载 Aerial 失败：${out.take(80)}")
        }
        sh("input keyevent 3")
        return resolveHome()
    }

    private companion object {
        const val PREVIOUS_HOME = "guoduo_previous_home"
        val OPS = listOf("SYSTEM_ALERT_WINDOW", "REQUEST_INSTALL_PACKAGES", "GET_USAGE_STATS", "android:get_usage_stats", "ACCESS_RESTRICTED_SETTINGS",
            "APP_AUTO_START", "APP_ASSOC_START", "AUTO_START", "ASSOC_START")
        fun quote(v: String) = "'" + v.replace("'", "'\\''") + "'"
        /** 冒号分隔的组件列表：加一项（已有就不动）/ 去掉几项，其他 App 的一项不丢 */
        fun adding(item: String, list: String) = list.split(":").filter { it.isNotEmpty() }.let { if (item in it) it else it + item }.joinToString(":")
        fun removing(items: List<String>, list: String) = list.split(":").filter { it.isNotEmpty() && it !in items }.joinToString(":")
    }
}
