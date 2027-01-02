package com.henriquesebastiao.downtify.feature.social

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.network.ChatMessage
import com.henriquesebastiao.downtify.core.network.PuffdeckApi
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody

internal class OversizedMedia : Exception()

internal fun InputStream.copyMedia(file: File) {
    file.outputStream().use { out ->
        val buffer = ByteArray(16384)
        var count = 0
        while (true) {
            val len = read(buffer)
            if (len < 0) break
            count += len
            if (count > 20 * 1024 * 1024) throw OversizedMedia()
            out.write(buffer, 0, len)
        }
    }
}

internal suspend fun sendFile(context: Context, api: PuffdeckApi, peer: Int, uri: Uri) = withContext(Dispatchers.IO) {
    val file = File.createTempFile("outgoing", ".tmp", context.cacheDir)
    try {
        checkNotNull(context.contentResolver.openInputStream(uri)).use { it.copyMedia(file) }
        api.upload(peer, file.asRequestBody("application/octet-stream".toMediaType()))
    } finally {
        file.delete()
    }
}

@Composable
private fun RetryMedia(retry: () -> Unit) {
    TextButton(onClick = retry) { Text("Retry attachment") }
}

@Composable
private fun MediaFile(entry: ChatMessage, api: PuffdeckApi, content: @Composable (File, () -> Unit) -> Unit) {
    val context = LocalContext.current
    var attempt by remember(entry.id, api) { mutableIntStateOf(0) }
    key(entry.id, api, attempt) {
        var local by remember { mutableStateOf<File?>(null) }
        var failed by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            var temp: File? = null
            try {
                val suffix = when (entry.kind) {
                    "video" -> ".mp4"
                    "gif" -> ".gif"
                    else -> ".img"
                }
                local = withContext(Dispatchers.IO) {
                    val file = File.createTempFile("message", suffix, context.cacheDir)
                    temp = file
                    api.media(entry.id).use { it.byteStream().copyMedia(file) }
                    file
                }
                awaitCancellation()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                temp?.delete()
            }
        }
        val file = local
        when {
            failed -> RetryMedia { attempt++ }
            file == null -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            else -> content(file) { attempt++ }
        }
    }
}

@Composable
internal fun ChatImage(entry: ChatMessage, api: PuffdeckApi, modifier: Modifier, preview: Boolean = false) {
    val resolver = LocalContext.current.contentResolver
    var ratio by remember(entry.id, api) { mutableFloatStateOf(1.65f) }
    val scale = if (preview) ContentScale.Crop else ContentScale.Fit
    val frame = if (preview) modifier.aspectRatio(ratio.coerceIn(.85f, 2.55f)) else modifier
    Box(frame.clip(RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
        MediaFile(entry, api) { file, retry ->
            var failed by remember { mutableStateOf(false) }
            if (failed) RetryMedia(retry)
            else if (entry.kind == "gif") {
                AsyncImage(file, "GIF", Modifier.fillMaxSize(), contentScale = scale,
                    onSuccess = {
                        val image = it.result.image
                        if (image.width > 0 && image.height > 0) ratio = image.width.toFloat() / image.height
                    }, onError = { failed = true })
            } else {
                // Decode private photos just like profile imports, without cropping or caching the original.
                var photo by remember { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(file, preview) {
                    try {
                        val decoded = withContext(Dispatchers.IO) {
                            readPhoto(resolver, Uri.fromFile(file), banner = false, squareSize = if (preview) 512 else 1024).bitmap
                        }
                        ratio = decoded.width.toFloat() / decoded.height
                        photo = decoded
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        failed = true
                    }
                }
                photo?.let { Image(it.asImageBitmap(), "Photo", Modifier.fillMaxSize(), contentScale = scale) }
            }
        }
    }
}

@Composable
internal fun MediaViewer(entry: ChatMessage, api: PuffdeckApi, dismiss: () -> Unit) {
    Dialog(onDismissRequest = dismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge) {
            Column(horizontalAlignment = Alignment.End) {
                IconButton(onClick = dismiss) { Icon(painterResource(DowntifyIcons.Close), "Close") }
                val bounds = Modifier.fillMaxWidth().fillMaxHeight(.65f)
                if (entry.kind == "video") Box(bounds, contentAlignment = Alignment.Center) {
                    MediaFile(entry, api) { file, _ ->
                        var error by remember { mutableStateOf(false) }
                        if (error) Text("This phone couldn’t play this video.")
                        else AndroidView(factory = { context ->
                            VideoView(context).apply {
                                setMediaController(MediaController(context))
                                setOnErrorListener { _, _, _ -> error = true; true }
                                setVideoPath(file.absolutePath)
                                setOnPreparedListener { start() }
                            }
                        }, onRelease = { it.stopPlayback() })
                    }
                } else ChatImage(entry, api, bounds)
            }
        }
    }
}
