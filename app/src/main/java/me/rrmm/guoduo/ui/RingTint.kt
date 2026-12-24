package me.rrmm.guoduo.ui

import android.graphics.RectF
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 进度圈颜色：和菜单胶囊同一套色，去掉画不出来的「透明」和贴着黑摄像头看不见的「黑色」 */
object RingTint {
    val choices: List<NavTint> = NavTint.entries.filter { it != NavTint.Clear && it != NavTint.Black }
    fun of(raw: String?): NavTint = choices.firstOrNull { it.raw == raw } ?: NavTint.Rainbow
}

/** 彩虹 8 秒转一圈；纯色不转，也就不用每帧重画 */
@Composable
fun ringSpin(tint: NavTint): State<Float>? = if (tint != NavTint.Rainbow) null else
    rememberInfiniteTransition(label = "cameraRing").animateFloat(0f, 360f, infiniteRepeatable(tween(8000, easing = LinearEasing), RepeatMode.Restart), label = "spin")

/** 摄像头外一圈进度，播放页和设置预览共用。hole = 摄像头外框（px），方的画圆、长的画药丸 */
fun DrawScope.drawCameraRing(hole: RectF, fraction: Float, tint: NavTint, custom: String, spin: Float) {
    val line = 2.5.dp.toPx()
    val pad = 3.dp.toPx() + line / 2
    val whole = capsulePath(Offset(hole.left - pad, hole.top - pad), Size(hole.width() + pad * 2, hole.height() + pad * 2))
    val m = PathMeasure().apply { setPath(whole, false) }
    val part = Path().also { m.getSegment(0f, m.length * fraction, it, true) }
    val solid = tint.solid(custom)
    val brush = if (solid != null) SolidColor(solid) else object : ShaderBrush() {
        // 转渐变让颜色流动，圈本身不动
        override fun createShader(size: Size): Shader =
            android.graphics.SweepGradient(hole.centerX(), hole.centerY(), GD.navRing.map { it.toArgb() }.toIntArray(), null).apply {
                setLocalMatrix(android.graphics.Matrix().apply { setRotate(spin, hole.centerX(), hole.centerY()) })
            }
    }
    drawPath(whole, GD.onMedia.copy(alpha = 0.18f), style = Stroke(line))
    drawPath(part, brush, alpha = 0.3f, style = Stroke(line * 3.5f, cap = StrokeCap.Round))
    drawPath(part, GD.navBlack.copy(alpha = 0.45f), style = Stroke(line + 1.5.dp.toPx(), cap = StrokeCap.Round))
    drawPath(part, brush, style = Stroke(line, cap = StrokeCap.Round))
}

/** 设置 → 进度圈颜色：预览 + 色板 + 自定义（同抖Duo「导航胶囊颜色」页） */
@Composable
fun RingTintDialog(onClose: () -> Unit) {
    val tint = NavPrefs.ringTint
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = GD.surfaceHigh,
        title = { Text("进度圈颜色", color = GD.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val spin = ringSpin(tint)
                val custom = NavPrefs.ringCustom
                Canvas(
                    Modifier.fillMaxWidth().height(84.dp).clip(RoundedCornerShape(12.dp))
                        .background(Brush.linearGradient(listOf(GD.navGray, GD.navBlack))).semantics { contentDescription = "进度圈预览" },
                ) {
                    val hole = 13.dp.toPx()
                    drawCircle(GD.navBlack, hole, center)
                    drawCameraRing(RectF(center.x - hole, center.y - hole, center.x + hole, center.y + hole), 0.7f, tint, custom, spin?.value ?: 0f)
                }
                RingTint.choices.chunked(5).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { t -> Swatch(t, t == tint, Modifier.weight(1f)) { NavPrefs.ringTint = t } }
                        repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (tint == NavTint.Custom) CustomColor()
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("完成", color = GD.accent) } },
    )
}

@Composable
private fun Swatch(t: NavTint, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val custom = NavPrefs.ringCustom
    val fill = t.solid(custom)?.let { SolidColor(it) } ?: Brush.sweepGradient(GD.navRing)
    Column(
        modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 4.dp)
            .semantics { contentDescription = "颜色 " + t.title + if (on) " 已选" else "" },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.size(42.dp).border(2.dp, if (on) GD.accent else Color.Transparent, CircleShape).padding(4.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxSize().background(fill, CircleShape).border(0.5.dp, GD.text3, CircleShape))
            if (on) Icon(Icons.Filled.Check, contentDescription = null, tint = if (t.prefersDarkGlyph(custom) || t == NavTint.Rainbow) GD.navBlack else GD.onMedia, modifier = Modifier.size(18.dp))
        }
        Text(t.title, color = GD.text2, fontSize = 11.sp, maxLines = 1)
    }
}

/** 自定义：拖色相、浓淡，或者直接填 #RRGGBB */
@Composable
private fun CustomColor() {
    val start = remember { hsv(NavTint.color(NavPrefs.ringCustom) ?: GD.navCustom) }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var sat by remember { mutableFloatStateOf(start[1]) }
    var hex by remember { mutableStateOf(NavPrefs.ringCustom) }
    fun drag() {
        hex = "#%06X".format(Color.hsv(hue, sat, 1f).toArgb() and 0xFFFFFF)
        NavPrefs.ringCustom = hex
    }
    Column {
        ColorSlider("色相", hue, 359f, List(7) { Color.hsv(it * 60f % 360f, 1f, 1f) }) { hue = it; drag() }
        ColorSlider("浓淡", sat, 1f, listOf(Color.hsv(hue, 0f, 1f), Color.hsv(hue, 1f, 1f))) { sat = it; drag() }
        OutlinedTextField(
            hex,
            {
                hex = it
                NavTint.color(it)?.let { c ->
                    NavPrefs.ringCustom = "#" + it.trim().removePrefix("#").uppercase()
                    val v = hsv(c); hue = v[0].coerceAtMost(359f); sat = v[1]
                }
            },
            label = { Text("自定义 #RRGGBB") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ColorSlider(label: String, value: Float, max: Float, colors: List<Color>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, color = GD.text2, fontSize = 13.sp)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth().height(8.dp).background(Brush.horizontalGradient(colors), CircleShape))
            Slider(
                value, onChange, valueRange = 0f..max,
                colors = SliderDefaults.colors(thumbColor = GD.text, activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent),
                modifier = Modifier.semantics { contentDescription = label },
            )
        }
    }
}

private fun hsv(c: Color): FloatArray = FloatArray(3).also { android.graphics.Color.colorToHSV(c.toArgb(), it) }
