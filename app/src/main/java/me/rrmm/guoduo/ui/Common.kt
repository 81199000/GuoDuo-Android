package me.rrmm.guoduo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import ink.pengfei.lvguo.img.ImageUrls
import ink.pengfei.lvguo.net.RedFruitUserAgent
import me.rrmm.guoduo.data.SeriesRef

/** 封面图：统一成公开 JPEG 版式，按显示宽度要缩略图。 */
@Composable
fun Cover(url: String?, modifier: Modifier = Modifier, requestWidthPx: Int = 360, scale: ContentScale = ContentScale.Crop) {
    val context = LocalContext.current
    val request = remember(url, requestWidthPx) {
        val fixed = ImageUrls.sized(ImageUrls.compatible(url), requestWidthPx)
        ImageRequest.Builder(context)
            .data(fixed?.takeIf { it.isNotEmpty() })
            .addHeader("User-Agent", RedFruitUserAgent.app())
            .crossfade(true)
            .listener(onError = { _, result -> android.util.Log.w("GuoDuo", "封面加载失败 $fixed", result.throwable) })
            .build()
    }
    AsyncImage(model = request, contentDescription = null, contentScale = scale, modifier = modifier.background(GD.surfaceHigh))
}

/** 一张剧集卡片：3:4 封面 + 两行标题，可带左上角名次。 */
@Composable
fun SeriesCard(ref: SeriesRef, width: Dp?, sub: String = "", rank: Int = 0, onClick: () -> Unit) {
    Column(
        (if (width != null) Modifier.width(width) else Modifier.fillMaxWidth()).clickable(onClick = onClick),
    ) {
        Box {
            Cover(ref.cover, Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(GD.radius)))
            if (rank > 0) {
                Text(
                    "$rank",
                    color = GD.onMedia, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .padding(6.dp)
                        .background(if (rank <= 3) GD.accent else GD.scrim, RoundedCornerShape(GD.radiusSmall))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(ref.title, color = GD.text, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (sub.isNotEmpty()) Text(sub, color = GD.text3, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun Loading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = GD.text2, strokeWidth = 2.dp)
    }
}

/** 出错时把原因直接显示出来，带重试。 */
@Composable
fun ErrorBox(message: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    Column(
        modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, color = GD.text2, fontSize = 14.sp, textAlign = TextAlign.Center)
        if (onRetry != null) TextButton(onClick = onRetry) { Text("重试", color = GD.accent) }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, color = GD.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = modifier.padding(horizontal = 16.dp, vertical = 10.dp))
}
