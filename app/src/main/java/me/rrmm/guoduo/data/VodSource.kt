package me.rrmm.guoduo.data

import android.util.Base64
import android.util.Xml
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ink.pengfei.lvguo.App
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

data class VodKind(val id: String, val name: String)

/** 用户自己添加的影视接口（苹果CMS 格式），同 iOS HGVodSite。果多不自带、不推荐任何接口，列表只存在这台设备上。 */
data class VodSite(
    val id: String, val name: String, val api: String, val kinds: List<VodKind>,
    /** 添加时试放没通过的原因；null = 正常 */
    val problem: String? = null,
) {
    val archive: String? get() = Archive.collection(api)
    /** 档案馆按热度排，其他接口按更新时间排 */
    val firstKind: String get() = if (archive == null) "最新更新" else "最多人看"
}

data class VodEpisode(val name: String, val url: String)
data class VodLine(val name: String, val episodes: List<VodEpisode>)
data class VodItem(
    val site: String, val vod: String, val title: String, val cover: String = "", val note: String = "", val year: String = "",
    val area: String = "", val kind: String = "", val blurb: String = "", val lines: List<VodLine> = emptyList(),
    /** 带了播放地址，但都是网页或要解析的，播放器放不了 */
    val indirect: Boolean = false,
) {
    val id: String get() = "vod:$site:$vod"
    val subtitle: String get() = listOf(year, area, note).filter { it.isNotEmpty() && it != "0" }.joinToString(" · ")
}
class VodPage(val items: List<VodItem>, val kinds: List<VodKind>, val page: Int, val pages: Int)

private const val INDIRECT = "这个源要另外解析才能播，暂不支持"
private const val NO_FILE = "这部片没有能直接播放的文件"
/** 这一部放不了，但换一部可能行 */
private class VodUnplayable(message: String) : Exception(message)

internal object VodNet {
    class Body(val bytes: ByteArray, val url: String)

    /** [limit] > 0 时只读开头这么多字节 */
    suspend fun get(url: String, timeout: Int = 15_000, limit: Int = 0): Body = withContext(Dispatchers.IO) {
        var at = URL(url)
        // 系统的连接不跨 http / https 跳转，自己跟
        repeat(6) {
            val c = at.openConnection() as HttpURLConnection
            try {
                c.connectTimeout = timeout; c.readTimeout = timeout; c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", "okhttp/4.12.0")
                if (limit > 0) c.setRequestProperty("Range", "bytes=0-${limit - 1}")
                val code = c.responseCode
                val to = c.getHeaderField("Location")
                if (code in 300..399 && to != null) { at = URL(at, to); return@repeat }
                if (code !in 200..299) throw SourceException("片源返回错误（$code）")
                val out = ByteArrayOutputStream(); val buf = ByteArray(16_384)
                c.inputStream.use { s ->
                    while (limit == 0 || out.size() < limit) { val n = s.read(buf); if (n < 0) break; out.write(buf, 0, n) }
                }
                return@withContext Body(out.toByteArray(), at.toString())
            } finally { c.disconnect() }
        }
        throw SourceException("片源跳转次数太多")
    }

    fun text(b: ByteArray): String = (
        try { Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString() }
        catch (_: java.nio.charset.CharacterCodingException) { String(b, charset("GB18030")) }
        ).trim { it.isWhitespace() || it == '\uFEFF' }

    fun isLocal(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".local") || '.' !in host) return true
        val p = host.split(".").mapNotNull { it.toIntOrNull() }
        return p.size == 4 && (p[0] == 10 || p[0] == 127 || (p[0] == 192 && p[1] == 168) || (p[0] == 172 && p[1] in 16..31))
    }
    fun host(u: String): String = runCatching { URL(u).host }.getOrNull().orEmpty()
    fun join(base: String, s: String): String? = runCatching { URL(URL(base), s).toString() }.getOrNull()?.takeIf { it.startsWith("http", true) }
}

private fun JSONObject.s(k: String): String = if (isNull(k)) "" else opt(k).let { if (it is String || it is Number || it is Boolean) it.toString().trim() else "" }
private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

