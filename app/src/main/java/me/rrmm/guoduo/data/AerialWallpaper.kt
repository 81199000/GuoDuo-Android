package me.rrmm.guoduo.data

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ink.pengfei.lvguo.App
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * 电视桌面 Aerial 的壁纸（照 iOS HGAerialWallpaper）：用它自带的「手机设置」接口（电视上 8790 端口，地址里带 8 位口令）
 * 传图片 / 视频、切换、删除。只走局域网；扫一次电视「控制中心 → 个性化」里的二维码就记住，不需要开 ADB。
 */
data class AerialLink(val host: String, val token: String) {
    val base get() = "http://$host:8790/$token/"
    /** 给人看的名字。两台电视可能同名，所以总带上 IP */
    val label: String get() {
        val name = AdbRecent.load().firstOrNull { it.host == host }?.name ?: "电视"
        return if (host in name) name else "$name · $host"
    }

    companion object {
        /** v1 是最近用的那台（老版本只有它），v2 是连过的全部电视，一行一个地址 */
        private const val KEY = "aerial_link_v1"
        private const val LIST = "aerial_links_v2"

        /** 只认局域网 IPv4 + 8 位口令，形如 `http://192.168.1.20:8790/abcd2345/` */
        fun parse(raw: String): AerialLink? {
            var t = raw.trim().replace('：', ':').replace('。', '.')
            if ("://" !in t) t = "http://$t"
            val u = try { URI(t) } catch (_: Exception) { return null }
            if (u.scheme != "http" || u.port != 8790) return null
            val h = u.host ?: return null
            val o = h.split(".").map { p -> p.takeIf { it.length in 1..3 && it.all { c -> c in '0'..'9' } }?.toInt() ?: -1 }
            if (o.size != 4 || o.any { it !in 0..255 }) return null
            val local = o[0] == 10 || o[0] == 127 || (o[0] == 192 && o[1] == 168) || (o[0] == 172 && o[1] in 16..31)
            val k = u.path.orEmpty().split("/").firstOrNull { it.isNotEmpty() } ?: return null
            if (!local || k.length != 8 || !k.all { it in 'a'..'z' || it in '0'..'9' }) return null
            return AerialLink(o.joinToString("."), k)
        }

        fun load(): AerialLink? = App.prefs().getString(KEY, null)?.let { parse(it) }
        fun all(): List<AerialLink> {
            val list = App.prefs().getString(LIST, "").orEmpty().lines().mapNotNull { parse(it) }
            val now = load()
            return if (now == null || now in list) list else listOf(now) + list
        }
        fun find(host: String) = all().firstOrNull { it.host == host }

        /** 记住这台并设为最近用的。地址或口令相同的算同一台（电视换了 IP、重置过口令），替换旧的 */
        fun save(l: AerialLink) {
            val old = all()
            val same = { x: AerialLink -> x.host == l.host || x.token == l.token }
            val at = old.indexOfFirst(same)
            val list = old.filterNot(same).toMutableList()
            list.add(if (at < 0) list.size else at.coerceAtMost(list.size), l)
            store(list, l)
        }
        fun forget(l: AerialLink) {
            val rest = all() - l
            store(rest, load().takeIf { it != l } ?: rest.firstOrNull())
        }
        private fun store(list: List<AerialLink>, now: AerialLink?) =
            App.prefs().edit().putString(LIST, list.joinToString("\n") { it.base }).putString(KEY, now?.base).apply()
    }
}

data class AerialItem(val id: String, val title: String) {
    /** 自己传上去的（图片、视频），能删 */
    val mine get() = id.startsWith("photo:") || id.startsWith("video:")
}

/** [from]：这份列表是哪台电视的 */
class AerialState(j: JSONObject, val from: AerialLink) {
    val selected: String = j.optString("selected")
    val wallpapers: List<AerialItem> = j.optJSONArray("wallpapers")?.let { a -> List(a.length()) { i -> a.getJSONObject(i).let { AerialItem(it.optString("id"), it.optString("title")) } } }.orEmpty()
    val videos: List<String> = j.optJSONArray("videos")?.let { a -> List(a.length()) { a.getJSONObject(it).optString("id") } }.orEmpty()
    val videoRoom: Long = j.optLong("videoRoom")
    val saved = j.optBoolean("saved")
    val added = j.optInt("added")
}

