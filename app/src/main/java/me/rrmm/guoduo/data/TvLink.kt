package me.rrmm.guoduo.data

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateListOf
import ink.pengfei.lvguo.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** 一台装了果多 TV 的电视 */
data class RemoteTv(val id: String, val name: String, val host: String, val port: Int)

class TvError(message: String, val needPassword: Boolean = false) : IOException(message)

/** 绑过的电视。名字、地址、令牌都只存在本机（应用私有目录，不参与备份） */
object TvStore {
    private const val KEY = "tv_devices"
    val devices = mutableStateListOf<RemoteTv>()

    init {
        try {
            val arr = JSONArray(App.prefs().getString(KEY, "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                devices.add(RemoteTv(o.optString("id"), o.optString("name"), o.optString("host"), o.optInt("port", 8765)))
            }
        } catch (_: Exception) { }
    }

    private fun save() {
        val arr = JSONArray()
        devices.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name).put("host", it.host).put("port", it.port)) }
        App.prefs().edit().putString(KEY, arr.toString()).apply()
    }

    fun remember(tv: RemoteTv) {
        val i = devices.indexOfFirst { it.id == tv.id }
        if (i >= 0) devices[i] = tv else devices.add(tv)
        save()
    }

    fun forget(tv: RemoteTv) {
        devices.removeAll { it.id == tv.id }
        App.prefs().edit().remove("tv_token_${tv.id}").apply()
        save()
    }

    fun token(id: String): String? = App.prefs().getString("tv_token_$id", null)
    fun setToken(id: String, token: String) = App.prefs().edit().putString("tv_token_$id", token).apply()
}

/**
 * 果多 TV 的局域网接口（电视端已有，不改电视）：
 *   GET  /api/pair/info                公开：电视名 / 要不要密码 / 这台手机绑过没有
 *   POST /api/pair/bind {device,password?} → {token}，以后带 Authorization: Bearer
 *   POST /api/play {id,index,cover}    电视开播某部第 index 集（0 起）
 *   GET  /api/status                   正在播什么、进度
 *   POST /api/control {action,position,version}
 */
private class TvRemote(private val tv: RemoteTv) {
    fun call(path: String, body: JSONObject? = null, timeoutMs: Int = 6000): JSONObject {
        val conn = URL("http://${tv.host}:${tv.port}$path").openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = minOf(timeoutMs, 4000); conn.readTimeout = timeoutMs
            TvStore.token(tv.id)?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
            val code: Int
            val text: String
            try {
                if (body != null) {
                    conn.requestMethod = "POST"; conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.outputStream.use { it.write(body.toString().toByteArray()) }
                }
                code = conn.responseCode
                text = (if (code == 200) conn.inputStream else conn.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            } catch (e: IOException) {
                throw TvError("连不上电视：确认手机和电视在同一个 Wi-Fi，电视上的果多开着")
            }
            val obj = try { JSONObject(text) } catch (_: Exception) { JSONObject() }
            if (code == 200) return obj
            throw TvError(obj.optString("error").ifEmpty { "电视返回 $code" }, obj.optBoolean("needPassword"))
        } finally { conn.disconnect() }
    }
}

object TvLink {
    /** 「http://192.168.1.20:8765/#search」「192.168.1.20:8765」「192.168.1.20」都认 */
    fun parseAddress(raw: String): Pair<String, Int>? {
        var s = raw.trim()
        if (s.isEmpty()) return null
        if (!s.contains("://")) s = "http://$s"
        return try {
            val u = URL(s)
            if (u.host.isNullOrEmpty()) null else u.host to (if (u.port > 0) u.port else 8765)
        } catch (_: Exception) { null }
    }

    /** 连上并绑定一台电视。电视设了遥控密码而这里没给（或给错）时抛 needPassword */
    suspend fun connect(host: String, port: Int, password: String?): RemoteTv = withContext(Dispatchers.IO) {
        val info = TvRemote(RemoteTv("", "", host, port)).call("/api/pair/info", timeoutMs = 4000)
        if (info.optString("app") != "guoduo-tv") throw TvError("这个地址上不是果多 TV")
        if (!info.optBoolean("remoteOn", true)) throw TvError("电视上把手机遥控关了，先在电视的设置里打开")
        val tv = RemoteTv(info.optString("id").ifEmpty { "$host:$port" }, info.optString("name").ifEmpty { "果多 TV" }, host, port)
        val remote = TvRemote(tv)
        val bound = TvStore.token(tv.id) != null && remote.call("/api/pair/info", timeoutMs = 4000).optBoolean("bound")
        if (!bound) {
            val needs = info.optBoolean("needPassword")
            if (needs && password.isNullOrEmpty()) throw TvError("这台电视设了遥控密码", needPassword = true)
            val body = JSONObject().put("device", Build.MODEL ?: "安卓手机")
            if (!password.isNullOrEmpty()) body.put("password", password)
            val token = remote.call("/api/pair/bind", body).optString("token")
            if (token.isEmpty()) throw TvError("电视没有返回令牌")
            TvStore.setToken(tv.id, token)
        }
        android.util.Log.i("GuoDuo", "投电视 已连上 ${tv.name} ${tv.host}:${tv.port}")
        withContext(Dispatchers.Main) { TvStore.remember(tv) }
        tv
    }