/** 苹果CMS 接口（JSON / XML 两种返回） */
object VodApi {
    private val ours = setOf("ac", "t", "pg", "wd", "ids", "h")

    /** 保留用户地址里原有的参数，只换掉我们要用的几个 */
    fun link(api: String, q: Map<String, String>): String {
        val bare = api.substringBefore('#')
        val old = bare.substringAfter('?', "").split("&").filter { it.isNotEmpty() && it.substringBefore('=').let { k -> k.isNotEmpty() && k !in ours } }
        val new = q.toSortedMap().map { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }
        return bare.substringBefore('?') + "?" + (old + new).joinToString("&")
    }

    suspend fun home(site: VodSite): VodPage = if (site.archive != null) list(site, "", 1) else fetch(site, mapOf("ac" to "list"))

    suspend fun list(site: VodSite, kind: String, page: Int, search: String = ""): VodPage {
        site.archive?.let { return Archive.list(it, site.id, kind, page, search) }
        val q = mutableMapOf("ac" to "videolist", "pg" to "$page")
        if (kind.isNotEmpty()) q["t"] = kind
        if (search.isNotEmpty()) q["wd"] = search
        return fetch(site, q)
    }

    suspend fun detail(item: VodItem, site: VodSite): VodItem {
        if (item.lines.isNotEmpty()) return item
        if (site.archive != null) return Archive.detail(item)
        val full = fetch(site, mapOf("ac" to "videolist", "ids" to item.vod)).items.firstOrNull { it.vod == item.vod } ?: throw SourceException("片源里没有影片")
        if (full.lines.isEmpty()) throw if (full.indirect) VodUnplayable(INDIRECT) else SourceException("片源里没有影片")
        return full
    }

    private suspend fun fetch(site: VodSite, q: Map<String, String>): VodPage {
        val r = VodNet.get(link(site.api, q))
        return parse(VodNet.text(r.bytes), site.id, r.url) ?: throw SourceException("返回的内容认不出来")
    }

    fun parse(t: String, site: String, base: String): VodPage? {
        if (t.startsWith("<")) return runCatching { xml(t, site, base) }.getOrNull()
        if (!t.startsWith("{")) return null
        val o = runCatching { JSONObject(t) }.getOrNull() ?: return null
        val rows = (o.optJSONArray("list") ?: return null).objects()
        if (!o.has("class") && !o.has("pagecount") && rows.none { it.has("vod_id") }) return null
        val classes = o.optJSONArray("class")?.objects().orEmpty()
        // 有子类的大类自己往往是空的，只留子类
        val parents = classes.map { it.s("type_pid") }.filter { it.isNotEmpty() && it != "0" }.toSet()
        val kinds = classes.mapNotNull { c -> VodKind(c.s("type_id"), c.s("type_name")).takeIf { it.id.isNotEmpty() && it.name.isNotEmpty() && it.id !in parents } }
        val items = rows.mapNotNull { v ->
            val id = v.s("vod_id"); val name = v.s("vod_name")
            if (id.isEmpty() || name.isEmpty()) return@mapNotNull null
            val url = v.s("vod_play_url"); val lines = lines(v.s("vod_play_from"), url)
            VodItem(site, id, name, picture(v.s("vod_pic"), base), v.s("vod_remarks"), v.s("vod_year"), v.s("vod_area"), v.s("type_name"),
                plain(v.s("vod_blurb").ifEmpty { v.s("vod_content") }), lines, lines.isEmpty() && url.isNotEmpty())
        }
        return VodPage(items, kinds, o.s("page").toIntOrNull() ?: 1, o.s("pagecount").toIntOrNull() ?: 1)
    }

