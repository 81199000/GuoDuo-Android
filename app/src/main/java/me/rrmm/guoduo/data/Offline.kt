package me.rrmm.guoduo.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ink.pengfei.lvguo.App
import ink.pengfei.lvguo.img.ImageUrls
import ink.pengfei.lvguo.store.Store
import ink.pengfei.lvguo.model.Episode
import ink.pengfei.lvguo.net.RedFruitUserAgent
import ink.pengfei.lvguo.net.Repo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * 离线下载（同 iOS HGOffline）：详情页一次选好几集（全集 / 没看的 / 自选），一集一集下到 App 私有目录。
 * 文件只在 App 里（filesDir/offline/剧/集.mp4），不进相册、不能导出；封面跟着存一张 cover.jpg。
 * 播放时本地有这集就直接播本地文件（PlayerHolder 先问 [localFile]）。
 * 「我的 → 离线」开了以后，首页专辑架只摆下好的剧。
 */
object Offline {
    const val MODE_KEY = "offline.mode"

    sealed interface State {
        data object Queued : State
        data class Downloading(val progress: Float) : State
        data object Done : State
        data class Failed(val reason: String) : State
    }

    class Item(val vid: String, val index: Int, val number: Int, state: State, bytes: Long = 0, /** 点下载的时间，按它先进先出；旧数据没有就排最前 */ var queuedAt: Long = 0) {
        var state by mutableStateOf(state)
        var bytes by mutableStateOf(bytes)
        val done get() = state == State.Done
    }

    class Series(
        val id: String, val title: String, val cover: String, val intro: String,
        /** 全部分集（vid / 集号），离线时拼详情用 */
        val episodes: List<Ep>,
        items: List<Item>,
        val addedAt: Long,
    ) {
        val items = mutableStateListOf<Item>().apply { addAll(items) }
        val doneCount get() = items.count { it.done }
        val pendingCount get() = items.count { !it.done }
        val failedCount get() = items.count { it.state is State.Failed }
        val bytes get() = items.sumOf { it.bytes }
        val activeProgress get() = items.firstNotNullOfOrNull { (it.state as? State.Downloading)?.progress }
    }

    data class Ep(val vid: String, val number: Int, val title: String)

    val all = mutableStateListOf<Series>()
    var mode by mutableStateOf(false)
        private set

    private val scope = MainScope()
    private var worker: Job? = null
    private var loaded = false
    /** vid → 下好的文件（播放线程也要读，单独一份并发表） */
    private val doneFiles = ConcurrentHashMap<String, File>()

    private fun root(): File = File(App.ctx().filesDir, "offline").apply { mkdirs() }
    private fun indexFile() = File(root(), "index.json")
    private fun safe(s: String) = s.replace(":", "_").replace("/", "_")
    private fun folder(id: String) = File(root(), safe(id))
    private fun file(id: String, vid: String) = File(folder(id), "${safe(vid)}.mp4")
    fun coverFile(id: String) = File(folder(id), "cover.jpg")

    fun load() {
        if (loaded) return
        loaded = true
        mode = App.prefs().getBoolean(MODE_KEY, false)
        try {
            val arr = JSONArray(indexFile().takeIf { it.exists() }?.readText() ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val eps = o.optJSONArray("episodes") ?: JSONArray()
                val its = o.optJSONArray("items") ?: JSONArray()
                all.add(
                    Series(
                        o.optString("id"), o.optString("title"), o.optString("cover"), o.optString("intro"),
                        (0 until eps.length()).map { eps.getJSONObject(it).let { e -> Ep(e.optString("vid"), e.optInt("number"), e.optString("title")) } },
                        (0 until its.length()).map {
                            val e = its.getJSONObject(it)
                            val st: State = when (e.optString("state")) { "done" -> State.Done; "failed" -> State.Failed(e.optString("reason")); else -> State.Queued }
                            Item(e.optString("vid"), e.optInt("index"), e.optInt("number"), st, e.optLong("bytes"), e.optLong("queuedAt"))
                        },
                        o.optLong("addedAt"),
                    ),
                )
            }
        } catch (_: Throwable) { }
        refreshIndex()
        pump()
    }

    fun switchMode(on: Boolean) { mode = on; App.prefs().edit().putBoolean(MODE_KEY, on).apply() }

    fun entry(id: String): Series? = all.firstOrNull { it.id == id }
    val playable: List<Series> get() = all.filter { it.doneCount > 0 }
    val totalBytes: Long get() = all.sumOf { it.bytes }
    fun sizeText(): String = me.rrmm.guoduo.ui.bytesText(totalBytes)

