package me.rrmm.guoduo.data

import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ink.pengfei.lvguo.App
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rrmm.guoduo.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.UUID

/** 家里 NAS 上的 Jellyfin 影库，同 iOS HGJellyfin。登录凭证只存在 App 私有目录（不参与备份），密码不保存。 */
data class NasAccount(val base: String, val server: String, val userId: String, val userName: String, val token: String)

data class NasItem(
    val id: String, val title: String, val type: String, val collection: String?, val year: Int, val durationMs: Long,
    val positionMs: Long, val played: Boolean, val imageTag: String?, val series: String?, val season: Int, val number: Int,
    /** 封面宽高比，0 = 不知道 */
    val aspect: Float = 0f,
) {
    val isSeries get() = type == "Series"
    val subtitle: String get() =
        if (type == "Episode") listOfNotNull(series, if (number > 0) "第 $number 集" else null).joinToString(" · ")
        else listOfNotNull(if (year > 0) "$year" else null, if (durationMs >= 60_000) "${durationMs / 60_000} 分钟" else null).joinToString(" · ")
}

class NasPage(val items: List<NasItem>, val total: Int)

/** 一次播放：地址 + 回报进度要用的几个编号 */
class NasPlay(val url: String, val itemId: String, val sourceId: String, val session: String, val direct: Boolean)

class NasHttp(val code: Int) : Exception("Jellyfin 返回错误（$code）")

object Jellyfin {
    private const val KEY = "jellyfin_account_v1"
    private const val DEVICE = "jellyfin_device_v1"
    const val ADDRESS = "jellyfin_address"
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    var account by mutableStateOf(runCatching {
        JSONObject(App.prefs().getString(KEY, null)!!).run { NasAccount(getString("base"), getString("server"), getString("userId"), getString("userName"), getString("token")) }
    }.getOrNull())
        private set

    // MARK: 连接

    /** 补全协议和默认端口；填了路径（反向代理）就原样保留 */
    fun normalize(raw: String): String? {
        var s = raw.trim().trimEnd('/')
        if (s.isEmpty()) return null
        val bare = !s.contains("://")
        if (bare) s = "http://$s"
        val u = runCatching { URI(s) }.getOrNull() ?: return null
        val host = u.host ?: return null
        if (u.scheme !in setOf("http", "https")) return null
        val port = if (u.port > 0) ":${u.port}" else if (bare) ":8096" else ""
        return "${u.scheme}://$host$port${u.path ?: ""}"
    }

    class Quick(val base: String, val server: String, val secret: String, val code: String)

    internal suspend fun probe(raw: String): Pair<String, String> {
        val base = normalize(raw) ?: throw SourceException("地址不对，例如 192.168.1.10:8096")
        val d = try { JSONObject(send(base, "/System/Info/Public", null)) }
        catch (_: NasHttp) { throw SourceException("这个地址上没找到 Jellyfin") }
        catch (_: org.json.JSONException) { throw SourceException("这个地址上没找到 Jellyfin") }
        if (d.optString("Id").isEmpty()) throw SourceException("这个地址上没找到 Jellyfin")
        return base to d.optString("ServerName", "Jellyfin")
    }

    private fun store(text: String, base: String, server: String) {
        val d = JSONObject(text); val u = d.getJSONObject("User")
        val a = NasAccount(base, server, u.getString("Id"), u.optString("Name"), d.getString("AccessToken"))
        App.prefs().edit().putString(KEY, JSONObject().put("base", a.base).put("server", a.server).put("userId", a.userId)
            .put("userName", a.userName).put("token", a.token).toString()).apply()
        account = a
    }

    suspend fun signIn(raw: String, user: String, password: String) {
        val (base, name) = probe(raw)
        val r = try { send(base, "/Users/AuthenticateByName", null, JSONObject().put("Username", user).put("Pw", password)) }
        catch (e: NasHttp) { throw if (e.code == 401) SourceException("用户名或密码不对") else e }
        store(r, base, name)
    }

    suspend fun quickStart(raw: String): Quick {
        val (base, name) = probe(raw)
        val d = try { JSONObject(send(base, "/QuickConnect/Initiate", null, JSONObject())) }
        catch (_: NasHttp) { throw SourceException("这台 Jellyfin 没开「快速连接」，请用密码登录") }
        return Quick(base, name, d.getString("Secret"), d.getString("Code"))
    }

    /** true = 已在别的设备上批准并登录好 */
    suspend fun quickPoll(q: Quick): Boolean {
        val d = JSONObject(send(q.base, "/QuickConnect/Connect?secret=${Uri.encode(q.secret)}", null))
        if (!d.optBoolean("Authenticated")) return false
        store(send(q.base, "/Users/AuthenticateWithQuickConnect", null, JSONObject().put("Secret", q.secret)), q.base, q.server)
        return true
    }

