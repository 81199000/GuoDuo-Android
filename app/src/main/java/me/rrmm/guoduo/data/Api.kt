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

data class PlaySource(val url: String, val vid: String, val definition: String)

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
        val gear = Repo.pickGear(usable, App.prefs().getString("quality", "720p"), PlaybackCompatibility.maxShortSide())
            ?: throw IOException("没有这台设备能播的清晰度")
        val url = gear.mainUrl?.takeIf { it.isNotEmpty() } ?: throw IOException("播放地址为空")
        android.util.Log.i("GuoDuo", "清晰度可选=${gears.map { "${it.definition}/${it.codec}" }} 本机能播=${usable.map { it.definition }} 上限=${PlaybackCompatibility.maxShortSide()} 选中=${gear.definition}/${gear.codec}")
        PlaySource(url, vid, gear.definition ?: "")
    }

    suspend fun history(): List<Store.Item> = io { Store.history() }
    suspend fun favorites(): List<Store.Item> = io { Store.favorites() }
    suspend fun watched(id: String): Store.Item? = io { Store.watched(id) }
    suspend fun isFavorite(id: String): Boolean = io { Store.isFavorite(id) }
    suspend fun toggleFavorite(ref: SeriesRef, vid: String?): Boolean = io {
        Store.toggleFavorite(ref.id, ref.title, ref.cover, vid)
        Store.isFavorite(ref.id)
    }

    suspend fun markHistory(item: PlayItem, vid: String) = io {
        Store.markHistory(item.seriesId, item.title, item.number, item.index, vid, item.cover)
    }

    suspend fun progress(item: PlayItem, positionMs: Long, durationMs: Long) = io {
        Store.progress(item.seriesId, item.index, positionMs.toInt(), durationMs.toInt())
    }
}
