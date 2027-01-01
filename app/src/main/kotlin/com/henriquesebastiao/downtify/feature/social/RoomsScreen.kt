package com.henriquesebastiao.downtify.feature.social

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.core.designsystem.component.CircleButton
import com.henriquesebastiao.downtify.core.designsystem.component.CoverTheme
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyShape
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.model.formatDuration
import com.henriquesebastiao.downtify.core.network.*
import com.henriquesebastiao.downtify.core.player.PlayerState
import com.henriquesebastiao.downtify.feature.player.*
import com.henriquesebastiao.downtify.feature.settings.LocalLook
import com.henriquesebastiao.downtify.feature.settings.SoundBackdrop
import com.henriquesebastiao.downtify.ui.common.LocalBottomBarsInset
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls

internal data class RoomActions(
    val back: () -> Unit,
    val open: () -> Unit,
    val playback: NowPlayingActions,
    val start: (String) -> Unit,
    val decline: (String) -> Unit,
    val invite: (Int, Boolean) -> Unit,
    val refresh: suspend () -> Unit,
    val add: (Track) -> Unit,
    val leave: () -> Unit,
    val clear: () -> Unit,
)

@Composable
internal fun RoomsScreen(model: SocialViewModel, player: PlayerViewModel, back: () -> Unit, open: () -> Unit) {
    val library by model.library.collectAsStateWithLifecycle()
    val state by model.playback.collectAsStateWithLifecycle()
    val liked by player.isLiked.collectAsStateWithLifecycle()
    DisposableEffect(model) { onDispose { model.clearRoomMessage() } }
    val actions = remember(model, player, back, open) {
        RoomActions(back, open, NowPlayingActions(
            onPrevious = player::previousTrack, onTogglePlay = player::togglePlayPause,
            onNext = player::next, onSeek = player::seekTo, onCycleMode = player::cycleMode,
            onToggleLike = player::toggleLike,
        ), model::startRoom, model::decline, model::inviteFriend, model::refreshThreads,
            model::add, model::leave, model::clearRoomMessage)
    }
    RoomContent(model.room, state, library ?: LibrarySnapshot.Empty, actions, model.busy,
        model.roomNotice, model.roomMessage, liked, model.friends?.people, model.invitations)
}

internal enum class RoomPanel { Add, Queue, Listeners, Invite, Exit }

@Composable
internal fun RoomContent(
    room: SocialState?, player: PlayerState, library: LibrarySnapshot, actions: RoomActions,
    busy: Boolean = false, notice: String = "", message: String = "", liked: Boolean = false,
    friends: List<Person>? = null, invitations: List<RoomInvitation> = emptyList(),
) {
    var panel by rememberSaveable(room?.roomId) { mutableStateOf<RoomPanel?>(null) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) {
        if (message.isNotBlank()) {
            snackbar.showSnackbar(message)
            actions.clear()
        }
    }
    val track = when {
        room == null -> player.track ?: library.tracks.firstOrNull { it.hasCover }
        room.host -> player.track
        else -> library.byId[room.track]
    }
    val id = track?.takeIf { it.hasCover }?.id
    val cover = LocalCoverUrls.current.track(id, ServerUrls.COVER_LARGE)
    CoverTheme(LocalCoverUrls.current.track(id, ServerUrls.COVER_SMALL)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.primaryContainer, contentColor = playerContent()) {
            if (!LocalLook.current.coverColors) SoundBackdrop(LocalLook.current, Modifier.fillMaxSize())
            val bottom = if (room == null) LocalBottomBarsInset.current else 0.dp
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets(bottom = bottom)))) {
                if (room == null) RoomLobby(cover, invitations, busy, actions)
                else ActiveRoom(room, track, cover, player, actions, notice, busy, liked) { panel = it }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
    if (room != null) RoomPanels(panel, room, library, busy, actions, friends, message) { panel = it }
}

