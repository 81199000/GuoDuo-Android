package me.rrmm.guoduo.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ink.pengfei.lvguo.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.UUID

/** 用户自己添加的直播源（m3u / m3u8 链接），同 iOS HGLiveSource。果多不自带任何源，列表只存在这台设备上。 */
data class LiveSource(val id: String, val name: String, val url: String) {
    val host: String get() = runCatching { URI(url).host }.getOrNull() ?: ""
}

data class LiveChannel(val name: String, val group: String, val logo: String?, val url: String, val userAgent: String?)

/** [skipped]：rtmp / rtsp / udp 之类放不了的，跳过并告诉用户有几条 */
class LivePlaylist(val channels: List<LiveChannel>, val groups: List<String>, val skipped: Int)

class SourceException(message: String) : Exception(message)

object M3u {
    fun parse(text: String, base: String, title: String): LivePlaylist {
        val body = text.trim().trimStart('\uFEFF')
        if (!body.startsWith("#EXTM3U") && !body.contains("#EXTINF")) throw SourceException("这个链接不是 m3u 直播源")
        // 贴进来的本身就是一路 HLS 流：当成只有一个台的源
        if (body.contains("#EXT-X-STREAM-INF") || body.contains("#EXT-X-TARGETDURATION"))
            return LivePlaylist(listOf(LiveChannel(title, "", null, base, null)), emptyList(), 0)
        val out = ArrayList<LiveChannel>(); val groups = LinkedHashSet<String>(); var skipped = 0
        var name: String? = null; var group = ""; var logo: String? = null; var agent: String? = null
        for (raw in body.lineSequence()) {
            val line = raw.trim()
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTINF") -> {
                    name = displayName(line); group = attribute("group-title", line) ?: ""
                    logo = attribute("tvg-logo", line); agent = attribute("http-user-agent", line)
                }
                line.startsWith("#EXTGRP:") -> if (group.isEmpty()) group = line.substring(8).trim()
                line.startsWith("#EXTVLCOPT:http-user-agent=") -> agent = line.substringAfter('=')
                line.startsWith("#") || name == null -> Unit
                else -> {
                    val url = runCatching { URL(URL(base), line.substringBefore('|')).toString() }.getOrNull()
                    if (url == null || !(url.startsWith("http://", true) || url.startsWith("https://", true))) skipped++
                    else {
                        // 多分组写法 "A;B"：取第一个
                        val g = group.substringBefore(';').trim()
                        out += LiveChannel(name.ifEmpty { "未命名" }, g, logo, url, agent)
                        if (g.isNotEmpty()) groups += g
                    }
                    name = null; group = ""; logo = null; agent = null
                }
            }
        }
        if (out.isEmpty()) throw SourceException(if (skipped > 0) "这个源里的 $skipped 个台都是不支持的格式" else "这个源里没有频道")
        return LivePlaylist(out, groups.toList(), skipped)
    }

    /** 台名在第一个引号外的逗号后面（属性值里也可能有逗号） */
    private fun displayName(line: String): String {
        var quoted = false
        line.forEachIndexed { i, c -> if (c == '"') quoted = !quoted else if (c == ',' && !quoted) return line.substring(i + 1).trim() }
        return line.substringAfterLast(',', "").trim()
    }

    private fun attribute(key: String, line: String): String? {
        val a = line.indexOf("$key=\"", ignoreCase = true).takeIf { it >= 0 } ?: return null
        val from = a + key.length + 2
        val b = line.indexOf('"', from).takeIf { it >= 0 } ?: return null
        return line.substring(from, b).trim().ifEmpty { null }
    }
}

object LiveStore {
    private const val KEY = "live_sources_v1"
    val sources = mutableStateListOf<LiveSource>()
    /** 这次打开 App 里试过放不出来的台（按地址记），列表里标灰 */
    var dead by mutableStateOf<Set<String>>(emptySet())
    private val cache = HashMap<String, LivePlaylist>()

    init {
        runCatching {
            val a = JSONArray(App.prefs().getString(KEY, "[]"))
            for (i in 0 until a.length()) a.getJSONObject(i).run { sources += LiveSource(getString("id"), getString("name"), getString("url")) }
        }
    }

    private fun save() {
        val a = JSONArray()
        sources.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("url", it.url)) }
        App.prefs().edit().putString(KEY, a.toString()).apply()
    }

    /** 先真的拉一遍、认得出频道才存 */
    suspend fun add(name: String, url: String) {
        val address = url.trim()
        val u = runCatching { URI(address) }.getOrNull()
        val host = u?.host
        if (host == null || u.scheme?.lowercase() !in setOf("http", "https")) throw SourceException("链接不对，要以 http:// 或 https:// 开头")
        val file = (u.path ?: "").substringAfterLast('/').substringBeforeLast('.')
        val s = LiveSource(UUID.randomUUID().toString(), name.trim().ifEmpty { file.ifEmpty { host } }, address)
        val list = fetch(s)
        sources.removeAll { it.url == address }
        sources += s; cache[s.id] = list; save()
    }

    fun remove(s: LiveSource) { sources.removeAll { it.id == s.id }; cache.remove(s.id); save() }

    fun cached(s: LiveSource): LivePlaylist? = cache[s.id]
    suspend fun playlist(s: LiveSource, refresh: Boolean): LivePlaylist =
        cache[s.id]?.takeIf { !refresh } ?: fetch(s).also { cache[s.id] = it }

    private suspend fun fetch(s: LiveSource): LivePlaylist = withContext(Dispatchers.IO) {
        var at = URL(s.url)
        // 系统的连接不跨 http / https 跳转，自己跟
        repeat(6) {
            val c = at.openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 15_000; c.readTimeout = 25_000; c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36")
                val code = c.responseCode
                val to = c.getHeaderField("Location")
                if (code in 300..399 && to != null) { at = URL(at, to); return@repeat }
                if (code !in 200..299) throw SourceException("直播源打不开（$code）")
                return@withContext M3u.parse(decode(c.inputStream.use { it.readBytes() }), at.toString(), s.name)
            } finally { c.disconnect() }
        }
        throw SourceException("直播源跳转次数太多")
    }

    private fun decode(b: ByteArray): String =
        try { Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString() }
        catch (_: java.nio.charset.CharacterCodingException) { String(b, charset("GB18030")) }
}
