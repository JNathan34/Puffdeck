package com.henriquesebastiao.downtify.feature.social

import android.content.Context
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
private fun MediaFile(entry: ChatMessage, api: PuffdeckApi, content: @Composable (File) -> Unit) {
    val context = LocalContext.current
    var local by remember(entry.id) { mutableStateOf<File?>(null) }
    var failed by remember(entry.id) { mutableStateOf(false) }
    LaunchedEffect(entry.id, api) {
        val file = File.createTempFile("message", if (entry.kind == "video") ".mp4" else ".tmp", context.cacheDir)
        try {
            withContext(Dispatchers.IO) {
                api.media(entry.id).use { it.byteStream().copyMedia(file) }
            }
            local = file
            awaitCancellation()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        } finally {
            file.delete()
        }
    }
    val file = local
    when {
        failed -> Text("Media unavailable")
        file == null -> CircularProgressIndicator(Modifier.size(24.dp))
        else -> content(file)
    }
}

@Composable
internal fun ChatImage(entry: ChatMessage, api: PuffdeckApi, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        MediaFile(entry, api) { file ->
            var failed by remember { mutableStateOf(false) }
            if (failed) Text("Can’t open image")
            else AsyncImage(file, if (entry.kind == "gif") "GIF" else "Photo", Modifier.fillMaxSize(), onError = { failed = true })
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
                    MediaFile(entry, api) { file ->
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