    /** 遥控按键：up/down/left/right/ok/back/home/menu/mute/vol_up/vol_down */
    suspend fun key(tv: RemoteTv, k: String) = withContext(Dispatchers.IO) { TvRemote(tv).call("/api/remote/key", JSONObject().put("key", k)); Unit }

    /** 电视正在播什么（id 空 = 没在播） */
    suspend fun status(tv: RemoteTv): JSONObject = withContext(Dispatchers.IO) { TvRemote(tv).call("/api/status", timeoutMs = 4000) }

    suspend fun control(tv: RemoteTv, action: String, version: Int) = withContext(Dispatchers.IO) {
        TvRemote(tv).call("/api/control", JSONObject().put("action", action).put("version", version)); Unit
    }

    /** 手机 → 电视：电视开播同一集，等它起播后跳到手机的进度 */
    suspend fun handoff(tv: RemoteTv, seriesId: String, index: Int, cover: String, positionMs: Long) = withContext(Dispatchers.IO) {
        val remote = TvRemote(tv)
        remote.call("/api/play", JSONObject().put("id", seriesId).put("index", index).put("cover", cover), timeoutMs = 15000)
        var ready: JSONObject? = null
        for (i in 0 until 40) {
            delay(400)
            val s = try { remote.call("/api/status", timeoutMs = 4000) } catch (_: IOException) { null }
            if (s != null && s.optString("id") == seriesId && !s.optBoolean("loading") && s.optLong("duration") > 0) { ready = s; break }
        }
        val status = ready ?: throw TvError("电视已经开始播这一集，但进度没能接上")
        if (positionMs > 3000) remote.call("/api/control", JSONObject().put("action", "seek").put("position", positionMs).put("version", status.optInt("version")))
        android.util.Log.i("GuoDuo", "投电视 ${tv.name} 起播 第${index + 1}集 接进度=${positionMs / 1000}秒")
    }
}

/** 找同一个 Wi-Fi 里的果多 TV（电视用 `_guoduo._tcp` 广播自己） */
class TvBrowser(context: Context) {
    val found = mutableStateListOf<RemoteTv>()
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val main = Handler(Looper.getMainLooper())
    private var listener: NsdManager.DiscoveryListener? = null

    fun start() {
        val manager = nsd ?: return
        if (listener != null) return
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String?) {}
            override fun onDiscoveryStopped(type: String?) {}
            override fun onStartDiscoveryFailed(type: String?, code: Int) {}
            override fun onStopDiscoveryFailed(type: String?, code: Int) {}
            override fun onServiceLost(info: NsdServiceInfo?) {}
            override fun onServiceFound(info: NsdServiceInfo?) {
                if (info == null) return
                try {
                    @Suppress("DEPRECATION")
                    manager.resolveService(info, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(i: NsdServiceInfo?, code: Int) {}
                        override fun onServiceResolved(i: NsdServiceInfo?) {
                            @Suppress("DEPRECATION")
                            val host = i?.host?.hostAddress ?: return
                            val id = i.attributes?.get("id")?.toString(Charsets.UTF_8)?.takeIf { it.isNotEmpty() } ?: "$host:${i.port}"
                            val tv = RemoteTv(id, i.serviceName ?: "果多 TV", host, i.port)
                            main.post { if (found.none { it.id == tv.id }) found.add(tv) }
                        }
                    })
                } catch (_: Exception) { }
            }
        }
        try { manager.discoverServices("_guoduo._tcp", NsdManager.PROTOCOL_DNS_SD, l); listener = l } catch (_: Exception) { }
    }

    fun stop() {
        val l = listener ?: return
        listener = null
        try { nsd?.stopServiceDiscovery(l) } catch (_: Exception) { }
    }
}
