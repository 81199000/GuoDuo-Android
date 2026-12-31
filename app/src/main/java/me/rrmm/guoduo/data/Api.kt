package me.rrmm.guoduo.data

import ink.pengfei.lvguo.App
import ink.pengfei.lvguo.core.CoreBridge
import org.json.JSONObject
import ink.pengfei.lvguo.media.PlaybackCompatibility
import ink.pengfei.lvguo.media.VideoDecoderSupport
import ink.pengfei.lvguo.model.Series
import ink.pengfei.lvguo.net.Authors
import ink.pengfei.lvguo.net.Browse
import ink.pengfei.lvguo.net.OtherSources
import ink.pengfei.lvguo.net.OnlineSearch
import ink.pengfei.lvguo.net.Repo
import ink.pengfei.lvguo.store.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** 一部剧在界面之间传递时用的最小信息。 */
data class SeriesRef(val id: String, val title: String, val cover: String)

fun Series.ref() = SeriesRef(seriesId ?: "", title ?: "", cover ?: "")

/** 搜索联想的一行。series 不为空 = 这个词就是一部剧的名字，点了直接进详情 */
data class Suggestion(val word: String, val series: SeriesRef? = null, val episodes: Int = 0)
fun Store.Item.ref() = SeriesRef(seriesId ?: "", title ?: "", cover ?: "")

/** 播放页 / 推荐流里的一屏。vid 为空时起播前再查详情补上。 */
data class PlayItem(
    val seriesId: String,
    val title: String,
    val cover: String,
    /** 第几集，从 0 开始 */
    val index: Int,
    /** 显示用的集号 */
    val number: Int,
    val vid: String?,
    val total: Int,
    /** 是否记入观看记录（推荐流里随手划过的不记） */
    val track: Boolean,
    val intro: String = "",
) {
    val key: String get() = "$seriesId#$index"
}

data class PlaySource(val url: String, val vid: String, val definition: String, val available: List<String>)

data class CommentImage(val url: String, val width: Int, val height: Int)
data class Comment(
    val id: String, val user: String, val avatar: String, val text: String, val likes: Long,
    val userId: String = "", val liked: Boolean = false, val created: Long = 0, val replies: Int = 0,
    val images: List<CommentImage> = emptyList(), val replyTo: String = "",
) {
    /** 核心给了真编号才能点赞、回复 */
    val real: Boolean get() = id.isNotEmpty() && id.all { it.isDigit() }
}
/** 正在回复谁：comment 是楼主那条，reply 是楼里被回复的那条 */
data class ReplyTarget(val comment: String, val reply: Comment?, val name: String)
data class CommentPage(val items: List<Comment>, val total: Long, val next: String, val more: Boolean)
data class SeriesInfo(val heat: String, val plays: Long, val followers: Long, val badge: String, val rating: String, val status: String, val actors: String, val original: String, val author: AuthorRef? = null)

/** 作者 = 红果资料里的出品方 */
data class AuthorRef(val id: String, val name: String, val avatar: String)
data class Review(val id: String, val user: String, val avatar: String, val text: String, val likes: Long, val score: Int)
data class ReviewPage(val items: List<Review>, val total: Long, val next: String, val more: Boolean)

fun Throwable.readable(): String = message?.takeIf { it.isNotBlank() } ?: javaClass.simpleName

