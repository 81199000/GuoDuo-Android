package me.rrmm.guoduo.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import ink.pengfei.lvguo.App
import ink.pengfei.lvguo.net.Session
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import me.rrmm.guoduo.BuildConfig
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.util.UUID
import kotlin.math.roundToInt

data class PlazaItem(
    val id: String, val kind: String, val name: String, val w: Int, val h: Int, val duration: Double, val bytes: Long,
    val likes: Int, val downloads: Int, val liked: Boolean, val file: String, val thumb: String,
    /** 只有「我上传的」才有 */
    val status: String, val reason: String,
    /** 抖音作品链接；空 = 用户自己上传的 */
    val link: String = "",
    /** 上传者自愿留的署名；空 = 匿名 */
    val author: String = "", val authorFrom: String = "", val avatar: String = "",
    /** 横竖分类 wide / tall；空 = 不知道 */
    val shape: String = "",
) {
    val isVideo get() = kind == "video"
    val isDouyin get() = link.isNotEmpty()
    /** 服务器只有链接，没有标题、封面、尺寸（旧版分享的才有） */
    val linkOnly get() = isDouyin && w == 0
    /** 抖音没给尺寸时按横屏算 */
    val ratio get() = if (w > 0 && h > 0) w.toFloat() / h else 16f / 9
    val info get() = if (isDouyin) "抖音${if (isVideo) "视频" else "图文"}" + (if (w > 0 && h > 0) " · $w×$h" else "")
        else "${if (isVideo) "视频" else "图片"} · $w×$h · ${Feedback.bytes(bytes)}"

    companion object {
        fun shapeOf(w: Int, h: Int) = if (w <= 0 || h <= 0) "" else if (h > w) "tall" else "wide"
        fun from(j: JSONObject) = PlazaItem(
            j.text("id"), j.text("kind"), j.text("name"), j.optInt("w"), j.optInt("h"), j.optDouble("duration", 0.0), j.optLong("bytes"),
            j.optInt("likes"), j.optInt("downloads"), j.optBoolean("liked"), j.text("file"), j.text("thumb"), j.text("status"), j.text("reason"), j.text("link"),
            j.text("author"), if (j.text("author_from") == "douyin") "抖音" else "红果", j.text("avatar"),
            // 旧服务器不给，用尺寸算
            shape = j.text("shape").ifEmpty { shapeOf(j.optInt("w"), j.optInt("h")) },
        )
    }
}

/** 署名：当前登录的红果账号。没登录就只能匿名 */
class PlazaAuthor(val name: String, private val face: String) {
    /** 居中裁成 128 像素的方形 JPEG；取不到就只留名字。阻塞调用 */
    fun avatar(): ByteArray? = try {
        if (!face.startsWith("http")) null else {
            val c = java.net.URL(face).openConnection() as HttpURLConnection
            val b = try { c.connectTimeout = 8000; c.readTimeout = 8000; c.inputStream.use { android.graphics.BitmapFactory.decodeStream(it) } } finally { c.disconnect() }
            if (b == null) null else Pictures.jpeg(android.media.ThumbnailUtils.extractThumbnail(b, 128, 128), 80).takeIf { it.size <= 40 * 1024 }
        }
    } catch (_: IOException) { null }

    companion object {
        fun current(): PlazaAuthor? = Session.profile().takeIf { Session.loggedIn() && it.name.isNotEmpty() }?.let { PlazaAuthor(it.name, it.avatar) }
    }
}

/** 「壁纸广场」接口：oneduo.app/api/tvwall（同 iOS HGPlaza）。上传的图片 / 视频先审核再公开；抖音链接免审，服务器只存链接，标题和封面由看的人的手机找抖音取。全是阻塞调用 */
object Plaza {
    /** 超过这个大小就分片传（服务器单次请求最多收 100MB） */
    private const val SPLIT_OVER = 32L * 1024 * 1024

    /** 本机随机 ID（不是硬件号），只用来防重复点赞、限制每天上传数、找回「我上传的」 */
    private val device: String by lazy {
        App.prefs().getString("plaza_device", null) ?: UUID.randomUUID().toString().also { App.prefs().edit().putString("plaza_device", it).apply() }
    }

    fun url(path: String) = if (path.startsWith("http")) path else BuildConfig.PLAZA_BASE + path

    private fun open(path: String, method: String, timeout: Int = 30_000): HttpURLConnection =
        Http.open(url("/api/tvwall/$path"), "GuoDuo-Android/${BuildConfig.VERSION_NAME}", timeout = timeout).apply { requestMethod = method; setRequestProperty("X-GD-Device", device) }

