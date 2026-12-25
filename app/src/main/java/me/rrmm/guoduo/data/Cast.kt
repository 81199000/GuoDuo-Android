@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package me.rrmm.guoduo.data

import android.content.Context
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rrmm.guoduo.player.MediaCache
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL
import java.util.UUID
import java.util.concurrent.Executors

// 普通投屏（同 iOS HGCast）：电视没装果多 TV 时，手机自己当片源，把网址推给电视，电视自己来拉。
// 片子是本机解密的，电视够不着 127.0.0.1，所以另开一个局域网 HTTP 转一手。

private const val TAG = "GuoDuo"

data class CastTarget(val kind: Kind, val name: String, val host: String, val port: Int, val control: String? = null) {
    enum class Kind { AirPlay, DLNA }
    val id get() = "$kind|$host"
}

// MARK: 局域网片源

/** 只发当前投的这一集，支持 Range；每次投屏换一个随机路径，别的设备猜不到 */
private object CastServer {
    private class Media(val path: String, val source: String, val total: Long)

    @Volatile private var media: Media? = null
    private var socket: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "cast-server").apply { isDaemon = true } }

    /** 发布一集，返回电视能访问的网址（IO 线程调用） */
    fun publish(context: Context, source: String): String {
        val ip = lanAddress(context) ?: throw IOException("手机没连 Wi-Fi，电视找不到手机")
        val m = Media("/v/${UUID.randomUUID().toString().replace("-", "").take(12)}.mp4", source, size(source))
        media = m
        MediaCache.markCast(source)
        return "http://$ip:${listen(context.applicationContext)}${m.path}"
    }

    fun unpublish() { media = null; MediaCache.markCast(null) }

    private fun size(source: String): Long {
        val uri = Uri.parse(source)
        if (uri.scheme == "file") return java.io.File(uri.path!!).length()
        val c = URL(source).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000; c.readTimeout = 15000
            c.setRequestProperty("Range", "bytes=0-0")
            val total = c.getHeaderField("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                ?: c.contentLengthLong.takeIf { c.responseCode == 200 }
            return total?.takeIf { it > 0 } ?: throw IOException("片源没准备好，稍后再试")
        } finally { c.disconnect() }
    }

    @Synchronized private fun listen(context: Context): Int {
        socket?.takeIf { !it.isClosed }?.let { return it.localPort }
        val s = ServerSocket(0)
        socket = s
        Thread({
            while (true) {
                val client = try { s.accept() } catch (_: IOException) { break }
                pool.execute {
                    try { client.use { serve(context, it) } } catch (e: Exception) { Log.i(TAG, "cast server 断开 ${e.message}") }
                }
            }
            try { s.close() } catch (_: IOException) { }
        }, "cast-accept").apply { isDaemon = true }.start()
        Log.i(TAG, "cast server 监听 :${s.localPort}")
        return s.localPort
    }

    private fun serve(context: Context, client: Socket) {
        client.soTimeout = 15000
        val lines = (readHead(client.getInputStream()) ?: return).split("\r\n")
        val first = lines.first().split(" ")
        val method = first[0]
        val out = client.getOutputStream()
        val m = media
        if (m == null || first.getOrNull(1) != m.path || (method != "GET" && method != "HEAD")) {
            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return
        }
        var start = 0L
        var end = m.total - 1
        var partial = false
        val range = lines.firstOrNull { it.startsWith("range:", true) }?.substringAfter(':')?.trim()
        if (range != null && range.startsWith("bytes=")) {
            val spec = range.removePrefix("bytes=").substringBefore(',')
            val a = spec.substringBefore('-').trim()
            val b = spec.substringAfter('-', "").trim()
            if (a.isEmpty()) start = maxOf(0L, m.total - (b.toLongOrNull() ?: 0L))
            else { start = a.toLongOrNull() ?: 0L; b.toLongOrNull()?.let { end = minOf(it, m.total - 1) } }
            partial = true
        }
        if (start > end) {
            out.write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */${m.total}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return
        }
        val length = end - start + 1
        Log.i(TAG, "cast server $method ${if (partial) "bytes $start-$end" else "全片"} / ${m.total}")
        val head = StringBuilder(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
        head.append("Content-Type: video/mp4\r\nAccept-Ranges: bytes\r\nContent-Length: $length\r\n")
        if (partial) head.append("Content-Range: bytes $start-$end/${m.total}\r\n")
        // DLNA 电视要这两个头才肯放
        head.append("transferMode.dlna.org: Streaming\r\ncontentFeatures.dlna.org: ${Dlna.FEATURES}\r\nConnection: close\r\n\r\n")
        out.write(head.toString().toByteArray())
        if (method == "HEAD") return
        val data = MediaCache.reader(context, m.source)
        try {
            data.open(DataSpec.Builder().setUri(m.source).setPosition(start).setLength(length).build())
            val buf = ByteArray(64 * 1024)
            var left = length
            // 停止投屏或换了一集：旧连接别再往外发
            while (left > 0 && media === m) {
                val n = data.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (n == C.RESULT_END_OF_INPUT) break
                out.write(buf, 0, n); left -= n
            }
            if (left > 0) Log.i(TAG, "cast server 没发完 还剩 $left / $length ${if (media === m) "片源提前结束" else "已停止或换集"}")
        } finally { data.close() }
    }
}

