package com.henriquesebastiao.downtify.feature.library

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.ui.common.CoverItem
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import com.henriquesebastiao.downtify.ui.common.PuffSheet
import com.henriquesebastiao.downtify.ui.common.songsCount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import retrofit2.HttpException

internal sealed interface PlaylistStep {
    data class Name(val seed: Track?) : PlaylistStep
    data class Choose(val song: Track, val lists: List<Playlist>? = null) : PlaylistStep
    data class AddSongs(val name: String) : PlaylistStep
}

/** The sheet survives rotation. After creation a retry edits the same list. */
internal class PlaylistEditor(
    private val library: LibraryRepository,
    private val scope: CoroutineScope,
    private val changed: (created: Boolean) -> Unit,
) {
    var step by mutableStateOf<PlaylistStep?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf<String?>(null)
    val selectedIds = mutableStateListOf<String>()

    fun close() {
        if (busy) return
        step = null
        error = null
        selectedIds.clear()
    }

    fun start() {
        if (busy) return
        val seed = (step as? PlaylistStep.Choose)?.song
        close()
        step = PlaylistStep.Name(seed)
    }

    fun pick(song: Track) {
        if (busy) return
        step = PlaylistStep.Choose(song)
        submit {
            // Device-only membership never writes to the remote playlist and works offline.
            val lists = if (song.id.startsWith("device-")) library.playlists.value.filterNot { it.liked }
                else library.editablePlaylists()
            step = PlaylistStep.Choose(song, lists)
        }
    }

    fun create(title: String) {
        val page = step as? PlaylistStep.Name ?: return
        if (title.trim().length !in 1..120) return
        submit {
            val name = library.createPlaylist(title)
            step = PlaylistStep.AddSongs(name)
            changed(true)
            if (page.seed != null) {
                selectedIds.add(page.seed.id)
                add(name, selectedIds.toList())
            }
        }
    }

    fun save() {
        val page = step as? PlaylistStep.AddSongs ?: return
        if (selectedIds.isEmpty()) close() else submit { add(page.name, selectedIds.toList()) }
    }

    fun choose(playlist: Playlist) {
        val page = step as? PlaylistStep.Choose ?: return
        if (page.song.id !in playlist.trackIds) submit { add(playlist.name, listOf(page.song.id)) }
    }

    private suspend fun add(name: String, ids: List<String>) {
        library.addPlaylistTracks(name, ids)
        changed(false)
        notice = "Added to $name"
        step = null
        selectedIds.clear()
    }

    private fun submit(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = when ((failure as? HttpException)?.code()) {
                    401 -> "Sign in again to edit playlists."
                    403 -> "You no longer have permission to edit this playlist."
                    409 -> "That name is taken or reserved. Try another name."
                    400, 422 -> if (step is PlaylistStep.Name) "Choose a different playlist name."
                        else "Check your song selection and try again."
                    else -> when (step) {
                        is PlaylistStep.AddSongs -> "Playlist saved. Could not add songs. Try again."
                        is PlaylistStep.Choose -> "Could not update playlists. Check your connection."
                        else -> "Could not confirm creation. Check your playlists before retrying."
                    }
                }
            } finally {
                busy = false
            }
        }
    }
}

