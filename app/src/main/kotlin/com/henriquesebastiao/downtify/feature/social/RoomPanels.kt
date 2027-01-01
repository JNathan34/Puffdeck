package com.henriquesebastiao.downtify.feature.social

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.SocialState
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import com.henriquesebastiao.downtify.ui.common.PuffSheet

@Composable
internal fun RoomLobby(track: Track?, busy: Boolean, start: (Boolean, String) -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    fun join() {
        if (!busy && code.isNotBlank()) {
            focus.clearFocus()
            start(false, code.trim())
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val size = minOf(220.dp, maxWidth * .55f, (maxHeight - 310.dp).coerceAtLeast(104.dp))
        Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .heightIn(min = maxHeight).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            RecordSleeve(LocalCoverUrls.current.track(track?.takeIf { it.hasCover }?.id), size)
            Spacer(Modifier.height(26.dp))
            Text("Listen together", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Share a room code with friends on your server and build a queue together.",
                Modifier.padding(vertical = 10.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button({ focus.clearFocus(); start(true, "") }, enabled = !busy,
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).heightIn(min = 54.dp)) {
                Icon(painterResource(DowntifyIcons.Add), null, Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text("Start a room")
            }
            Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HorizontalDivider(Modifier.weight(1f))
                Text("or join a room", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider(Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(code, { code = it.filterNot(Char::isWhitespace).uppercase().take(32) },
                    singleLine = true, label = { Text("Room code") }, modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(20.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { join() }))
                FilledTonalButton(::join, Modifier.heightIn(min = 52.dp).padding(top = 4.dp), enabled = !busy && code.isNotBlank()) {
                    Text("Join")
                }
            }
        }
    }
}

@Composable
internal fun RoomPanels(
    panel: RoomPanel?, room: SocialState, library: LibrarySnapshot, busy: Boolean,
    actions: RoomActions, show: (RoomPanel?) -> Unit,
) {
    val close = { show(null) }
    when (panel) {
        null -> Unit
        RoomPanel.Exit -> {
            val title = if (room.host) "End room" else "Leave room"
            AlertDialog(
                onDismissRequest = close,
                title = { Text(title + "?") },
                text = { Text(if (room.host) "Everyone will be disconnected. Your music will keep playing."
                    else "Playback on this device will pause.") },
                confirmButton = {
                    TextButton({ close(); actions.leave() }, enabled = !busy) {
                        Text(title, color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = { TextButton(close) { Text("Cancel") } },
            )
        }
        else -> PuffSheet(close) {
            Column(Modifier.fillMaxWidth().heightIn(max = 600.dp).padding(horizontal = 18.dp).padding(bottom = 16.dp)) {
                Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(when (panel) {
                        RoomPanel.Add -> "Add a song"
                        RoomPanel.Queue -> "Room queue"
                        else -> "Listeners · " + room.members.size
                    }, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    IconButton(close) { Icon(painterResource(DowntifyIcons.Close), "Close") }
                }
                when (panel) {
                    RoomPanel.Add -> SongSearch(library, busy) { close(); actions.add(it) }
                    RoomPanel.Queue -> {
                        val upcoming = room.queue + room.pending.map { it.track }
                        if (upcoming.isEmpty()) Text("The queue is empty", Modifier.padding(vertical = 20.dp))
                        LazyColumn(Modifier.weight(1f, fill = false)) {
                            itemsIndexed(upcoming) { index, id ->
                                val track = library.byId[id]
                                SongLine(track) {
                                    if (index >= room.queue.size) Text("Requested", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        FilledTonalButton({ show(RoomPanel.Add) }, Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp)) {
                            Text("Add a song")
                        }
                    }
                    RoomPanel.Listeners -> LazyColumn {
                        itemsIndexed(room.members) { index, name ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Avatar(name, "", 42.dp)
                                Text(name, Modifier.weight(1f).padding(horizontal = 14.dp), maxLines = 2,
                                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                                if (index == 0) Text("Host", color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.SongSearch(library: LibrarySnapshot, busy: Boolean, add: (Track) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val matches = remember(library, query) {
        val term = query.trim()
        if (term.isBlank()) library.tracks else library.tracks.filter {
            it.displayTitle.contains(term, true) || it.displayArtist.contains(term, true)
        }
    }
    OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("Song or artist") },
        leadingIcon = { Icon(painterResource(DowntifyIcons.Search), null) },
        shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth())
    if (matches.isEmpty()) Text("No matching library songs", Modifier.padding(vertical = 22.dp))
    key(query) {
        LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(vertical = 12.dp)) {
            items(matches, key = { it.id }) { track ->
                Surface(onClick = { add(track) }, enabled = !busy, shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    SongLine(track) {
                        Icon(painterResource(DowntifyIcons.Add), "Add " + track.displayTitle,
                            Modifier.padding(10.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun SongLine(track: Track?, trailing: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(LocalCoverUrls.current.track(track?.takeIf { it.hasCover }?.id), null, Modifier.size(48.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(track?.displayTitle ?: "Unavailable song", style = MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (track != null) Text(track.displayArtist, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}
