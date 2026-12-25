package me.rrmm.guoduo.data

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * 备用取源（同 iOS core/web-fallback.cjs）：红果官网网页播放器的公开接口，完整一集 360P H.264，不加密。
 * 官网只放每部剧前几集，所以只在取源核心拿不到地址、或拿到了也放不出来时才用。
 */
object WebFallback {
    private const val API = "https://hongguoduanju.com/api/video/protected/fallback-play-info"
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"
    private val HOST = Regex("(^|\\.)(qznovelvod|fqnovelvod|douyinvod)\\.com$", RegexOption.IGNORE_CASE)
    const val DEFINITION = "360p"

    /** 在 IO 线程调用；官网没放这一集就抛错 */
    fun source(vid: String): PlaySource {
        if (!vid.matches(Regex("\\d{1,30}"))) throw IOException("分集编号无效")
        val c = URL(API).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 8000; c.readTimeout = 8000
            c.instanceFollowRedirects = false
            c.doOutput = true
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Accept", "application/json")
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Referer", "https://hongguoduanju.com/")
            c.outputStream.use { it.write(JSONObject().put("item_id", vid).toString().toByteArray()) }
            val status = c.responseCode
            if (status == 403) throw IOException("播放接口暂时失效，备用片源只有前几集")
            if (status != 200) throw IOException("备用片源暂不可用（$status）")
            val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            if ((j.optJSONObject("base_resp")?.optInt("StatusCode") ?: j.optInt("code")) != 0) throw IOException("备用片源没有这一集")
            val url = j.optString("main_url").replaceFirst("http://", "https://")
            val u = try { URI(url) } catch (_: Exception) { null }
            if (u == null || u.scheme != "https" || u.userInfo != null || !HOST.containsMatchIn(u.host.orEmpty())) throw IOException("备用片源地址无效")
            return PlaySource(url, vid, DEFINITION, listOf(DEFINITION))
        } finally {
            c.disconnect()
        }
    }
}
