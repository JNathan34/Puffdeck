package com.henriquesebastiao.downtify.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.model.ArtistProfile
import com.henriquesebastiao.downtify.core.model.LyricsTiming
import com.henriquesebastiao.downtify.core.model.RemoteArtist
import com.henriquesebastiao.downtify.core.model.RemoteSong
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.player.PlayerState
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import kotlinx.coroutines.launch

internal data class PlayerArtist(
    val artist: RemoteArtist,
    val profile: ArtistProfile?,
    val songs: List<RemoteSong>,
)

internal data class PlayerSuggestion(val track: Track?, val remote: RemoteSong?) {
    val title = track?.displayTitle ?: requireNotNull(remote).title
    val subtitle = track?.album?.ifBlank { track.displayArtist }
        ?: requireNotNull(remote).let { it.album.ifBlank { it.artist } }
}

internal fun suggestions(
    credit: ArtistCredit,
    library: LibrarySnapshot?,
    artist: PlayerArtist?,
): List<PlayerSuggestion> {
    val saved = library?.artistsById?.get(credit.libraryId)
        ?: library?.artists?.firstOrNull { it.name.equals(credit.name, true) }
    val remote = artist?.songs.orEmpty().asSequence().map { PlayerSuggestion(library?.findSong(it), it) }
    val local = saved?.tracks.orEmpty().asSequence().map { PlayerSuggestion(it, null) }
    return (remote + local)
        .filterNot { it.title.trim().equals(credit.songTitle.trim(), true) }
        .distinctBy { it.title.trim().lowercase() }
        .take(4).toList()
}

@Composable
internal fun PlayerDetailsRoute(
    player: PlayerViewModel,
    state: PlayerState,
    downloaded: Track?,
    lyrics: LyricsState,
    offsetMs: Long,
    controls: NowPlayingActions,
    open: Boolean,
) {
    if (state.track != null || downloaded != null) LyricsPreview(lyrics, offsetMs, state, controls.onOpenLyrics)
    PlayerArtistRoute(player, state, downloaded, controls, open)
}

@Composable
internal fun PlayerArtistRoute(
    player: PlayerViewModel, state: PlayerState, downloaded: Track?, controls: NowPlayingActions, open: Boolean,
) {
    val library by player.snapshot.collectAsStateWithLifecycle()
    val credit = remember(state.track, state.stream, downloaded) {
        artistCredits(state.track, state.stream, downloaded).firstOrNull()
    }
    if (credit == null) return
    key(credit) {
        var artist by remember { mutableStateOf<PlayerArtist?>(null) }
        LaunchedEffect(open) {
            if (open) artist = player.discover(credit)
        }
        val songs = remember(artist, library) { suggestions(credit, library, artist) }
        ArtistSection(credit, artist, songs, controls, player::playSuggestion)
    }
}

private val CardShape = RoundedCornerShape(26.dp)