/** 读到空行为止的 HTTP 头；对面关了或头太长返回 null */
private fun readHead(input: InputStream): String? {
    val buf = ByteArrayOutputStream()
    var tail = 0
    while (buf.size() < 64 * 1024) {
        val b = input.read()
        if (b < 0) return null
        buf.write(b)
        tail = (tail shl 8) or b
        if (tail == 0x0D0A0D0A) return buf.toString("ISO-8859-1").dropLast(4)
    }
    return null
}

// MARK: 发现

/** 找同一 Wi-Fi 下能收网址的电视：AirPlay 走 mDNS；DLNA 先发 SSDP，再扫常见端口（有的路由器不转组播） */
class CastBrowser(private val context: Context, private val scope: CoroutineScope) {
    val found = mutableStateListOf<CastTarget>()
    var scanning by mutableStateOf(false); private set
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val main = Handler(Looper.getMainLooper())
    private var listener: NsdManager.DiscoveryListener? = null
    private var job: Job? = null

    fun start() {
        stop()
        found.clear(); scanning = true
        browseAirPlay()
        job = scope.launch {
            coroutineScope {
                launch { Dlna.search().forEach(::add) }
                launch {
                    val me = withContext(Dispatchers.IO) { lanAddress(context) } ?: return@launch
                    val net = me.substringBeforeLast('.')
                    Dlna.scan((1..254).map { "$net.$it" }.filter { it != me }).forEach(::add)
                }
            }
            scanning = false
            Log.i(TAG, "cast 发现结束 ${found.map { "${it.kind} ${it.host}:${it.port}" }}")
        }
    }

    fun stop() {
        job?.cancel(); job = null
        scanning = false
        listener?.let { l -> listener = null; try { nsd?.stopServiceDiscovery(l) } catch (_: Exception) { } }
    }

    private fun add(t: CastTarget) {
        if (found.any { it.id == t.id }) return
        found.add(t)
        val sorted = found.sortedWith(compareBy({ it.kind }, { it.name }))
        found.clear(); found.addAll(sorted)
    }

