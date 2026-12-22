package me.rrmm.guoduo.data

import android.util.Base64
import ink.pengfei.lvguo.App
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.RSAPrivateCrtKey
import java.security.spec.PKCS8EncodedKeySpec

/**
 * 极简 ADB 客户端（照 iOS HGAdb）：手机直连电视的 adbd（TCP 5555 老模式），推 APK 安装，不用电脑。
 * CNXN → AUTH（RSA 签名，第一次要在电视上点「允许」）→ OPEN 流（cmd package install；老电视走 sync 推文件 + pm install）。
 * 全是阻塞调用，要在 IO 线程上用；close() 可以从别的线程掐断。
 */
class AdbError(message: String) : IOException(message)

/** 手机端的 ADB 身份：2048 位 RSA，存在 App 私有目录；电视点过「始终允许」就认这一把 */
private object AdbKey {
    private const val PREF = "adb_rsa_private_v1"
    /** SHA-1 的 DigestInfo 头：adbd 把 20 字节 token 当成已经算好的摘要 */
    private val SHA1 = byteArrayOf(0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14)

    @Synchronized private fun key(): RSAPrivateCrtKey {
        val f = KeyFactory.getInstance("RSA")
        App.prefs().getString(PREF, null)?.let {
            try { return f.generatePrivate(PKCS8EncodedKeySpec(Base64.decode(it, Base64.NO_WRAP))) as RSAPrivateCrtKey } catch (_: Exception) { }
        }
        val k = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair().private
        App.prefs().edit().putString(PREF, Base64.encodeToString(k.encoded, Base64.NO_WRAP)).apply()
        return f.generatePrivate(PKCS8EncodedKeySpec(k.encoded)) as RSAPrivateCrtKey
    }

    fun sign(token: ByteArray): ByteArray = Signature.getInstance("NONEwithRSA").run { initSign(key()); update(SHA1 + token); sign() }

    /** base64(Android RSAPublicKey 结构) + " 名字\\0" */
    fun publicPayload(): ByteArray {
        val k = key()
        val n = k.modulus
        val r32 = BigInteger.ONE.shiftLeft(32)
        val b = ByteBuffer.allocate(4 + 4 + 256 + 256 + 4).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(64)
        b.putInt(r32.subtract(n.mod(r32).modInverse(r32)).toInt())
        b.put(little(n)); b.put(little(BigInteger.ONE.shiftLeft(4096).mod(n)))
        b.putInt(k.publicExponent.toInt())
        return (Base64.encodeToString(b.array(), Base64.NO_WRAP) + " guoduo@android\u0000").toByteArray()
    }

    private fun little(v: BigInteger): ByteArray {
        val be = v.toByteArray()
        return ByteArray(256) { i -> be.getOrElse(be.size - 1 - i) { 0 } }
    }
}

class AdbSession(private val host: String, private val port: Int) {
    private class Msg(val cmd: Int, val a0: Int, val a1: Int, val data: ByteArray)
    private class Stream(val local: Int, val remote: Int) { var closed = false; var inbox = ByteArray(0); val text get() = inbox.decodeToString() }

    private companion object {
        const val CNXN = 0x4e584e43; const val AUTH = 0x48545541; const val OPEN = 0x4e45504f
        const val OKAY = 0x59414b4f; const val CLSE = 0x45534c43; const val WRTE = 0x45545257
        const val PATH = "/data/local/tmp/guoduo-tv.apk"
    }

    private val socket = Socket()
    private lateinit var input: DataInputStream
    private var maxData = 4096
    private var nextLocal = 1
    private var features = emptySet<String>()
    var title = ""; private set

    fun close() { try { socket.close() } catch (_: IOException) { } }

    private fun send(cmd: Int, a0: Int, a1: Int, data: ByteArray = ByteArray(0)) {
        val b = ByteBuffer.allocate(24 + data.size).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(cmd).putInt(a0).putInt(a1).putInt(data.size).putInt(data.sumOf { it.toInt() and 0xff }).putInt(cmd.inv()).put(data)
        try { socket.getOutputStream().write(b.array()) } catch (_: IOException) { throw AdbError("电视断开了连接") }
    }

    private fun read(): Msg = try {
        val h = ByteBuffer.wrap(ByteArray(24).also { input.readFully(it) }).order(ByteOrder.LITTLE_ENDIAN)
        val cmd = h.getInt(0); val len = h.getInt(12)
        if (h.getInt(20) != cmd.inv() || len !in 0..(16 shl 20)) throw AdbError("电视返回了无法识别的数据，可能不是 ADB 端口")
        Msg(cmd, h.getInt(4), h.getInt(8), ByteArray(len).also { input.readFully(it) })
    } catch (e: AdbError) { throw e
    } catch (_: SocketTimeoutException) { throw AdbError("电视没有回应，请确认电视开着、和手机在同一个 Wi-Fi")
    } catch (_: IOException) { throw AdbError("电视断开了连接") }

    /** onApproval：第一次连，电视正弹「允许 USB 调试」，等人点（最多 90 秒） */
    fun connect(onApproval: () -> Unit) {
        try { socket.connect(InetSocketAddress(host, port), 6000) }
        catch (_: IOException) { throw AdbError("连不上 $host：确认电视已打开 ADB 调试，并且和手机在同一个 Wi-Fi") }
        socket.tcpNoDelay = true
        socket.soTimeout = 8000
        input = DataInputStream(socket.getInputStream().buffered(64 * 1024))
        send(CNXN, 0x01000001, 256 * 1024, "host::\u0000".toByteArray())
        var step = 0
        while (true) {
            val m = read()
            when {
                m.cmd == CNXN -> { maxData = m.a1.coerceIn(4096, 1 shl 20); banner(m.data.decodeToString()); return }
                m.cmd == AUTH && m.a0 == 1 -> when (step++) {
                    0 -> send(AUTH, 2, 0, AdbKey.sign(m.data))
                    1 -> { send(AUTH, 3, 0, AdbKey.publicPayload()); onApproval(); socket.soTimeout = 90_000 }
                    else -> throw AdbError("电视拒绝了这台手机的授权，请在电视上选「允许」后重试")
                }
                m.cmd == CLSE -> throw AdbError("电视断开了连接")
            }
        }
    }