/** [oneFile]：只是这个文件不行，后面的还能接着传 */
class AerialError(message: String, val oneFile: Boolean = false) : TvFailure(message) {
    companion object {
        fun offline() = AerialError("连不上电视桌面。确认电视开着、Aerial 在运行，手机和电视在同一个 Wi-Fi。如果电视上还装了 HaloTV，它可能占用了同一个端口")
        fun relink() = AerialError("电视上的连接地址变了，请重新扫码")
        fun kids() = AerialError("电视开着儿童 / 长辈模式，请先在电视上退出再传")
        fun noRoom() = AerialError("电视剩余空间不够放这个视频")
        fun refused() = AerialError("电视没有收下这个文件，可能格式不支持或存储空间不足", oneFile = true)
    }
}

/** 全是阻塞调用 */
class AerialClient(private val link: AerialLink) {
    private fun open(path: String, timeout: Int = 10_000) = Http.open(link.base + path, direct = true, timeout = timeout)     // 局域网直连，不走系统代理

    private fun finish(c: HttpURLConnection): AerialState {
        val code = c.responseCode
        if (code == 404) throw AerialError.relink()
        if (code != 200) throw AerialError.refused()
        val j = try { JSONObject(c.inputStream.use { it.readBytes().decodeToString() }) } catch (_: org.json.JSONException) { throw AerialError.refused() }
        if (!j.has("wallpapers")) throw AerialError.refused()
        if (j.optBoolean("kidsLocked")) throw AerialError.kids()
        return AerialState(j, link)
    }

    private inline fun <T> talk(c: HttpURLConnection, job: (HttpURLConnection) -> T): T =
        try { job(c) } catch (e: AerialError) { throw e } catch (_: IOException) { throw AerialError.offline() } finally { c.disconnect() }

    private fun post(path: String, vararg form: Pair<String, String>): AerialState = talk(open(path)) { c ->
        val b = form.joinToString("&") { "${it.first}=${enc(it.second)}" }.toByteArray()
        c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        c.setFixedLengthStreamingMode(b.size)
        c.outputStream.use { it.write(b) }
        finish(c)
    }

    private fun upload(path: String, type: String, timeout: Int, size: Long, body: List<InputStream>, alive: () -> Unit, progress: (Float) -> Unit): AerialState = talk(open(path, timeout)) { c ->
        c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("Content-Type", type)
        c.setFixedLengthStreamingMode(size)
        var sent = 0L; var tick = 0L
        c.outputStream.use { o -> body.forEach { s -> s.use { i ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                alive()
                val n = i.read(buf); if (n < 0) break
                o.write(buf, 0, n); sent += n
                if (sent == size || sent - tick > size / 100) { tick = sent; progress(sent.toFloat() / size) }
            }
        } } }
        finish(c)
    }

    fun state(): AerialState = talk(open("api/state")) { finish(it) }
    fun select(id: String) = post("api/wallpaper", "id" to id)
    fun delete(id: String) = if (id.startsWith("video:")) post("api/videos/delete", "id" to id.removePrefix("video:")) else post("api/delete", "id" to id)

    fun thumbnail(id: String): ByteArray? = try {
        val c = open("thumb/" + enc(id))
        try { if (c.responseCode == 200) c.inputStream.use { it.readBytes() } else null } finally { c.disconnect() }
    } catch (_: IOException) { null }

    /** 传图片。Aerial 收下后会自己把它设成当前壁纸；[use] 为 false 时换回原来那张 */
    fun sendPhoto(jpeg: ByteArray, use: Boolean, alive: () -> Unit, progress: (Float) -> Unit): AerialState {
        val before = state()
        val mark = "guoduo-${UUID.randomUUID()}"
        val head = "--$mark\r\nContent-Disposition: form-data; name=\"photo0\"; filename=\"photo.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n".toByteArray()
        val tail = "\r\n--$mark--\r\n".toByteArray()
        val st = upload("api/upload", "multipart/form-data; boundary=$mark", 60_000, (head.size + jpeg.size + tail.size).toLong(),
            listOf(head.inputStream(), jpeg.inputStream(), tail.inputStream()), alive, progress)
        if (st.added <= 0) throw AerialError.refused()
        return if (use) st else select(before.selected)
    }

    /** 传视频（mp4 / mov），静音循环播放 */
    fun sendVideo(file: File, name: String, use: Boolean, alive: () -> Unit, progress: (Float) -> Unit): AerialState {
        val before = state()
        if (file.length() !in 1..before.videoRoom) throw AerialError.noRoom()
        val st = upload("api/videos/send?name=" + enc(name), "application/octet-stream", 120_000, file.length(), listOf(file.inputStream()), alive, progress)
        if (!st.saved) throw AerialError.refused()
        val new = st.videos.firstOrNull { it !in before.videos }
        return if (use && new != null) select("video:$new") else st
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}

