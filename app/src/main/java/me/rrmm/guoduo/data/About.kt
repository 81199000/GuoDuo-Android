package me.rrmm.guoduo.data

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ink.pengfei.lvguo.App
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

data class AboutItem(
    val id: String, val kind: String, val title: String, val subtitle: String, val icon: String, val url: String,
    val douyinId: String, val uid: String, val secUid: String, val button: String,
) {
    val usable: Boolean get() = when (kind) {
        "douyin" -> uid.isNotEmpty() || secUid.isNotEmpty()
        "app", "link" -> url.startsWith("https://")
        else -> false
    }
    val iconUrl: String? get() = when { icon.isEmpty() -> null; icon.startsWith("https://") -> icon; else -> "https://oneduo.app/about/$icon" }
}

data class AboutSection(val id: String, val title: String, val footer: String, val items: List<AboutItem>)

/** 关于页「关注我们」「我们的其他 App」：内容从官网拉，改了不用发版（同 iOS ODAboutStore）。拉不到用上次的，再没有用内置的。 */
object About {
    private const val URL_ = "https://oneduo.app/about/about.json"
    private const val APP = "guoduo-android"
    private const val CACHE = "od_about_content_v1"
    private const val FETCHED = "od_about_fetched_at"

    var sections by mutableStateOf(emptyList<AboutSection>()); private set
    private var loaded = false

    private fun load() {
        if (loaded) return
        loaded = true
        sections = App.prefs().getString(CACHE, null)?.let { try { parse(it) } catch (_: Throwable) { null } }?.ifEmpty { null } ?: parse(BUILTIN)
    }

    /** 最多 1 小时拉一次 */
    suspend fun refresh() {
        load()
        val now = System.currentTimeMillis()
        if (now - App.prefs().getLong(FETCHED, 0) in 0..3_600_000L) return
        try {
            val raw = siteJson(URL_) ?: return
            val fresh = parse(raw)
            // 网上那份是空的（写错删光了）就不覆盖
            if (fresh.isEmpty()) return
            sections = fresh
            App.prefs().edit().putLong(FETCHED, now).putString(CACHE, raw).apply()
        } catch (e: CancellationException) { throw e } catch (e: Throwable) {
            Log.i("GuoDuo", "关于页 没拉到 ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    private fun shows(o: JSONObject): Boolean {
        val only = o.strings("only")
        return (only.isEmpty() || APP in only) && APP !in o.strings("hide")
    }

    private fun parse(raw: String): List<AboutSection> {
        val a = JSONObject(raw).optJSONArray("sections") ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { shows(it) }.map { s ->
            val rows = s.optJSONArray("items")
            AboutSection(s.text("id"), s.text("title"), s.text("footer"),
                (0 until (rows?.length() ?: 0)).mapNotNull { rows?.optJSONObject(it) }.filter { shows(it) && it.text("id") != APP }.map { o ->
                    AboutItem(o.text("id"), o.text("kind"), o.text("title"), o.text("subtitle"), o.text("icon"), o.text("url"),
                        o.text("douyin_id"), o.text("uid"), o.text("sec_uid"), o.text("button"))
                }.filter { it.usable && it.title.isNotEmpty() })
        }.filter { it.items.isNotEmpty() }
    }

    private const val BUILTIN = """{"sections":[
{"id":"follow","title":"关注我们","footer":"使用教程、新功能都先在抖音发，长按可复制抖音号","items":[
{"id":"douyin","kind":"douyin","title":"抖音 · 無為","subtitle":"抖音号 102071606","douyin_id":"102071606","uid":"59242987601","sec_uid":"MS4wLjABAAAAngpQC5c8sepqe-05JX9zV8agpTy34e9rOeLOLUGIWZQ","button":"去关注"}]},
{"id":"family","title":"我们的其他 App","items":[
{"id":"yinduo","kind":"app","title":"音多 YinDuo","subtitle":"音乐本无门户，多平台聚合（iPhone）","icon":"yinduo.png","url":"https://github.com/81199000/YinDuo"},
{"id":"douduo","kind":"app","title":"抖多 DouDuo","subtitle":"第三方抖音客户端","icon":"douduo.png","url":"https://github.com/81199000/DouDuo"},
{"id":"guoduo","kind":"app","title":"果多 GuoDuo","subtitle":"红果短剧客户端（iPhone）","icon":"guoduo.png","url":"https://github.com/81199000/GuoDuo"},
{"id":"guoduo-tv","kind":"app","title":"果多 TV","subtitle":"安卓电视版","icon":"guoduo.png","url":"https://github.com/81199000/GuoDuo-TV"},
{"id":"oneduo","kind":"app","title":"一键签 OneDuo","subtitle":"电脑一键签名装机","icon":"oneduo.png","url":"https://github.com/81199000/OneDuo"},
{"id":"download","kind":"link","title":"全部下载","subtitle":"oneduo.app","icon":"oneduo.png","url":"https://oneduo.app"}]}]}"""
}
