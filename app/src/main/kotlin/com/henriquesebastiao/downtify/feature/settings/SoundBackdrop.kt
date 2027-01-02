package com.henriquesebastiao.downtify.feature.settings

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import java.io.DataInputStream
import android.os.PowerManager
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.henriquesebastiao.downtify.core.data.settings.Backdrop
import com.henriquesebastiao.downtify.core.data.settings.Look
import java.io.File
import java.util.UUID
import kotlin.math.*
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun Context.photoDirectory() = File(noBackupFilesDir, "wallpapers")

internal val Look.animatedImage: Boolean
    get() = backdrop == Backdrop.Photo && (photo?.endsWith(".gif") == true || photo?.endsWith(".webp") == true)

internal fun String.posterName() = substringBeforeLast('.') + ".jpg"

// The picker can supply a generic MIME type. Preserve the original frames only for known formats.
private fun animationFormat(header: ByteArray): String? {
    val tag = header.toString(Charsets.ISO_8859_1)
    return when {
        tag.startsWith("GIF89a") || tag.startsWith("GIF87a") -> "gif"
        tag.startsWith("RIFF") && tag.startsWith("WEBPVP8X", 8) && header[20].toInt() and 2 != 0 -> {
            require(Build.VERSION.SDK_INT >= 28)
            "webp"
        }
        else -> null
    }
}

internal suspend fun saveWallpaper(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    val dir = context.photoDirectory().apply { mkdirs() }
    val id = UUID.randomUUID().toString()
    val poster = File(dir, "$id.jpg")
    var original: File? = null
    try {
        DataInputStream(requireNotNull(context.contentResolver.openInputStream(uri)).buffered()).use { input ->
            val header = ByteArray(21)
            input.readFully(header)
            val format = animationFormat(header) ?: return@use
            val file = File(dir, "$id.$format")
            original = file
            file.outputStream().use { output ->
                output.write(header)
                var bytes = header.size
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    bytes += count
                    require(bytes <= 16 * 1024 * 1024)
                    output.write(buffer, 0, count)
                }
            }
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, options)
            require(options.outWidth > 0 && options.outHeight > 0 && options.outWidth.toLong() * options.outHeight <= 6_000_000)
            options.inJustDecodeBounds = false
            while (max(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > 1600) {
                options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
            }
            val bitmap = requireNotNull(BitmapFactory.decodeFile(file.path, options))
            try {
                poster.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            } finally {
                bitmap.recycle()
            }
            return@withContext file.name
        }
        val request = ImageRequest.Builder(context).data(uri).size(1600).allowHardware(false).build()
        val image = (SingletonImageLoader.get(context).execute(request) as SuccessResult).image
        poster.outputStream().use { check(image.toBitmap().compress(Bitmap.CompressFormat.JPEG, 90, it)) }
        poster.name
    } catch (error: Throwable) {
        original?.delete()
        poster.delete()
        throw error
    }
}

// Clean up abandoned drafts on a later visit, after the previous DataStore write has completed.
internal suspend fun cleanWallpapers(context: Context, keep: Set<String>) = withContext(Dispatchers.IO) {
    val cutoff = System.currentTimeMillis() - 86_400_000L
    val chats = context.getSharedPreferences("chat-wallpapers", Context.MODE_PRIVATE)
        .all.values.filterIsInstance<String>().map { it.substringAfter('|') }
    val protected = keep + chats + (keep + chats).map { it.posterName() }
    context.photoDirectory().listFiles()?.filter { it.name !in protected && it.lastModified() < cutoff }?.forEach { it.delete() }
}

@Composable
internal fun SoundScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    contentWindowInsets: WindowInsets = ScaffoldDefaults.contentWindowInsets,
    content: @Composable (PaddingValues) -> Unit,
) {
    Box(modifier.fillMaxSize()) {
        SoundBackdrop(LocalLook.current, Modifier.matchParentSize())
        Scaffold(
            topBar = topBar, snackbarHost = snackbarHost,
            containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground,
            contentWindowInsets = contentWindowInsets, content = content,
        )
    }
}

private val stars = Random(826).run { List(100) { Offset(nextFloat(), nextFloat()) } }

