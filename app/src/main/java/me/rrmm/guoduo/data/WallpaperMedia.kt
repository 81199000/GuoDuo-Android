package me.rrmm.guoduo.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.opengl.GLES20
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** 壁纸图片：读相册（含 HEIC、旋转信息）、转 JPEG、竖图补成横图 */
object Pictures {
    const val W = 1920
    const val H = 1080

    fun isTall(w: Int, h: Int) = w > 0 && h > 0 && w.toFloat() / h < 1.3f

    /** 长边不超过 [maxEdge]，方向已转正 */
    fun load(context: Context, u: Uri, maxEdge: Int = 3840): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, u)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val m = maxOf(info.size.width, info.size.height)
            if (m > maxEdge) d.setTargetSize((info.size.width.toLong() * maxEdge / m).toInt().coerceAtLeast(1), (info.size.height.toLong() * maxEdge / m).toInt().coerceAtLeast(1))
        } else old(context, u, maxEdge)
    } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }

    private fun old(context: Context, u: Uri, maxEdge: Int): Bitmap? {
        val r = context.contentResolver
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        r.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
        val m = maxOf(o.outWidth, o.outHeight)
        val b = r.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = Integer.highestOneBit(maxOf(1, m / maxEdge)) }) } ?: return null
        val turn = when (r.openInputStream(u)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
        val k = minOf(1f, maxEdge.toFloat() / maxOf(b.width, b.height))
        return if (turn == 0f && k == 1f) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postScale(k, k); postRotate(turn) }, true)
    }

    fun jpeg(b: Bitmap, quality: Int = 90): ByteArray = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()

    /** 原画面完整居中，两侧是同一画面放大虚化 */
    fun widen(b: Bitmap): Bitmap {
        val sw = 240; val sh = 135
        val small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        val cut = (b.width * H.toFloat() / W).toInt().coerceIn(1, b.height)
        val half = Bitmap.createScaledBitmap(b, sw, maxOf(1, sw * b.height / b.width), true)      // 先整体缩小，免得一步缩太多出锯齿
        val top = (half.height - half.height * cut / b.height) / 2
        Canvas(small).drawBitmap(half, Rect(0, top, sw, half.height - top), Rect(0, 0, sw, sh), p)
        val px = IntArray(sw * sh)
        small.getPixels(px, 0, sw, 0, 0, sw, sh)
        repeat(3) { blur(px, sw, sh, 7, 1, sw); blur(px, sh, sw, 7, sw, 1) }
        small.setPixels(px, 0, sw, 0, 0, sw, sh)
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val d = -0.12f * 255
        c.drawBitmap(small, null, Rect(0, 0, W, H), Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(1f, 0f, 0f, 0f, d, 0f, 1f, 0f, 0f, d, 0f, 0f, 1f, 0f, d, 0f, 0f, 0f, 1f, 0f))) })
        val w = b.width * H / b.height
        c.drawBitmap(b, null, Rect((W - w) / 2, 0, (W - w) / 2 + w, H), p)
        return out
    }

    /** 一个方向上的均值模糊：[lines] 行、每行 [n] 个，元素间隔 [step]、行间隔 [jump] */
    private fun blur(px: IntArray, n: Int, lines: Int, r: Int, step: Int, jump: Int) {
        val row = IntArray(n)
        for (y in 0 until lines) {
            for (x in 0 until n) row[x] = px[y * jump + x * step]
            var a = 0; var g = 0; var b = 0
            fun add(v: Int, k: Int) { a += k * (v shr 16 and 255); g += k * (v shr 8 and 255); b += k * (v and 255) }
            for (i in -r..r) add(row[i.coerceIn(0, n - 1)], 1)
            val m = 2 * r + 1
            for (x in 0 until n) {
                px[y * jump + x * step] = (255 shl 24) or (a / m shl 16) or (g / m shl 8) or (b / m)
                add(row[(x - r).coerceIn(0, n - 1)], -1); add(row[(x + r + 1).coerceIn(0, n - 1)], 1)
            }
        }
    }
}

/** 壁纸视频：读信息、转成 H.264 MP4（去掉声音） */
@OptIn(UnstableApi::class)
object VideoWork {
    /** 宽高已按旋转信息转正 */
    class Info(val w: Int, val h: Int, val seconds: Double)

