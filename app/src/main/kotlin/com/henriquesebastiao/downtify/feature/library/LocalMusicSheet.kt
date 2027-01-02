package com.henriquesebastiao.downtify.feature.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.core.model.Track

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocalMusicSheet(vm: LibraryViewModel, tracks: List<Track>, onCreate: () -> Unit, onDismiss: () -> Unit,
    onPlaylist: (Track) -> Unit = vm.playlistEditor::pick,
) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments(), vm::importTracks)
    val busy by vm.localBusy.collectAsState()
    val status by vm.localStatus.collectAsState()
    var remove by remember { mutableStateOf<Track?>(null) }
    var confirm by remember { mutableStateOf<Track?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Add to library", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onCreate) { Text("New playlist") }
            }
            Spacer(Modifier.height(12.dp))
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Local Files", style = MaterialTheme.typography.titleMedium)
                    Text("Choose one or more songs. Simply Sound keeps a copy on this device. Playlist additions stay here too.",
                        style = MaterialTheme.typography.bodyMedium)
                    Button({ picker.launch(arrayOf("audio/*")) }, enabled = !busy) { Text("Choose audio files") }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
                }
            }
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(tracks, key = { it.id }) { track ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { vm.playLocal(track) }.padding(vertical = 8.dp)) {
                            Text(track.displayTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.displayArtist, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        var menu by remember { mutableStateOf(false) }
                        Box {
                            TextButton({ menu = true }, enabled = !busy) { Text("More") }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text("Add to playlist") }, { menu = false; onDismiss(); onPlaylist(track) })
                                DropdownMenuItem({ Text("Upload to server") }, { menu = false; confirm = track })
                                DropdownMenuItem({ Text("Remove local copy") }, { menu = false; remove = track })
                            }
                        }
                    }
                }
            }
        }
    }
    remove?.let { track ->
        AlertDialog(onDismissRequest = { remove = null }, title = { Text("Remove local copy?") },
            text = { Text("This removes the app copy and its local playlist entries. Your original file and any server copy stay intact.") },
            confirmButton = { TextButton({ remove = null; vm.removeLocal(track) }) { Text("Remove") } },
            dismissButton = { TextButton({ remove = null }) { Text("Cancel") } })
    }
    confirm?.let { track ->
        val fits = track.size <= 96L * 1024 * 1024
        AlertDialog(onDismissRequest = { confirm = null },
            title = { Text(if (fits) "Upload to server?" else "File too large") },
            text = { Text(if (fits) "Save a copy of “${track.displayTitle}” to your server library? The local copy stays on this device."
                else "The server accepts files up to 96 MB. You can still play this song locally.") },
            confirmButton = {
                if (fits) TextButton({ confirm = null; vm.upload(track) }) { Text("Upload") }
            },
            dismissButton = { TextButton({ confirm = null }) { Text(if (fits) "Cancel" else "Close") } })
    }
}
