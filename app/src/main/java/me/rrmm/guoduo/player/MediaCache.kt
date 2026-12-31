@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package me.rrmm.guoduo.player

import ink.pengfei.lvguo.App
import android.content.Context
import android.net.Uri
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.SimpleCache
import ink.pengfei.lvguo.net.RedFruitUserAgent
import java.io.File

/**
 * 播放用的磁盘缓存（同 iOS / 电视版的「下一集预加载」）：
 * 正在播的这一集放着的时候，先把下一集开头一段拉进缓存，切过去直接从本地起播，不用等网络。
 *
 * 播放地址是本机解密服务（127.0.0.1:随机端口/media/<vid>.mp4?q=清晰度），端口每次启动都可能变，
 * 所以缓存键只取「路径 + 参数」，换了端口也能命中。
 */
object MediaCache {
    /** 预加载下一集开头多少字节：720p 短剧大约是前 10~15 秒 */
    const val PRELOAD_BYTES = 2_500_000L
    private const val MAX_BYTES = 300L * 1024 * 1024

    /** 播放缓存上限（MB，同 iOS）：-1 = 默认；0 = 关闭（只留正在看的和预加载的下一集） */
    const val LIMIT_KEY = "cache_limit_mb"
    private fun limitBytes(): Long = App.prefs().getInt(LIMIT_KEY, -1).let { if (it < 0) MAX_BYTES else it * 1024L * 1024 }

    /** 正在看的和下一集：不淘汰 */
    @Volatile private var playingKey: String? = null
    @Volatile private var nextKey: String? = null
    /** 正在投到电视的那集：投屏期间也不淘汰 */
    @Volatile private var castKey: String? = null
    fun markCast(url: String?) { castKey = url?.let { key(Uri.parse(it)) } }
    fun markPlaying(url: String) { playingKey = key(Uri.parse(url)) }
    fun markNext(url: String?) { nextKey = url?.let { key(Uri.parse(it)) } }

    /** 超过上限从最久没看的清起；上限随时能改，所以不用自带的固定上限淘汰器。回调都在缓存自己的锁里 */
    private object Evictor : CacheEvictor {
        private val spans = java.util.TreeSet<CacheSpan> { a, b ->
            if (a.lastTouchTimestamp != b.lastTouchTimestamp) a.lastTouchTimestamp.compareTo(b.lastTouchTimestamp) else a.compareTo(b)
        }
        private var size = 0L
        override fun requiresCacheSpanTouches() = true
        override fun onCacheInitialized() {}
        override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) { if (length != androidx.media3.common.C.LENGTH_UNSET.toLong()) trim(cache, length) }
        override fun onSpanAdded(cache: Cache, span: CacheSpan) { if (spans.add(span)) size += span.length; trim(cache, 0) }
        override fun onSpanRemoved(cache: Cache, span: CacheSpan) { if (spans.remove(span)) size -= span.length }
        override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) { onSpanRemoved(cache, oldSpan); onSpanAdded(cache, newSpan) }
        fun trim(cache: Cache, need: Long) {
            val limit = limitBytes()
            while (size + need > limit) {
                val old = spans.firstOrNull { it.key != playingKey && it.key != nextKey && it.key != castKey } ?: return
                cache.removeSpan(old)
            }
        }
    }

    /** 改了上限 / 换了集：马上按上限清一遍（IO 线程调用） */
    fun enforce(context: Context) {
        val c = cache(context.applicationContext)
        synchronized(c) { Evictor.trim(c, 0) }
    }
    const val DIR = "video_cache"

    @Volatile private var cache: SimpleCache? = null

    private fun cache(context: Context): SimpleCache = cache ?: synchronized(this) {
        cache ?: SimpleCache(
            File(context.cacheDir, DIR),
            Evictor,
            StandaloneDatabaseProvider(context),
        ).also { cache = it }
    }

    fun key(uri: Uri): String =
        if (uri.host == "127.0.0.1" || uri.host == "localhost") "${uri.path}?${uri.query ?: ""}" else uri.toString()

    private fun http(): DataSource.Factory = DefaultHttpDataSource.Factory()
        .setUserAgent(RedFruitUserAgent.video())
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(8000)
        .setReadTimeoutMs(12000)

    /** 播放器和预加载共用：先读缓存，没有再走网络，边播边写进缓存 */
    fun factory(context: Context): CacheDataSource.Factory = CacheDataSource.Factory()
        .setCache(cache(context.applicationContext))
        .setUpstreamDataSourceFactory(DefaultDataSource.Factory(context.applicationContext, me.rrmm.guoduo.data.NetMeter.wrap(http())))
        .setCacheKeyFactory { spec -> key(spec.uri) }
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    /** 我的片源直接走网络，不缓存 */
    fun direct(context: Context): DataSource.Factory = DefaultDataSource.Factory(
        context.applicationContext,
        DefaultHttpDataSource.Factory().setUserAgent("Mozilla/5.0 (Linux; Android) AppleWebKit/537.36").setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(15_000).setReadTimeoutMs(20_000),
    )

    /** 投屏转发用：离线文件直接读，其余跟播放器走同一份缓存 */
    fun reader(context: Context, url: String): DataSource =
        if (url.startsWith("file:")) androidx.media3.datasource.FileDataSource() else factory(context).createDataSource()

    /** 只缓存本机解密服务出来的整段 MP4；外站的 m3u8 之类不预加载 */
    fun preloadable(url: String): Boolean {
        val uri = Uri.parse(url)
        return (uri.host == "127.0.0.1" || uri.host == "localhost") && (uri.path ?: "").endsWith(".mp4")
    }

    /** 同步拉前 [PRELOAD_BYTES] 字节进缓存（在 IO 线程调用）；返回的 writer 可以 cancel() */
    fun writer(context: Context, url: String): CacheWriter = CacheWriter(
        factory(context).createDataSource(),
        DataSpec.Builder().setUri(url).setPosition(0).setLength(PRELOAD_BYTES).build(),
        null,
        null,
    )

    fun cachedBytes(context: Context, url: String): Long =
        cache(context.applicationContext).getCachedBytes(key(Uri.parse(url)), 0, PRELOAD_BYTES)

    fun bytes(context: Context): Long = try { cache(context.applicationContext).cacheSpace } catch (_: Throwable) { 0L }

    /** 只清这一集（IO 线程调用）：缓存里混进坏数据时，不清掉的话重试读到的还是同一份 */
    fun drop(context: Context, url: String) {
        if (preloadable(url)) cache(context.applicationContext).removeResource(key(Uri.parse(url)))
    }

    /** 「清除缓存」：缓存目录正被占着，不能直接删文件，按条目清 */
    fun clear(context: Context) {
        val c = cache(context.applicationContext)
        for (key in c.keys.toList()) try { c.removeResource(key) } catch (_: Throwable) { }
    }
}