    /** 线路用 $$$ 分，集用 # 分，集名和地址用 $ 分；只留播放器能直接放的地址 */
    fun lines(names: String, urls: String): List<VodLine> {
        val n = names.split("$$$")
        return urls.split("$$$").mapIndexedNotNull { i, g -> line(n.getOrElse(i) { "" }, g, i) }
    }
    private fun line(name: String, group: String, index: Int): VodLine? {
        val eps = group.split("#").filter { it.isNotEmpty() }.mapIndexedNotNull { k, raw ->
            val p = raw.split("$").map { it.trim() }
            val a = p.firstOrNull { it.startsWith("http", true) }?.takeIf { direct(it) } ?: return@mapIndexedNotNull null
            VodEpisode(p[0].takeIf { it.isNotEmpty() && it != a } ?: "第${k + 1}集", a)
        }
        return if (eps.isEmpty()) null else VodLine(name.ifEmpty { "线路 ${index + 1}" }, eps)
    }
    private fun path(u: String) = u.substringBefore('?').substringBefore('#').lowercase()
    private fun direct(u: String) = listOf(".m3u8", ".mp4", ".m4v", ".mov").any { path(u).endsWith(it) }
    private fun picture(s: String, base: String) = if (s.isEmpty()) "" else VodNet.join(base, s).orEmpty()
    internal fun plain(s: String) = s.replace(Regex("<[^>]+>"), "").replace("&nbsp;", " ").replace("&amp;", "&").trim()

    /** 老一点的接口返回 XML */
    private fun xml(t: String, site: String, base: String): VodPage? {
        if ("<rss" !in t || ("<list" !in t && "<class" !in t)) return null
        val p = Xml.newPullParser(); p.setInput(StringReader(t))
        val items = ArrayList<VodItem>(); val kinds = ArrayList<VodKind>()
        var page = 1; var pages = 1; var text = StringBuilder(); var attr = ""
        var f: HashMap<String, String>? = null; val groups = ArrayList<Pair<String, String>>()
        var e = p.eventType
        while (e != XmlPullParser.END_DOCUMENT) {
            when (e) {
                XmlPullParser.START_TAG -> {
                    text = StringBuilder(); attr = p.getAttributeValue(null, "id") ?: p.getAttributeValue(null, "flag") ?: ""
                    if (p.name == "list") { page = p.getAttributeValue(null, "page")?.toIntOrNull() ?: 1; pages = p.getAttributeValue(null, "pagecount")?.toIntOrNull() ?: 1 }
                    if (p.name == "video") { f = HashMap(); groups.clear() }
                }
                XmlPullParser.TEXT -> text.append(p.text)
                XmlPullParser.END_TAG -> {
                    val v = text.toString().trim(); text = StringBuilder(); val now = f
                    if (p.name == "ty") { if (attr.isNotEmpty() && v.isNotEmpty()) kinds += VodKind(attr, v) }
                    else if (p.name == "dd") groups += attr to v
                    else if (now != null && p.name != "video") now[p.name] = v
                    else if (now != null) {
                        f = null
                        val id = now["id"].orEmpty(); val name = now["name"].orEmpty()
                        val lines = groups.mapIndexedNotNull { i, g -> line(g.first, g.second, i) }
                        if (id.isNotEmpty() && name.isNotEmpty()) items += VodItem(site, id, name, picture(now["pic"].orEmpty(), base), now["note"].orEmpty(), now["year"].orEmpty(),
                            now["area"].orEmpty(), now["type"].orEmpty(), plain(now["des"].orEmpty()), lines, lines.isEmpty() && groups.any { it.second.isNotEmpty() })
                    }
                }
            }
            e = p.next()
        }
        return VodPage(items, kinds, page, pages)
    }

    /** 真的取几部、看播放地址有没有响应；放不了就抛出原因 */
    suspend fun check(site: VodSite) {
        val list = list(site, "", 1).items
        if (list.isEmpty()) throw SourceException("片源里没有影片")
        var tried = 0
        for (item in list.take(3)) {
            val full = try { detail(item, site) } catch (_: VodUnplayable) { continue }
            for (l in full.lines.take(2)) { tried++; if (playable(l.episodes[0].url)) return }
        }
        throw SourceException(if (tried == 0) INDIRECT else "片单能打开，但影片放不出来")
    }
    private suspend fun playable(u: String): Boolean = try {
        val b = VodNet.get(u, 10_000, 1024).bytes
        if (path(u).endsWith(".m3u8")) "#EXTM3U" in String(b) else b.isNotEmpty()
    } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
}

