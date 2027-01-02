package com.henriquesebastiao.downtify.feature.dj

import androidx.compose.foundation.clickable
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls

@Composable
internal fun Message(line: Line, play: (Pick) -> Unit, open: (String) -> Unit, review: (() -> Unit)?, name: String,
    modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val mine = line.mine
    Column(modifier.fillMaxWidth().animateContentSize(), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
        if (!mine) Row(Modifier.padding(6.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_dj), null, Modifier.size(17.dp), tint = c.primary)
            Text(name, Modifier.padding(start = 6.dp), style = type.labelLarge, color = c.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Surface(
            shape = RoundedCornerShape(22.dp, 22.dp, if (mine) 5.dp else 22.dp, if (mine) 22.dp else 5.dp),
            color = if (mine) c.primaryContainer else c.surfaceContainerHigh,
            modifier = Modifier.padding(start = if (mine) 32.dp else 0.dp, end = if (mine) 0.dp else 18.dp),
        ) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (line.text.isNotBlank()) Text(line.text, Modifier.padding(5.dp, 2.dp), style = type.bodyLarge)
                if (line.mix.isNotBlank()) {
                    Text(line.mix, Modifier.padding(horizontal = 5.dp), style = type.titleLarge)
                    Text(line.cards.size.toString() + " songs", Modifier.padding(horizontal = 5.dp), style = type.labelMedium)
                }
                val cards = if (line.mix.isNotBlank()) line.cards.take(3) else line.cards
                cards.forEach { song ->
                    Surface(shape = RoundedCornerShape(14.dp), color = c.surface) {
                        SongRow(song, play)
                    }
                }
                if (review != null) Button(review, Modifier.fillMaxWidth()) { Text("Review playlist") }
                if (line.playlist.isNotBlank()) FilledTonalButton({ open(line.playlist) }, Modifier.fillMaxWidth()) {
                    Text("Open playlist")
                }
            }
        }
    }
}

@Composable
private fun SongRow(song: Pick, play: ((Pick) -> Unit)?, trailing: (@Composable () -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val playable = play != null && song.id != null
        Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
            .then(if (playable) Modifier.clickable(onClickLabel = "Play " + song.title) { play?.invoke(song) } else Modifier)
            .padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(LocalCoverUrls.current.track(song.id), null, Modifier.size(42.dp), RoundedCornerShape(9.dp))
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(song.title, style = type.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(song.artist, style = type.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (playable) Icon(painterResource(DowntifyIcons.Play), "Play " + song.title, Modifier.size(23.dp), tint = c.primary)
            if (song.id == null) Icon(painterResource(DowntifyIcons.Downloads), "Requires download", Modifier.size(18.dp))
        }
        trailing?.invoke()
    }
}

@Composable
internal fun SongPicker(
    tracks: List<Track>, playing: Track?, selected: List<Pick>,
    attach: (Track) -> Unit, detach: (Pick) -> Unit, done: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val matches = remember(tracks, query) {
        val term = query.trim()
        if (term.isEmpty()) tracks else tracks.filter {
            it.displayArtist.contains(term, true) || it.displayTitle.contains(term, true)
        }
    }
    Column(Modifier.fillMaxWidth().fillMaxHeight(.85f).padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Attach songs", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(done) { Text("Done (" + selected.size + "/" + maxAttachments + ")") }
        }
        OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("Search songs or artists") },
            leadingIcon = { Icon(painterResource(DowntifyIcons.Search), null) },
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp))
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 12.dp)) {
            if (playing != null && query.isBlank()) {
                item {
                    Text("Now playing", style = MaterialTheme.typography.labelLarge)
                    SelectTrack(playing, selected, attach, detach)
                    Text("Library", style = MaterialTheme.typography.labelLarge)
                }
            }
            if (matches.isEmpty()) item { Text("No matching library songs", Modifier.padding(16.dp)) }
            items(matches) { SelectTrack(it, selected, attach, detach) }
        }
    }
}

@Composable
private fun SelectTrack(track: Track, selected: List<Pick>, attach: (Track) -> Unit, detach: (Pick) -> Unit) {
    val song = track.card()
    val checked = selected.contains(song)
    Surface(
        onClick = { if (checked) detach(song) else attach(track) },
        enabled = checked || selected.size < maxAttachments,
        color = if (checked) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent,
        shape = RoundedCornerShape(16.dp),
    ) {
        SongRow(song, null) {
            Icon(painterResource(if (checked) DowntifyIcons.Check else DowntifyIcons.Add),
                if (checked) "Deselect " + song.title else "Select " + song.title, Modifier.padding(12.dp))
        }
    }
}

@Composable
internal fun Review(state: DjState, play: (Pick) -> Unit, remove: (Pick) -> Unit, rename: (String) -> Unit, save: () -> Unit) {
    val count = state.songs.count { it.id == null }
    Column(Modifier.fillMaxWidth().fillMaxHeight(.9f).padding(horizontal = 16.dp)) {
        LazyColumn(Modifier.weight(1f)) {
            item {
                OutlinedTextField(state.title, rename, singleLine = true, label = { Text("Playlist name") },
                    shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth(), readOnly = state.locked)
                Text(state.songs.size.toString() + " of " + state.target + " songs · " + count + " to download",
                    Modifier.padding(6.dp, 10.dp), style = MaterialTheme.typography.bodyMedium)
                if (count > 0) Text("Only download music you have permission to use. Exact matches are added as downloads finish.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(6.dp))
            }
            items(state.songs) { pick ->
                SongRow(pick, play) {
                    if (!state.locked) IconButton({ remove(pick) }) {
                        Icon(painterResource(DowntifyIcons.Close), "Remove " + pick.title, Modifier.size(18.dp))
                    }
                }
            }
        }
        Button(onClick = save, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).heightIn(min = 48.dp),
            enabled = state.title.isNotBlank() && state.songs.isNotEmpty()) {
            Text(if (count > 0) "Create playlist & download " + count else "Create playlist")
        }
    }
}