    fun signOut() {
        val a = account ?: return
        background.launch { runCatching { send(a.base, "/Sessions/Logout", a.token, JSONObject()) } }
        App.prefs().edit().remove(KEY).apply(); account = null
    }

    // MARK: 影库

    private fun need() = account ?: throw SourceException("登录已失效，请断开后重新连接")
    private suspend fun get(path: String): String {
        val a = need()
        return try { send(a.base, path.replace("{u}", a.userId), a.token) }
        catch (e: NasHttp) { throw if (e.code == 401) SourceException("登录已失效，请断开后重新连接") else e }
    }

    private fun item(o: JSONObject): NasItem {
        val d = o.optJSONObject("UserData")
        fun s(k: String) = if (o.isNull(k)) null else o.optString(k).ifEmpty { null }
        return NasItem(
            o.getString("Id"), s("Name") ?: "未命名", s("Type") ?: "", s("CollectionType"), o.optInt("ProductionYear"), o.optLong("RunTimeTicks") / 10_000,
            (d?.optLong("PlaybackPositionTicks") ?: 0) / 10_000, d?.optBoolean("Played") == true,
            o.optJSONObject("ImageTags")?.optString("Primary")?.ifEmpty { null }, s("SeriesName"), o.optInt("ParentIndexNumber", 1), o.optInt("IndexNumber"),
            o.optDouble("PrimaryImageAspectRatio", 0.0).toFloat(),
        )
    }
    private fun page(text: String): NasPage {
        val o = JSONObject(text); val a = o.getJSONArray("Items")
        return NasPage(List(a.length()) { item(a.getJSONObject(it)) }, o.optInt("TotalRecordCount"))
    }

    suspend fun libraries(): List<NasItem> = page(get("/Users/{u}/Views")).items.filter { it.collection in setOf("movies", "tvshows", "homevideos", "mixed", null) }
    suspend fun resume(): List<NasItem> = page(get("/Users/{u}/Items/Resume?Limit=12&MediaTypes=Video")).items
    suspend fun items(library: String?, search: String, byName: Boolean, start: Int, genre: String = ""): NasPage = page(get(
        "/Users/{u}/Items?Recursive=true&IncludeItemTypes=Movie,Series,Video&Limit=60&StartIndex=$start&Fields=PrimaryImageAspectRatio" +
            (if (byName) "&SortBy=SortName&SortOrder=Ascending" else "&SortBy=DateCreated,SortName&SortOrder=Descending") +
            (if (library != null) "&ParentId=$library" else "") + (if (search.isNotEmpty()) "&SearchTerm=${Uri.encode(search)}" else "") +
            (if (genre.isNotEmpty()) "&Genres=${Uri.encode(genre)}" else ""),
    ))
    suspend fun genres(library: String): List<String> = page(get("/Genres?userId={u}&ParentId=$library&SortBy=SortName")).items.map { it.title }.filter { it.isNotEmpty() }
    suspend fun episodes(series: String): List<NasItem> = page(get("/Shows/$series/Episodes?userId={u}")).items

    /** 封面接口不用登录，地址里不带令牌 */
    fun poster(i: NasItem): String? = account?.let { a -> i.imageTag?.let { "${a.base}/Items/${i.id}/Images/Primary?fillWidth=360&quality=85&tag=$it" } }

    // MARK: 播放

    /**
     * 手机能直接放的给原文件（安卓能直接放 MKV）；DTS、杜比等音轨和老格式让 Jellyfin 转。
     * 外挂的文字字幕也走 HLS，字幕才会出现在播放器的字幕菜单里。
     */
    suspend fun play(i: NasItem, forceConvert: Boolean = false): NasPlay {
        val a = need()
        if (!forceConvert) {
            val (s, session) = info(i.id, a, true)
            val outside = s.optJSONArray("MediaStreams")?.let { m -> (0 until m.length()).any { m.getJSONObject(it).run { optBoolean("IsTextSubtitleStream") && optBoolean("IsExternal") } } } == true
            if (s.optBoolean("SupportsDirectPlay")) {
                if (outside) runCatching { info(i.id, a, false) }.getOrNull()?.let { (t, se) -> hls(t, se, i, a) }?.let { return it }
                return NasPlay("${a.base}/Videos/${i.id}/stream?static=true&mediaSourceId=${s.getString("Id")}&ApiKey=${a.token}", i.id, s.getString("Id"), session, true)
            }
            hls(s, session, i, a)?.let { return it }
        }
        val (s, session) = info(i.id, a, false, safe = forceConvert)
        return hls(s, session, i, a) ?: throw SourceException("这部片没有能播放的文件")
    }