/** 互联网档案馆（archive.org）的影片合集：只列上传者标了公版的，按题材分类，点播 MP4 */
object Archive {
    private const val CHINESE = "zh"
    private const val SIZE = 40
    val kinds = listOf(CHINESE to "国产老片", "sci-fi" to "科幻片", "action" to "动作片", "comedy" to "喜剧片", "horror" to "恐怖片", "western" to "西部片",
        "film noir" to "黑色电影", "mystery" to "悬疑片", "drama" to "剧情片", "war" to "战争片", "adventure" to "冒险片").map { VodKind(it.first, it.second) }

    /** https://archive.org/details/合集名 */
    fun collection(api: String): String? {
        val u = runCatching { URI(api) }.getOrNull() ?: return null
        if (u.host?.lowercase() !in setOf("archive.org", "www.archive.org")) return null
        val p = u.path.orEmpty().split("/").filter { it.isNotEmpty() }
        return p.getOrNull(1)?.takeIf { p.size == 2 && p[0] == "details" && Regex("[A-Za-z0-9._-]+").matches(it) }
    }

    suspend fun list(collection: String, site: String, kind: String, page: Int, search: String): VodPage {
        var q = "collection:$collection AND mediatype:movies"
        if (kind == CHINESE) {
            // 1949 年以前的老片多数没填授权栏，按年份收；之后的只收标了公版的。去掉两部带中文标签的美国片
            q += " AND language:(chi OR zho OR cmn OR Chinese OR Mandarin) AND (year:[1900 TO 1949] OR (licenseurl:*publicdomain* AND year:[1950 TO 1975]))"
            q += " AND NOT identifier:(\"mr-wu_1927\" OR \"son-of-the-gods_1930\")"
        } else q += " AND licenseurl:*publicdomain*"
        if (kind.isNotEmpty() && kind != CHINESE) q += " AND subject:\"$kind\""
        if (search.isNotEmpty()) {
            val words = search.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) return VodPage(emptyList(), emptyList(), 1, 1)
            q += " AND title:(${words.joinToString(" AND ") { "\"$it\"" }})"
        }
        val query = listOf("q" to q, "rows" to "$SIZE", "page" to "$page", "output" to "json", "sort[]" to "downloads desc", "fl[]" to "identifier", "fl[]" to "title", "fl[]" to "year")
            .joinToString("&") { (k, v) -> URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8") }
        val r = json("https://archive.org/advancedsearch.php?$query").optJSONObject("response") ?: throw SourceException("返回的内容认不出来")
        val items = r.optJSONArray("docs")?.objects().orEmpty().mapNotNull { d ->
            val id = d.s("identifier"); val title = name(text(d.opt("title")))
            if (id.isEmpty() || title.isEmpty()) null else VodItem(site, id, title, "https://archive.org/services/img/$id", year = d.s("year"))
        }
        return VodPage(items, kinds, page, maxOf(1, (r.optInt("numFound") + SIZE - 1) / SIZE))
    }

    suspend fun detail(item: VodItem): VodItem {
        val o = json("https://archive.org/metadata/${item.vod}")
        val files = o.optJSONArray("files")?.objects() ?: throw SourceException("返回的内容认不出来")
        // 同一部片常有几种清晰度：每种当一条线路，清楚的在前
        val groups = HashMap<String, ArrayList<VodEpisode>>()
        files.map { it.s("name") to it }.sortedWith { a, b -> natural(a.first, b.first) }.forEach { (n, f) ->
            if (!(n.endsWith(".mp4", true) || n.endsWith(".m4v", true)) || f.s("private") == "true") return@forEach
            val format = f.s("format")
            val line = if (format.startsWith("512Kb")) "流畅" else if (format.startsWith("h.264", true)) "清晰" else "原始文件"
            groups.getOrPut(line) { ArrayList() } += VodEpisode(n.substringAfterLast('/').substringBeforeLast('.'), "https://archive.org/download/${item.vod}/${android.net.Uri.encode(n, "/")}")
        }
        val lines = listOf("清晰", "原始文件", "流畅").mapNotNull { k -> groups[k]?.let { VodLine(k, it) } }
        if (lines.isEmpty()) throw VodUnplayable(NO_FILE)
        return item.copy(lines = lines, blurb = VodApi.plain(text(o.optJSONObject("metadata")?.opt("description"))))
    }

    private suspend fun json(u: String) = runCatching { JSONObject(VodNet.text(VodNet.get(u, 25_000).bytes)) }
        .getOrElse { if (it is org.json.JSONException) throw SourceException("返回的内容认不出来") else throw it }
    /** 「Street Angel (馬路天使)」这种中英混写的，只显示中文名 */
    private fun name(s: String) = Regex("\\p{IsHan}{2,}").find(s)?.value ?: s
    private fun text(v: Any?): String = when (v) { is JSONArray -> (0 until v.length()).joinToString("\n") { v.optString(it) }; is String -> v.trim(); is Number -> v.toString(); else -> "" }
    /** 名字里的数字按大小排：2 在 10 前面 */
    private fun natural(a: String, b: String): Int {
        val r = Regex("\\d+|\\D+"); val x = r.findAll(a).map { it.value }.toList(); val y = r.findAll(b).map { it.value }.toList()
        for (i in 0 until minOf(x.size, y.size)) {
            val m = x[i].toBigIntegerOrNull(); val n = y[i].toBigIntegerOrNull()
            val c = if (m != null && n != null) m.compareTo(n) else x[i].compareTo(y[i], true)
            if (c != 0) return c
        }
        return x.size - y.size
    }
}