    private fun browseAirPlay() {
        val manager = nsd ?: return
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String?) {}
            override fun onDiscoveryStopped(type: String?) {}
            override fun onStartDiscoveryFailed(type: String?, code: Int) {}
            override fun onStopDiscoveryFailed(type: String?, code: Int) {}
            override fun onServiceLost(info: NsdServiceInfo?) {}
            override fun onServiceFound(info: NsdServiceInfo?) { val me = this; if (info != null) main.post { resolve(manager, me, info, 0) } }
        }
        try { manager.discoverServices("_airplay._tcp", NsdManager.PROTOCOL_DNS_SD, l); listener = l } catch (_: Exception) { }
    }

    /** 老系统同一时间只能解析一个，撞上了就过会儿再试 */
    private fun resolve(manager: NsdManager, owner: NsdManager.DiscoveryListener, info: NsdServiceInfo, tries: Int) {
        if (listener !== owner) return
        try {
            @Suppress("DEPRECATION")
            manager.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(i: NsdServiceInfo?, code: Int) {
                    if (tries < 8) main.postDelayed({ resolve(manager, owner, info, tries + 1) }, 400)
                }
                override fun onServiceResolved(i: NsdServiceInfo?) {
                    @Suppress("DEPRECATION")
                    val host = (i?.host as? Inet4Address)?.hostAddress ?: return
                    fun txt(k: String) = i.attributes?.get(k)?.toString(Charsets.UTF_8) ?: ""
                    val features = txt("features").substringBefore(',').removePrefix("0x").toLongOrNull(16) ?: 0L
                    val model = txt("model")
                    // 只要能收视频网址的（features 第 0 位）；Mac、音箱不算
                    if (features and 1L == 0L || model.startsWith("AudioAccessory") || model.startsWith("Mac")) return
                    val name = (i.serviceName ?: "电视").replace(Regex("""\s*\(\d+\.\d+\.\d+\.\d+\)$"""), "")
                    main.post { if (listener === owner) add(CastTarget(CastTarget.Kind.AirPlay, name, host, i.port)) }
                }
            })
        } catch (_: Exception) { }
    }

    companion object {
        /** 手输的 IP：先认 DLNA，再试 AirPlay 的常用端口（小米这类是 47000） */
        suspend fun probe(host: String): CastTarget? {
            Dlna.scan(listOf(host)).firstOrNull()?.let { return it }
            return withContext(Dispatchers.IO) {
                listOf(7000, 47000).firstOrNull { opens(host, it, 1500) }?.let { CastTarget(CastTarget.Kind.AirPlay, "电视 $host", host, it) }
            }
        }
    }
}

private fun opens(host: String, port: Int, timeout: Int): Boolean =
    try { Socket().use { it.connect(InetSocketAddress(host, port), timeout); true } } catch (_: IOException) { false }

// MARK: DLNA

private object Dlna {
    const val FEATURES = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"
    /** 同 iOS：小米 / 海信 / TCL 多在 49152~49154；乐播 9958；三星 7676；索尼 52323；部分盒子 38400 */
    private val PORTS = listOf(49152, 49153, 49154, 9958, 7676, 52323, 38400)
    private val PATHS = listOf("/description.xml", "/dmr/description.xml", "/rootDesc.xml", "/DeviceDescription.xml")

    /** SSDP：问一声谁是播放器，回话里带描述文件地址 */
    suspend fun search(): List<CastTarget> {
        val locations = withContext(Dispatchers.IO) {
            val out = LinkedHashSet<String>()
            try {
                DatagramSocket().use { s ->
                    s.soTimeout = 500
                    val ask = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n".toByteArray()
                    val to = InetAddress.getByName("239.255.255.250")
                    repeat(2) { s.send(DatagramPacket(ask, ask.size, to, 1900)) }
                    val until = System.nanoTime() + 3_500_000_000L
                    val buf = ByteArray(4096)
                    while (System.nanoTime() < until) {
                        val p = DatagramPacket(buf, buf.size)
                        try { s.receive(p) } catch (_: SocketTimeoutException) { continue }
                        String(p.data, 0, p.length).lines().firstOrNull { it.startsWith("location:", true) }?.let { out.add(it.substringAfter(':').trim()) }
                    }
                }
            } catch (_: IOException) { }
            out
        }
        return coroutineScope { locations.map { async(Dispatchers.IO) { describe(it) } }.awaitAll() }.filterNotNull().distinctBy { it.id }
    }

    suspend fun scan(hosts: List<String>): List<CastTarget> = coroutineScope {
        val io = Dispatchers.IO.limitedParallelism(128)
        hosts.flatMap { h -> PORTS.map { h to it } }.map { (h, p) ->
            async(io) { if (opens(h, p, 700)) PATHS.firstNotNullOfOrNull { describe("http://$h:$p$it") } else null }
        }.awaitAll()
    }.filterNotNull().distinctBy { it.id }

