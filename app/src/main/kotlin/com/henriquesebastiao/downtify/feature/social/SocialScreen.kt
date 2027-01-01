package com.henriquesebastiao.downtify.feature.social

import com.henriquesebastiao.downtify.feature.settings.SoundScaffold
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.component.PageHeader
import com.henriquesebastiao.downtify.core.model.RecentContext
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import com.henriquesebastiao.downtify.ui.common.plusBottomBars
import com.henriquesebastiao.downtify.ui.navigation.DrawerDestination
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.flow.first

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SocialScreen(
    page: DrawerDestination,
    model: SocialViewModel,
    back: () -> Unit,
    openProfile: (Int) -> Unit = {},
    onRecent: (RecentContext) -> Unit = {},
) {
    val recent by model.recents.collectAsStateWithLifecycle()
    val library by model.library.collectAsStateWithLifecycle()
    if (page == DrawerDestination.Friends) {
        FriendsScreen(model, back, openProfile)
        return
    }
    var query by rememberSaveable { mutableStateOf("") }
    val matches = remember(library, query, model.room?.code) {
        if (page != DrawerDestination.Rooms) {
            emptyList()
        } else {
            library?.tracks.orEmpty().asSequence().filter {
                it.displayTitle.contains(query, true) || it.displayArtist.contains(query, true)
            }.take(40).toList()
        }
    }

    DisposableEffect(page) {
        onDispose { if (page == DrawerDestination.Rooms) model.clearRoomMessage() }
    }
    LaunchedEffect(page) {
        snapshotFlow { model.busy }.first { !it }
        if (page != DrawerDestination.Rooms) model.clearMessage()
    }
    SoundScaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            PageHeader(stringResource(page.label), onBack = back, backLabel = stringResource(R.string.action_back))
        },
    ) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets),
            contentPadding = PaddingValues(16.dp).plusBottomBars(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (page != DrawerDestination.Recents) {
                if (model.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                val status = if (page == DrawerDestination.Rooms) model.roomMessage else model.message
                if (status.isNotBlank()) item { Text(status, color = MaterialTheme.colorScheme.primary) }
            }
            when (page) {
                DrawerDestination.Recents -> {
                    if (recent.isEmpty()) item { Text("Albums, playlists and artists you play will appear here.") }
                    items(recent, key = { it.key }) { entry ->
                        val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                        MusicRow(entry.title.ifBlank { entry.type.name }, date.format(Date(entry.playedAt)), entry.coverTrackId) {
                            onRecent(entry)
                        }
                    }
                }
                DrawerDestination.Rooms -> {
                    val room = model.room
                    if (room == null) {
                        item {
                            Text("Start a room and share the code. Anyone on this server can join and add songs.")
                            Button(
                                onClick = { model.start(true, "") },
                                enabled = !model.busy,
                                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            ) { Text("Start a room") }
                        }
                        item { CodeInput("Room code", "Join & listen", model.busy) { model.start(false, it) } }
                    } else {
                        item {
                            CodeCard(if (room.host) "Hosting · Room code" else "Room code", room.code)
                            Text(room.members.joinToString(" · "), Modifier.padding(vertical = 10.dp))
                            if (model.roomNotice.isNotBlank()) Text(model.roomNotice)
                            val song = library?.byId?.get(room.track)
                            Heading(if (room.track.isEmpty()) "Ready to listen" else if (room.playing) "Now playing" else "Paused")
                            if (room.track.isNotBlank() || room.host) Text(song?.displayTitle ?: "Choose a song below to get started.")
                            FilledTonalButton(onClick = model::leave, enabled = !model.busy) {
                                Text(if (room.host) "End room" else "Leave room")
                            }
                        }
                        item { Heading("Up next") }
                        items(room.queue + room.pending.map { it.track }) { id ->
                            library?.byId?.get(id)?.let { Text(it.displayTitle + " · " + it.displayArtist) }
                        }
                    }
                }
                else -> Unit
            }
            val adding = page == DrawerDestination.Rooms && model.room != null
            if (adding) {
                item {
                    Heading("Add a song")
                    OutlinedTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        placeholder = { Text("Song or artist") }, shape = CircleShape, modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (matches.isEmpty()) item { Text("No matching library songs") }
                items(matches) { song ->
                    MusicRow(song.displayTitle, song.displayArtist, song.id) {
                        if (!model.busy) model.add(song)
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
internal fun CodeCard(title: String, code: String) {
    val context = LocalContext.current
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium)
                Text(code, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = {
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(title, code))
            }) { Icon(painterResource(DowntifyIcons.Copy), "Copy code") }
        }
    }
}

@Composable
internal fun CodeInput(label: String, action: String, busy: Boolean, submit: (String) -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = code, onValueChange = { code = it.take(32) }, singleLine = true,
            label = { Text(label) }, modifier = Modifier.weight(1f), shape = CircleShape,
        )
        FilledTonalButton(onClick = { submit(code) }, enabled = code.isNotBlank() && !busy) { Text(action) }
    }
}

@Composable
internal fun MusicRow(title: String, subtitle: String, cover: String?, click: () -> Unit) {
    Surface(onClick = click, color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.large) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(LocalCoverUrls.current.track(cover), null, Modifier.size(44.dp))
            Column(Modifier.padding(horizontal = 12.dp)) {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