/** 界面调核心的唯一入口：全部切到 IO 线程，核心调用是阻塞的。 */
object Api {
    /** 取源接口的「内容审核中」错误码（红果 App 自己的定义：101137 / 101002） */
    private val CONTENT_VERIFYING = Regex("业务错误码 (101137|101002)\\b")

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) {
        App.coreError?.let { throw IOException(it) }
        block()
    }

    suspend fun rank(board: String): List<Series> = io { Repo.rank(board, Repo.DEFAULT_CELL, 30) }

    /** 首页：某个分区（all / human / comic_series_rank / ai_playlet / series_album）里的某个榜 */
    suspend fun rankIn(zone: String, board: String, offset: Int = 0, session: String = ""): Browse.Result =
        io { Browse.rankIn(zone, board, offset, session) }

    /** 某个分区下服务端给的榜单（id 到 名称） */
    suspend fun zoneBoards(zone: String): List<Pair<String, String>> = io { Browse.zoneBoards(zone).map { it[0] to it[1] } }

    /** 西饭 / 河马的一页剧（genre 为空 = 默认题材），顺带带回题材列表。这两个片源不走取源核心 */
    suspend fun sourceBrowse(source: String, genre: String, page: Int = 1): OtherSources.Page =
        withContext(Dispatchers.IO) { OtherSources.browse(source, genre, page) }

    /** 一个题材：选它 = 在 board 这个榜里按 {group: id} 筛 */
    data class Theme(val name: String, val id: String, val board: String, val group: String)

    /** 某个分区能选的题材（首页「类别」菜单用） */
    suspend fun themes(type: String): List<Theme> = io {
        val boards = Browse.categoryOptions(type).optJSONArray("boards")
        val board = boards?.optJSONObject(0) ?: return@io emptyList()
        val groups = board.optJSONArray("groups")
        val all = (0 until (groups?.length() ?: 0)).mapNotNull { groups?.optJSONObject(it) }
        android.util.Log.i("GuoDuo", "分区 $type 的筛选组=${all.map { it.optString("name") }}")
        val group = all.firstOrNull { it.optString("name").contains("题材") } ?: all.firstOrNull { it.optString("name").contains("主题") } ?: return@io emptyList()
        val items = group.optJSONArray("items")
        (0 until (items?.length() ?: 0)).mapNotNull { items?.optJSONObject(it) }
            .filter { it.optString("id").isNotEmpty() && it.optString("label") != "全部" }
            .map { Theme(it.optString("label"), it.optString("id"), board.optString("id"), group.optString("name")) }
    }

    data class FilterItem(val id: String, val name: String)
    data class FilterGroup(val name: String, val items: List<FilterItem>)
    data class FilterBoard(val id: String, val name: String, val groups: List<FilterGroup>)

    /** 某个分区的全部榜单和各榜能用的筛选组（红果首页的分类标签、筛选页用） */
    suspend fun filterBoards(type: String): List<FilterBoard> = io {
        fun org.json.JSONArray?.objects() = (0 until (this?.length() ?: 0)).mapNotNull { this?.optJSONObject(it) }
        Browse.categoryOptions(type).optJSONArray("boards").objects().map { b ->
            FilterBoard(b.optString("id"), b.optString("label"), b.optJSONArray("groups").objects().map { g ->
                FilterGroup(g.optString("name"), g.optJSONArray("items").objects()
                    .map { FilterItem(it.optString("id"), it.optString("label")) }.filter { it.id.isNotEmpty() && it.name != "全部" && it.name != "不限" })
            }.filter { it.items.isNotEmpty() })
        }
    }

    /** 某个榜里按几组条件一起筛 */
    suspend fun filterPage(type: String, board: String, picked: Map<String, String>, offset: Int, session: String): Browse.Result =
        io { Browse.categoryPage(type, board, JSONObject(picked), offset, session) }

    /** 红果首页各频道的推荐流（16 找剧 / 39 真人剧 / 36 漫剧） */
    suspend fun channelFeed(channel: String, offset: Int): Browse.Result = io { Browse.forYou(channel, offset, offset == 0) }

    /** 按题材筛出来的一页 */
    suspend fun themePage(type: String, board: String, group: String, id: String, offset: Int, session: String): Browse.Result =
        io { Browse.categoryPage(type, board, JSONObject().put(group, id), offset, session) }

    suspend fun feed(channel: String, offset: Int, first: Boolean): Browse.Result =
        io { Browse.forYou(channel, offset, first) }

    /** 离线模式先用下载时存的集列表；联网拉不到也退回它（坐飞机没网） */
    suspend fun detail(id: String): Repo.Detail = io {
        val local = Offline.detail(id)
        if (local != null && Offline.mode) return@io local
        try { Repo.detail(id) } catch (e: Throwable) { local ?: throw e }
    }

    /** 详情补充信息（同 iOS 详情页 infoBlock）：热度 / 播放 / 在追 / 角标 / 主演 / 原著 */
    suspend fun seriesInfo(id: String): SeriesInfo = io {
        val d = CoreBridge.call("detail", JSONObject().put("id", id)).optJSONObject("detail") ?: JSONObject()
        val cast = d.optJSONArray("cast")
        val people = (0 until (cast?.length() ?: 0)).mapNotNull { cast?.optJSONObject(it) }
        val author = people.firstOrNull { it.optString("role").contains("出品") && it.optString("userId").isNotEmpty() && it.optString("name").isNotEmpty() }
            ?.let { AuthorRef(it.optString("userId"), it.optString("name"), it.optString("avatar")) }
        // 出品方不算演员
        val names = people.filter { !it.optString("role").contains("出品") }.mapNotNull { it.optString("name").trim().takeIf { n -> n.isNotEmpty() } }
        val actors = d.optJSONArray("actors")
        val fallback = (0 until (actors?.length() ?: 0)).mapNotNull { actors?.optString(it)?.trim()?.takeIf { n -> n.isNotEmpty() && !n.endsWith("出品") } }
        SeriesInfo(
            heat = d.optString("heat"), plays = d.optLong("plays"), followers = d.optLong("follows"),
            badge = d.optString("tag"), rating = d.optString("rating"), status = d.optString("statusText"),
            actors = names.ifEmpty { fallback }.joinToString(" / "), original = d.optString("originalBook"), author = author,
        )
    }

    suspend fun people(seriesId: String): Authors.People = io { if (OtherSources.`is`(seriesId)) Authors.People() else Authors.people(seriesId) }
    suspend fun authorProfile(id: String): Authors.Profile = io { Authors.profile(id) }
    suspend fun authorWorks(id: String, cursor: String): Authors.Works = io { Authors.works(id, cursor) }
    suspend fun followAuthor(id: String, follow: Boolean) = io { Authors.follow(id, follow) }

    /** 整部剧的剧评（带评分），同 iOS 详情页「剧评」：核心 comments 不带 vid 就是整部剧的 */
    suspend fun reviews(id: String, cursor: String): ReviewPage = io {
        val res = CoreBridge.call("comments", JSONObject().put("id", id).put("vid", "").put("cursor", cursor))
        val rows = res.optJSONArray("items")
        val items = (0 until (rows?.length() ?: 0)).mapNotNull { rows?.optJSONObject(it) }.mapNotNull {
            val text = it.optString("text").trim()
            if (text.isEmpty()) null else Review(it.optString("id").ifEmpty { text.take(12) }, it.optString("user", "红果用户").ifEmpty { "红果用户" },
                it.optString("avatar"), text, it.optLong("likes"), it.optInt("rating", it.optString("score").toIntOrNull() ?: 0))
        }
        ReviewPage(items, res.optLong("total", res.optLong("comment_cnt")), res.optString("cursor"), res.optBoolean("has_more"))
    }

    /** 同系列的各季（专辑首页盒子下面的选季） */
    suspend fun seasons(id: String): List<Repo.Season> = io { Repo.seasons(id, "") }

    /** 这一集的官方点赞数 / 评论数（详情接口带的，有内存缓存）；拿不到的是 null */
    suspend fun episodeStats(item: PlayItem): Pair<Long?, Long?> = io {
        val eps = Repo.detail(item.seriesId).episodes
        val e = eps.firstOrNull { !item.vid.isNullOrEmpty() && it.vid == item.vid } ?: eps.getOrNull(item.index)
        Pair(e?.likes?.takeIf { it >= 0 }, e?.comments?.takeIf { it >= 0 })
    }

    /** 联想词；其中正好是剧名的那几条带上封面和集数 */
    suspend fun suggest(query: String): List<Suggestion> = io {
        val q = query.trim()
        if (q.isEmpty()) return@io emptyList()
        val data = CoreBridge.call("suggest", JSONObject().put("q", q))
        val byTitle = LinkedHashMap<String, Suggestion>()
        data.optJSONArray("series")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id"); val title = o.optString("title").trim()
                if (id.isEmpty() || title.isEmpty() || byTitle.containsKey(title)) continue
                byTitle[title] = Suggestion(title, SeriesRef(id, title, o.optString("cover")), o.optInt("episodes"))
            }
        }
        val out = ArrayList<Suggestion>()
        val seen = HashSet<String>()
        data.optJSONArray("items")?.let { arr ->
            for (i in 0 until arr.length()) {
                val w = arr.optString(i).trim()
                if (w.isEmpty() || !seen.add(w)) continue
                out.add(byTitle[w] ?: Suggestion(w))
            }
        }
        // 只在剧那一路里出现的也补上，排在词后面
        for ((title, s) in byTitle) if (seen.add(title)) out.add(s)
        out
    }

    suspend fun search(query: String, page: Int): OnlineSearch.Page = io { OnlineSearch.page(query, page) }

    /** 粘进来的红果分享链接 / 整段分享口令 → 那部剧。认不出来返回 null */
    suspend fun resolveShare(text: String): SeriesRef? = io {
        val id = try { CoreBridge.call("share.resolve", JSONObject().put("q", text)).optString("bookId") } catch (_: Throwable) { "" }
        if (id.isEmpty()) return@io null
        val d = try { Repo.detail(id) } catch (_: Throwable) { null }
        SeriesRef(id, d?.title ?: "", d?.cover ?: "")
    }

    /** 在西饭 / 河马里搜（不走取源核心） */
    suspend fun sourceSearch(source: String, query: String, page: Int): OtherSources.Page =
        withContext(Dispatchers.IO) { OtherSources.search(source, query, page) }

    /** [web]：主路的地址放不出来，直接换官网备用片源 */
    suspend fun source(item: PlayItem, web: Boolean = false): PlaySource = io {
        // 离线下好的集直接播本机文件（不走网络）
        Offline.localFile(item.vid ?: Offline.entry(item.seriesId)?.episodes?.getOrNull(item.index)?.vid)?.let { f ->
            return@io PlaySource(android.net.Uri.fromFile(f).toString(), item.vid ?: Offline.entry(item.seriesId)!!.episodes[item.index].vid, "离线", listOf("离线"))
        }
        val vid = item.vid?.takeIf { it.isNotEmpty() }
            ?: Repo.detail(item.seriesId).episodes.getOrNull(item.index)?.vid?.takeIf { it.isNotEmpty() }
            ?: throw IOException("这一集没有可播放的地址")
        if (web) return@io WebFallback.source(vid)
        val gears = try {
            Repo.play(vid, Repo.DEVICE_LEVEL_H265).ifEmpty { throw IOException("没有拿到播放地址") }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException || e is InterruptedException || OtherSources.`is`(vid)) throw e
            android.util.Log.i("GuoDuo", "主路取源失败，换官网备用：${e.message}")
            return@io try { WebFallback.source(vid) } catch (f: Exception) {
                e.addSuppressed(f)
                // 红果那边这一集还在审核（新更新的集常见），原始错误码用户看不懂，换成能看懂的话
                if (CONTENT_VERIFYING.containsMatchIn(e.message.orEmpty())) throw IOException("这一集还在审核中，暂时放不了，过一会儿再点重试", e)
                throw e
            }
        }
        val usable = VideoDecoderSupport.compatible(gears).ifEmpty { gears }
        val prefer = Quality.current.let { if (it == Quality.AUTO) Quality.auto(vid, usable, PlaybackCompatibility.maxShortSide()) else it }
        val gear = Repo.pickGear(usable, prefer, PlaybackCompatibility.maxShortSide())
            ?: throw IOException("没有这台设备能播的清晰度")
        val url = gear.mainUrl?.takeIf { it.isNotEmpty() } ?: throw IOException("播放地址为空")
        android.util.Log.i("GuoDuo", "清晰度可选=${gears.map { "${it.definition}/${it.codec}" }} 本机能播=${usable.map { it.definition }} 上限=${PlaybackCompatibility.maxShortSide()} 选中=${gear.definition}/${gear.codec}")
        PlaySource(url, vid, gear.definition ?: "", usable.mapNotNull { it.definition }.distinct().sortedByDescending { it.filter(Char::isDigit).toIntOrNull() ?: 0 })
    }

    /** 这一集的评论。vid 还没拿到时核心会退到第 1 集 */
    private fun comment(o: JSONObject): Comment {
        val pics = o.optJSONArray("images")
        return Comment(
            o.optString("id"), o.optString("user"), o.optString("avatar"), o.optString("text"), o.optLong("likes"),
            userId = o.optString("userId"), liked = o.optBoolean("liked"), created = o.optLong("created"), replies = o.optInt("replyCount"),
            images = (0 until (pics?.length() ?: 0)).mapNotNull { pics?.optJSONObject(it) }
                .map { CommentImage(it.optString("url"), it.optInt("width"), it.optInt("height")) }.filter { it.url.isNotEmpty() },
            replyTo = o.optString("replyTo"),
        )
    }

    private fun commentPage(res: JSONObject): CommentPage {
        val rows = res.optJSONArray("items")
        val items = (0 until (rows?.length() ?: 0)).mapNotNull { rows?.optJSONObject(it) }.map(::comment)
            .filter { it.id.isNotEmpty() && (it.text.isNotBlank() || it.images.isNotEmpty()) }
        return CommentPage(items, res.optLong("comment_cnt", res.optLong("total")), res.optString("cursor"), res.optBoolean("has_more"))
    }

    /** 评论挂在分集上，没有分集编号就用第 1 集的 */
    private fun commentVid(seriesId: String, vid: String?): String =
        vid?.takeIf { it.isNotEmpty() } ?: Repo.detail(seriesId)?.episodes?.firstOrNull()?.vid ?: ""

    suspend fun comments(seriesId: String, vid: String?, cursor: String): CommentPage = io {
        commentPage(CoreBridge.call("comments", JSONObject().put("id", seriesId).put("vid", commentVid(seriesId, vid)).put("cursor", cursor)))
    }

    suspend fun commentReplies(seriesId: String, vid: String?, commentId: String, cursor: String): CommentPage = io {
        commentPage(CoreBridge.call("comments.replies", JSONObject().put("seriesId", seriesId).put("vid", commentVid(seriesId, vid)).put("commentId", commentId).put("cursor", cursor)))
    }

    suspend fun likeComment(id: String, liked: Boolean, isReply: Boolean) {
        io { CoreBridge.call("comments.like", JSONObject().put("commentId", id).put("liked", liked).put("isReply", isReply)) }
    }

    /** to 有值 = 回复；jpeg 是要带的那张图 */
    suspend fun sendComment(seriesId: String, vid: String?, text: String, jpeg: ByteArray?, to: ReplyTarget?): Comment = io {
        val p = JSONObject().put("id", seriesId).put("seriesId", seriesId).put("vid", commentVid(seriesId, vid)).put("text", text)
        if (jpeg != null) {
            val data = android.util.Base64.encodeToString(jpeg, android.util.Base64.NO_WRAP)
            val up = CoreBridge.call("comments.upload", JSONObject().put("data", data).put("name", "comment.jpg").put("mime", "image/jpeg"))
            p.put("images", org.json.JSONArray().put(up))
        }
        if (to != null) {
            p.put("commentId", to.comment)
            to.reply?.let { p.put("replyId", it.id).put("userId", it.userId) }
        }
        comment(CoreBridge.call(if (to == null) "comments.send" else "comments.reply", p))
    }

    suspend fun history(): List<Store.Item> = io { Store.history() }
    suspend fun favorites(): List<Store.Item> = io { Store.favorites() }
    suspend fun watched(id: String): Store.Item? = io { Store.watched(id) }
    /** 看过的集（从 0 数） */
    suspend fun watchedEpisodes(id: String): Set<Int> = io { Store.watchedEpisodes(id) }
    suspend fun likes(): List<Store.Item> = io { Store.likes() }

    /** 这一集的弹幕，按出场时间排好。西饭 / 河马没有弹幕 */
    suspend fun danmaku(seriesId: String, vid: String?, durationSec: Int): List<Bullet> = io {
        if (vid.isNullOrEmpty() || OtherSources.`is`(seriesId)) return@io emptyList()
        val arr = Browse.danmaku(seriesId, vid, durationSec).optJSONArray("items") ?: return@io emptyList()
        val out = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val text = o.optString("text").replace(Regex("[\\r\\n]+"), " ").trim()
            if (text.isEmpty()) null else Bullet(text, o.optLong("offsetMs", 0L).coerceAtLeast(0L), o.optString("id"), o.optLong("likes"), o.optBoolean("liked"))
        }.sortedBy { it.offsetMs }
        android.util.Log.i("GuoDuo", "弹幕 ${out.size} 条 vid=$vid")
        out
    }

    /** 发弹幕，回（弹幕编号, 红果给的状态）。addOneParent = 跟着哪条加一 */
    suspend fun sendDanmaku(seriesId: String, vid: String, text: String, offsetMs: Long, addOneParent: String = ""): Pair<String, Int> = io {
        val r = CoreBridge.call("danmaku.send", JSONObject().put("id", seriesId).put("vid", vid).put("text", text).put("offsetMs", offsetMs).put("addOneParent", addOneParent))
        android.util.Log.i("GuoDuo", "发弹幕 已提交 状态=${r.optInt("status", -1)}")
        (r.optJSONObject("item")?.optString("id") ?: "") to r.optInt("status", -1)
    }

    /** 对一条弹幕：like / dislike / addOne / report / reply */
    suspend fun danmakuAct(kind: String, on: Boolean, b: Bullet, seriesId: String, vid: String, extra: Map<String, Any> = emptyMap()) {
        io {
            val p = JSONObject().put("kind", kind).put("on", on).put("commentId", b.id).put("id", seriesId).put("vid", vid).put("text", b.text)
            extra.forEach { (k, v) -> p.put(k, v) }
            CoreBridge.call("danmaku.act", p)
        }
    }

    /** 从书架里删一条：key = history / fav / like */
    suspend fun remove(key: String, id: String) = io { Store.remove(key, id) }

    /** 缓存占了多少（封面缓存 + 缓存目录里的其他东西），不含 App 本体和观看记录 */
    suspend fun cacheBytes(context: android.content.Context): Long = withContext(Dispatchers.IO) {
        (context.cacheDir.walkBottomUp().filter { it.isFile }.sumOf { it.length() })
    }
    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    suspend fun clearCache(context: android.content.Context) = withContext(Dispatchers.IO) {
        val loader = coil.Coil.imageLoader(context)
        loader.memoryCache?.clear()
        loader.diskCache?.clear()
        // 视频缓存目录播放器正占着，按条目清，不能直接删文件夹
        me.rrmm.guoduo.player.MediaCache.clear(context)
        context.cacheDir.listFiles()?.forEach { if (it.name != "image_cache" && it.name != me.rrmm.guoduo.player.MediaCache.DIR) it.deleteRecursively() }
    }
    suspend fun isFavorite(id: String): Boolean = io { Store.isFavorite(id) }
    suspend fun toggleFavorite(ref: SeriesRef, vid: String?): Boolean = io {
        Store.toggleFavorite(ref.id, ref.title, ref.cover, vid)
        Store.isFavorite(ref.id)
    }

    /** 点赞只记在本机，按「哪一集」记 */
    suspend fun isLiked(item: PlayItem): Boolean = io { Store.isLiked(item.key) }
    suspend fun toggleLike(item: PlayItem): Boolean = io {
        Store.favorites()   // 先让旧版「点赞并入收藏」的一次性迁移跑完，免得把这条当成一部剧并进去
        Store.toggleLike(item.key, item.title, item.cover, item.vid)
        Store.isLiked(item.key)
    }

    suspend fun markHistory(item: PlayItem, vid: String) = io {
        Store.markHistory(item.seriesId, item.title, item.number, item.index, vid, item.cover)
    }

    suspend fun progress(item: PlayItem, positionMs: Long, durationMs: Long) = io {
        Store.progress(item.seriesId, item.index, positionMs.toInt(), durationMs.toInt())
    }
}

/** 一条弹幕：内容 + 在这一集的第几毫秒出场 */
class Bullet(val text: String, val offsetMs: Long, val id: String = "", val likes: Long = 0, val liked: Boolean = false, val mine: Boolean = false)