    private fun hls(s: JSONObject, session: String, i: NasItem, a: NasAccount): NasPlay? =
        s.optString("TranscodingUrl").takeIf { it.isNotEmpty() && !s.isNull("TranscodingUrl") }
            // 服务端不会自己带上这个参数，少了它字幕不进播放列表
            ?.let { NasPlay(a.base + it + if ("SubtitleMethod=" in it) "" else "&SubtitleMethod=Hls", i.id, s.getString("Id"), session, false) }

    /** [safe]：手机解不了原来的编码时，画面整个重转成 H.264（NAS 会比较吃力，所以只在放失败后用） */
    private suspend fun info(id: String, a: NasAccount, direct: Boolean, safe: Boolean = false): Pair<JSONObject, String> {
        fun o(vararg p: Pair<String, Any>) = JSONObject().apply { p.forEach { put(it.first, it.second) } }
        val profile = o(
            "MaxStreamingBitrate" to 200_000_000, "MaxStaticBitrate" to 200_000_000,
            "DirectPlayProfiles" to JSONArray().put(o("Type" to "Video", "Container" to "mp4,m4v,mov,mkv,webm,ts", "VideoCodec" to "h264,hevc,vp9", "AudioCodec" to "aac,mp3,opus,vorbis,flac")),
            // 分片用 ts：mp4 分片从中间续播时，安卓播放器会在下一个分片交界处卡死（实测），iOS 没这问题
            "TranscodingProfiles" to JSONArray().put(o("Type" to "Video", "Context" to "Streaming", "Protocol" to "hls", "Container" to "ts", "VideoCodec" to if (safe) "h264" else "hevc,h264",
                "AudioCodec" to "aac", "MaxAudioChannels" to "6", "MinSegments" to 1, "BreakOnNonKeyFrames" to true, "EnableSubtitlesInManifest" to true)),
            "SubtitleProfiles" to JSONArray().put(o("Format" to "vtt", "Method" to "Hls")).put(o("Format" to "srt", "Method" to "Embed")).put(o("Format" to "subrip", "Method" to "Embed")).put(o("Format" to "ass", "Method" to "Embed")),
        )
        val r = JSONObject(send(a.base, "/Items/$id/PlaybackInfo?userId=${a.userId}", a.token, o("DeviceProfile" to profile, "MaxStreamingBitrate" to 200_000_000,
            "EnableDirectPlay" to direct, "EnableDirectStream" to direct, "EnableTranscoding" to true, "AllowVideoStreamCopy" to !safe, "AllowAudioStreamCopy" to true, "AutoOpenLiveStream" to false)))
        val s = r.optJSONArray("MediaSources")?.optJSONObject(0) ?: throw SourceException("这部片没有能播放的文件")
        return s to r.optString("PlaySessionId")
    }

    enum class Report(val path: String) { Start(""), Progress("/Progress"), Stop("/Stopped") }
    fun report(r: Report, p: NasPlay, positionMs: Long, paused: Boolean) {
        val a = account ?: return
        val body = JSONObject().put("ItemId", p.itemId).put("MediaSourceId", p.sourceId).put("PlaySessionId", p.session).put("PositionTicks", positionMs.coerceAtLeast(0) * 10_000)
            .put("IsPaused", paused).put("CanSeek", true).put("PlayMethod", if (p.direct) "DirectPlay" else "Transcode")
        background.launch { runCatching { send(a.base, "/Sessions/Playing${r.path}", a.token, body) } }
    }

    // MARK: 请求

    private val device: String by lazy {
        App.prefs().getString(DEVICE, null) ?: UUID.randomUUID().toString().also { App.prefs().edit().putString(DEVICE, it).apply() }
    }

    private suspend fun send(base: String, path: String, token: String?, body: JSONObject? = null): String = withContext(Dispatchers.IO) {
        val c = URL(base + path).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 20_000
            val model = Build.MODEL.filter { it.code in 32..126 && it != '"' }.ifEmpty { "Android" }
            c.setRequestProperty("Authorization", "MediaBrowser Client=\"GuoDuo\", Device=\"$model\", DeviceId=\"$device\", Version=\"${BuildConfig.VERSION_NAME}\"" + if (token != null) ", Token=\"$token\"" else "")
            if (body != null) {
                c.requestMethod = "POST"; c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            if (c.responseCode !in 200..299) throw NasHttp(c.responseCode)
            c.inputStream.use { String(it.readBytes()) }
        } finally { c.disconnect() }
    }
}

/** 给人看的原因 */
fun sourceError(e: Throwable): String = when (e) {
    is SourceException, is NasHttp -> e.message!!
    is java.net.SocketTimeoutException -> "连接超时，对方没有响应"
    is java.net.UnknownHostException -> "找不到这个地址"
    is java.net.ConnectException, is java.net.NoRouteToHostException -> "连不上，检查地址，NAS 要和手机在同一个 Wi-Fi"
    else -> e.message ?: "出错了"
}