    private fun banner(s: String) {
        // device::ro.product.name=x;ro.product.model=y;ro.product.device=z;features=a,b,c
        val kv = s.substringAfter("::").trim('\u0000').split(";").mapNotNull { p -> p.split("=", limit = 2).takeIf { it.size == 2 } }.associate { it[0].trim() to it[1].trim() }
        features = kv["features"].orEmpty().split(",").toSet()
        title = kv["ro.product.model"].orEmpty().ifEmpty { kv["ro.product.name"].orEmpty() }.replace('_', ' ')
    }

    private fun open(service: String): Stream {
        val local = nextLocal++
        send(OPEN, local, 0, (service + "\u0000").toByteArray())
        while (true) {
            val m = read()
            if (m.a1 != local) continue
            if (m.cmd == OKAY) return Stream(local, m.a0)
            if (m.cmd == CLSE) throw AdbError("电视拒绝了这个操作")
        }
    }

    /** 处理一条电视发来的；收到 OKAY 返回 true */
    private fun pump(s: Stream): Boolean {
        val m = read()
        if (m.a1 != s.local) return false
        when (m.cmd) {
            OKAY -> return true
            WRTE -> { s.inbox += m.data; send(OKAY, s.local, s.remote) }
            CLSE -> s.closed = true
        }
        return false
    }

    /** 写完一段等电视确认；电视中途关了这条流返回 false */
    private fun write(s: Stream, data: ByteArray): Boolean {
        var off = 0
        while (off < data.size) {
            val end = minOf(off + maxData, data.size)
            send(WRTE, s.local, s.remote, data.copyOfRange(off, end))
            while (!pump(s)) if (s.closed) return false
            off = end
        }
        return true
    }

    private fun drain(s: Stream): String { while (!s.closed) pump(s); return s.text }

    fun shell(cmd: String, timeoutMs: Int = 20_000): String { socket.soTimeout = timeoutMs; return drain(open("shell:$cmd")) }

    /** 推 APK 安装；progress 0…1 是推送进度 */
    fun install(apk: File, progress: (Float) -> Unit) {
        socket.soTimeout = 180_000
        if ("cmd" in features) {
            val out = viaCmd(apk, progress)
            if ("Success" in out) return
            if ("not found" !in out && "Can't find service" !in out) throw AdbError(friendly(out))
        }
        val out = viaPush(apk, progress)
        if ("Success" !in out) throw AdbError(friendly(out))
    }

    private fun chunks(apk: File, progress: (Float) -> Unit, each: (ByteArray) -> Boolean): Boolean {
        val total = apk.length(); var sent = 0L
        apk.inputStream().use { f: InputStream ->
            val buf = ByteArray(minOf(maxData, 64 * 1024))
            while (true) {
                val n = f.read(buf); if (n <= 0) return true
                if (!each(buf.copyOf(n))) return false
                sent += n; progress(sent.toFloat() / total)
            }
        }
    }

    private fun viaCmd(apk: File, progress: (Float) -> Unit): String {
        val s = open("exec:cmd package install -r -S ${apk.length()}")
        // 中途被关 = 提前失败，报错文字已经在 inbox 里
        return if (chunks(apk, progress) { write(s, it) }) drain(s) else s.text
    }

    private fun frame(id: String, n: Int, data: ByteArray = ByteArray(0)): ByteArray =
        ByteBuffer.allocate(8 + data.size).order(ByteOrder.LITTLE_ENDIAN).put(id.toByteArray()).putInt(n).put(data).array()

    private fun viaPush(apk: File, progress: (Float) -> Unit): String {
        val s = open("sync:")
        val spec = "$PATH,33206".toByteArray()
        val ok = write(s, frame("SEND", spec.size, spec)) &&
            chunks(apk, progress) { write(s, frame("DATA", it.size, it)) } &&
            write(s, frame("DONE", (System.currentTimeMillis() / 1000).toInt()))
        while (ok && s.inbox.size < 8 && !s.closed) pump(s)
        if (!s.text.startsWith("OKAY")) throw AdbError("把安装包推到电视失败（电视存储空间不足或没有写入权限）")
        write(s, frame("QUIT", 0))
        return shell("pm install -r $PATH; rm -f $PATH", 120_000)
    }

    /** pm 的英文报错翻成人话 */
    private fun friendly(out: String): String {
        val o = out.trim()
        return when {
            "UPDATE_INCOMPATIBLE" in o || "SIGNATURE" in o -> "电视上已装的果多 TV 签名不同，请先在电视上卸载旧版再安装"
            "INSUFFICIENT_STORAGE" in o -> "电视存储空间不足"
            "VERSION_DOWNGRADE" in o -> "电视上已经是更新的版本"
            "NO_MATCHING_ABIS" in o -> "这个安装包不支持你的电视 CPU"
            "OLDER_SDK" in o -> "电视系统太老，装不了这个版本"
            o.isEmpty() -> "安装没有返回结果"
            else -> "安装失败：${o.take(160)}"
        }
    }
}