@Composable
internal fun PlaylistSheet(editor: PlaylistEditor, songs: List<Track>) {
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(editor.notice) {
        editor.notice?.let {
            android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show()
            editor.notice = null
        }
    }
    val page = editor.step ?: return
    val colors = MaterialTheme.colorScheme
    val covers = LocalCoverUrls.current
    val keyboard = LocalSoftwareKeyboardController.current
    PuffSheet(editor::close) {
        Column(
            Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = RoundedCornerShape(14.dp), color = colors.primaryContainer) {
                    Icon(painterResource(DowntifyIcons.Playlist), null, Modifier.size(44.dp).padding(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(when (page) {
                        is PlaylistStep.Name -> "New playlist"
                        is PlaylistStep.Choose -> stringResource(R.string.track_add_to_playlist)
                        is PlaylistStep.AddSongs -> "Add songs"
                    }, style = MaterialTheme.typography.titleLarge)
                    val subtitle = when (page) {
                        is PlaylistStep.Name -> page.seed?.displayTitle
                        is PlaylistStep.Choose -> page.song.displayTitle
                        is PlaylistStep.AddSongs -> page.name
                    }
                    if (subtitle != null) Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
                if (editor.busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
            editor.error?.let { Text(it, color = colors.error, style = MaterialTheme.typography.bodyMedium) }
            when (page) {
                is PlaylistStep.Name -> {
                    var name by rememberSaveable { mutableStateOf("") }
                    val valid = name.trim().length in 1..120
                    val submit = { keyboard?.hide(); editor.create(name.trim()) }
                    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Playlist name") }, enabled = !editor.busy, isError = name.trim().length > 120,
                        shape = RoundedCornerShape(20.dp), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { if (valid) submit() }))
                    if (name.trim().length > 120) Text("Use up to 120 characters.", color = colors.error)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FilledTonalButton(editor::close, Modifier.weight(1f), enabled = !editor.busy) { Text("Cancel") }
                        Button(submit, Modifier.weight(1f), enabled = valid && !editor.busy) { Text("Create") }
                    }
                }
                is PlaylistStep.Choose -> {
                    FilledTonalButton(editor::start, Modifier.fillMaxWidth(), enabled = !editor.busy) {
                        Icon(painterResource(DowntifyIcons.Add), null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("New playlist")
                    }
                    if (page.lists == null && !editor.busy) {
                        TextButton({ editor.pick(page.song) }) { Text("Retry") }
                    }
                    LazyColumn(Modifier.heightIn(max = 360.dp).weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(page.lists.orEmpty(), key = { it.name }) { list ->
                            val included = page.song.id in list.trackIds
                            CoverItem(list.title, if (included) "Already added" else songsCount(list.trackIds.size),
                                covers.playlist(list, list.trackIds.firstOrNull(), 150),
                                { editor.choose(list) }, compact = true, placeholderIcon = DowntifyIcons.Playlist,
                                trailing = { Mark(included) })
                        }
                    }
                }
                is PlaylistStep.AddSongs -> {
                    var query by rememberSaveable { mutableStateOf("") }
                    val results = remember(songs, query) {
                        val text = query.trim()
                        if (text.isEmpty()) songs else songs.filter {
                            it.displayTitle.contains(text, true) || it.displayArtist.contains(text, true)
                        }
                    }
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                        shape = RoundedCornerShape(20.dp), label = { Text("Search songs or artists") },
                        leadingIcon = { Icon(painterResource(DowntifyIcons.Search), null) })
                    LazyColumn(Modifier.heightIn(max = 396.dp).weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (results.isEmpty()) item {
                            Text(if (songs.isEmpty()) "No songs in your library yet." else "No matching songs.")
                        }
                        items(results, key = { it.id }) { song ->
                            val included = song.id in editor.selectedIds
                            CoverItem(song.displayTitle, song.displayArtist, covers.track(song.id, 150), {
                                if (!editor.busy) {
                                    if (included) editor.selectedIds.remove(song.id) else editor.selectedIds.add(song.id)
                                }
                            }, modifier = Modifier.semantics { selected = included }, compact = true,
                                placeholderIcon = DowntifyIcons.Song, trailing = { Mark(included) })
                        }
                    }
                    val count = editor.selectedIds.size
                    Button(editor::save, Modifier.fillMaxWidth(), enabled = !editor.busy) {
                        Text(when (count) { 0 -> "Done"; 1 -> "Add 1 song"; else -> "Add $count songs" })
                    }
                }
            }
        }
    }
}

@Composable
private fun Mark(included: Boolean) {
    Icon(painterResource(if (included) DowntifyIcons.CheckCircle else DowntifyIcons.Add),
        if (included) "Added" else "Add", Modifier.padding(end = 12.dp),
        tint = if (included) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
}