    private fun describe(location: String): CastTarget? = try {
        val url = URL(location)
        val c = url.openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 2500; c.readTimeout = 2500
            c.setRequestProperty("User-Agent", "GuoDuo/1.0 UPnP/1.0")
            val xml = if (c.responseCode == 200) c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) } else ""
            val control = if (xml.contains("MediaRenderer")) control(xml, url) else null
            control?.let { CastTarget(CastTarget.Kind.DLNA, tag("friendlyName", xml)?.let(::unescape) ?: "电视", url.host, url.port, it) }
        } finally { c.disconnect() }
    } catch (_: Exception) { null }

    /** AVTransport 服务的控制地址；相对地址按 URLBase / 描述文件地址补全 */
    private fun control(xml: String, base: URL): String? {
        val block = xml.split("<service>").drop(1).map { it.substringBefore("</service>") }
            .firstOrNull { tag("serviceType", it)?.contains("AVTransport") == true } ?: return null
        val path = tag("controlURL", block) ?: return null
        val root = tag("URLBase", xml)?.takeIf { it.isNotEmpty() }?.let { URL(it) } ?: base
        return URL(root, unescape(path)).toString()
    }

    fun tag(name: String, xml: String): String? =
        xml.substringAfter("<$name>", "").takeIf { it.contains("</$name>") }?.substringBefore("</$name>")?.trim()

    private fun unescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun soap(control: String, action: String, args: String = ""): String {
        val body = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">" +
            "<s:Body><u:$action xmlns:u=\"urn:schemas-upnp-org:service:AVTransport:1\"><InstanceID>0</InstanceID>$args</u:$action></s:Body></s:Envelope>"
        val c = URL(control).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000; c.readTimeout = 8000
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
            c.setRequestProperty("SOAPACTION", "\"urn:schemas-upnp-org:service:AVTransport:1#$action\"")
            c.outputStream.use { it.write(body.toByteArray()) }
            val code = c.responseCode
            val text = (if (code == 200) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            if (action != "GetPositionInfo") Log.i(TAG, "cast dlna $action HTTP $code")
            if (code != 200) throw IOException("电视拒绝了（$action：${tag("errorDescription", text) ?: "HTTP $code"}）")
            return text
        } finally { c.disconnect() }
    }

    fun load(control: String, url: String, title: String) {
        val meta = "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">" +
            "<item id=\"0\" parentID=\"-1\" restricted=\"1\"><dc:title>${esc(title)}</dc:title><upnp:class>object.item.videoItem</upnp:class>" +
            "<res protocolInfo=\"http-get:*:video/mp4:DLNA.ORG_OP=01;DLNA.ORG_CI=0\">${esc(url)}</res></item></DIDL-Lite>"
        soap(control, "SetAVTransportURI", "<CurrentURI>${esc(url)}</CurrentURI><CurrentURIMetaData>${esc(meta)}</CurrentURIMetaData>")
        soap(control, "Play", "<Speed>1</Speed>")
    }

    fun seek(control: String, ms: Long) {
        val s = ms / 1000
        soap(control, "Seek", "<Unit>REL_TIME</Unit><Target>%d:%02d:%02d</Target>".format(java.util.Locale.US, s / 3600, s / 60 % 60, s % 60))
    }

    fun position(control: String): Long? {
        val parts = tag("RelTime", soap(control, "GetPositionInfo"))?.split(":")?.map { it.toDoubleOrNull() ?: return null } ?: return null
        return if (parts.size == 3) ((parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000).toLong() else null
    }
}

// MARK: AirPlay（推网址的老协议，仿 Apple TV 的电视都认）

private class AirPlayVideo(private val host: String, private val port: Int) {
    private val session = UUID.randomUUID().toString().uppercase()
    private var socket: Socket? = null

    fun play(url: String) {
        val (code, _) = request("POST", "/play", playPlist(url), "application/x-apple-binary-plist")
        Log.i(TAG, "cast airplay play HTTP $code")
        if (code != 200) throw IOException("电视拒绝了（HTTP $code）")
    }

    fun seek(ms: Long) { request("POST", "/scrub?position=%.1f".format(java.util.Locale.US, ms / 1000.0)) }

    /** 到 [key]（position / duration，秒）的值；电视还没读出来是 null */
    fun info(key: String): Double? = plistNumber(request("GET", "/playback-info").second, key)

    fun stop() { try { request("POST", "/stop") } finally { close() } }

