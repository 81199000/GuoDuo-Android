package me.rrmm.guoduo.player

import me.rrmm.guoduo.data.Jellyfin
import me.rrmm.guoduo.data.NasItem
import me.rrmm.guoduo.data.NasPlay
import me.rrmm.guoduo.data.PlayItem
import me.rrmm.guoduo.data.SourceException
import me.rrmm.guoduo.data.VodItem
import me.rrmm.guoduo.data.VodLine
import me.rrmm.guoduo.data.VodStore

/**
 * 我的片源（NAS 影片、影视接口）用短剧播放页放时的取址、换路重试和进度，同 iOS HGExternalPlayback。
 * 不进红果的观看记录、收藏和缓存。
 */
class ExternalPlayback private constructor(
    val items: List<PlayItem>, val names: List<String>, val startIndex: Int, val startMs: Long, private val source: Source,
) {
    private sealed interface Source {
        class Nas(val list: List<NasItem>) : Source
        class Vod(val item: VodItem, val line: VodLine) : Source
    }

    private var play: NasPlay? = null
    private var reporting = false
    private var line = ""

    companion object {
        /** 看过 30 秒才接着放；看到 95% 以后算看完，从头放 */
        private fun resume(at: Long, total: Long) = if (at > 30_000 && (total == 0L || at < total * 95 / 100)) at else 0L

        /** [list]：同一部剧的各集，上下滑换集；电影只有自己 */
        fun nas(item: NasItem, list: List<NasItem> = emptyList(), title: String? = null): ExternalPlayback {
            val all = if (list.any { it.id == item.id }) list else listOf(item)
            val at = all.indexOfFirst { it.id == item.id }
            val cover = Jellyfin.poster(item).orEmpty()
            return ExternalPlayback(
                all.mapIndexed { i, x -> PlayItem("nas:${item.id}", title ?: item.title, cover, i, x.number.takeIf { it > 0 } ?: (i + 1), null, all.size, track = false) },
                all.map { if (it.number > 0) "第 ${it.number} 集" else it.title }, at, resume(item.positionMs, item.durationMs), Source.Nas(all),
            )
        }

        fun vod(item: VodItem, line: VodLine, episode: Int): ExternalPlayback {
            val seen = VodStore.seen[item.id]?.takeIf { it.episode == episode }
            return ExternalPlayback(
                line.episodes.indices.map { PlayItem(item.id, item.title, item.cover, it, it + 1, null, line.episodes.size, track = false, intro = item.blurb) },
                line.episodes.map { it.name }, episode.coerceIn(line.episodes.indices), seen?.let { resume(it.positionMs, it.durationMs) } ?: 0L, Source.Vod(item, line),
            )
        }
    }

    private fun lines(s: Source.Vod, i: Int) = listOf(s.line) + s.item.lines.filter { it.name != s.line.name && i in it.episodes.indices }

    suspend fun resolve(i: Int, attempt: Int): String = when (source) {
        is Source.Nas -> Jellyfin.play(source.list[i], forceConvert = attempt > 0).also { play = it }.url
        is Source.Vod -> (lines(source, i).getOrNull(attempt) ?: throw SourceException("没有能放的线路")).let { line = it.name; it.episodes[i].url }
    }

    /** NAS：原文件放不了，或只换了封装但手机解不了，让 NAS 重转成 H.264 再试一次；影视接口：换一条线路 */
    fun canRetry(i: Int, attempt: Int, timedOut: Boolean): Boolean = when (source) {
        is Source.Nas -> attempt == 0 && (play?.direct == true || !timedOut)
        is Source.Vod -> attempt + 1 < lines(source, i).size
    }

    fun started(positionMs: Long) {
        if (source !is Source.Nas || reporting) return
        play?.let { reporting = true; Jellyfin.report(Jellyfin.Report.Start, it, positionMs, false) }
    }

    fun progress(i: Int, positionMs: Long, durationMs: Long, paused: Boolean) = when (source) {
        is Source.Nas -> { if (reporting) play?.let { Jellyfin.report(Jellyfin.Report.Progress, it, positionMs, paused) }; Unit }
        is Source.Vod -> VodStore.mark(source.item, line, i, positionMs, durationMs)
    }

    fun stopped(positionMs: Long) {
        val p = play ?: return
        play = null
        if (!reporting) return
        reporting = false
        Jellyfin.report(Jellyfin.Report.Stop, p, positionMs, true)
        if (positionMs > 0) onNasProgress?.invoke(p.itemId, positionMs)
    }

    /** NAS 列表上的进度条跟着更新 */
    var onNasProgress: ((String, Long) -> Unit)? = null
}