@Composable
private fun ActiveRoom(
    room: SocialState, track: Track?, cover: String?, player: PlayerState, actions: RoomActions,
    notice: String, busy: Boolean, liked: Boolean, show: (RoomPanel) -> Unit,
) {
    val playing = if (room.host) player.isPlaying else room.playing
    val local = track != null && track.id == player.track?.id
    val host = room.members.firstOrNull { it.state == "host" }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val wide = maxWidth >= 640.dp && maxWidth > maxHeight
        val wideSize = minOf(maxWidth * .4f, maxHeight - 100.dp, 420.dp).coerceAtLeast(120.dp)
        val inline = wide && maxHeight < 520.dp
        val compact = maxHeight < 760.dp
        val gap = if (compact) 6.dp else 14.dp
        val side = if (maxWidth < 360.dp) 14.dp else 22.dp
        val art: @Composable (Dp) -> Unit = { artSize ->
            if (track == null) {
                Box(Modifier.size(artSize).background(playerTint(), CircleShape), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxSize(.74f).background(playerTint(), CircleShape))
                    Icon(painterResource(DowntifyIcons.Song), null, Modifier.fillMaxSize(.36f))
                }
            } else {
                Artwork(cover, null, Modifier.size(artSize).semantics { contentDescription = "Album cover" }.then(
                    if (local) Modifier.clickable(onClickLabel = "Open player", onClick = actions.open) else Modifier
                ), shape = DowntifyShape.Artwork)
            }
        }
        val controls: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(gap)) {
                if (track == null) {
                    Text(if (room.host) "Pick the first song" else "Waiting for the host",
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { TitleBlock(track.displayTitle, track.displayArtist, null) }
                        if (local) IconButton(actions.playback.onToggleLike) {
                            Icon(painterResource(if (liked) DowntifyIcons.FavoriteFilled else DowntifyIcons.Favorite),
                                if (liked) "Unlike" else "Like", tint = if (liked) MaterialTheme.colorScheme.primary else playerContent())
                        }
                    }
                    if (room.host) {
                        SeekBar(player, actions.playback.onSeek)
                        TrackTransport(player, actions.playback, compact)
                    } else GuestProgress(track, room, player.takeIf { local })
                }
                if (notice.isNotBlank() && (room.host || room.track.isNotBlank() || notice == "Reconnecting…")) {
                    Text(notice, style = MaterialTheme.typography.bodyMedium)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button({ show(RoomPanel.Queue) }, Modifier.weight(1f).heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = playerTint(), contentColor = playerContent()),
                        contentPadding = PaddingValues(8.dp)) {
                        Icon(painterResource(DowntifyIcons.Queue), null, Modifier.size(22.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Queue")
                    }
                    Button({ show(RoomPanel.Add) }, Modifier.weight(1.2f).heightIn(min = 48.dp),
                        contentPadding = PaddingValues(8.dp)) {
                        Icon(painterResource(DowntifyIcons.Add), null, Modifier.size(22.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add a song")
                    }
                }
            }
        }
        // Reserve space for the cover, allowing vertical scroll on very short screens or with large text.
        val minimumHeight = if (wide) maxHeight else maxOf(maxHeight, 480.dp * LocalDensity.current.fontScale)
        Column(Modifier.widthIn(max = if (wide) 980.dp else 480.dp).fillMaxWidth()
            .verticalScroll(rememberScrollState()).heightIn(min = minimumHeight).padding(horizontal = side)
            .padding(top = 6.dp, bottom = if (compact) 10.dp else 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircleButton(DowntifyIcons.Back, "Back", actions.back, containerColor = playerTint(), contentColor = playerContent())
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(if (room.host) "Your room" else host?.name?.plus("’s room") ?: "Room",
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (track == null) "Invite only" else if (playing) "Now playing" else "Paused",
                        style = MaterialTheme.typography.labelLarge, color = playerContent().copy(alpha = .78f))
                }
                if (inline) Box(Modifier.weight(1.35f)) { RoomPeople(room, show) }
                TextButton({ show(RoomPanel.Exit) }, enabled = !busy) {
                    Text(if (room.host) "End room" else "Leave room", color = playerContent())
                }
            }
            if (!inline) RoomPeople(room, show)
            if (wide) {
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(30.dp)) {
                    art(wideSize)
                    controls()
                }
                Spacer(Modifier.weight(1f))
            } else {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    art(minOf(maxWidth, maxHeight, 420.dp))
                }
                controls()
            }
        }
    }
}

@Composable
private fun RoomPeople(room: SocialState, show: (RoomPanel) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        BoxWithConstraints(Modifier.weight(1f).heightIn(min = 48.dp).semantics { contentDescription = "Listeners" }
            .clickable { show(RoomPanel.Listeners) }, contentAlignment = Alignment.CenterStart) {
            val count = room.members.size
            val scale = LocalDensity.current.fontScale
            val visible = ((maxWidth - 48.dp * scale) / 28.dp).toInt().coerceIn(1, 3)
            val label = when {
                count == 1 && maxWidth > 42.dp + 76.dp * scale -> "Just you"
                maxWidth > 96.dp + 96.dp * scale -> "$count listening"
                else -> count.toString()
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                    room.members.take(visible).forEach {
                        Box(Modifier.background(MaterialTheme.colorScheme.primaryContainer, CircleShape).padding(2.dp)) {
                            RoomAvatar(it, 34.dp)
                        }
                    }
                }
                Text(label, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
        if (room.host) Button({ show(RoomPanel.Invite) }, contentPadding = PaddingValues(horizontal = 14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = playerTint(), contentColor = playerContent())) {
            Icon(painterResource(DowntifyIcons.Add), null, Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Invite friends")
        }
    }
}

@Composable
private fun GuestProgress(track: Track, room: SocialState, player: PlayerState?) {
    val duration = player?.durationMs?.takeIf { it > 0 } ?: (track.duration * 1000).toLong()
    if (duration <= 0) return
    val elapsed = (player?.positionMs ?: room.position).coerceIn(0, duration)
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        LinearProgressIndicator(progress = { elapsed.toFloat() / duration }, modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.primary, trackColor = playerTint(), drawStopIndicator = {})
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatDuration(elapsed / 1000.0), style = MaterialTheme.typography.labelMedium)
            Text(formatDuration(duration / 1000.0), style = MaterialTheme.typography.labelMedium)
        }
    }
}
