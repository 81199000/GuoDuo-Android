package me.rrmm.guoduo.data

import ink.pengfei.lvguo.App
import ink.pengfei.lvguo.media.PlaybackCompatibility
import ink.pengfei.lvguo.media.VideoDecoderSupport
import ink.pengfei.lvguo.model.Series
import ink.pengfei.lvguo.net.Browse
import ink.pengfei.lvguo.net.OnlineSearch
import ink.pengfei.lvguo.net.Repo
import ink.pengfei.lvguo.store.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** 一部剧在界面之间传递时用的最小信息。 */
data class SeriesRef(val id: String, val title: String, val cover: String)

fun Series.ref() = SeriesRef(seriesId ?: "", title ?: "", cover ?: "")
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

data class Comment(val id: String, val user: String, val avatar: String, val text: String, val likes: Long)
data class CommentPage(val items: List<Comment>, val total: Long, val next: String, val more: Boolean)

fun Throwable.readable(): String = message?.takeIf { it.isNotBlank() } ?: javaClass.simpleName

/** 界面调核心的唯一入口：全部切到 IO 线程，核心调用是阻塞的。 */
object Api {
    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) {
        App.coreError?.let { throw IOException(it) }
        block()
    }

    suspend fun rank(board: String): List<Series> = io { Repo.rank(board, Repo.DEFAULT_CELL, 30) }

    suspend fun feed(offset: Int, first: Boolean): Browse.Result =
        io { Browse.forYou(Browse.CH_RECOMMEND, offset, first) }

    suspend fun detail(id: String): Repo.Detail = io { Repo.detail(id) }

    suspend fun suggest(query: String): List<String> = io { OnlineSearch.suggest(query) }

    suspend fun search(query: String, page: Int): OnlineSearch.Page = io { OnlineSearch.page(query, page) }

    suspend fun source(item: PlayItem): PlaySource = io {
        val vid = item.vid?.takeIf { it.isNotEmpty() }
            ?: Repo.detail(item.seriesId).episodes.getOrNull(item.index)?.vid?.takeIf { it.isNotEmpty() }
            ?: throw IOException("这一集没有可播放的地址")
        val gears = Repo.play(vid, Repo.DEVICE_LEVEL_H265)
        if (gears.isEmpty()) throw IOException("没有拿到播放地址")
        val usable = VideoDecoderSupport.compatible(gears).ifEmpty { gears }
        // "auto" = 这台机器能播的最高一档
        val prefer = App.prefs().getString("quality", "720p").takeIf { it != "auto" } ?: ""
        val gear = Repo.pickGear(usable, prefer, PlaybackCompatibility.maxShortSide())
            ?: throw IOException("没有这台设备能播的清晰度")
        val url = gear.mainUrl?.takeIf { it.isNotEmpty() } ?: throw IOException("播放地址为空")
        android.util.Log.i("GuoDuo", "清晰度可选=${gears.map { "${it.definition}/${it.codec}" }} 本机能播=${usable.map { it.definition }} 上限=${PlaybackCompatibility.maxShortSide()} 选中=${gear.definition}/${gear.codec}")
        PlaySource(url, vid, gear.definition ?: "", usable.mapNotNull { it.definition }.distinct().sortedByDescending { it.filter(Char::isDigit).toIntOrNull() ?: 0 })
    }

    /** 这一集的评论。vid 还没拿到时核心会退到第 1 集 */
    suspend fun comments(seriesId: String, vid: String?, cursor: String): CommentPage = io {
        val res = Browse.comments(seriesId, vid ?: "", cursor)
        val rows = res.optJSONArray("comment")
        val items = (0 until (rows?.length() ?: 0)).mapNotNull { rows?.optJSONObject(it) }.map {
            val user = it.optJSONObject("user_info")
            Comment(it.optString("comment_id"), user?.optString("user_name") ?: "观众", user?.optString("user_avatar") ?: "", Browse.commentText(it), it.optLong("digg_count"))
        }.filter { it.text.isNotBlank() }
        CommentPage(items, res.optLong("comment_cnt"), res.optString("next_offset"), res.optBoolean("has_more"))
    }

    suspend fun history(): List<Store.Item> = io { Store.history() }
    suspend fun favorites(): List<Store.Item> = io { Store.favorites() }
    suspend fun watched(id: String): Store.Item? = io { Store.watched(id) }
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