    /** 播放器起播前问：这集下好了没有 */
    fun localFile(vid: String?): File? = vid?.let { doneFiles[it] }?.takeIf { it.exists() }

    /** 离线时从断点那集往后找第一集下好的；没有就从头找 */
    fun firstDownloaded(seriesId: String, vids: List<String?>, from: Int): Int? {
        val e = entry(seriesId) ?: return null
        val done = e.items.filter { it.done }.map { it.vid }.toSet()
        if (from in vids.indices && vids[from] in done) return from
        return (from.coerceAtLeast(0) until vids.size).firstOrNull { vids[it] in done } ?: vids.indices.firstOrNull { vids[it] in done }
    }

    /** 没网时拼一份详情：只含下好的集（播放页 / 详情页回落用） */
    fun detail(id: String): Repo.Detail? {
        val e = entry(id) ?: return null
        return Repo.Detail().apply {
            title = e.title; cover = coverUri(e); intro = e.intro; episodeCount = e.episodes.size
            // 保留全部分集（集号对得上断点），没下的集播放时会提示没网
            e.episodes.forEach { ep -> episodes.add(Episode().apply { vid = ep.vid; index = ep.number; title = ep.title }) }
        }
    }

    /** 封面：本机有就用本机文件 */
    fun coverUri(e: Series): String = coverFile(e.id).takeIf { it.exists() }?.let { "file://${it.absolutePath}" } ?: e.cover

    fun enqueue(id: String, title: String, cover: String, detail: Repo.Detail, pick: List<Int>) {
        load()
        val e = entry(id) ?: Series(
            id, title, cover, detail.intro ?: "",
            detail.episodes.mapIndexed { i, ep -> Ep(ep.vid ?: "", ep.index.takeIf { it > 0 } ?: (i + 1), ep.title ?: "") },
            emptyList(), System.currentTimeMillis(),
        ).also { all.add(0, it) }
        val now = System.currentTimeMillis()
        for (i in pick) {
            val ep = detail.episodes.getOrNull(i) ?: continue
            val vid = ep.vid?.takeIf { it.isNotEmpty() } ?: continue
            val old = e.items.firstOrNull { it.vid == vid }
            if (old == null) e.items.add(Item(vid, i, ep.index.takeIf { it > 0 } ?: (i + 1), State.Queued, queuedAt = now))
            else if (old.state is State.Failed) { old.state = State.Queued; old.queuedAt = now }
        }
        e.items.sortBy { it.index }
        save(); pump()
    }

    fun retryFailed(id: String) {
        val now = System.currentTimeMillis()
        entry(id)?.items?.forEach { if (it.state is State.Failed) { it.state = State.Queued; it.queuedAt = now } }
        save(); pump()
    }

    fun cancelPending(id: String) {
        val e = entry(id) ?: return
        delete(id, e.items.filter { !it.done }.map { it.vid }.toSet())
    }

    /** 删一部（vids = null）或其中几集；删空了连封面带目录一起删 */
    fun delete(id: String, vids: Set<String>? = null) {
        val e = entry(id) ?: return
        val targets = e.items.filter { vids == null || it.vid in vids }
        targets.forEach { file(id, it.vid).delete() }
        e.items.removeAll(targets.toSet())
        if (e.items.isEmpty()) { folder(id).deleteRecursively(); all.remove(e) }
        save(); refreshIndex()
        if (targets.any { it.state is State.Downloading }) { worker?.cancel(); worker = null; pump() }
    }

    // MARK: 清理

    /** 看过的集：断点那集之前下好的（断点那集正在看，留着） */
    fun watchedVids(e: Series): Set<String> {
        val seen = try { Store.watched(e.id) } catch (_: Throwable) { null } ?: return emptySet()
        val before = e.episodes.take(seen.episodeIndex.coerceAtLeast(0)).map { it.vid }.toSet()
        return e.items.filter { it.done && it.vid in before }.map { it.vid }.toSet()
    }

    suspend fun watchedSummary(): Pair<Int, Long> = withContext(Dispatchers.IO) {
        var n = 0; var b = 0L
        for (e in all.toList()) { val w = watchedVids(e); n += w.size; b += e.items.filter { it.vid in w }.sumOf { it.bytes } }
        n to b
    }

    suspend fun cleanWatched() {
        val plan = withContext(Dispatchers.IO) { all.toList().map { it.id to watchedVids(it) } }
        plan.forEach { (id, w) -> if (w.isNotEmpty()) delete(id, w) }
    }

    fun cleanAll() {
        worker?.cancel(); worker = null
        all.clear(); doneFiles.clear()
        root().deleteRecursively(); root()
        save()
    }

