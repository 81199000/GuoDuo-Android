@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package me.rrmm.guoduo.player

import android.content.Context
import android.net.Uri
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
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
    const val DIR = "video_cache"

    @Volatile private var cache: SimpleCache? = null

    private fun cache(context: Context): SimpleCache = cache ?: synchronized(this) {
        cache ?: SimpleCache(
            File(context.cacheDir, DIR),
            LeastRecentlyUsedCacheEvictor(MAX_BYTES),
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
        .setUpstreamDataSourceFactory(DefaultDataSource.Factory(context.applicationContext, http()))
        .setCacheKeyFactory { spec -> key(spec.uri) }
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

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

    /** 「清除缓存」：缓存目录正被占着，不能直接删文件，按条目清 */
    fun clear(context: Context) {
        val c = cache(context.applicationContext)
        for (key in c.keys.toList()) try { c.removeResource(key) } catch (_: Throwable) { }
    }
}
