package me.rrmm.guoduo.data

import android.annotation.SuppressLint
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ink.pengfei.lvguo.App
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.coroutines.resume

/**
 * 作者有没有开放下载（照 iOS DTVDouyinPermit）：分享到壁纸广场前查一次，没开放的不能分享。
 * 公开分享页里没有这个字段，要用网页打开作品页、读页面自己的详情接口；不登录。
 * 抖音有时要先做人机验证：把网页亮出来（[challenge]）让用户自己完成，不代做、不绕过。
 * 只看作者的开关（allow_download）；抖音因为「AI 生成」另外拦下载的（download_info）不算没开放。
 */
object DouyinPermit {
    sealed interface Answer {
        data object Open : Answer
        data object Closed : Answer
        data class Gone(val why: String) : Answer
        data object Unknown : Answer
    }

    private const val UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36"

    /** 正等用户做验证的网页，没有就是 null；分享页拿它弹窗 */
    var challenge by mutableStateOf<WebView?>(null); private set
    private var gaveUp = false
    fun giveUp() { gaveUp = true; challenge = null }

    /** 开放下载才正常返回；没开放、查不到都抛错 */
    suspend fun require(id: String) {
        when (val a = check(id)) {
            Answer.Open -> return
            Answer.Closed -> throw TvFailure("作者没有开放下载，不能分享到壁纸广场")
            is Answer.Gone -> throw TvFailure(if (a.why.isEmpty()) "这个作品看不了，可能已删除或设成了私密" else "抖音提示：${a.why}")
            Answer.Unknown -> throw TvFailure(if (gaveUp) "没完成抖音的验证，查不到作者有没有开放下载" else "暂时查不到作者有没有开放下载，稍后再试")
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun check(id: String, timeout: Long = 25_000): Answer = withContext(Dispatchers.Main) {
        if (!id.matches(Regex("[0-9]{15,22}"))) return@withContext Answer.Unknown
        gaveUp = false
        val web = try { WebView(App.ctx()) } catch (e: CancellationException) { throw e } catch (_: Exception) { return@withContext Answer.Unknown }   // 系统没装或正在更新 WebView
        try {
            web.settings.javaScriptEnabled = true
            web.settings.domStorageEnabled = true
            web.settings.userAgentString = UA
            web.settings.mediaPlaybackRequiresUserGesture = true
            web.settings.useWideViewPort = true
            web.settings.loadWithOverviewMode = true
            web.settings.builtInZoomControls = true
            web.settings.displayZoomControls = false
            web.webViewClient = object : WebViewClient() {
                // 作品页会尝试拉起抖音 App，只放行网页
                override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest) = request.url.scheme != "https"
            }
            web.measure(View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY))
            web.layout(0, 0, 1200, 800)
            web.loadUrl("https://www.douyin.com/video/$id")
            var a: Answer = Answer.Unknown
            var end = System.currentTimeMillis() + timeout
            while (a == Answer.Unknown && !gaveUp && System.currentTimeMillis() < end) {
                delay(1500)
                val host = web.url?.let { android.net.Uri.parse(it).host }.orEmpty()
                if (host != "douyin.com" && !host.endsWith(".douyin.com")) continue
                val raw = withTimeoutOrNull(5000) { eval(web, ask(id)) } ?: continue
                if (gaveUp) break
                if (raw.contains("captcha")) { if (challenge == null) { challenge = web; end = System.currentTimeMillis() + 120_000 } }   // 留两分钟给用户做
                else { if (challenge != null) { challenge = null; end = System.currentTimeMillis() + timeout }; a = parse(raw, id) }
            }
            a
        } finally {
            challenge = null
            (web.parent as? android.view.ViewGroup)?.removeView(web)
            web.stopLoading(); web.destroy()
        }
    }

    private suspend fun eval(web: WebView, js: String): String = suspendCancellableCoroutine { c -> web.evaluateJavascript(js) { if (c.isActive) c.resume(it.orEmpty()) } }

    /** evaluateJavascript 等不了异步结果：这一轮发请求，下一轮来取 */
    private fun ask(id: String) = """
        (() => {
          const old = window.__gdPermit;
          if (old && old.done && old.text !== '{}') return old.text;
          const box = [...document.querySelectorAll('iframe')].find(f => /verifycenter\/captcha/.test(f.src) && f.getBoundingClientRect().height > 100);
          if (box) return JSON.stringify({ captcha: true });   // 等用户做完，期间不再发请求
          if (old && !old.done && Date.now() - old.at < 6000) return '{}';
          const now = window.__gdPermit = { at: Date.now(), done: false, text: '{}' };
          fetch('/aweme/v1/web/aweme/detail/?device_platform=webapp&aid=6383&channel=channel_pc_web&aweme_id=$id', { credentials: 'include' })
            .then(r => r.text()).then(t => {
              const d = JSON.parse(t), a = d.aweme_detail;
              if (!a) { if (d.filter_detail) now.text = JSON.stringify({ gone: String(d.filter_detail.detail_msg || '') }); return }
              const c = a.video_control || {};
              now.text = JSON.stringify({ id: String(a.aweme_id), allow: typeof c.allow_download === 'boolean' ? c.allow_download : null });
            }).catch(() => {}).finally(() => { now.done = true });
          return '{}';
        })()
    """.trimIndent()

    /** 编号对得上、字段是明确的真假才算数，其余一律当没查到。[raw] 是 evaluateJavascript 给的带引号字符串 */
    fun parse(raw: String, id: String): Answer {
        val o = try { JSONObject(JSONTokener(raw).nextValue() as? String ?: return Answer.Unknown) } catch (_: org.json.JSONException) { return Answer.Unknown }
        if (o.has("gone")) return Answer.Gone(o.optString("gone"))
        if (o.optString("id") != id) return Answer.Unknown
        return when (o.opt("allow")) { true -> Answer.Open; false -> Answer.Closed; else -> Answer.Unknown }
    }
}
