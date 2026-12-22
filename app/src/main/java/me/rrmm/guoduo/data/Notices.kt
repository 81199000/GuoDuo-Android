package me.rrmm.guoduo.data

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ink.pengfei.lvguo.App
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.rrmm.guoduo.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** 官网上的小 JSON：8 秒超时、不走缓存；404 返回 null */
internal suspend fun siteJson(url: String): String? = withContext(Dispatchers.IO) {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 8000; c.readTimeout = 8000; c.useCaches = false
        c.setRequestProperty("Accept", "application/json")
        c.setRequestProperty("User-Agent", "GuoDuo-Android/${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        when (val code = c.responseCode) {
            200 -> c.inputStream.use { it.readBytes().decodeToString() }
            404 -> null
            else -> throw IOException("HTTP $code")
        }
    } finally { c.disconnect() }
}

internal fun JSONObject.text(key: String): String = if (isNull(key)) "" else optString(key).trim()
internal fun JSONObject.strings(key: String): List<String> = optJSONArray(key)?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty()

data class Notice(val id: String, val title: String, val body: String, val date: String, val url: String, val action: String, val popup: Boolean)

/**
 * 统一通知，照 iOS 的 ODNotices：几个 App 共用一份 notices.json。
 * 新通知打开 App 时弹一次；设置 →「通知」看历史，未读有红点。
 */
object Notices {
    private const val URL_ = "https://dl.oneduo.app/oneduo/notices.json"
    private const val APP = "guoduo-android"
    /** 名单里写 guoduo 的是发给所有果多用户的，安卓版也收 */
    private const val FAMILY = "guoduo"
    private const val READ = "od_notice_read_v1"
    private const val SHOWN = "od_notice_shown_v1"
    private const val CACHE = "od_notice_cache_v1"
    private const val FETCHED = "od_notice_fetched_at"

    var items by mutableStateOf(emptyList<Notice>()); private set
    var popup by mutableStateOf<Notice?>(null); private set
    private var readIds by mutableStateOf(emptyList<String>())
    private var loaded = false
    private var loading = false

    val unread: Int get() = items.count { it.id !in readIds }
    fun isRead(n: Notice) = n.id in readIds

    private fun ids(key: String): List<String> = try {
        JSONArray(App.prefs().getString(key, "[]")).let { a -> List(a.length()) { a.getString(it) } }
    } catch (_: Throwable) { emptyList() }
    private fun save(key: String, v: List<String>) = App.prefs().edit().putString(key, JSONArray(v).toString()).apply()

    fun load() {
        if (loaded) return
        loaded = true
        readIds = ids(READ)
        App.prefs().getString(CACHE, null)?.let { try { items = parse(it) } catch (_: Throwable) { } }
    }

    fun markRead(n: Notice) = markRead(listOf(n.id))
    fun markAllRead() = markRead(items.map { it.id })
    private fun markRead(add: List<String>) {
        val fresh = add.filter { it !in readIds }
        if (fresh.isEmpty()) return
        readIds = (readIds + fresh).takeLast(300)
        save(READ, readIds)
    }

    /** 拉一次（最多 10 分钟一次，force 不限）；返回拉没拉成 */
    suspend fun refresh(force: Boolean = false): Boolean {
        load()
        val now = System.currentTimeMillis()
        if (loading || (!force && now - App.prefs().getLong(FETCHED, 0) in 0..600_000L)) return true
        loading = true
        return try {
            val raw = siteJson(URL_) ?: "{\"notices\":[]}"
            items = parse(raw)
            App.prefs().edit().putLong(FETCHED, now).putString(CACHE, raw).apply()
            true
        } catch (e: CancellationException) { throw e } catch (e: Throwable) {
            Log.i("GuoDuo", "通知 没拉到 ${e.javaClass.simpleName}: ${e.message}"); false
        } finally { loading = false }
    }

    /** 有该弹的（没弹过、没读过、没写不弹）就弹一条 */
    fun present() {
        if (popup != null) return
        val shown = ids(SHOWN)
        val n = items.firstOrNull { it.popup && it.id !in shown && it.id !in readIds } ?: return
        save(SHOWN, (shown + n.id).takeLast(300))
        popup = n
    }

    fun dismiss() { popup?.let { markRead(it) }; popup = null }

    private fun parse(raw: String): List<Notice> {
        val a = JSONObject(raw).optJSONArray("notices") ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { applies(it, BuildConfig.VERSION_NAME) }.map { o ->
            Notice(o.text("id"), o.text("title"), o.text("body"), o.text("date"), o.text("url"), o.text("action").ifEmpty { "去看看" }, o.optBoolean("popup", true))
        }.filter { it.id.isNotEmpty() && it.title.isNotEmpty() }
    }

    internal fun applies(o: JSONObject, version: String): Boolean {
        val apps = o.strings("apps")
        if (apps.isNotEmpty() && APP !in apps && FAMILY !in apps) return false
        val rules = o.optJSONObject("versions") ?: return true
        if (rules.has(APP)) return matches(rules.text(APP), version)
        // 只给 iOS 版限了版本号的，是说 iOS 那一版的事：两边版本号不是一回事，不拿来比
        return APP in apps || !rules.has(FAMILY)
    }

    /** "<2.3.0"、">=2.0 <3" 这样的条件，空格隔开的要同时满足 */
    internal fun matches(rule: String, version: String): Boolean = rule.split(" ").filter { it.isNotBlank() }.all { part ->
        val op = listOf("<=", ">=", "<", ">", "=").firstOrNull { part.startsWith(it) } ?: return@all true
        val c = compare(version, part.drop(op.length))
        when (op) { "<=" -> c <= 0; ">=" -> c >= 0; "<" -> c < 0; ">" -> c > 0; else -> c == 0 }
    }

    private fun compare(a: String, b: String): Int {
        fun parts(s: String) = s.trim('v', 'V', ' ').split(".").map { it.toIntOrNull() ?: 0 }
        val x = parts(a); val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 }).let { if (it != 0) return it }
        return 0
    }
}