    private fun finish(c: HttpURLConnection): JSONObject {
        val code = c.responseCode
        val body = (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
        val j = try { JSONObject(body) } catch (_: org.json.JSONException) { throw TvFailure("壁纸广场暂时连不上（HTTP $code）") }
        if (!j.optBoolean("ok")) throw TvFailure(j.text("error").ifEmpty { "操作失败，稍后再试" })
        return j
    }

    private inline fun <T> net(c: HttpURLConnection, job: (HttpURLConnection) -> T): T =
        try { job(c) } catch (e: TvFailure) { throw e } catch (_: IOException) { throw TvFailure("壁纸广场连不上，检查一下网络再试") } finally { c.disconnect() }

    private fun call(path: String, method: String = "GET"): JSONObject = net(open(path, method)) { finish(it) }

    private fun items(j: JSONObject) = j.optJSONArray("items")?.let { a -> List(a.length()) { PlazaItem.from(a.getJSONObject(it)) } }.orEmpty()

    fun list(sort: String, kind: String, shape: String, page: Int): Pair<List<PlazaItem>, Boolean> = call("list?sort=$sort&kind=$kind&shape=$shape&page=$page").let { items(it).filter { i -> shape.isEmpty() || i.shape == shape } to it.optBoolean("more") }
    fun mine(): List<PlazaItem> = items(call("mine"))
    fun remove(id: String) { call("remove/$id", "POST") }
    /** copyright = 侵权举报，服务器会先隐藏再复核；其他违规攒够次数才隐藏 */
    fun report(id: String, copyright: Boolean) {
        val body = JSONObject().put("type", if (copyright) "copyright" else "other").toString().toByteArray()
        send(open("report/$id", "POST"), "application/json", body.inputStream(), body.size.toLong(), { }) { }
    }
    fun like(i: PlazaItem): PlazaItem = call("like/${i.id}", "POST").let { i.copy(liked = it.optBoolean("liked"), likes = it.optInt("likes")) }
    fun countDownload(i: PlazaItem): PlazaItem = try { i.copy(downloads = call("download/${i.id}", "POST").optInt("downloads", i.downloads)) } catch (_: IOException) { i }

    /**
     * 分享抖音链接：作者开放下载的才能分享，免审，直接公开。second = 广场里已经有这个作品。
     * 只发查过的那个编号；allow_download 告诉服务器这一版查过了，不带的旧版会被拒
     */
    suspend fun share(text: String, video: Boolean, author: PlazaAuthor?, shape: String): Pair<PlazaItem, Boolean> {
        val work = DouyinLink.id(text)
        DouyinPermit.require(work)
        val o = JSONObject().put("text", "https://www.douyin.com/video/$work").put("kind", if (video) "video" else "photo").put("allow_download", "1").put("shape", shape)
        if (author != null) {
            o.put("author", author.name).put("author_from", "hongguo")
            author.avatar()?.let { o.put("avatar", android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP)) }
        }
        val body = o.toString().toByteArray()
        val j = send(open("share", "POST"), "application/json", body.inputStream(), body.size.toLong(), { }) { }
        val i = j.optJSONObject("item") ?: throw TvFailure("分享失败，稍后再试")
        return PlazaItem.from(i) to j.optBoolean("existed")
    }

    fun download(i: PlazaItem, out: File, alive: () -> Unit, progress: (Float) -> Unit) {
        try { Http.download(url(i.file), out, alive = alive, progress = progress) } catch (_: IOException) { throw TvFailure("壁纸没下载完整，稍后再试") }
        if (out.length() != i.bytes) throw TvFailure("壁纸没下载完整，稍后再试")
    }

    // MARK: 上传

    /** 处理好、可以直接上传的文件 */
    class Ready(val file: File, val isVideo: Boolean, val w: Int, val h: Int, val duration: Double, val thumb: ByteArray, /** 后台审核用的极小版，只有视频有 */ val preview: File? = null) {
        fun delete() { file.delete(); preview?.delete() }
        val info get() = "${if (isVideo) "视频 ${duration.roundToInt()} 秒" else "图片"} · $w×$h · ${Feedback.bytes(file.length())}"
    }

    private fun checkShape(w: Int, h: Int) {
        val a = maxOf(w, h); val b = minOf(w, h)
        if (a < 1280 || b < 540 || a > 8192 || a > b * 3.6f) throw TvFailure("尺寸不合适：长边至少 1280，短边至少 540，也不能太细长，这个是 $w×$h")
    }

