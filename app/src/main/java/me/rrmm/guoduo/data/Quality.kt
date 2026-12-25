@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package me.rrmm.guoduo.data

import android.os.SystemClock
import android.util.LruCache
import androidx.media3.datasource.DataSource
import ink.pengfei.lvguo.App
import ink.pengfei.lvguo.model.Gear

/**
 * 清晰度设置（同 iOS HGQuality）：没选过就是「自动」。
 * 自动 = 按最近实测的下载速度，挑「码率 × 4 ≤ 网速」的最高一档；还没测到网速时先给最高档。
 */
object Quality {
    const val KEY = "quality"
    const val AUTO = "auto"
    private const val HEADROOM = 4.0

    val current: String get() = App.prefs().getString(KEY, AUTO) ?: AUTO

    /** 自动给每一集选过的档：预加载、正式播、重试要用同一档，不然预加载白下 */
    private val chosen = LruCache<String, String>(64)

    fun set(value: String) {
        App.prefs().edit().putString(KEY, value).apply()
        chosen.evictAll()
    }

    /** 各档大概的码率（同 iOS，按红果 HEVC 实测留了余量） */
    private fun bitrate(tier: Int): Double = when {
        tier >= 1000 -> 600_000.0
        tier >= 700 -> 350_000.0
        tier >= 500 -> 300_000.0
        tier >= 400 -> 270_000.0
        else -> 200_000.0
    }

    /** [gears] 是这台机器能播的；返回自动该放的那一档名称，空串 = 交给 pickGear 取最高 */
    fun auto(vid: String, gears: List<Gear>, maxShortSide: Int): String {
        chosen.get(vid)?.let { d -> if (gears.any { it.definition == d }) return d }
        val list = gears.filter { it.shortSide() in 1..maxShortSide && !it.definition.isNullOrEmpty() }.sortedBy { it.shortSide() }
        val top = list.lastOrNull() ?: return ""
        val bps = NetMeter.bps
        val pick = if (bps == null) top else list.lastOrNull { bitrate(it.shortSide()) * HEADROOM <= bps } ?: list.first()
        android.util.Log.i("GuoDuo", "自动清晰度 网速=${bps?.let { "${(it / 1000).toLong()}kbps" } ?: "未测"} → ${pick.definition}")
        chosen.put(vid, pick.definition)
        return pick.definition
    }
}

/**
 * 实测下载速度。只算真正在等数据的时间：播放器缓冲够了会停下来不读，
 * 把停的那段也算进去，网速会被低估。
 */
object NetMeter {
    private const val WINDOW_NS = 4_000_000_000L
    private const val MIN_BYTES = 256 * 1024L
    private const val KEEP_MS = 600_000L
    private var bytes = 0L
    private var busy = 0L
    private var last: Double? = null
    private var lastAt = 0L

    private var active = 0
    private var mark = 0L

    /** 播放和预加载会同时下：重叠的时间只算一次，不然网速会被低估 */
    @Synchronized
    private fun begin() {
        val now = System.nanoTime()
        if (active++ > 0) busy += now - mark
        mark = now
    }

    @Synchronized
    private fun end(n: Int) {
        val now = System.nanoTime()
        busy += now - mark; mark = now; active--
        bytes += n.coerceAtLeast(0)
        if (n > 0 && bytes >= MIN_BYTES && busy > 0) { last = bytes * 8e9 / busy; lastAt = SystemClock.elapsedRealtime() }
        // 超过窗口就折半，旧数据逐渐淡出
        if (busy > WINDOW_NS) { bytes /= 2; busy /= 2 }
    }

    /** 最近 10 分钟内测到的网速（bit/s），没测到是 null */
    val bps: Double? @Synchronized get() = last?.takeIf { SystemClock.elapsedRealtime() - lastAt < KEEP_MS }

    fun wrap(factory: DataSource.Factory) = DataSource.Factory { Metered(factory.createDataSource()) }

    private class Metered(private val inner: DataSource) : DataSource by inner {
        override fun getResponseHeaders(): Map<String, List<String>> = inner.responseHeaders
        /** 本机解密服务会先下好一段才应答，等应答的时间也是下载时间 */
        override fun open(dataSpec: androidx.media3.datasource.DataSpec): Long {
            begin()
            try { return inner.open(dataSpec) } finally { end(0) }
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            var n = 0
            begin()
            try { n = inner.read(buffer, offset, length); return n } finally { end(n) }
        }
    }
}
