package com.henriquesebastiao.downtify.feature.social

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import com.henriquesebastiao.downtify.core.network.BannerCrop
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.core.designsystem.component.PageHeader
import com.henriquesebastiao.downtify.feature.settings.SoundScaffold
import com.henriquesebastiao.downtify.ui.common.plusBottomBars

/** Draw the same source rectangle the server applies to each composited frame. */
@Composable
internal fun AnimatedBanner(bytes: ByteArray, crop: BannerCrop, label: String?) {
    val context = LocalContext.current
    val model = remember(bytes, context) {
        ImageRequest.Builder(context).data(bytes).size(Size.ORIGINAL).build()
    }
    AsyncImage(
        model = model, contentDescription = label, contentScale = ContentScale.FillBounds,
        modifier = Modifier.fillMaxSize().drawWithContent {
            withTransform({
                translate(-size.width * crop.left / crop.width, -size.height * crop.top / crop.height)
                scale(crop.fullWidth.toFloat() / crop.width, crop.fullHeight.toFloat() / crop.height, Offset.Zero)
            }) { this@drawWithContent.drawContent() }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfileCrop(source: PhotoSource, busy: Boolean, cancel: () -> Unit, title: String? = null, apply: (Crop) -> Unit) {
    val banner = source.width != source.height
    val paint = remember { android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG) }
    var crop by remember(source) { mutableStateOf(Crop()) }
    BackHandler { if (!busy) cancel() }
    SoundScaffold(contentWindowInsets = WindowInsets(0), topBar = {
        PageHeader(title ?: if (banner) "Edit banner" else "Profile picture",
            onBack = { if (!busy) cancel() }, backLabel = "Cancel")
    }) { insets ->
        Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(PaddingValues(20.dp).plusBottomBars()),
                verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().aspectRatio(source.width.toFloat() / source.height)
                    .clip(if (banner) RoundedCornerShape(24.dp) else CircleShape)
                    .semantics { contentDescription = "Photo preview" }
                    .pointerInput(source) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val next = crop.copy(zoom = (crop.zoom * zoom).coerceIn(1f, 4f))
                            val region = source.region(next)
                            fun shift(offset: Float, drag: Float, frame: Int, shown: Int, full: Int) =
                                if (full == shown) .5f else (offset - drag * shown / frame / (full - shown)).coerceIn(0f, 1f)
                            crop = next.copy(
                                x = shift(next.x, pan.x, size.width, region.width(), source.bitmap.width),
                                y = shift(next.y, pan.y, size.height, region.height(), source.bitmap.height),
                            )
                        }
                    }) {
                    if (source.gif != null) {
                        AnimatedBanner(source.gif, checkNotNull(source.gifCrop(crop)), null)
                    } else Canvas(Modifier.fillMaxSize()) {
                        drawIntoCanvas {
                            it.nativeCanvas.drawBitmap(source.bitmap, source.region(crop),
                                android.graphics.RectF(0f, 0f, size.width, size.height), paint)
                        }
                    }
                }
                Text("Drag to position and pinch to zoom.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(crop.zoom, { crop = crop.copy(zoom = it) }, valueRange = 1f..4f,
                    modifier = Modifier.semantics { contentDescription = "Photo zoom" })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { crop = Crop() }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Reset") }
                    Button(onClick = { apply(crop) }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(if (source.gif == null) "Use photo" else "Use GIF") }
                }
            }
        }
    }
}