sealed interface SourceFound {
    class Live(val url: String, val name: String, val list: LivePlaylist) : SourceFound
    class Vod(val sites: List<VodSite>, val note: String) : SourceFound
    class Nas(val base: String, val name: String) : SourceFound
}

/** 贴进来自动认：苹果CMS 接口、TVBox 配置、m3u、Jellyfin、互联网档案馆 */
object SourceDetector {
    private class Stop(message: String) : Exception(message)

    /** 从一段分享文字里挑出地址；没写协议的，局域网补 http，其余补 https */
    fun address(raw: String): String? {
        val s = raw.trim()
        Regex("https?://[^\\s\"'<>，。；、）]+", RegexOption.IGNORE_CASE).find(s)?.let { return it.value }
        if (s.isEmpty() || s.any { it.isWhitespace() } || "://" in s) return null
        val host = s.split('/', ':', '?')[0]
        if ('.' !in host && host != "localhost") return null
        return (if (VodNet.isLocal(host)) "http://" else "https://") + s
    }

    suspend fun detect(raw: String, name: String, step: (String) -> Unit): SourceFound {
        val url = address(raw)?.takeIf { VodNet.host(it).isNotEmpty() } ?: throw SourceException("地址不对，要以 http:// 或 https:// 开头")
        val title = name.ifEmpty { VodNet.host(url) }
        Archive.collection(url)?.let {
            step("是互联网档案馆，正在试放…")
            return SourceFound.Vod(listOf(site("https://archive.org/details/$it", name.ifEmpty { "互联网档案馆" })), "")
        }
        step("正在打开地址…")
        var first: Exception? = null
        try {
            val r = VodNet.get(url, 20_000)
            read(VodNet.text(r.bytes), r.url, title, 0, step)?.let { return it }
        } catch (e: CancellationException) { throw e } catch (e: Stop) { throw SourceException(e.message!!) } catch (e: Exception) { first = e }
        step("正在试常见接口…")
        val u = URL(url); val root = "${u.protocol}://${u.authority}"
        // Jellyfin 的首页是网页，要问它的信息接口
        try { Jellyfin.probe(root + u.path.substringBefore("/web").trimEnd('/')).let { return SourceFound.Nas(it.first, it.second) } }
        catch (e: CancellationException) { throw e } catch (_: Exception) { }
        // 贴的是站点首页，或接口少了参数
        for (api in listOf(url, "$root/api.php/provide/vod/")) {
            try { return SourceFound.Vod(listOf(site(api, title)), "") } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
        first?.let { if (it !is SourceException || "api" in u.path) throw it }
        throw SourceException("认不出这个地址。支持苹果CMS 接口、TVBox 配置、m3u 和 Jellyfin，普通影视网站放不了")
    }

    private suspend fun read(t: String, url: String, title: String, depth: Int, step: (String) -> Unit): SourceFound? {
        if (t.startsWith("#EXTM3U") || "#EXTINF" in t) return try { SourceFound.Live(url, title, M3u.parse(t, url, title)) } catch (e: SourceException) { throw Stop(e.message!!) }
        if (VodApi.parse(t, "", url) != null) { step("是影视接口，正在试放…"); return SourceFound.Vod(listOf(site(url, title)), "") }
        val o = config(t)
        if (o == null) { if (t.length > 200 && t.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }) throw Stop("这个配置加密了，读不出来"); return null }
        // 多仓：里面是好几个配置地址，挨个看，用第一个有能用站点的
        val repos = o.optJSONArray("urls") ?: o.optJSONArray("storeHouse")
        if (repos != null && depth == 0) {
            var last: Exception = Stop("这个配置里没有能用的站")
            for (r in repos.objects().take(6)) {
                val u = VodNet.join(url, r.s("url").ifEmpty { r.s("sourceUrl") }) ?: continue
                try { val d = VodNet.get(u); read(VodNet.text(d.bytes), d.url, title, 1, step)?.let { return it } }
                catch (e: CancellationException) { throw e } catch (e: Exception) { last = e }
            }
            throw last as? Stop ?: Stop(sourceError(last))
        }
        return tvbox((o.optJSONArray("sites") ?: return null).objects(), url, step)
    }