    fun info(f: File): Info? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(f.path)
            fun n(k: Int) = r.extractMetadata(k)?.toIntOrNull() ?: 0
            val w = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH); val h = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            val turned = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0
            if (w <= 0 || h <= 0) null else Info(if (turned) h else w, if (turned) w else h, n(MediaMetadataRetriever.METADATA_KEY_DURATION) / 1000.0)
        } catch (_: Exception) { null } finally { r.release() }
    }

    fun frame(f: File, atSeconds: Double): Bitmap? {
        val r = MediaMetadataRetriever()
        return try { r.setDataSource(f.path); r.getFrameAtTime((atSeconds * 1e6).toLong()) } catch (_: Exception) { null } finally { r.release() }
    }

    /** 不重新编码：画面和第一条声音原样搬进新的 MP4，定位等附加信息和轨道不带 */
    fun remux(src: File, out: File, alive: () -> Unit, progress: (Float) -> Unit) {
        val ex = android.media.MediaExtractor(); var mux: android.media.MediaMuxer? = null
        try {
            ex.setDataSource(src.path)
            val m = android.media.MediaMuxer(out.path, android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4); mux = m
            val to = HashMap<Int, Int>(); var video = false; var audio = false; var long = 1L
            for (t in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(t); val mime = f.getString(android.media.MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/") && !video) {
                    if (f.containsKey(android.media.MediaFormat.KEY_ROTATION)) m.setOrientationHint(f.getInteger(android.media.MediaFormat.KEY_ROTATION))
                    if (f.containsKey(android.media.MediaFormat.KEY_DURATION)) long = maxOf(1L, f.getLong(android.media.MediaFormat.KEY_DURATION))
                    to[t] = m.addTrack(f); video = true
                } else if (mime.startsWith("audio/") && !audio) {
                    // 少数声音格式放不进 MP4：只丢声音，画面照传
                    try { to[t] = m.addTrack(f); audio = true } catch (e: Exception) { android.util.Log.w("GuoDuo", "这条声音放不进 MP4：$mime", e) }
                }
            }
            check(video) { "没有画面" }
            to.keys.forEach { ex.selectTrack(it) }
            m.start()
            val buf = java.nio.ByteBuffer.allocateDirect(24 * 1024 * 1024); val info = android.media.MediaCodec.BufferInfo(); var n = 0
            while (true) {
                val size = ex.readSampleData(buf, 0); if (size < 0) break
                val key = ex.sampleFlags and android.media.MediaExtractor.SAMPLE_FLAG_SYNC != 0
                info.set(0, size, ex.sampleTime, if (key) android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                m.writeSampleData(to.getValue(ex.sampleTrackIndex), buf, info)
                if (++n % 30 == 0) { alive(); progress((ex.sampleTime.toFloat() / long).coerceIn(0f, 1f)) }
                ex.advance()
            }
            m.stop()
        } finally { try { mux?.release() } catch (_: Exception) { }; ex.release() }
    }

    suspend fun export(context: Context, src: File, out: File, effects: List<Effect>, bitrate: Int, progress: (Float) -> Unit, keepAudio: Boolean = false) = withContext(Dispatchers.Main) {
        val done = CompletableDeferred<Unit>()
        val t = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setEncoderFactory(DefaultEncoderFactory.Builder(context).setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build()).build())
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) { done.complete(Unit) }
                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) { done.completeExceptionally(exportException) }
            }).build()
        t.start(EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(src))).setRemoveAudio(!keepAudio).setEffects(Effects(emptyList(), effects)).build(), out.path)
        val poll = launch {
            val h = ProgressHolder()
            while (true) { delay(300); if (t.getProgress(h) == Transformer.PROGRESS_STATE_AVAILABLE) progress(h.progress / 100f) }
        }
        try { done.await() } finally {
            poll.cancel()
            if (!done.isCompleted) withContext(NonCancellable) { t.cancel() }
        }
    }
}