    fun close() { try { socket?.close() } catch (_: IOException) { }; socket = null }

    /** 电视可能在 /play 之后就把连接关了：旧连接发不通时换一条新的再发一次。等回话超时不重发 */
    @Synchronized private fun request(method: String, path: String, body: ByteArray = ByteArray(0), type: String? = null): Pair<Int, ByteArray> {
        val reused = socket != null
        return try { once(method, path, body, type) }
        catch (e: SocketTimeoutException) { close(); throw IOException("电视没响应") }
        catch (e: IOException) { close(); if (reused) once(method, path, body, type) else throw e }
    }

    private fun once(method: String, path: String, body: ByteArray, type: String?): Pair<Int, ByteArray> {
        val s = socket ?: Socket().also { it.connect(InetSocketAddress(host, port), 5000); it.soTimeout = 8000; socket = it }
        var head = "$method $path HTTP/1.1\r\nHost: $host:$port\r\nUser-Agent: AirPlay/320.20\r\nX-Apple-Session-ID: $session\r\nContent-Length: ${body.size}\r\n"
        if (type != null) head += "Content-Type: $type\r\n"
        s.getOutputStream().write((head + "\r\n").toByteArray() + body)
        val lines = (readHead(s.getInputStream()) ?: throw IOException("电视断开了")).split("\r\n")
        val length = lines.firstOrNull { it.startsWith("content-length:", true) }?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
        val data = ByteArray(length)
        java.io.DataInputStream(s.getInputStream()).readFully(data)
        if (lines.any { it.startsWith("connection:", true) && it.contains("close", true) }) close()
        return (lines.first().split(" ").getOrNull(1)?.toIntOrNull() ?: 0) to data
    }

    /** 二进制 plist：{Content-Location: 网址, Start-Position: 0.0} */
    private fun playPlist(url: String): ByteArray {
        val out = ByteArrayOutputStream()
        val d = DataOutputStream(out)
        val offsets = ArrayList<Int>()
        fun string(s: String) {
            offsets.add(d.size())
            if (s.length < 15) d.writeByte(0x50 or s.length) else { d.writeByte(0x5F); d.writeByte(0x11); d.writeShort(s.length) }
            d.write(s.toByteArray(Charsets.US_ASCII))
        }
        d.write("bplist00".toByteArray())
        offsets.add(d.size()); d.write(byteArrayOf(0xD2.toByte(), 1, 2, 3, 4))
        string("Content-Location"); string("Start-Position"); string(url)
        offsets.add(d.size()); d.writeByte(0x23); d.writeDouble(0.0)
        val table = d.size()
        offsets.forEach { d.writeShort(it) }
        d.write(ByteArray(6)); d.writeByte(2); d.writeByte(1)
        d.writeLong(offsets.size.toLong()); d.writeLong(0); d.writeLong(table.toLong())
        return out.toByteArray()
    }

    /** 从 plist（XML 或二进制）最外层字典里取一个数 */
    private fun plistNumber(data: ByteArray, key: String): Double? = try {
        if (!data.decodeToString(0, minOf(8, data.size)).startsWith("bplist")) {
            Regex("<key>$key</key>\\s*<(?:real|integer)>([^<]+)<").find(data.decodeToString())?.groupValues?.get(1)?.trim()?.toDoubleOrNull()
        } else {
            val b = java.nio.ByteBuffer.wrap(data)
            fun uint(at: Int, n: Int): Long { var v = 0L; for (i in 0 until n) v = (v shl 8) or (b.get(at + i).toLong() and 0xFF); return v }
            val end = data.size - 32
            val offSize = data[end + 6].toInt()
            val refSize = data[end + 7].toInt()
            val table = uint(end + 24, 8).toInt()
            fun at(ref: Long) = uint(table + ref.toInt() * offSize, offSize).toInt()
            /** 长度（15 以上写在后面的整数里）和内容起点 */
            fun span(o: Int): Pair<Int, Int> {
                val n = data[o].toInt() and 0xF
                if (n < 15) return n to o + 1
                val w = 1 shl (data[o + 1].toInt() and 0xF)
                return uint(o + 2, w).toInt() to o + 2 + w
            }
            val (count, refs) = span(at(uint(end + 16, 8)))
            (0 until count).firstOrNull { i ->
                val o = at(uint(refs + i * refSize, refSize))
                val (n, from) = span(o)
                (data[o].toInt() and 0xF0) == 0x50 && String(data, from, n, Charsets.US_ASCII) == key
            }?.let { i ->
                val o = at(uint(refs + (count + i) * refSize, refSize))
                when (data[o].toInt() and 0xFF) {
                    0x22 -> b.getFloat(o + 1).toDouble()
                    0x23 -> b.getDouble(o + 1)
                    in 0x10..0x13 -> uint(o + 1, 1 shl (data[o].toInt() and 0xF)).toDouble()
                    else -> null
                }
            }
        }
    } catch (_: RuntimeException) { null }
}

