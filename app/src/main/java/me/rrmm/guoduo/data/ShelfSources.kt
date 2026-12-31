package me.rrmm.guoduo.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ink.pengfei.lvguo.App
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

/** 专辑架上来自「我的片源」的一盒 */
sealed interface ShelfExternal {
    val id: String
    data class Vod(val item: VodItem) : ShelfExternal { override val id get() = item.id }
    data class Nas(val item: NasItem) : ShelfExternal { override val id get() = "nas:${item.id}" }
}

/** 专辑架上的一个片源分类 */
sealed interface SourceShelf {
    val key: String
    data class Nas(val library: String, val genre: String) : SourceShelf { override val key get() = "nas|$library|$genre" }
    data class Vod(val site: String, val type: String) : SourceShelf { override val key get() = "vod|$site|$type" }
}

/** 「我的片源」在首页专辑架上的影库和片单，同 iOS HGShelfSources */
object ShelfSources {
    /** 放到首页的 NAS 影库；题材一起存下来，开 App 时不用等 NAS 回应 */
    data class Library(val id: String, val name: String, val genres: List<String> = emptyList())
    private data class Shelf(val items: List<ShelfExternal> = emptyList(), val next: Int = 0, val more: Boolean = true)

    private const val KEY = "shelf_nas_libraries_v1"
    var libraries by mutableStateOf<List<Library>>(emptyList()); private set
    /** 连上 NAS 后还没挑过影库 */
    var needsChoice by mutableStateOf(true); private set
    private val shelves = mutableStateMapOf<String, Shelf>()
    private val errors = mutableStateMapOf<String, String>()
    private val loading = HashSet<String>()
    private val refreshed = HashSet<String>()

    init {
        App.prefs().getString(KEY, null)?.let { raw ->
            runCatching {
                val a = JSONArray(raw)
                libraries = (0 until a.length()).map { i ->
                    val o = a.getJSONObject(i); val g = o.getJSONArray("genres")
                    Library(o.getString("id"), o.getString("name"), (0 until g.length()).map { g.getString(it) })
                }
                needsChoice = false
            }
        }
    }

    private fun save() {
        val a = JSONArray()
        libraries.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("genres", JSONArray(it.genres))) }
        App.prefs().edit().putString(KEY, a.toString()).apply()
    }

    fun choose(l: List<Library>) {
        libraries = l.map { n -> n.copy(genres = libraries.firstOrNull { it.id == n.id }?.genres.orEmpty()) }
        needsChoice = false; refreshed.clear(); save()
    }

    /** 断开 NAS：影库和片单都清掉，下次连上重新挑 */
    fun forgetNas() {
        libraries = emptyList(); needsChoice = true; refreshed.clear()
        shelves.keys.filter { it.startsWith("nas|") }.forEach { shelves.remove(it) }
        errors.keys.filter { it.startsWith("nas|") }.forEach { errors.remove(it) }
        App.prefs().edit().remove(KEY).apply()
    }

    fun items(c: SourceShelf): List<ShelfExternal>? = shelves[c.key]?.items ?: if (errors[c.key] == null) null else emptyList()
    fun error(c: SourceShelf): String? = errors[c.key]

    /** 每次打开 App 更新一遍各影库的题材 */
    suspend fun loadGenres() {
        if (Jellyfin.account == null) return
        for (id in libraries.map { it.id }.filter { it !in refreshed }) {
            val g = try { Jellyfin.genres(id) } catch (e: CancellationException) { throw e } catch (_: Exception) { continue }
            val old = libraries.firstOrNull { it.id == id } ?: continue
            refreshed += id
            if (old.genres != g) { libraries = libraries.map { if (it.id == id) it.copy(genres = g) else it }; save() }
        }
    }

    suspend fun load(c: SourceShelf) { if (shelves[c.key] == null) more(c) }
    suspend fun retry(c: SourceShelf) { errors.remove(c.key); shelves.remove(c.key); more(c) }

    suspend fun more(c: SourceShelf) {
        val s = shelves[c.key] ?: Shelf()
        if (!s.more || !loading.add(c.key)) return
        try {
            val fresh: List<ShelfExternal>; val next: Int; val more: Boolean
            when (c) {
                is SourceShelf.Vod -> {
                    val p = VodApi.list(VodStore.site(c.site) ?: return, c.type, s.next + 1)
                    fresh = p.items.map { ShelfExternal.Vod(it) }
                    next = s.next + 1; more = p.items.isNotEmpty() && next < p.pages
                }
                is SourceShelf.Nas -> {
                    val p = Jellyfin.items(c.library, "", false, s.next, c.genre)
                    // 等回应的时候断开了，或不放首页了
                    if (libraries.none { it.id == c.library }) return
                    fresh = p.items.map { ShelfExternal.Nas(it) }
                    next = s.next + p.items.size; more = p.items.isNotEmpty() && next < p.total
                }
            }
            val have = s.items.mapTo(HashSet()) { it.id }
            shelves[c.key] = Shelf(s.items + fresh.filter { have.add(it.id) }, next, more)
            errors.remove(c.key)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            // 已经有片了，翻页失败就留着原来的
            if (s.items.isEmpty()) errors[c.key] = sourceError(e)
        } finally { loading.remove(c.key) }
    }
}
