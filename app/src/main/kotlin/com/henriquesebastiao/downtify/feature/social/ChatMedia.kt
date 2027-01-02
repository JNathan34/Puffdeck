package com.henriquesebastiao.downtify.feature.social

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

// Private to this open conversation. A viewer and its bubble share one download.
internal class ChatFiles(private val directory: File, private val api: PuffdeckApi) {
    private class Slot {
        val lock = Mutex()
        var file: File? = null
        var readers = 0
    }
    private val entries = LinkedHashMap<Long, Slot>(16, .75f, true)
    private var closed = false

    suspend fun useFile(entry: ChatMessage, display: suspend (File) -> Unit) {
        val slot = synchronized(this) {
            check(!closed)
            entries.getOrPut(entry.id) { Slot() }.also { it.readers++ }
        }
        try {
            val file = withContext(Dispatchers.IO) {
                slot.lock.withLock {
                    slot.file?.takeIf { it.exists() } ?: download(entry).also {
                        synchronized(this@ChatFiles) { slot.file = it }
                    }
                }
            }
            display(file)
        } finally {
            synchronized(this) {
                slot.readers--
                trim()
            }
        }
    }

    private suspend fun download(entry: ChatMessage): File {
        val file = File.createTempFile("message", if (entry.kind == "video") ".mp4" else ".img", directory)
        try {
            api.media(entry.id).use { it.byteStream().copyMedia(file) }
            check(file.length() > 0)
            return file
        } catch (e: Throwable) {
            file.delete()
            throw e
        }
    }

    @Synchronized fun invalidate(id: Long) {
        entries[id]?.let { slot ->
            slot.file?.delete()
            slot.file = null
        }
    }

    @Synchronized fun close() {
        closed = true
        trim()
    }

    private fun trim() {
        var bytes = entries.values.sumOf { it.file?.length() ?: 0L }
        val iterator = entries.values.iterator()
        while (iterator.hasNext()) {
            val slot = iterator.next()
            if (slot.readers > 0) continue
            if (closed || slot.file == null || bytes > 48L * 1024 * 1024 || entries.size > 24) {
                slot.file?.let { bytes -= it.length(); it.delete() }
                iterator.remove()
            }
        }
    }
}

@Composable
internal fun rememberChatFiles(api: PuffdeckApi, peer: Int): ChatFiles {
    val directory = LocalContext.current.cacheDir
    val files = remember(api, peer) { ChatFiles(directory, api) }
    DisposableEffect(files) { onDispose { files.close() } }
    return files
}

@Composable
private fun MediaFile(entry: ChatMessage, files: ChatFiles, content: @Composable (File, () -> Unit) -> Unit) {
    var attempt by remember(entry.id, files) { mutableIntStateOf(0) }
    key(entry.id, files, attempt) {
        var local by remember { mutableStateOf<File?>(null) }
        var failed by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            try {
                files.useFile(entry) {
                    local = it
                    awaitCancellation()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            }
        }
        val file = local
        when {
            failed -> RetryMedia { attempt++ }
            file == null -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            else -> content(file) { files.invalidate(entry.id); attempt++ }
        }
    }
}

@Composable
internal fun ChatImage(entry: ChatMessage, api: PuffdeckApi, modifier: Modifier, preview: Boolean = false, media: ChatFiles? = null) {
    val resolver = LocalContext.current.contentResolver
    var ratio by remember(entry.id, api) { mutableFloatStateOf(1.65f) }
    val scale = if (preview) ContentScale.Crop else ContentScale.Fit
    val frame = if (preview) modifier.aspectRatio(ratio.coerceIn(.85f, 2.55f)) else modifier
    Box(frame.clip(RoundedCornerShape(11.dp)).background(Color.Black.copy(alpha = .16f)), contentAlignment = Alignment.Center) {
        MediaFile(entry, media ?: rememberChatFiles(api, 0)) { file, retry ->
            var failed by remember { mutableStateOf(false) }
            if (failed) RetryMedia(retry)
            else if (entry.kind == "video") {
                var poster by remember(file) { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(file) {
                    poster = withContext(Dispatchers.IO) {
                        val reader = MediaMetadataRetriever()
                        try {
                            reader.setDataSource(file.absolutePath)
                            if (android.os.Build.VERSION.SDK_INT >= 27) {
                                val w = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 640
                                val h = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 360
                                val scale = 640f / maxOf(w, h, 640)
                                reader.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                    (w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                            } else reader.frameAtTime
                        } catch (_: Exception) {
                            null // A missing keyframe must not block playback.
                        } finally { runCatching { reader.release() } }
                    }
                    poster?.let { ratio = it.width.toFloat() / it.height }
                }
                poster?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = scale) }
                Icon(painterResource(DowntifyIcons.Play), "Play video",
                    Modifier.size(48.dp).background(Color.Black.copy(alpha = .6f), RoundedCornerShape(50)).padding(10.dp),
                    tint = Color.White)
            } else if (entry.kind == "gif") {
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
internal fun MediaViewer(entry: ChatMessage, api: PuffdeckApi, media: ChatFiles, dismiss: () -> Unit) {
    Dialog(onDismissRequest = dismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge) {
            Column(horizontalAlignment = Alignment.End) {
                IconButton(onClick = dismiss) { Icon(painterResource(DowntifyIcons.Close), "Close") }
                val bounds = Modifier.fillMaxWidth().fillMaxHeight(.65f)
                if (entry.kind == "video") Box(bounds, contentAlignment = Alignment.Center) {
                    MediaFile(entry, media) { file, retry ->
                        var error by remember { mutableStateOf(false) }
                        if (error) RetryMedia(retry)
                        else AndroidView(factory = { context ->
                            VideoView(context).apply {
                                setMediaController(MediaController(context))
                                setOnErrorListener { _, _, _ -> error = true; true }
                                setVideoPath(file.absolutePath)
                                setOnPreparedListener { start() }
                            }
                        }, onRelease = { it.stopPlayback() })
                    }
                } else ChatImage(entry, api, bounds, media = media)
            }
        }
    }
}