// MARK: 投屏会话

/** 正在投的那一集。全局一份：手机可以接着划别的视频，各放各的 */
object CastSession {
    var target by mutableStateOf<CastTarget?>(null); private set
    var title by mutableStateOf(""); private set
    /** 准备途中的提示 */
    var note by mutableStateOf<String?>(null); private set
    /** 电视上放的是哪一集（PlayItem.key） */
    var key: String? = null; private set
    private var airplay: AirPlayVideo? = null

    /** 投这一集。开始了就做完，不跟着页面退出半途而废 */
    suspend fun cast(context: Context, item: PlayItem, fromMs: Long, to: CastTarget) = withContext(NonCancellable) {
        if (note != null) throw IOException("正在投，稍等一下")
        try {
            stop()
            note = "正在准备视频…"
            Log.i(TAG, "cast 开始 ${to.kind} ${to.host}:${to.port} 从 ${fromMs}ms")
            val source = Api.source(item)
            if (!source.url.startsWith("file:") && !MediaCache.preloadable(source.url)) throw IOException("这个片源不支持投到这台电视")
            val name = "${item.title} 第 ${item.number} 集"
            val url = withContext(Dispatchers.IO) { CastServer.publish(context, source.url) }
            note = "正在连接电视…"
            withContext(Dispatchers.IO) {
                when (to.kind) {
                    CastTarget.Kind.DLNA -> {
                        val control = to.control ?: throw IOException("电视没有播放服务")
                        Dlna.load(control, url, name)
                        // 已经推送成功，跳转失败不算投屏失败
                        if (fromMs > 1000) { delay(2000); try { Dlna.seek(control, fromMs) } catch (e: IOException) { Log.i(TAG, "cast 跳转失败 ${e.message}") } }
                    }
                    CastTarget.Kind.AirPlay -> {
                        val a = AirPlayVideo(to.host, to.port)
                        try { a.play(url) } catch (e: IOException) { a.close(); throw e }
                        airplay = a
                        if (fromMs > 1000) try {
                            // 等电视读到时长再跳，太早跳会被忽略
                            for (i in 0 until 20) { delay(500); if ((a.info("duration") ?: 0.0) > 0) break }
                            a.seek(fromMs)
                        } catch (e: IOException) { Log.i(TAG, "cast 跳转失败 ${e.message}") }
                    }
                }
            }
            target = to; title = name; key = item.key
            Log.i(TAG, "cast 已推送 ${to.kind} ${to.host}")
        } catch (e: Throwable) {
            CastServer.unpublish(); throw e
        } finally { note = null }
    }

    /** 关掉电视上的；返回电视放到哪了（毫秒，问不到是 null） */
    suspend fun stop(): Long? = withContext(NonCancellable) {
        val t = target ?: return@withContext null
        val a = airplay
        val at = withContext(Dispatchers.IO) {
            val p = try { if (a != null) a.info("position")?.let { (it * 1000).toLong() } else t.control?.let { Dlna.position(it) } } catch (_: IOException) { null }
            try { if (a != null) a.stop() else t.control?.let { Dlna.soap(it, "Stop") } } catch (e: IOException) { Log.i(TAG, "cast 停止没回应 ${e.message}") }
            p
        }
        CastServer.unpublish()
        airplay = null; target = null; key = null; title = ""
        Log.i(TAG, "cast 停止 电视进度=$at")
        at
    }
}
