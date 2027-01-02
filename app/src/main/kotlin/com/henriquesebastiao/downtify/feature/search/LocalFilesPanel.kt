package com.henriquesebastiao.downtify.feature.search

import android.Manifest
import android.content.ContentResolver
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.launch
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

data class AudioPick(val uri: Uri, val position: Int? = null)
data class AudioSelection(val resolver: ContentResolver, val link: ResolvedLink, val files: List<AudioPick>)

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
    val (resolver, link, files) = selection
    val batch = java.util.UUID.randomUUID().toString()
    val session = catalog.importSession ?: run {
        state.value = AudioImportState(link.url, message = "Sign in to import audio", failed = true)
        return
    }
    val added = state.value.takeIf { it.url == link.url }?.added.orEmpty().toMutableSet()
    var completed = 0
    val errors = mutableListOf<String>()
    for ((index, pick) in files.withIndex()) {
        val (uri, position) = pick
        if (catalog.importSession != session) {
            state.value = AudioImportState()
            return
        }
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
                when (val result = catalog.importAudio(session, batch, link, position, filename, OriginalAudio(resolver, uri, size))) {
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
    val context = LocalContext.current.applicationContext
    val resolver = context.contentResolver
    val current = state.takeIf { it.url == link.url }
    val added = current?.added.orEmpty()
    val pending = remember(link, added) { link.localFiles.filterNot { it.position in added } }
    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE
    var position by rememberSaveable(link.url) { mutableIntStateOf(-1) }
    var expanded by rememberSaveable(link.url) { mutableStateOf(false) }
    var matches by remember(link) { mutableStateOf<List<AudioMatch>>(emptyList()) }
    var scanning by remember(link) { mutableStateOf(false) }
    var note by remember(link) { mutableStateOf("") }
    var review by remember(link) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val enabled = !scanning && !state.busy
    val mime = arrayOf("audio/*", "application/ogg")
    val found = matches.filterNot { it.track.position in added }
    val single = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && position >= 0) onImport(AudioSelection(resolver, link, listOf(AudioPick(uri, position))))
    }
    fun scan(picked: List<Uri>? = null) {
        if (scanning || state.busy || pending.isEmpty()) return
        scanning = true
        note = ""
        scope.launch {
            try {
                val results = if (picked == null) findPhoneSongs(resolver, pending)
                    else matchPickedSongs(resolver, pending, picked)
                // Allow a second selection from another folder without losing the first.
                val replacements = results.mapTo(mutableSetOf()) { it.track.position }
                val used = results.mapTo(mutableSetOf()) { it.song.uri }
                matches = (results + found.filterNot { it.track.position in replacements || it.song.uri in used })
                    .sortedBy { it.track.position }
                if (results.isEmpty()) {
                    note = "No clear matches. Choose the original files or try the device that has them."
                } else if (picked != null) {
                    review = true
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                note = "Couldn’t check your music. You can select several files instead."
            } finally {
                scanning = false
            }
        }
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) scan() else note = "Music access is off. You can still select several files at once."
    }
    val many = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { files ->
        if (files.isNotEmpty()) {
            if (pending.isEmpty()) onImport(AudioSelection(resolver, link, files.distinct().map { AudioPick(it) }))
            else scan(files)
        }
    }
    LaunchedEffect(link.url) {
        if (context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) scan()
    }
    if (review && found.isNotEmpty()) {
        MatchDialog(found, pending.size, dismiss = { review = false }) { chosen ->
            review = false
            onImport(AudioSelection(resolver, link, chosen.map { AudioPick(it.song.uri, it.track.position) }))
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (link.localFiles.isNotEmpty()) {
            Text("Local files", style = MaterialTheme.typography.titleMedium)
            if (pending.isEmpty()) {
                Text("All local tracks added")
            } else {
                Text(when {
                    scanning -> "Checking music on this phone…"
                    found.isNotEmpty() -> "${found.size} of ${pending.size} matched. Review before uploading to your server."
                    else -> "Find ${pending.size} local tracks on this phone. Only the files you confirm will be uploaded."
                }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
                else Button(enabled = enabled, modifier = Modifier.fillMaxWidth(), onClick = {
                    if (found.isNotEmpty()) review = true
                    else if (context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) scan()
                    else request.launch(permission)
                }) { Text(if (found.isNotEmpty()) "Review matches" else "Find on this phone") }
                if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall)
                val positions = found.map { it.track.position }.toSet()
                val unresolved = pending.filterNot { it.position in positions }
                if (unresolved.size > 3) {
                    TextButton(onClick = { expanded = !expanded }) {
                        Text(if (expanded) "Hide tracks" else "Show ${unresolved.size} unmatched tracks")
                    }
                }
                if (expanded || unresolved.size <= 3) LazyColumn(Modifier.heightIn(max = 260.dp)) {
                    items(unresolved, key = { it.position }) { song ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(song.title.ifBlank { "Track ${song.position + 1}" }, style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (song.artist.isNotBlank()) Text(song.artist, style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            TextButton(enabled = enabled, onClick = {
                                position = song.position
                                single.launch(mime)
                            }) { Text("Choose file") }
                        }
                    }
                }
            }
        }
        OutlinedButton(enabled = enabled, modifier = Modifier.fillMaxWidth(),
            onClick = { many.launch(mime) }) { Text("Add audio from device") }
        if (current?.busy == true) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(current?.message?.takeIf { it.isNotBlank() } ?: if (pending.isEmpty())
            "Select multiple originals to add them directly to this collection on your server."
            else "Select multiple files to match them in playlist order.",
            style = MaterialTheme.typography.bodySmall,
            color = if (current?.failed == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun MatchDialog(matches: List<AudioMatch>, total: Int, dismiss: () -> Unit, confirm: (List<AudioMatch>) -> Unit) {
    var skipped by remember(matches) { mutableStateOf(emptySet<Int>()) }
    val count = matches.size - skipped.size
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Review matches") },
        text = {
            Column {
                Text("Upload $count of $total local tracks to your server in playlist order.")
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(matches, key = { it.track.position }) { (row, song) ->
                        val checked = row.position !in skipped
                        Row(Modifier.fillMaxWidth().toggleable(checked) {
                            skipped = if (it) skipped - row.position else skipped + row.position
                        }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked, onCheckedChange = null)
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(row.title, style = MaterialTheme.typography.titleSmall)
                                Text(song.filename, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(enabled = count > 0, onClick = { confirm(matches.filterNot { it.track.position in skipped }) }) {
                Text("Import $count")
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
    )
}