    /** TVBox 配置：0 / 1 = 苹果CMS，能直接接；3 = 插件或脚本，接不了 */
    private suspend fun tvbox(sites: List<JSONObject>, base: String, step: (String) -> Unit): SourceFound {
        val usable = sites.mapNotNull { s ->
            if (s.s("type") !in setOf("0", "1") || s.s("api").isEmpty()) return@mapNotNull null
            VodNet.join(base, s.s("api"))?.let { u -> s.s("name").ifEmpty { VodNet.host(u) } to u }
        }.distinctBy { it.second }
        if (usable.isEmpty()) throw Stop("这是 TVBox 配置，里面 ${sites.size} 个站都要靠插件或脚本，果多用不了")
        val batch = usable.take(40)
        step("TVBox 配置里有 ${batch.size} 个站能接，正在逐个试放…")
        val gate = Semaphore(6); val done = AtomicInteger(); val good = AtomicInteger()
        val ok = coroutineScope {
            batch.map { (n, u) -> async { gate.withPermit {
                val s = try { site(u, n).takeIf { it.problem == null } } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                if (s != null) good.incrementAndGet()
                step("试放 ${done.incrementAndGet()}/${batch.size}，能用 ${good.get()} 个")
                s
            } } }.awaitAll().filterNotNull()
        }
        if (ok.isEmpty()) throw Stop("这是 TVBox 配置，试了里面 ${batch.size} 个能接的站，现在都放不出来")
        val bad = batch.size - ok.size; val apps = sites.size - usable.size
        val note = listOfNotNull(if (bad > 0) "$bad 个放不出来" else null, if (apps > 0) "$apps 个要靠插件或脚本" else null).joinToString("，")
        return SourceFound.Vod(ok, if (note.isEmpty()) "" else "另有$note，没有加入")
    }

    /** 认得出片单才返回；片单在但放不出来的带上原因 */
    private suspend fun site(api: String, name: String): VodSite {
        val s = VodSite(UUID.randomUUID().toString(), name, api, emptyList())
        val home = VodApi.home(s)
        if (home.kinds.isEmpty() && home.items.isEmpty()) throw SourceException("片源里没有影片")
        val full = s.copy(kinds = home.kinds)
        return try { VodApi.check(full); full } catch (e: CancellationException) { throw e } catch (e: Exception) { full.copy(problem = sourceError(e)) }
    }

