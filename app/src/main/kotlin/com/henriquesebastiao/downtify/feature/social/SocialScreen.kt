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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.henriquesebastiao.downtify.core.designsystem.component.CircleButton
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.component.PageHeader
import com.henriquesebastiao.downtify.core.model.RecentContext
import com.henriquesebastiao.downtify.core.data.listens.Listening
import com.henriquesebastiao.downtify.core.data.listens.Ranking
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
    var days by rememberSaveable { mutableIntStateOf(30) }
    val recent by model.recents.collectAsStateWithLifecycle()
    val library by model.library.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf("") }
    var showInbox by rememberSaveable { mutableStateOf(false) }
    var recipient by remember { mutableStateOf<Int?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val matches = remember(library, query, recipient, model.room?.code) {
        if (recipient == null && page != DrawerDestination.Rooms) {
            emptyList()
        } else {
            library?.tracks.orEmpty().asSequence().filter {
                it.displayTitle.contains(query, true) || it.displayArtist.contains(query, true)
            }.take(40).toList()
        }
    }

    fun goBack() {
        if (recipient == null) back() else recipient = null
    }
    androidx.activity.compose.BackHandler(enabled = recipient != null) { goBack() }

    fun refresh() {
        when (page) {
            DrawerDestination.Stats -> model.loadStats(days)
            DrawerDestination.Friends -> model.social()
            else -> Unit
        }
    }
    DisposableEffect(page) {
        onDispose { if (page == DrawerDestination.Rooms) model.clearRoomMessage() }
    }
    LaunchedEffect(page, days) {
        snapshotFlow { model.busy }.first { !it }
        if (page != DrawerDestination.Rooms) model.clearMessage()
        refresh()
    }
    SoundScaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            PageHeader(stringResource(page.label), onBack = ::goBack, backLabel = stringResource(R.string.action_back)) {
                if (page == DrawerDestination.Friends || page == DrawerDestination.Stats) {
                    CircleButton(DowntifyIcons.Refresh, stringResource(R.string.action_retry), ::refresh, enabled = !model.busy)
                }
            }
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
                DrawerDestination.Stats -> {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for ((period, label) in listOf(7 to "7 days", 30 to "30 days", 0 to "All time")) {
                                FilterChip(
                                    selected = period == days, onClick = { days = period }, enabled = !model.busy,
                                    label = { Text(label) }, shape = CircleShape,
                                )
                            }
                        }
                    }
                    model.stats?.let { report -> item { StatsCard(report) } }
                }
                DrawerDestination.Friends -> {
                    model.friends?.takeIf { recipient == null }?.let { social ->
                        item {
                            FriendsHeader(model.mine, social, model.busy, openProfile) { model.social("invite", it) }
                        }
                        if (social.inbox.isNotEmpty()) item {
                            TextButton(onClick = { showInbox = !showInbox }) {
                                Text(if (showInbox) "Hide shared songs" else "Shared with you (" + social.inbox.size + ")")
                            }
                        }
                        if (showInbox) items(social.inbox) { share ->
                            val track = library?.byId?.get(share.track)
                            MusicRow(track?.displayTitle ?: "Unavailable", "From " + share.name, track?.id) {
                                if (track != null) model.play(track)
                            }
                        }
                        friendList(social.people, filter, { filter = it }, model.busy, openProfile,
                            { recipient = it; query = "" }, { action, id -> model.social(action, peer = id) })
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
            if (adding || recipient != null) {
                item {
                    if (adding) {
                        Heading("Add a song")
                    } else {
                        val name = model.friends?.people?.find { it.id == recipient }?.name.orEmpty()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Send to $name", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = { recipient = null }) { Text(stringResource(R.string.action_cancel)) }
                        }
                    }
                    OutlinedTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        placeholder = { Text("Song or artist") }, shape = CircleShape, modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (matches.isEmpty()) item { Text("No matching library songs") }
                items(matches) { song ->
                    MusicRow(song.displayTitle, song.displayArtist, song.id) {
                        if (!model.busy && adding) model.add(song) else if (!model.busy) recipient?.let {
                            model.social("send", peer = it, track = song.id)
                            recipient = null
                        }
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

@Composable
internal fun StatsCard(report: Listening) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text("${report.seconds / 3600}h ${report.seconds / 60 % 60}m", style = MaterialTheme.typography.headlineLarge)
            Text("${report.plays} plays · ${report.tracks} songs · ${report.artists} artists")
        }
    }
    Text("On this phone · Estimated time from counted library plays", style = MaterialTheme.typography.bodySmall)
    if (report.plays == 0) Text("No counted plays in this period.")
    RankingList("Top artists", report.topArtists)
    RankingList("Top songs", report.topTracks)
}

@Composable
private fun RankingList(title: String, entries: List<Ranking>) {
    if (entries.isEmpty()) return
    Heading(title)
    for (entry in entries.take(10)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(entry.name, Modifier.weight(1f))
            Text(entry.plays.toString(), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
        LinearProgressIndicator(
            progress = { entry.plays.toFloat() / entries.first().plays.coerceAtLeast(1) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
