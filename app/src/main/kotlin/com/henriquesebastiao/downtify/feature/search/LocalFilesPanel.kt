package com.henriquesebastiao.downtify.feature.search

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.core.data.ServerResult
import com.henriquesebastiao.downtify.core.data.catalog.CatalogRepository
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import com.henriquesebastiao.downtify.core.model.ResolvedLink
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source

data class AudioSelection(val resolver: ContentResolver, val link: ResolvedLink, val position: Int?, val files: List<Uri>)

data class AudioImportState(
    val url: String = "",
    val busy: Boolean = false,
    val message: String = "",
    val added: Set<Int> = emptySet(),
    val failed: Boolean = false,
)

private class OriginalAudio(val resolver: ContentResolver, val uri: Uri, val size: Long) : RequestBody() {
    override fun contentType() = "application/octet-stream".toMediaType()
    override fun contentLength() = size
    override fun writeTo(sink: BufferedSink) {
        try {
            val input = resolver.openInputStream(uri) ?: throw IOException("File unavailable")
            input.source().use { sink.writeAll(it) }
        } catch (e: SecurityException) {
            throw IOException(e)
        }
    }
}

internal suspend fun importSelection(
    selection: AudioSelection,
    catalog: CatalogRepository,
    state: MutableStateFlow<AudioImportState>,
) {
    val (resolver, link, position, files) = selection
    val added = state.value.takeIf { it.url == link.url }?.added.orEmpty().toMutableSet()
    var completed = 0
    val errors = mutableListOf<String>()
    for ((index, uri) in files.withIndex()) {
        state.value = AudioImportState(link.url, true, "Adding ${index + 1} of ${files.size}…", added.toSet())
        var filename = "Audio"
        val issue = try {
            require(uri.scheme == ContentResolver.SCHEME_CONTENT)
            val size = withContext(Dispatchers.IO) {
                val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
                resolver.query(uri, columns, null, null, null)?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use -1L
                    filename = cursor.getString(0)?.take(255) ?: filename
                    if (cursor.isNull(1)) -1L else cursor.getLong(1)
                } ?: -1L
            }
            if (size > 96L * 1024 * 1024) "File exceeds 96 MB" else {
                when (val result = catalog.importAudio(link, position, filename, OriginalAudio(resolver, uri, size))) {
                    is ServerResult.Ok -> null
                    ServerResult.Unreachable -> "Check your connection and file access"
                    is ServerResult.Failed -> when (result.status) {
                        409 -> "Check the playlist owner and reopen the link"
                        413 -> "File exceeds 96 MB"
                        422 -> "Choose MP3, FLAC, M4A, PCM WAV, Ogg or Opus"
                        507 -> "Not enough server storage"
                        403 -> "This account cannot import audio"
                        else -> "Couldn’t add this file. Try again"
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            "Choose a readable file"
        }
        if (issue == null) {
            completed++
            if (position != null) added.add(position)
        } else errors.add("$filename — $issue")
    }
    val message = if (errors.isEmpty()) {
        if (completed == 1) "Track in your library" else "$completed tracks in your library"
    } else "${completed} of ${files.size} added. ${errors.first()}"
    state.value = AudioImportState(link.url, false, message, added, errors.isNotEmpty())
}

@Composable
internal fun LocalFilesPanel(link: ResolvedLink, state: AudioImportState, onImport: (AudioSelection) -> Unit) {
    val resolver = LocalContext.current.applicationContext.contentResolver
    var position by rememberSaveable(link.url) { mutableIntStateOf(-1) }
    val single = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && position >= 0) onImport(AudioSelection(resolver, link, position, listOf(uri)))
    }
    val many = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { files ->
        if (files.isNotEmpty()) onImport(AudioSelection(resolver, link, null, files))
    }
    val current = state.takeIf { it.url == link.url }
    val mime = arrayOf("audio/*", "application/ogg")
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = 8.dp)) {
        if (link.localFiles.isNotEmpty()) {
            Text("Local files", style = MaterialTheme.typography.titleMedium)
            Text("Spotify only shared the track details. Choose the original audio to add it to this collection.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            link.localFiles.forEach { song ->
                val saved = current?.added?.contains(song.position) == true
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(song.title.ifBlank { "Track ${song.position + 1}" }, style = MaterialTheme.typography.titleSmall)
                        if (song.artist.isNotBlank()) Text(song.artist, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(enabled = !state.busy && !saved, onClick = {
                        position = song.position
                        single.launch(mime)
                    }) { Text(if (saved) "Added" else "Choose file") }
                }
            }
        }
        OutlinedButton(
            enabled = !state.busy, modifier = Modifier.fillMaxWidth(),
            onClick = { many.launch(mime) },
        ) { Text("Add audio from device") }
        if (current?.busy == true) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(
            current?.message?.takeIf { it.isNotBlank() } ?: "For tracks missing from the link. Selected files are saved on the server.",
            style = MaterialTheme.typography.bodySmall,
            color = if (current?.failed == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