/** 「电视壁纸」页的状态。放在页面外面：传到一半退出页面也接着传，回来还能看到进度 */
object TvWallpaper {
    data class Step(val text: String, val progress: Float?)

    var link by mutableStateOf(AerialLink.load()); private set
    var links by mutableStateOf(AerialLink.all()); private set
    /** 从某台电视的页面进来时，只认这台；没连过就让用户扫它的码，不能拿别的电视顶上 */
    var target by mutableStateOf<String?>(null); private set
    private var got by mutableStateOf<AerialState?>(null)
    /** 只给当前这台的；换了电视，上一台的列表自动作废 */
    val state: AerialState? get() = got?.takeIf { it.from == link }
    var error by mutableStateOf<String?>(null); private set
    var note by mutableStateOf<String?>(null); private set
    var sending by mutableStateOf<Step?>(null); private set
    var loading by mutableStateOf(false); private set
    /** 正在把广场壁纸下载到手机，可以取消 */
    var saving by mutableStateOf<Job?>(null); private set
    private val scope = MainScope()
    private const val TO_TV = "正在传到电视…"
    /** 每次动作加一；换了电视，旧动作晚到的结果作废 */
    private var turn = 0

    /** [job] 在 IO 线程跑；失败写到 error。[force]：不等上一个动作，它的结果作废 */
    private fun act(force: Boolean = false, done: () -> Unit = { }, job: () -> AerialState) {
        if ((loading && !force) || sending != null) return
        val t = ++turn
        loading = true; error = null
        scope.launch {
            val r = try { Result.success(withContext(Dispatchers.IO) { job() }) } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
            if (t != turn) return@launch
            loading = false
            r.onSuccess { got = it; done() }.onFailure { error = why(it as Exception) }
        }
    }

    /** 进页面时调：[host] 是从哪台电视的页面来的，不是就给 null */
    fun open(host: String?) {
        target = host
        links = AerialLink.all()
        val l = if (host != null) AerialLink.find(host) else AerialLink.load()
        if (l != link) { turn++; loading = false; link = l; error = null }
        refresh()
    }

    /** 换一台电视 */
    fun pick(l: AerialLink) {
        if (sending != null || l == link) return
        AerialLink.save(l); links = AerialLink.all()
        link = l; note = null
        act(force = true) { AerialClient(l).state() }
    }

    fun why(e: Exception): String { Log.i("GuoDuo", "电视壁纸 ${e.javaClass.simpleName}: ${if (e is TvFailure) e.message else ""}"); return if (e is TvFailure) e.message.orEmpty() else "出错了，稍后再试" }

    fun connect(text: String, done: () -> Unit = { }) {
        val l = AerialLink.parse(text) ?: run { error = "这不是 Aerial 的地址，应类似 http://192.168.1.20:8790/abcd2345/"; return }
        act(force = true, done = {
            AerialLink.save(l); links = AerialLink.all(); link = l; note = null
            target?.let { if (it != l.host) error = "注意：刚连上的是 ${l.host}，不是你选的 $it。接下来会传到 ${l.host}" }
            done()
        }) { AerialClient(l).state() }
    }
    fun refresh() { val l = link ?: return; act { AerialClient(l).state() } }
    fun use(i: AerialItem) { val l = link ?: return; act { AerialClient(l).select(i.id) } }
    fun delete(i: AerialItem) { val l = link ?: return; act { AerialClient(l).delete(i.id) } }
    fun forget() {
        if (sending != null) return
        link?.let { AerialLink.forget(it) }
        note = null; turn++; loading = false; error = null
        links = AerialLink.all()
        link = if (target == null) AerialLink.load() else null
        refresh()
    }
    fun clearNote() { if (sending == null) { note = null; error = null } }

