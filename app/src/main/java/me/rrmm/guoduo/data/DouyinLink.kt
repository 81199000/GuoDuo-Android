package me.rrmm.guoduo.data

import ink.pengfei.lvguo.App
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URI

/** 抖音分享链接 → 无水印视频 / 图片（照 iOS HGDouyinLink）。手机直接读抖音的公开分享页，不登录、不经过我们的服务器 */
object DouyinLink {
    /** author、avatar：原作者昵称、头像；抖音没给就是空 */
    class Work(val title: String, val video: String?, val images: List<String>, val cover: String = "", val w: Int = 0, val h: Int = 0, val author: String = "", val avatar: String = "")
    sealed interface Target {
        data class Id(val id: String) : Target
        data class Short(val url: String) : Target
    }

    const val UA = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.5 Mobile/15E148 Safari/604.1"
    private val LINK = Regex("(?<![\\w.@-])(?:https?://)?[A-Za-z0-9.-]+/[A-Za-z0-9_./?=&%+~#:-]*")
    private val ID = Regex("[0-9]{15,22}")

    /** 抖音口令、抖多复制的长链接、短链都行 */
    fun target(text: String): Target? {
        for (m in LINK.findAll(text)) {
            val s = m.value.substringAfter("://")
            val u = try { URI("https://$s") } catch (_: Exception) { continue }
            val h = u.host?.lowercase() ?: continue
            if (listOf("douyin.com", "iesdouyin.com").none { h == it || h.endsWith(".$it") }) continue
            workId(u)?.let { return Target.Id(it) }
            if (h == "v.douyin.com" && u.path.orEmpty().length > 1) return Target.Short("https://$s")
        }
        return null
    }

    private fun workId(u: URI): String? {
        val p = u.path.orEmpty().split("/").filter { it.isNotEmpty() }
        p.zipWithNext().firstOrNull { (a, b) -> a in listOf("video", "note", "slides") && ID.matches(b) }?.let { return it.second }
        return u.rawQuery.orEmpty().split("&").map { it.split("=", limit = 2) }.firstOrNull { it.size == 2 && it[0] in listOf("modal_id", "aweme_id") && ID.matches(it[1]) }?.get(1)
    }

    /** 从口令或链接里认出作品编号；短链要先跳转一次 */
    fun id(text: String): String =
        when (val t = target(text)) {
            null -> throw TvFailure("剪贴板里没有抖音作品链接，先在抖音或抖多里点「复制链接」")
            is Target.Id -> t.id
            is Target.Short -> {
                var found: String? = null
                net { Http.get(t.url, UA) { found = try { workId(URI(it)) } catch (_: Exception) { null }; found != null }?.disconnect() }
                found ?: throw TvFailure("这个链接不是视频或图文作品，可能是主页或直播")
            }
        }

    fun work(text: String): Work {
        val id = id(text)
        return parse(net { Http.text("https://www.iesdouyin.com/share/video/$id/", UA) })
    }

    private inline fun <T> net(job: () -> T): T = try { job() } catch (_: IOException) { throw TvFailure("连不上抖音，检查一下网络再试") }

