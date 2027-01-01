package com.henriquesebastiao.downtify.feature.social

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.core.designsystem.component.CoverTheme
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.component.PageHeader
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.model.formatDuration
import com.henriquesebastiao.downtify.core.network.SocialState
import com.henriquesebastiao.downtify.core.player.PlayerState
import com.henriquesebastiao.downtify.feature.settings.SoundScaffold
import com.henriquesebastiao.downtify.ui.common.LocalBottomBarsInset
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import kotlinx.coroutines.delay

internal data class RoomActions(
    val back: () -> Unit,
    val open: () -> Unit,
    val previous: () -> Unit,
    val toggle: () -> Unit,
    val next: () -> Unit,
    val start: (Boolean, String) -> Unit,
    val add: (Track) -> Unit,
    val leave: () -> Unit,
    val clear: () -> Unit,
)

@Composable
internal fun RoomsScreen(
    model: SocialViewModel, back: () -> Unit, open: () -> Unit,
    previous: () -> Unit, toggle: () -> Unit, next: () -> Unit,
) {
    val library by model.library.collectAsStateWithLifecycle()
    val player by model.playback.collectAsStateWithLifecycle()
    DisposableEffect(model) { onDispose { model.clearRoomMessage() } }
    val actions = remember(model, back, open, previous, toggle, next) {
        RoomActions(back, open, previous, toggle, next, model::start, model::add, model::leave, model::clearRoomMessage)
    }
    RoomContent(model.room, player, library ?: LibrarySnapshot.Empty, actions, model.busy, model.roomNotice, model.roomMessage)
}