    /** 配置常带注释；有的把内容编成 base64 接在图片后面，用 ** 隔开 */
    fun config(t: String): JSONObject? {
        fun json(s: String): JSONObject? {
            val a = s.indexOf('{'); val b = s.lastIndexOf('}')
            if (a < 0 || b <= a) return null
            val body = s.substring(a, b + 1).lineSequence().filter { val l = it.trimStart(); !l.startsWith("//") && !l.startsWith("#") }.joinToString("\n").replace(Regex(",(\\s*[}\\]])"), "$1")
            return runCatching { JSONObject(body) }.getOrNull()
        }
        if (!t.startsWith("<")) json(t)?.let { return it }
        val m = Regex("[A-Za-z0-9]{8}\\*\\*").find(t) ?: return null
        return runCatching { json(String(Base64.decode(t.substring(m.range.last + 1), Base64.DEFAULT))) }.getOrNull()
    }
}

/** 影视接口和看过的进度，只存在本机 */
object VodStore {
    private const val KEY = "vod_sites_v1"
    private const val SEEN = "vod_progress_v1"
    data class Seen(val line: String, val episode: Int, val positionMs: Long, val durationMs: Long, val at: Long)
    val sites = mutableStateListOf<VodSite>()
    var seen by mutableStateOf<Map<String, Seen>>(emptyMap())
        private set

    init {
        runCatching {
            JSONArray(App.prefs().getString(KEY, "[]")).objects().forEach { o ->
                val s = VodSite(o.getString("id"), o.getString("name"), o.getString("api"), o.getJSONArray("kinds").objects().map { VodKind(it.s("id"), it.s("name")) }, o.s("problem").ifEmpty { null })
                // 档案馆的分类是写在 App 里的，更新后跟着换
                sites += if (s.archive != null) s.copy(kinds = Archive.kinds) else s
            }
        }
        runCatching {
            val o = JSONObject(App.prefs().getString(SEEN, "{}")!!)
            seen = o.keys().asSequence().associateWith { k -> o.getJSONObject(k).run { Seen(getString("line"), getInt("episode"), getLong("position"), getLong("duration"), getLong("at")) } }
        }
    }

    private fun save() {
        val a = JSONArray()
        sites.forEach { s -> a.put(JSONObject().put("id", s.id).put("name", s.name).put("api", s.api).put("problem", s.problem.orEmpty())
            .put("kinds", JSONArray().apply { s.kinds.forEach { put(JSONObject().put("id", it.id).put("name", it.name)) } })) }
        App.prefs().edit().putString(KEY, a.toString()).apply()
    }
    private fun saveSeen() {
        val o = JSONObject()
        seen.forEach { (k, v) -> o.put(k, JSONObject().put("line", v.line).put("episode", v.episode).put("position", v.positionMs).put("duration", v.durationMs).put("at", v.at)) }
        App.prefs().edit().putString(SEEN, o.toString()).apply()
    }

    fun site(id: String): VodSite? = sites.firstOrNull { it.id == id }
    /** 同一个接口再加一次 = 更新，编号不变，看过的进度还在 */
    fun add(list: List<VodSite>) {
        list.forEach { s -> val i = sites.indexOfFirst { it.api == s.api }; if (i >= 0) sites[i] = s.copy(id = sites[i].id) else sites += s }
        save()
    }
    fun remove(s: VodSite) { sites.removeAll { it.id == s.id }; seen = seen.filterKeys { !it.startsWith("vod:${s.id}:") }; save(); saveSeen() }
    fun mark(item: VodItem, line: String, episode: Int, positionMs: Long, durationMs: Long) {
        val all = seen + (item.id to Seen(line, episode, positionMs, maxOf(0, durationMs), System.currentTimeMillis()))
        seen = if (all.size <= 300) all else all.entries.sortedByDescending { it.value.at }.take(300).associate { it.key to it.value }
        saveSeen()
    }
}