    // MARK: 下载

    private fun pump() {
        if (worker?.isActive == true) return
        worker = scope.launch {
            while (true) {
                val (s, item) = nextQueued() ?: break
                run(s, item)
            }
        }
    }

    /** 先点的先下：按点击时间排，同一次点的按集号 */
    private fun nextQueued(): Pair<Series, Item>? =
        all.flatMap { s -> s.items.filter { it.state == State.Queued }.map { s to it } }
            .minWithOrNull(compareBy({ it.second.queuedAt }, { it.second.index }))

    private suspend fun run(s: Series, item: Item) {
        item.state = State.Downloading(0f)
        saveCover(s)
        var reason = "下载失败"
        for (attempt in 0 until 3) {
            if (attempt > 0) delay(attempt * 3000L)
            if (s.items.none { it === item }) return
            try {
                val target = file(s.id, item.vid)
                val bytes = withContext(Dispatchers.IO) { fetch(s, item, target) }
                if (s.items.none { it === item }) { target.delete(); return }
                item.bytes = bytes; item.state = State.Done
                save(); refreshIndex()
                return
            } catch (e: CancellationException) {
                if (item.state is State.Downloading) item.state = State.Queued
                throw e
            } catch (e: Throwable) {
                reason = e.message?.takeIf { it.isNotBlank() } ?: "下载失败"
            }
        }
        item.state = State.Failed(reason)
        save()
    }

    /** 跟播放同一条取源（本机解密服务出整段 MP4），整集写到 .part 再改名 */
    private suspend fun fetch(s: Series, item: Item, target: File): Long {
        val source = Api.source(PlayItem(s.id, s.title, s.cover, item.index, item.number, item.vid, s.episodes.size, track = false))
        if (source.url.startsWith("file:")) return File(android.net.Uri.parse(source.url).path!!).length()
        target.parentFile?.mkdirs()
        val part = File(target.path + ".part")
        val conn = URL(source.url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000; conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", RedFruitUserAgent.video())
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("片源返回 $code")
            val total = conn.contentLengthLong
            var got = 0L
            var shown = 0f
            conn.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        kotlin.coroutines.coroutineContext.ensureActive()
                        val n = input.read(buf); if (n < 0) break
                        out.write(buf, 0, n); got += n
                        if (total > 0) {
                            val p = got.toFloat() / total
                            if (p - shown > 0.02f) { shown = p; withContext(Dispatchers.Main) { if (!item.done) item.state = State.Downloading(p) } }
                        }
                    }
                }
            }
            if (got < 1024) throw IOException("下到的文件不完整")
            target.delete()
            if (!part.renameTo(target)) throw IOException("存不进本机")
            return got
        } finally {
            conn.disconnect()
            part.delete()
        }
    }

    /** 封面跟视频一起存本机；没存到的每下一集补一次 */
    private fun saveCover(s: Series) {
        val target = coverFile(s.id)
        if (target.exists() || !s.cover.startsWith("http")) return
        scope.launch(Dispatchers.IO) {
            try {
                val url = ImageUrls.compatible(s.cover) ?: return@launch
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 8000; conn.readTimeout = 15000
                conn.setRequestProperty("User-Agent", RedFruitUserAgent.app())
                val bytes = conn.inputStream.use { it.readBytes() }
                conn.disconnect()
                if (bytes.isNotEmpty()) { target.parentFile?.mkdirs(); target.writeBytes(bytes) }
            } catch (_: Throwable) { }
        }
    }

    private fun save() {
        val arr = JSONArray()
        all.forEach { e ->
            arr.put(JSONObject().put("id", e.id).put("title", e.title).put("cover", e.cover).put("intro", e.intro).put("addedAt", e.addedAt)
                .put("episodes", JSONArray().apply { e.episodes.forEach { put(JSONObject().put("vid", it.vid).put("number", it.number).put("title", it.title)) } })
                .put("items", JSONArray().apply {
                    e.items.forEach {
                        val st = when (val x = it.state) { State.Done -> "done"; is State.Failed -> "failed"; else -> "queued" }
                        put(JSONObject().put("vid", it.vid).put("index", it.index).put("number", it.number).put("state", st).put("bytes", it.bytes).put("queuedAt", it.queuedAt)
                            .put("reason", (it.state as? State.Failed)?.reason ?: ""))
                    }
                }))
        }
        try { indexFile().writeText(arr.toString()) } catch (_: Throwable) { }
    }

    private fun refreshIndex() {
        doneFiles.clear()
        all.forEach { e -> e.items.filter { it.done }.forEach { doneFiles[it.vid] = file(e.id, it.vid) } }
    }

}
