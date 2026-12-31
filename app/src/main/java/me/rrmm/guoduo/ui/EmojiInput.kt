package me.rrmm.guoduo.ui

import android.content.Context
import android.text.Editable
import android.text.InputType
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ImageSpan
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat

/** 带表情的输入框：正文里存的是「[捂脸]」这种记号，框里显示成图。弹幕和评论共用 */
class EmojiInput {
    var text by mutableStateOf("")
        private set
    var focused by mutableStateOf(false)
        internal set
    internal var edit: EditText? = null

    val trimmed: String get() = text.trim()

    internal fun changed(value: String) { text = value }

    fun insert(token: String) {
        val e = edit ?: return
        val start = e.selectionStart.coerceAtLeast(0)
        val end = e.selectionEnd.coerceAtLeast(start)
        e.text.replace(start, end, token)
    }

    /** 退格：前面是表情就整个删掉 */
    fun backspace() {
        val e = edit ?: return
        val start = e.selectionStart
        val end = e.selectionEnd
        when {
            start < 0 -> Unit
            end > start -> e.text.delete(start, end)
            start > 0 -> {
                val span = e.text.getSpans(start - 1, start, ImageSpan::class.java).firstOrNull { e.text.getSpanEnd(it) == start }
                e.text.delete(span?.let { e.text.getSpanStart(it) } ?: Character.offsetByCodePoints(e.text, start, -1), start)
            }
        }
    }

    fun clear() { edit?.setText("") ?: changed("") }

    fun focus() {
        val e = edit ?: return
        e.requestFocus()
        e.post { keyboard(e)?.showSoftInput(e, InputMethodManager.SHOW_IMPLICIT) }
    }

    fun blur() {
        val e = edit ?: return
        keyboard(e)?.hideSoftInputFromWindow(e.windowToken, 0)
        e.clearFocus()
    }

    private fun keyboard(e: EditText) = e.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
}

private class EmojiWatcher(private val edit: EditText, private val input: EmojiInput) : TextWatcher {
    private var busy = false
    /** 键盘的退格只删一个字，会把「[捂脸]」删成半截：记下被碰到的表情，改完把剩下的一起删 */
    private var broken: List<ImageSpan> = emptyList()

    override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
        if (busy || count == 0) return
        val t = s as? Spanned ?: return
        broken = t.getSpans(start, start + count, ImageSpan::class.java).filter { t.getSpanStart(it) < start + count && t.getSpanEnd(it) > start }
    }

    override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) = Unit

    override fun afterTextChanged(s: Editable) {
        if (busy) return
        busy = true
        for (span in broken) {
            val a = s.getSpanStart(span)
            val b = s.getSpanEnd(span)
            // 整段原样换回来的（输入法重排文字）不算删掉
            if (a in 0 until b && !Emoji.TOKEN.matches(s.subSequence(a, b))) { s.removeSpan(span); s.delete(a, b) }
        }
        broken = emptyList()
        val side = (edit.textSize * 1.3f).toInt()
        for (m in Emoji.TOKEN.findAll(s.toString())) {
            val id = Emoji.IDS[m.value] ?: continue
            if (s.getSpans(m.range.first, m.range.last + 1, ImageSpan::class.java).isNotEmpty()) continue
            val d = ContextCompat.getDrawable(edit.context, id)?.mutate() ?: continue
            d.setBounds(0, 0, side, side)
            s.setSpan(ImageSpan(d, ImageSpan.ALIGN_BOTTOM), m.range.first, m.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        busy = false
        input.changed(s.toString())
    }
}

@Composable
fun EmojiField(input: EmojiInput, hint: String, modifier: Modifier = Modifier, autoFocus: Boolean = false, onSend: () -> Unit) {
    val send by rememberUpdatedState(onSend)
    val color = GD.text.toArgb()
    val hintColor = GD.text3.toArgb()
    AndroidView(
        modifier = modifier,
        factory = { context ->
            EditText(context).apply {
                background = null
                textSize = 16f
                // 单行类型键盘才有「发送」键；关掉横滚、放开行数，显示上照样折行
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                setHorizontallyScrolling(false)
                maxLines = 4
                // 横屏时别让输入法占满整屏
                imeOptions = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
                val v = (9 * resources.displayMetrics.density).toInt()
                setPadding(0, v, 0, v)
                setText(input.text)
                addTextChangedListener(EmojiWatcher(this, input))
                if (input.text.isNotEmpty()) { setText(input.text); setSelection(text.length) }
                setOnFocusChangeListener { _, on -> input.focused = on }
                setOnEditorActionListener { _, action, _ -> if (action == EditorInfo.IME_ACTION_SEND) { send(); true } else false }
                input.edit = this
                if (autoFocus) post { input.focus() }
            }
        },
        update = { it.setTextColor(color); it.setHintTextColor(hintColor); if (it.hint?.toString() != hint) it.hint = hint },
        onRelease = { if (input.edit === it) { input.blur(); input.edit = null; input.focused = false } },
    )
}

private val QUICK = listOf("[捂脸]", "[笑哭]", "[偷笑]", "[送花]", "[鼓掌]", "[爱慕]", "[爽]")

@Composable
private fun EmojiKey(token: String, side: Dp, input: EmojiInput, modifier: Modifier = Modifier) {
    val id = Emoji.IDS[token] ?: return
    Box(modifier.height(44.dp).clip(RoundedCornerShape(8.dp)).clickable { input.insert(token) }, contentAlignment = Alignment.Center) {
        Image(painterResource(id), contentDescription = token.trim('[', ']'), modifier = Modifier.size(side))
    }
}

/** 一排快捷表情 */
@Composable
fun EmojiQuickRow(input: EmojiInput) {
    Row(Modifier.fillMaxWidth()) { QUICK.forEach { EmojiKey(it, 30.dp, input, Modifier.weight(1f)) } }
}

/** 全部表情，右下角退格 */
@Composable
fun EmojiPanel(input: EmojiInput, height: Dp = 250.dp) {
    Box(Modifier.fillMaxWidth().height(height)) {
        LazyVerticalGrid(
            GridCells.Adaptive(44.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) { items(Emoji.IDS.keys.toList()) { EmojiKey(it, 32.dp, input) } }
        Box(
            Modifier.align(Alignment.BottomEnd).padding(4.dp).size(44.dp).clip(CircleShape).background(GD.surfaceHigh).clickable { input.backspace() },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "退格", tint = GD.text, modifier = Modifier.size(20.dp)) }
    }
}