    private fun job(first: String, body: suspend (AerialClient, () -> Unit) -> Int) {
        val l = link ?: return
        if (sending != null) return
        error = null; note = null; sending = Step(first, null)
        scope.launch {
            var ok = 0
            try { ok = withContext(Dispatchers.IO) { body(AerialClient(l)) { ensureActive() } } }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = "没传成功：" + why(e) }
            finally { sending = null }
            if (ok > 0) note = "已传到 ${l.label}，共 $ok 个"
            // 传的时候换到了别的电视的页面：现在才能读它的列表
            if (state == null) { val e = error; refresh(); error = e }
        }
    }

    private fun toTv(head: String = ""): (Float) -> Unit = { p -> sending = Step(head + if (p >= 1f) "电视正在保存…" else TO_TV, p) }
    private fun step(text: String): (Float) -> Unit { sending = Step(text, 0f); return { p -> sending = Step(text, p) } }
    private fun stamp() = SimpleDateFormat("M月d日 HH.mm.ss", Locale.CHINA).format(Date())

    /** 相册里选的；多选时只把最后一个设为当前壁纸 */
    fun send(context: Context, items: List<Uri>, use: Boolean) {
        if (items.isEmpty()) return
        job("正在从相册读取…") { c, alive ->
            var ok = 0
            for ((i, u) in items.withIndex()) {
                val many = items.size > 1
                val head = if (many) "第 ${i + 1} / ${items.size} 个：" else ""
                sending = Step(head + "正在从相册读取…", null)
                val show = use && i == items.lastIndex
                try {
                    val type = context.contentResolver.getType(u).orEmpty()
                    if (type.startsWith("video/")) {
                        val f = copy(context, u)
                        try { got = c.sendVideo(f, "手机视频 ${stamp()}${if (many) " ${i + 1}" else ""}.${if (type == "video/quicktime") "mov" else "mp4"}", show, alive, toTv(head)) } finally { f.delete() }
                    } else {
                        val b = Pictures.load(context, u) ?: throw AerialError.refused()
                        got = c.sendPhoto(Pictures.jpeg(b), show, alive, toTv(head))
                    }
                    ok++
                } catch (e: CancellationException) { throw e } catch (e: Exception) {
                    error = (if (many) "第 ${i + 1} 个没传成功：" else "没传成功：") + why(e)
                    if ((e as? AerialError)?.oneFile != true) break     // 连接 / 空间问题，后面的也传不了
                }
            }
            ok
        }
    }

    /** 相册里的视频先拷到缓存目录，才知道准确大小 */
    fun copy(context: Context, u: Uri): File {
        val f = File.createTempFile("tv-", ".bin", context.cacheDir)
        try { (context.contentResolver.openInputStream(u) ?: throw TvFailure("视频读不出来，换一段试试")).use { i -> f.outputStream().use { i.copyTo(it) } } }
        catch (e: Exception) { f.delete(); throw if (e is TvFailure) e else TvFailure("视频读不出来，换一段试试") }
        return f
    }

    /** 广场里的壁纸：先下到手机，再传到电视 */
    fun sendPlaza(context: Context, i: PlazaItem, use: Boolean, whole: Boolean) = if (i.isDouyin) sendDouyin(context, i.link, use, whole, i) else job("正在下载…") { c, alive ->
        val f = File.createTempFile("plaza-", if (i.isVideo) ".mp4" else ".jpg", context.cacheDir)
        val wide = File.createTempFile("plaza-wide-", ".mp4", context.cacheDir)
        try {
            Plaza.download(i, f, alive, step("正在下载…"))
            if (i.isVideo) {
                val tall = whole && VideoWork.info(f)?.let { Pictures.isTall(it.w, it.h) } == true
                if (tall) try { VideoWork.export(context, f, wide, listOf(WidenEffect()), 10_000_000, step("正在处理竖屏画面…")) }
                    catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w("GuoDuo", "竖屏处理失败", e); throw TvFailure("视频处理失败，可以关掉「竖屏作品完整显示」再试") }
                got = c.sendVideo(if (tall) wide else f, i.name.replace("/", "-") + ".mp4", use, alive, toTv())
            } else {
                val b = if (whole) Pictures.load(context, Uri.fromFile(f))?.takeIf { Pictures.isTall(it.width, it.height) } else null
                got = c.sendPhoto(if (b != null) Pictures.jpeg(Pictures.widen(b)) else f.readBytes(), use, alive, toTv())
            }
        } finally { f.delete(); wide.delete() }
        used(i)
        1
    }

    /** 广场里的壁纸存进手机相册，不用连电视。抖音图文存下全部图片 */
    fun savePlaza(context: Context, i: PlazaItem) {
        if (sending != null) return
        error = null; note = null; sending = Step("正在准备…", null)
        saving = scope.launch {
            try {
                val n = withContext(Dispatchers.IO) {
                    val alive = { ensureActive() }
                    val w = if (i.isDouyin) DouyinLink.work(i.link) else null
                    val video = if (w != null) w.video != null else i.isVideo
                    val list = w?.let { it.video?.let(::listOf) ?: it.images } ?: listOf("")
                    for ((k, u) in list.withIndex()) {
                        val f = File.createTempFile("save-", ".bin", context.cacheDir)
                        try {
                            val p = step(if (list.size > 1) "正在下载第 ${k + 1} / ${list.size} 张…" else "正在下载…")
                            if (w != null) DouyinLink.download(u, f, alive, p) else Plaza.download(i, f, alive, p)
                            sending = Step("正在存到相册…", null)
                            Album.save(context, f, video, (if (i.linkOnly) w?.title.orEmpty().take(40).ifEmpty { i.name } else i.name) + if (list.size > 1) " ${k + 1}" else "", alive)
                        } finally { f.delete() }
                    }
                    list.size
                }
                note = if (n > 1) "$n 张已存到手机相册" else "已存到手机相册"
                launch(Dispatchers.IO) { used(i) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = "没下载成功：" + why(e) }
            finally { sending = null; saving = null }
        }
    }

    private suspend fun used(i: PlazaItem) {
        val n = Plaza.countDownload(i).downloads
        withContext(Dispatchers.Main) { PlazaList.items.firstOrNull { it.id == i.id }?.let { PlazaList.replace(it.copy(downloads = n)) } }
    }

    /** 粘贴的抖音链接，或广场里分享的（带 [plaza]，成功后计一次使用）：取无水印视频 / 图片，直接传到电视。图文最多 10 张，第一张设为当前壁纸 */
    fun sendDouyin(context: Context, text: String, use: Boolean, whole: Boolean, plaza: PlazaItem? = null) = job("正在读取抖音作品…") { c, alive ->
        val w = DouyinLink.work(text)
        var ok = 0
        val dir = context.cacheDir
        if (w.video != null) {
            val raw = File.createTempFile("dy-", ".mp4", dir)
            val wide = File.createTempFile("dy-wide-", ".mp4", dir)
            try {
                DouyinLink.download(w.video, raw, alive, step("正在下载抖音视频…"))
                val tall = whole && VideoWork.info(raw)?.let { Pictures.isTall(it.w, it.h) } == true
                if (tall) try { VideoWork.export(context, raw, wide, listOf(WidenEffect()), 10_000_000, step("正在处理竖屏画面…")) }
                    catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w("GuoDuo", "竖屏处理失败", e); throw TvFailure("视频处理失败，可以关掉「竖屏作品完整显示」再试") }
                val name = w.title.replace("/", "-").take(20).ifEmpty { "抖音视频 " + stamp() }
                got = c.sendVideo(if (tall) wide else raw, "$name.mp4", use, alive, toTv())
                ok = 1
            } finally { raw.delete(); wide.delete() }
        } else {
            val list = w.images.take(10)
            val f = File.createTempFile("dy-", ".jpg", dir)
            try {
                for ((i, u) in list.withIndex()) {
                    DouyinLink.download(u, f, alive, step("正在下载第 ${i + 1} / ${list.size} 张…"))
                    val b = Pictures.load(context, Uri.fromFile(f)) ?: throw AerialError.refused()
                    got = c.sendPhoto(Pictures.jpeg(if (whole && Pictures.isTall(b.width, b.height)) Pictures.widen(b) else b), use && i == 0, alive, toTv())
                    ok++
                }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { if (ok == 0) throw e; error = "第 ${ok + 1} 张没传成功：" + why(e) }
            finally { f.delete() }
        }
        if (ok > 0 && plaza != null) used(plaza)
        ok
    }
}
