package me.rrmm.guoduo.data

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.spec.MGF1ParameterSpec
import java.security.spec.PSSParameterSpec

/**
 * 安装包验签（APK Signature Scheme v2，照 iOS HGApkVerify）：第三方安装包推给电视之前，
 * 在手机上确认它确实由指定证书签名、且整包没被改过。只认一个签名者；证书指纹、签名、整包摘要三样都对才算通过。
 */
object ApkVerify {
    /** [certSha256]：签名证书 DER 的 SHA-256（小写十六进制） */
    fun ok(apk: File, certSha256: String): Boolean = try { check(apk, certSha256); true } catch (_: Exception) { false }

    private fun need(b: Boolean, why: String) { if (!b) throw IllegalArgumentException(why) }

    private fun check(apk: File, certSha256: String) = RandomAccessFile(apk, "r").use { f ->
        need(f.length() in 54..(512L shl 20), "size")
        val d = f.channel.map(FileChannel.MapMode.READ_ONLY, 0, f.length()).order(ByteOrder.LITTLE_ENDIAN)
        val n = d.limit()

        // [0, block) 内容区 · [block, cd) 签名块 · [cd, eocd) 中央目录 · [eocd, n) 目录尾
        var eocd = n - 22
        val lowest = maxOf(0, n - 22 - 0xFFFF)
        while (eocd >= lowest && !(d.getInt(eocd) == 0x06054b50 && (d.getShort(eocd + 20).toInt() and 0xFFFF) == n - eocd - 22)) eocd--
        need(eocd >= lowest, "eocd")
        val cd = d.getInt(eocd + 16)
        need(cd >= 32 && cd.toLong() + d.getInt(eocd + 12) == eocd.toLong(), "cd")
        need(bytes(d, cd - 16, 16).contentEquals("APK Sig Block 42".toByteArray()), "magic")
        val size = d.getLong(cd - 24)
        need(size in 24..(cd - 8).toLong(), "block")
        val block = cd - size.toInt() - 8
        need(d.getLong(block) == size, "block size")

        var i = block + 8
        val end = cd - 24
        var v2: ByteBuffer? = null
        while (v2 == null && i + 12 <= end) {
            val len = d.getLong(i)
            need(len in 4..(end - i - 8).toLong(), "pair")
            if (d.getInt(i + 8) == 0x7109871a) v2 = ByteBuffer.wrap(bytes(d, i + 12, len.toInt() - 4)).order(ByteOrder.LITTLE_ENDIAN)
            i += 8 + len.toInt()
        }
        val signers = part(requireNotNull(v2) { "no v2" })
        val signer = part(signers)
        need(!signers.hasRemaining(), "one signer only")

        val signed = part(signer)
        val signedBytes = ByteArray(signed.remaining()).also { signed.duplicate().get(it) }
        val signatures = part(signer)
        val digests = part(signed)
        val certDer = part(part(signed)).let { c -> ByteArray(c.remaining()).also { c.get(it) } }
        need(hex(MessageDigest.getInstance("SHA-256").digest(certDer)) == certSha256.lowercase(), "signer")
        // 签名用证书里的公钥验，不信签名块里另附的那份公钥
        val key = CertificateFactory.getInstance("X.509").generateCertificate(certDer.inputStream()).publicKey

        var algo = 0
        while (algo == 0 && signatures.hasRemaining()) {
            val one = part(signatures)
            val id = one.getInt()
            val sig = part(one).let { s -> ByteArray(s.remaining()).also { s.get(it) } }
            if (id !in listOf(0x0101, 0x0102, 0x0103, 0x0104, 0x0201, 0x0202)) continue
            need(verify(id, key, signedBytes, sig), "signature")
            algo = id
        }
        need(algo != 0, "algorithm")
        var want: ByteArray? = null
        while (digests.hasRemaining()) {
            val one = part(digests)
            val id = one.getInt()
            val v = part(one).let { s -> ByteArray(s.remaining()).also { s.get(it) } }
            if (id == algo) want = v
        }
        need(want != null && MessageDigest.isEqual(want, contentDigest(d, block, cd, eocd, if (algo in listOf(0x0102, 0x0104, 0x0202)) "SHA-512" else "SHA-256")), "modified")
    }

    private fun verify(id: Int, key: PublicKey, data: ByteArray, sig: ByteArray): Boolean {
        val s = when (id) {
            0x0101 -> Signature.getInstance("SHA256withRSA/PSS").apply { setParameter(PSSParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec("SHA-256"), 32, 1)) }
            0x0102 -> Signature.getInstance("SHA512withRSA/PSS").apply { setParameter(PSSParameterSpec("SHA-512", "MGF1", MGF1ParameterSpec("SHA-512"), 64, 1)) }
            0x0103 -> Signature.getInstance("SHA256withRSA")
            0x0104 -> Signature.getInstance("SHA512withRSA")
            0x0201 -> Signature.getInstance("SHA256withECDSA")
            else -> Signature.getInstance("SHA512withECDSA")
        }
        s.initVerify(key); s.update(data)
        return s.verify(sig)
    }

    /** 三段内容各按 1MB 切块求摘要，再对「块摘要串」求一次。目录尾里的「中央目录位置」按没有签名块时的值算 */
    private fun contentDigest(d: ByteBuffer, block: Int, cd: Int, eocd: Int, name: String): ByteArray {
        val tail = ByteBuffer.wrap(bytes(d, eocd, d.limit() - eocd)).order(ByteOrder.LITTLE_ENDIAN).apply { putInt(16, block) }
        val md = MessageDigest.getInstance(name)
        val parts = java.io.ByteArrayOutputStream()
        var count = 0
        fun add(src: ByteBuffer, from: Int, to: Int) {
            var o = from
            while (o < to) {
                val e = minOf(o + (1 shl 20), to)
                md.update(0xa5.toByte()); md.update(le(e - o))
                md.update(src.duplicate().apply { position(o); limit(e) })
                parts.write(md.digest()); count++
                o = e
            }
        }
        add(d, 0, block); add(d, cd, eocd); add(tail, 0, tail.limit())
        md.update(0x5a.toByte()); md.update(le(count)); md.update(parts.toByteArray())
        return md.digest()
    }

    private fun bytes(d: ByteBuffer, at: Int, n: Int) = ByteArray(n).also { d.duplicate().apply { position(at) }.get(it) }
    private fun le(v: Int) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    /** 读「4 字节长度 + 内容」；越界一律按坏包处理 */
    private fun part(b: ByteBuffer): ByteBuffer {
        val n = b.getInt()
        need(n in 0..b.remaining(), "length")
        val r = b.slice().order(ByteOrder.LITTLE_ENDIAN).apply { limit(n) }
        b.position(b.position() + n)
        return r
    }
}