@Composable
internal fun SoundBackdrop(look: Look, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val background = colors.background
    val primary = look.accent?.opaque() ?: colors.primary
    val secondary = look.secondary?.opaque() ?: colors.secondary
    val visible = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value == Lifecycle.State.RESUMED
    val active = visible && look.speed > 0 && look.strength > 0 && ValueAnimator.areAnimatorsEnabled() &&
        !context.getSystemService(PowerManager::class.java).isPowerSaveMode
    val moving = active && !look.animatedImage && look.backdrop in listOf(Backdrop.Aurora, Backdrop.Waves, Backdrop.Stars, Backdrop.Photo)
    val phase = if (moving) rememberInfiniteTransition(label = "Wallpaper").animateFloat(
        initialValue = 0f, targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(64000 - 520 * look.speed, easing = LinearEasing)),
        label = "Drift",
    ) else null
    // Composite the whole effect once, so even overlapping bright colours cannot wash out text.
    val strength = look.strength / 100f * if (background.ink() == Color.White) 0.32f else 0.23f
    Box(modifier.background(background)) {
        if (look.backdrop == Backdrop.Solid || strength == 0f) return@Box
        val layer = Modifier.matchParentSize().graphicsLayer { alpha = strength }
        if (look.backdrop == Backdrop.Photo) {
            look.photo?.let { name ->
                val images = LocalThemeImages.current
                val synced = name in LocalSyncedPhotos.current
                var ready by remember(name, synced) { mutableStateOf(!synced) }
                LaunchedEffect(name, synced, visible) {
                    if (synced && visible && !ready && images != null) {
                        try {
                            images.restore(name)
                            ready = true
                        } catch (cancel: kotlinx.coroutines.CancellationException) {
                            throw cancel
                        } catch (_: Exception) {
                            // Keep theme colours offline. Retry when the app is visible again.
                        }
                    }
                }
                if (ready) AsyncImage(
                    model = File(context.photoDirectory(), if (active) name else name.posterName()), contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = if (look.animatedImage) layer else layer.graphicsLayer {
                        val t = phase?.value ?: 0f
                        scaleX = 1.08f
                        scaleY = 1.08f
                        translationX = size.width * 0.035f * sin(t)
                        translationY = size.height * 0.035f * cos(t)
                    },
                )
            }
            return@Box
        }
        Canvas(layer) {
            val t = phase?.value ?: 0f
            val w = size.width
            val h = size.height
            fun glow(x: Float, y: Float, color: Color, radius: Float) {
                drawRect(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), Offset(w*x, h*y), size.maxDimension * radius))
            }
            when (look.backdrop) {
                Backdrop.Gradient -> drawRect(Brush.linearGradient(listOf(primary, background, secondary)))
                Backdrop.Aurora -> {
                    glow(.2f + .34f * sin(t), .18f + .16f * cos(t), primary, .66f)
                    glow(.85f + .24f * cos(t), .57f + .3f * sin(t), secondary, .57f)
                    glow(.3f - .23f * cos(t), .98f + .1f * sin(t), primary, .43f)
                }
                Backdrop.Waves -> {
                    repeat(6) { i ->
                        val y = h * (.10f + i * .14f)
                        val bend = sin(t + i * .8f) * h * .35f
                        val path = Path().apply {
                            moveTo(0f, y)
                            cubicTo(w * .32f, y + bend, w * .72f, y - bend, w, y - .08f * h)
                            lineTo(w, h)
                            lineTo(0f, h)
                            close()
                        }
                        drawPath(path, Brush.verticalGradient(listOf(lerp(primary, secondary, i / 5f), Color.Transparent), y - h * .12f, y + h * .26f))
                    }
                }
                Backdrop.Stars -> {
                    glow(.8f, .3f, secondary, .56f)
                    glow(.1f, .95f, primary, .44f)
                    stars.forEachIndexed { i, point ->
                        val y = (point.y - (1 + i % 2) * t / (2f * PI.toFloat()) + 2f) % 1f
                        drawCircle(colors.onSurface, (.6f + (i % 4) * .32f) * density, Offset(point.x * w, y * h))
                    }
                }
                else -> Unit
            }
        }
    }
}