    fun parse(html: String): Work {
        fun changed() = TvFailure("抖音没有返回作品内容，稍后再试")
        val at = html.indexOf("_ROUTER_DATA").takeIf { it >= 0 }?.let { html.indexOf('{', it) } ?: -1
        val end = if (at < 0) -1 else html.indexOf("</script>", at)
        if (end < 0) throw changed()
        val pages = try { JSONObject(html.substring(at, end)).optJSONObject("loaderData") } catch (_: org.json.JSONException) { null } ?: throw changed()
        val info = pages.keys().asSequence().firstNotNullOfOrNull { pages.optJSONObject(it)?.optJSONObject("videoInfoRes") } ?: throw changed()
        val item = info.optJSONArray("item_list")?.optJSONObject(0) ?: run {
            val why = info.optJSONArray("filter_list")?.optJSONObject(0)?.text("detail_msg").orEmpty()
            throw TvFailure(if (why.isEmpty()) "这个作品看不了，可能已删除或设成了私密" else "抖音提示：$why")
        }
        val title = item.text("desc").substringBefore('#').replace(Regex("\\s+"), " ").trim()
        // 图文：jpeg 原尺寸优先；download_url_list 带水印，不用
        val images = item.optJSONArray("images")?.let { a -> List(a.length()) { a.optJSONObject(it) } }.orEmpty().mapNotNull { i ->
            val l = i?.strings("url_list").orEmpty()
            l.firstOrNull { "aweme-images" in it && ".jpeg" in it } ?: l.firstOrNull { "aweme-images" in it } ?: l.firstOrNull()
        }
        val clip = item.optJSONObject("video")
        val who = item.optJSONObject("author")
        val author = who?.text("nickname").orEmpty().trim()
        val avatar = who?.optJSONObject("avatar_thumb")?.strings("url_list").orEmpty().firstOrNull { it.startsWith("https://") }.orEmpty()
        val cover = clip?.optJSONObject("cover")?.strings("url_list").orEmpty().firstOrNull { it.startsWith("https://") }.orEmpty()
        if (images.isNotEmpty()) {
            val p = item.optJSONArray("images")?.optJSONObject(0)
            return Work(title, null, images, cover.ifEmpty { images.first() }, p?.optInt("width") ?: 0, p?.optInt("height") ?: 0, author, avatar)
        }
        val uri = item.optJSONObject("video")?.optJSONObject("play_addr")?.text("uri").orEmpty()
        if (!uri.matches(Regex("[A-Za-z0-9_-]+"))) throw changed()
        return Work(title, "https://aweme.snssdk.com/aweme/v1/play/?video_id=$uri&ratio=1080p&line=0", emptyList(), cover, clip?.optInt("width") ?: 0, clip?.optInt("height") ?: 0, author, avatar)
    }

    fun download(url: String, out: File, alive: () -> Unit, progress: (Float) -> Unit) {
        try { Http.download(url, out, UA, alive, progress) } catch (_: IOException) { throw TvFailure("抖音的文件没下载成功，稍后再试") }
        if (out.length() <= 1024) throw TvFailure("抖音的文件没下载成功，稍后再试")
    }
}

/** 广场里只存了链接的作品：标题和封面由本机找抖音取，取到的记在缓存目录里（同 iOS HGDouyinCovers） */
object DouyinCovers {
    data class Meta(val title: String, val cover: String, val author: String)

    private val file by lazy { File(App.ctx().cacheDir, "plaza-covers.json") }
    private val known = HashMap<String, Meta>()
    private var loaded = false
    private val lock = Mutex()
    private val locks = HashMap<String, Mutex>()
    /** 一次最多取 4 个 */
    private val gate = Semaphore(4)

    /** [stale] 封面地址会过期：把加载不出来的那个地址传进来，就重新取一次 */
    suspend fun meta(link: String, stale: String? = null): Meta? = withContext(Dispatchers.IO) {
        val one = lock.withLock { load(); locks.getOrPut(link) { Mutex() } }
        one.withLock {
            lock.withLock { known[link] }?.let { if (it.cover != stale) return@withContext it }
            val m = gate.withPermit { fetch(link) } ?: return@withContext null
            lock.withLock { if (known.size > 500) known.clear(); known[link] = m; save() }
            m
        }
    }

    /** 抖音偶尔回空页面，隔一秒再问一次 */
    private suspend fun fetch(link: String): Meta? {
        repeat(2) { n ->
            if (n > 0) delay(1000)
            try { return DouyinLink.work(link).let { Meta(it.title, it.cover, it.author) } } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
        return null
    }

    private fun load() {
        if (loaded) return
        loaded = true
        // 老版本存的没有作者，跳过，用到时重新取
        try { val j = JSONObject(file.readText()); for (k in j.keys()) j.getJSONObject(k).let { if (it.has("author")) known[k] = Meta(it.text("title"), it.text("cover"), it.text("author")) } } catch (_: Exception) { }
    }

    private fun save() {
        val j = JSONObject()
        for ((k, v) in known) j.put(k, JSONObject().put("title", v.title).put("cover", v.cover).put("author", v.author))
        try { file.writeText(j.toString()) } catch (_: IOException) { }
    }
}