internal enum class RoomPanel { Add, Queue, Listeners, Exit }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RoomContent(
    room: SocialState?, player: PlayerState, library: LibrarySnapshot, actions: RoomActions,
    busy: Boolean = false, notice: String = "", message: String = "",
) {
    var panel by rememberSaveable(room?.code) { mutableStateOf<RoomPanel?>(null) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) {
        if (message.isNotBlank()) {
            snackbar.showSnackbar(message)
            actions.clear()
        }
    }
    SoundScaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            PageHeader("Rooms", onBack = actions.back, backLabel = "Back") {
                if (room != null) TextButton({ panel = RoomPanel.Exit }, enabled = !busy) {
                    Text(if (room.host) "End room" else "Leave room", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = LocalBottomBarsInset.current)) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize().windowInsetsPadding(
            WindowInsets.ime.union(WindowInsets(bottom = LocalBottomBarsInset.current)).union(WindowInsets.navigationBars)
        )) {
            if (room == null) {
                RoomLobby(player.track ?: library.tracks.firstOrNull { it.hasCover }, busy, actions.start)
            } else {
                val track = if (room.host) player.track else library.byId[room.track]
                val cover = LocalCoverUrls.current.track(track?.takeIf { it.hasCover }?.id)
                CoverTheme(cover) {
                    ActiveRoom(room, track, cover, player, actions, notice, busy) { panel = it }
                }
                RoomPanels(panel, room, library, busy, actions) { panel = it }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ActiveRoom(
    room: SocialState, track: Track?, cover: String?, player: PlayerState,
    actions: RoomActions, notice: String, busy: Boolean, show: (RoomPanel) -> Unit,
) {
    val playing = if (room.host) player.isPlaying else room.playing
    val local = track != null && track.id == player.track?.id
    val c = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val wide = maxWidth >= 660.dp && maxWidth > maxHeight
        val compact = maxHeight < 610.dp
        val gap = if (compact) 8.dp else 16.dp
        val sleeveSize = if (wide) minOf(maxWidth * .28f, maxHeight * .58f, 292.dp)
            else minOf(maxWidth * .59f, (maxHeight - if (compact) 392.dp else 420.dp).coerceAtLeast(112.dp), 292.dp)
        val art: @Composable () -> Unit = {
            RecordSleeve(cover, sleeveSize, if (local) actions.open else null)
        }
        val controls: @Composable () -> Unit = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (track != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(painterResource(if (playing) DowntifyIcons.Graphic else DowntifyIcons.Pause),
                            null, Modifier.size(16.dp), tint = c.primary)
                        Text(if (playing) "Now playing" else "Paused", color = c.primary, style = MaterialTheme.typography.labelLarge)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(track.displayTitle, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(track.displayArtist, style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val duration = if (local && player.durationMs > 0) player.durationMs else (track.duration * 1000).toLong()
                    val elapsed = (if (local) player.positionMs else room.position).coerceIn(0, duration.coerceAtLeast(0))
                    if (duration > 0) {
                        Spacer(Modifier.height(gap))
                        LinearProgressIndicator(
                            progress = { elapsed.toFloat() / duration },
                            modifier = Modifier.fillMaxWidth().height(5.dp), color = c.primary,
                            trackColor = c.onSurface.copy(alpha = .14f), drawStopIndicator = {},
                        )
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(formatDuration(elapsed / 1000.0), style = MaterialTheme.typography.labelMedium)
                            Text(formatDuration(duration / 1000.0), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (room.host) HostControls(player, actions)
                } else {
                    Text(if (room.host) "Pick the first song" else "Waiting for the host",
                        textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }
                if (notice.isNotEmpty() && (track != null || room.track.isNotBlank() || room.host || notice == "Reconnecting…")) {
                    Text(notice, Modifier.padding(top = 8.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(gap + 4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button({ show(RoomPanel.Add) }, Modifier.weight(1.3f).heightIn(min = 52.dp), enabled = !busy,
                        contentPadding = PaddingValues(10.dp)) {
                        Icon(painterResource(DowntifyIcons.Add), null, Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add a song")
                    }
                    FilledTonalButton({ show(RoomPanel.Queue) }, Modifier.weight(1f).heightIn(min = 52.dp),
                        contentPadding = PaddingValues(10.dp)) {
                        Icon(painterResource(DowntifyIcons.Queue), null, Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Queue")
                    }
                }
            }
        }
        Column(
            Modifier.widthIn(max = if (wide) 920.dp else 480.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            RoomInfo(room) { show(RoomPanel.Listeners) }
            Spacer(Modifier.weight(1f))
            if (wide) {
                Row(Modifier.fillMaxWidth().padding(vertical = gap), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { art() }
                    Box(Modifier.weight(1f)) { controls() }
                }
            } else {
                Spacer(Modifier.height(gap))
                art()
                Spacer(Modifier.height(gap + 6.dp))
                controls()
            }
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun RoomInfo(room: SocialState, listeners: () -> Unit) {
    val context = LocalContext.current
    val c = MaterialTheme.colorScheme
    var copied by remember(room.code) { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1600); copied = false } }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 340.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.1f
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Surface(onClick = {
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Room code", room.code))
                copied = true
            }, shape = RoundedCornerShape(16.dp), color = c.surfaceContainerHigh) {
                Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(if (copied) "Copied" else "Room code",
                            style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                        Text(room.code, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(12.dp))
                    Icon(painterResource(if (copied) DowntifyIcons.Check else DowntifyIcons.Copy), "Copy code",
                        Modifier.size(18.dp), tint = c.primary)
                }
            }
            Spacer(Modifier.weight(1f))
            Surface(onClick = listeners, shape = CircleShape, color = Color.Transparent) {
                Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                        room.members.take(if (compact) 1 else 3).forEachIndexed { index, name ->
                            Box(Modifier.background(c.surface, CircleShape).padding(2.dp)
                                .background(listOf(c.primaryContainer, c.tertiaryContainer, c.secondaryContainer)[index], CircleShape)
                                .size(34.dp), contentAlignment = Alignment.Center) {
                                Text(name.take(1).uppercase(), style = MaterialTheme.typography.labelLarge,
                                    color = listOf(c.onPrimaryContainer, c.onTertiaryContainer, c.onSecondaryContainer)[index])
                            }
                        }
                    }
                    Spacer(Modifier.width(5.dp))
                    val count = room.members.size
                    val label = when {
                        compact -> count.toString()
                        count == 1 -> "1 listener"
                        else -> count.toString() + " listeners"
                    }
                    Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    Icon(painterResource(DowntifyIcons.ChevronRight), "Listeners", Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun HostControls(player: PlayerState, actions: RoomActions) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(22.dp)) {
        IconButton(actions.previous, Modifier.size(52.dp), enabled = player.currentIndex > 0 || player.shuffle) {
            Icon(painterResource(DowntifyIcons.Previous), "Previous song", Modifier.size(30.dp))
        }
        FilledIconButton(actions.toggle, Modifier.size(64.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.onSurface, contentColor = colors.surface)) {
            Icon(painterResource(if (player.isPlaying) DowntifyIcons.Pause else DowntifyIcons.Play),
                if (player.isPlaying) "Pause" else "Play", Modifier.size(34.dp))
        }
        IconButton(actions.next, Modifier.size(52.dp), enabled = player.upNext.isNotEmpty()) {
            Icon(painterResource(DowntifyIcons.Next), "Next song", Modifier.size(30.dp))
        }
    }
}

@Composable
internal fun RecordSleeve(cover: String?, size: Dp, open: (() -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(size * .09f)
    Box(Modifier.size(size * 1.36f, size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = this.size.height * .92f
            drawCircle(Brush.radialGradient(listOf(c.primary.copy(.32f), Color.Transparent), center, radius), radius)
        }
        Canvas(Modifier.align(Alignment.CenterEnd).size(size * .96f)) {
            val dark = Color(0xFF101013)
            val light = Color(0xFF48484E)
            val r = this.size.minDimension / 2
            drawCircle(Brush.sweepGradient(listOf(dark, light, dark, dark, light, dark, dark)))
            for (i in 0..32) drawCircle(Color.Black.copy(.42f), r * (.4f + i * .018f), style = Stroke(r * .006f))
            drawCircle(Color.White.copy(.18f), r * .995f, style = Stroke(r * .008f))
            drawCircle(c.primary, r * .36f)
            drawCircle(c.onPrimary.copy(.45f), r * .30f, style = Stroke(r * .01f))
            drawCircle(dark, r * .048f)
        }
        Box(Modifier.align(Alignment.CenterStart).size(size).shadow(14.dp, shape).clip(shape)
            .background(Brush.linearGradient(listOf(c.primaryContainer, c.tertiaryContainer)))
            .then(if (open == null) Modifier else Modifier.clickable(onClickLabel = "Open Now Playing", onClick = open)),
            contentAlignment = Alignment.Center) {
            if (cover != null) Artwork(cover, "Album cover", Modifier.fillMaxSize(), shape)
            else Icon(painterResource(DowntifyIcons.Graphic), null, Modifier.size(size * .46f), tint = c.onPrimaryContainer)
        }
    }
}