@Composable
internal fun LyricsPreview(lyrics: LyricsState, offsetMs: Long, state: PlayerState, open: () -> Unit) {
    val data = (lyrics as? LyricsState.Loaded)?.lyrics
    val available = data != null && !data.isEmpty
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = CardShape,
        color = lerp(lerp(scheme.primary, scheme.primaryContainer, 0.55f), Color(0xFF08101A), 0.51f),
        contentColor = Color.White,
        modifier = Modifier.fillMaxWidth().clip(CardShape)
            .clickable(enabled = available, onClickLabel = stringResource(R.string.player_full_lyrics), onClick = open),
    ) {
        Column(Modifier.padding(bottom = 12.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp).heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(painterResource(DowntifyIcons.Lyrics), null, Modifier.size(21.dp))
                Text(stringResource(R.string.player_lyrics), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (available) Icon(painterResource(DowntifyIcons.OpenInNew), null, Modifier.size(20.dp))
            }
            when {
                data == null -> Text(stringResource(R.string.player_lyrics_loading), Modifier.padding(horizontal = 20.dp))
                data.isEmpty -> Text(stringResource(R.string.player_lyrics_none), Modifier.padding(horizontal = 20.dp))
                data.isSynced -> {
                    val lines = remember(data, offsetMs) { LyricsTiming.shift(data.synced, offsetMs) }
                    // A fixed viewport keeps the artist section still as entire verses wrap and glide.
                    val style = MaterialTheme.typography.titleLarge
                    val height = with(LocalDensity.current) { style.lineHeight.toDp() } * 5 + 32.dp
                    Box(Modifier.fillMaxWidth().height(height).edgeFade()) {
                        SyncedLyrics(lines, state, onSeek = null, mini = true)
                    }
                }
                else -> Text(
                    data.text, modifier = Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    maxLines = 6, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun ArtistSection(
    credit: ArtistCredit,
    artist: PlayerArtist?,
    songs: List<PlayerSuggestion>,
    controls: NowPlayingActions,
    play: suspend (PlayerSuggestion) -> Boolean,
) {
    val scope = rememberCoroutineScope()
    var starting by remember { mutableStateOf<PlayerSuggestion?>(null) }
    var failed by remember { mutableStateOf(false) }
    val visit = {
        controls.onGoToArtist(credit.copy(catalogId = artist?.artist?.id ?: credit.catalogId))
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = visit),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.player_explore, credit.name), Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            )
            Icon(painterResource(DowntifyIcons.ChevronRight), null)
        }
        for (song in songs) {
            val cover = song.track?.let {
                LocalCoverUrls.current.track(it.id.takeIf { _ -> it.hasCover })
            } ?: song.remote?.coverUrl
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = starting == null, onClickLabel = stringResource(R.string.search_play, song.title)) {
                        starting = song
                        failed = false
                        scope.launch {
                            try {
                                failed = !play(song)
                            } finally {
                                starting = null
                            }
                        }
                    }.padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Artwork(cover, null, Modifier.size(54.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        song.subtitle, style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, color = playerContent().copy(alpha = 0.72f),
                    )
                }
                Box(Modifier.size(38.dp).background(playerTint(), CircleShape), contentAlignment = Alignment.Center) {
                    if (starting == song) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Icon(painterResource(DowntifyIcons.Play), null, Modifier.size(20.dp))
                }
            }
        }
        if (failed) Text(stringResource(R.string.search_no_stream), style = MaterialTheme.typography.bodyMedium)
        if (credit.songTitle.isNotBlank()) {
            TextButton(
                onClick = { controls.onSimilar(credit.name, credit.songTitle) },
                colors = ButtonDefaults.textButtonColors(contentColor = playerContent(), containerColor = playerTint()),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                Text(stringResource(R.string.search_similar, credit.songTitle), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    val bio = artist?.profile?.bio.orEmpty()
    val photo = artist?.profile?.coverUrl.orEmpty().ifBlank { artist?.artist?.coverUrl.orEmpty() }
    if (bio.isNotBlank() || photo.isNotBlank()) {
        AboutArtist(credit.name, photo, bio, visit)
    }
}

@Composable
private fun AboutArtist(name: String, photo: String, bio: String, visit: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clip(CardShape).clickable(onClick = visit),
        color = playerTint(), contentColor = playerContent(), shape = CardShape,
    ) {
        Column {
            Box(Modifier.fillMaxWidth()) {
                if (photo.isNotBlank()) {
                    Artwork(
                        photo, null, Modifier.fillMaxWidth().height(208.dp),
                        shape = RectangleShape, placeholderIcon = DowntifyIcons.Artist,
                    )
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)),
                    )))
                }
                Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
                    val ink = if (photo.isBlank()) playerContent() else Color.White
                    Text(stringResource(R.string.player_about_artist), color = ink, style = MaterialTheme.typography.labelLarge)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold, color = ink)
                        Icon(painterResource(DowntifyIcons.ChevronRight), null, tint = ink)
                    }
                }
            }
            if (bio.isNotBlank()) {
                Text(
                    bio, Modifier.padding(horizontal = 20.dp).padding(top = if (photo.isBlank()) 0.dp else 16.dp, bottom = 20.dp),
                    style = MaterialTheme.typography.bodyLarge, maxLines = 5, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