/** 竖屏视频补成 1920×1080：原画面完整居中，两侧是同一画面放大虚化 */
@OptIn(UnstableApi::class)
class WidenEffect : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = Program(useHdr)

    private class Program(private val hdr: Boolean) : BaseGlShaderProgram(hdr, 1) {
        private val shrink = program(SHRINK)
        private val blur = program(BLUR)
        private val main = program(MAIN)
        private val tex = IntArray(2)
        private val fbo = IntArray(2)

        private fun program(fragment: String) = try {
            GlProgram(VERTEX, fragment).apply { setBufferAttribute("aPos", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE) }
        } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e) }

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            // 原画面占整屏宽度的比例；铺满宽度时露出的高度比例恰好也是它
            val front = inputWidth.toFloat() / inputHeight * Pictures.H / Pictures.W
            try {
                if (tex[0] == 0) for (n in 0..1) { tex[n] = GlUtil.createTexture(SW, SH, hdr); fbo[n] = GlUtil.createFboForTexture(tex[n]) }
            } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e) }
            shrink.setFloatUniform("uFront", front)
            shrink.setFloatsUniform("uCell", floatArrayOf(1f / SW, front / SH))
            main.setFloatUniform("uFront", front)
            return Size(Pictures.W, Pictures.H)
        }

        private fun draw(p: GlProgram) {
            p.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GlUtil.checkGlError()
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                val out = IntArray(1)
                GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, out, 0)
                // 背景先缩到很小，再横竖各模糊两遍：直接在大图上隔着取样会出网格纹
                GlUtil.focusFramebufferUsingCurrentContext(fbo[0], SW, SH)
                shrink.use(); shrink.setSamplerTexIdUniform("uTex", inputTexId, 0); draw(shrink)
                blur.use()
                repeat(4) { n ->
                    GlUtil.focusFramebufferUsingCurrentContext(fbo[(n + 1) % 2], SW, SH)
                    blur.setSamplerTexIdUniform("uTex", tex[n % 2], 0)
                    blur.setFloatsUniform("uStep", if (n % 2 == 0) floatArrayOf(1f / SW, 0f) else floatArrayOf(0f, 1f / SH))
                    draw(blur)
                }
                GlUtil.focusFramebufferUsingCurrentContext(out[0], Pictures.W, Pictures.H)
                main.use(); main.setSamplerTexIdUniform("uTex", inputTexId, 0); main.setSamplerTexIdUniform("uBack", tex[0], 1); draw(main)
            } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e, presentationTimeUs) }
        }

        override fun release() {
            super.release()
            try {
                for (p in listOf(shrink, blur, main)) p.delete()
                for (n in 0..1) if (tex[n] != 0) { GlUtil.deleteFbo(fbo[n]); GlUtil.deleteTexture(tex[n]) }
            } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e) }
        }
    }

    private companion object {
        const val SW = 160
        const val SH = 90
        const val VERTEX = "attribute vec4 aPos; varying vec2 vUv; void main() { gl_Position = aPos; vUv = aPos.xy * 0.5 + 0.5; }"
        private const val HEAD = "precision highp float;\nuniform sampler2D uTex;\nvarying vec2 vUv;\n"
        /** 每个小格取 8×8 个点求平均，把整格都盖住 */
        const val SHRINK = HEAD + """
uniform float uFront;
uniform vec2 uCell;
void main() {
  vec2 at = vec2(vUv.x, (vUv.y - 0.5) * uFront + 0.5);
  vec3 sum = vec3(0.0);
  for (int i = 0; i < 8; i++) for (int j = 0; j < 8; j++) sum += texture2D(uTex, at + (vec2(float(i), float(j)) - 3.5) / 8.0 * uCell).rgb;
  gl_FragColor = vec4(sum / 64.0, 1.0);
}
"""
        const val BLUR = HEAD + """
uniform vec2 uStep;
void main() {
  vec3 sum = vec3(0.0);
  float all = 0.0;
  for (int i = -8; i <= 8; i++) {
    float w = exp(-float(i * i) / 32.0);
    sum += texture2D(uTex, clamp(vUv + float(i) * uStep, 0.0, 1.0)).rgb * w;
    all += w;
  }
  gl_FragColor = vec4(sum / all, 1.0);
}
"""
        const val MAIN = HEAD + """
uniform sampler2D uBack;
uniform float uFront;
void main() {
  float x = (vUv.x - 0.5) / uFront + 0.5;
  if (x >= 0.0 && x <= 1.0) gl_FragColor = vec4(texture2D(uTex, vec2(x, vUv.y)).rgb, 1.0);
  else gl_FragColor = vec4(max(texture2D(uBack, vUv).rgb - 0.12, 0.0), 1.0);
}
"""
    }
}