    private fun thumb(b: Bitmap): ByteArray {
        val k = minOf(1f, 640f / b.width, 960f / b.height)     // 竖图也限高，不然封面超过服务器上限
        return Pictures.jpeg(Bitmap.createScaledBitmap(b, (b.width * k).roundToInt(), maxOf(1, (b.height * k).roundToInt()), true), 80)
    }

    suspend fun prepare(context: Context, u: Uri, step: (String, Float?) -> Unit): Ready = withContext(Dispatchers.IO) {
        if (context.contentResolver.getType(u).orEmpty().startsWith("video/")) {
            val raw = TvWallpaper.copy(context, u)
            try { video(context, raw) { step("正在处理视频…", it) } } finally { raw.delete() }
        } else {
            // 图片：重新编码成 JPEG，拍摄地点等信息不会带上
            val b = Pictures.load(context, u) ?: throw TvFailure("图片读不出来，换一张试试")
            checkShape(b.width, b.height)
            val out = File.createTempFile("plaza-up-", ".jpg", context.cacheDir)
            out.writeBytes(Pictures.jpeg(b))
            Ready(out, false, b.width, b.height, 0.0, thumb(b))
        }
    }

    /** 视频：画面和声音的编码数据原样保留，只换个干净的文件外壳（拍摄地点等信息不带）；另做一份极小版给后台审核 */
    @OptIn(UnstableApi::class)
    private suspend fun video(context: Context, raw: File, progress: (Float) -> Unit): Ready {
        val i = VideoWork.info(raw) ?: throw TvFailure("视频读不出来，换一段试试")
        checkShape(i.w, i.h)
        if (i.seconds < 1) throw TvFailure("视频至少 1 秒")
        val out = File.createTempFile("plaza-up-", ".mp4", context.cacheDir)
        try {
            val job = currentCoroutineContext()
            try { VideoWork.remux(raw, out, { job.ensureActive() }) { progress(it * 0.3f) } }
            catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("GuoDuo", "广场视频处理失败", e); throw TvFailure("这段视频的格式不支持，换一段试试") }
            val o = VideoWork.info(out) ?: throw TvFailure("视频处理失败，换一段试试")
            if (o.seconds < i.seconds - 0.5) throw TvFailure("视频处理失败，换一段试试")
            checkShape(o.w, o.h)
            val f = VideoWork.frame(out, minOf(1.0, o.seconds / 2)) ?: throw TvFailure("封面生成失败")
            return Ready(out, true, o.w, o.h, o.seconds, thumb(f), preview(context, out, o) { progress(0.3f + it * 0.7f) })
        } catch (e: Throwable) { out.delete(); throw e }
    }

    /** 审核小样：宽 480、每秒约 12 帧。只是方便审核，做不出来也照常上传，后台会直接看原片 */
    @OptIn(UnstableApi::class)
    private suspend fun preview(context: Context, src: File, i: VideoWork.Info, progress: (Float) -> Unit): File? {
        val small = File.createTempFile("plaza-small-", ".mp4", context.cacheDir)
        // 特别长的视频再降码率，总大小压在服务器上限（60MB）以内
        val rate = (40.0 * 1048576 * 8 / i.seconds).toInt().coerceIn(40_000, 180_000)
        try {
            VideoWork.export(context, src, small, listOf(FrameDropEffect.createDefaultFrameDropEffect(12f), Presentation.createForWidthAndHeight(480, (480f * i.h / i.w / 2).roundToInt() * 2, Presentation.LAYOUT_SCALE_TO_FIT)), rate, progress, keepAudio = true)
            return small
        } catch (e: CancellationException) { small.delete(); throw e }
        catch (e: Exception) { android.util.Log.w("GuoDuo", "审核小样没做成", e); small.delete(); return null }
    }

    fun upload(x: Ready, name: String, author: PlazaAuthor?, alive: () -> Unit, progress: (Float) -> Unit) {
        val mark = "guoduo-${UUID.randomUUID()}"
        val head = StringBuilder()
        for ((k, v) in listOf("kind" to if (x.isVideo) "video" else "photo", "name" to name, "w" to "${x.w}", "h" to "${x.h}", "duration" to "${x.duration}", "bytes" to "${x.file.length()}") +
            if (author != null) listOf("author" to author.name, "author_from" to "hongguo") else emptyList())
            head.append("--$mark\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n$v\r\n")
        head.append("--$mark\r\nContent-Disposition: form-data; name=\"thumb\"; filename=\"thumb.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n")
        val face = author?.avatar()?.let { "\r\n--$mark\r\nContent-Disposition: form-data; name=\"avatar\"; filename=\"avatar.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n".toByteArray() + it } ?: ByteArray(0)
        val body = head.toString().toByteArray() + x.thumb + face + "\r\n--$mark--\r\n".toByteArray()
        val id = send(open("create", "POST"), "multipart/form-data; boundary=$mark", body.inputStream(), body.size.toLong(), alive) { }.text("id").ifEmpty { throw TvFailure("上传失败，稍后再试") }
        try {
            x.preview?.let { sendPreview(it, id, alive) }
            if (x.file.length() > SPLIT_OVER) sendParts(x.file, id, alive, progress)
            else send(open("file/$id", "PUT", 300_000), if (x.isVideo) "video/mp4" else "image/jpeg", x.file.inputStream(), x.file.length(), alive, progress)
        }
        catch (e: Throwable) { try { remove(id) } catch (_: IOException) { }; throw e }     // 没传成的不占当天次数
    }

    /** 小样传不上去不影响正片：后台会直接看原片 */
    private fun sendPreview(f: File, id: String, alive: () -> Unit) {
        repeat(2) {
            try { send(open("preview/$id", "PUT", 120_000), "video/mp4", f.inputStream(), f.length(), alive) { }; return } catch (_: IOException) { }
        }
    }

    /** 大文件：一片一片传，单片断了只重传这一片 */
    private fun sendParts(f: File, id: String, alive: () -> Unit, progress: (Float) -> Unit) {
        val b = call("begin/$id", "POST")
        val key = b.text("upload"); val size = b.optInt("part")
        if (key.isEmpty() || size <= 0) throw TvFailure("上传失败，稍后再试")
        val q = java.net.URLEncoder.encode(key, "UTF-8")
        val all = f.length(); val parts = org.json.JSONArray(); val buf = ByteArray(size)
        var sent = 0L
        java.io.DataInputStream(f.inputStream()).use { i ->
            while (sent < all) {
                val len = minOf(size.toLong(), all - sent).toInt(); val n = parts.length() + 1; val before = sent
                i.readFully(buf, 0, len)
                var tries = 0
                while (true) {
                    try {
                        val r = send(open("part/$id?n=$n&upload=$q", "PUT", 300_000), "application/octet-stream", java.io.ByteArrayInputStream(buf, 0, len), len.toLong(), alive) { progress((before + it * len) / all) }
                        parts.put(JSONObject().put("partNumber", n).put("etag", r.text("etag")))
                        break
                    } catch (e: TvFailure) { if (++tries >= 3) throw e; alive(); Thread.sleep(2000) }
                }
                sent += len
            }
        }
        val body = JSONObject().put("upload", key).put("parts", parts).toString().toByteArray()
        send(open("finish/$id", "POST", 120_000), "application/json", body.inputStream(), body.size.toLong(), alive) { }
    }

    private fun send(c: HttpURLConnection, type: String, body: InputStream, size: Long, alive: () -> Unit, progress: (Float) -> Unit): JSONObject = body.use { i -> net(c) {
        c.doOutput = true
        c.setRequestProperty("Content-Type", type)
        c.setFixedLengthStreamingMode(size)
        var sent = 0L
        c.outputStream.use { o ->
            val buf = ByteArray(64 * 1024)
            while (true) { alive(); val n = i.read(buf); if (n < 0) break; o.write(buf, 0, n); sent += n; progress(sent.toFloat() / size) }
        }
        finish(c)
    } }
}

/** 广场列表。放在页面外面：点进详情再回来，列表和位置都还在 */
object PlazaList {
    var sort by mutableStateOf("new")
    var kind by mutableStateOf("")
    var shape by mutableStateOf("")
    var items by mutableStateOf(emptyList<PlazaItem>()); private set
    var more by mutableStateOf(false); private set
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    private var page = 0
    private var shown: String? = null
    private val query get() = "$sort|$kind|$shape"

    fun replace(i: PlazaItem) { items = items.map { if (it.id == i.id) i else it } }

    /** 进页面、换排序时调；同一个排序已经有内容就不重新拉 */
    suspend fun show() { if (shown != query || items.isEmpty()) load(true) }

    suspend fun load(reset: Boolean) {
        val q = query; val p = if (reset) 0 else page + 1
        loading = true
        try {
            val (got, m) = withContext(Dispatchers.IO) { Plaza.list(sort, kind, shape, p) }
            if (q != query) return
            val old = if (reset) emptyList() else items
            items = old + got.filter { g -> old.none { it.id == g.id } }
            page = p; more = m; error = null; shown = q
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            if (q != query) return
            if (reset) { items = emptyList(); more = false }
            error = TvWallpaper.why(e)
        } finally { if (q == query) loading = false }
    }
}
