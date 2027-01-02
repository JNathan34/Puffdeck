package com.henriquesebastiao.downtify.feature.player

import com.henriquesebastiao.downtify.feature.share.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.core.designsystem.component.CircleButton
import com.henriquesebastiao.downtify.core.designsystem.component.CoverTheme
import com.henriquesebastiao.downtify.feature.settings.LocalLook
import com.henriquesebastiao.downtify.feature.settings.SoundBackdrop
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.component.MarqueeText
import com.henriquesebastiao.downtify.core.designsystem.component.PhonePreviews
import com.henriquesebastiao.downtify.core.designsystem.component.WavySeekBar
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyShape
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import com.henriquesebastiao.downtify.core.model.PlaybackContext
import com.henriquesebastiao.downtify.core.model.PlaybackContextType
import com.henriquesebastiao.downtify.core.model.ServerJob
import com.henriquesebastiao.downtify.core.model.ServerJobStatus
import com.henriquesebastiao.downtify.core.model.StreamQuality
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.model.formatDuration
import com.henriquesebastiao.downtify.core.network.ServerUrls
import com.henriquesebastiao.downtify.core.player.PlaybackError
import com.henriquesebastiao.downtify.core.player.PlayerState
import com.henriquesebastiao.downtify.core.player.PlayingEpisode
import com.henriquesebastiao.downtify.ui.common.PlaybackModeButton
import com.henriquesebastiao.downtify.ui.common.PreviewData

/** Everything Now Playing can ask for. */
data class NowPlayingActions(
    val onCollapse: () -> Unit = {},
    val onTogglePlay: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onPrevious: () -> Unit = {},
    val onSeek: (Long) -> Unit = {},
    val onCycleMode: () -> Unit = {},
    val onJam: () -> Unit = {},
    val inJam: Boolean = false,
    val onToggleLike: () -> Unit = {},
    val onOpenLyrics: () -> Unit = {},
    val onOpenQueue: () -> Unit = {},
    val onOpenContext: (PlaybackContext) -> Unit = {},
    val onSkipBack: () -> Unit = {},
    val onSkipForward: () -> Unit = {},
    val onCycleSpeed: () -> Unit = {},
    val onGoToShow: (Long) -> Unit = {},
    val onGoToArtist: (ArtistCredit) -> Unit = {},
    val onSimilar: (String, String) -> Unit = { _, _ -> },
    val onDownloadStream: () -> Unit = {},
    /** Moves the synced lyrics this many ms later (earlier when negative). */
    val onShiftLyrics: (Long) -> Unit = {},
    val onSleepTimer: (Int) -> Unit = {},
    val onResetLyrics: () -> Unit = {},
)

/**
 * Now Playing keeps the transport in the first viewport. Songs can continue into [details]
 * below it, while podcasts retain their single-screen layout.
 *
 * [hasLibraryCopy] is true when the playing stream has since been downloaded (a library track
 * matches it, passed as [libraryTrack]): the stream keeps playing, but the buttons switch to
 * the library set (like and lyrics) and the download button goes away. A finished
 * server job ([ServerJobStatus.Done]) hides the download button at once; like and lyrics appear
 * with the library sync, when there is a track id behind them to act on. [coverModifier] goes on
 * the cover (it flies from and to the mini player's).
 */
@Composable
fun NowPlayingScreen(
    state: PlayerState,
    isLiked: Boolean,
    actions: NowPlayingActions,
    modifier: Modifier = Modifier,
    sleepSeconds: Int = 0,
    downloadJob: ServerJob? = null,
    hasLibraryCopy: Boolean = false,
    libraryTrack: Track? = null,
    coverModifier: Modifier = Modifier,
    expansion: PlayerExpansion? = null,
    details: (@Composable () -> Unit)? = null,
) {
    val track = state.track
    val episode = state.episode
    val stream = state.stream
    if (track == null && episode == null && stream == null) return
    val downloaded = hasLibraryCopy || downloadJob?.status == ServerJobStatus.Done
    val credits = androidx.compose.runtime.remember(track, stream, libraryTrack) {
        artistCredits(track, stream, libraryTrack)
    }
    val coverUrl = playingCoverUrl(state, ServerUrls.COVER_LARGE)
    val share = LocalShare.current

    CoverTheme(playingCoverUrl(state)) {
        val scheme = MaterialTheme.colorScheme
        Surface(
            color = scheme.primaryContainer,
            contentColor = scheme.onPrimaryContainer,
            modifier = modifier.fillMaxSize(),
        ) {
            val look = LocalLook.current
            if (!look.coverColors) SoundBackdrop(look, Modifier.fillMaxSize())
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                var timerOpen by rememberSaveable { mutableStateOf(false) }
                var devices by rememberSaveable { mutableStateOf(false) }
                var choosingArtist by rememberSaveable(track?.id, stream?.videoId) { mutableStateOf(false) }
                var menu by rememberSaveable { mutableStateOf(false) }
                val title = track?.displayTitle ?: stream?.title ?: episode?.title.orEmpty()
                val artist = track?.displayArtist ?: stream?.artist ?: episode?.showName.orEmpty()
                val compact = maxHeight < COMPACT_HEIGHT
                val landscape = maxWidth >= 520.dp && maxWidth > maxHeight * 1.15f
                PlayerPage(
                    landscape = landscape,
                    height = maxHeight,
                    compact = compact,
                    expansion = expansion,
                    details = details.takeIf { episode == null },
                    header = { scrolled, backToTop ->
                        if (scrolled) {
                            CompactPlayerHeader(title, artist, coverUrl, state.isPlaying, actions, backToTop, coverModifier)
                        } else {
                            Header(state.context, episode, actions, onOptions = { menu = true })
                        }
                    },
                ) { scrolled ->
                    val art: @Composable () -> Unit = {
                        Artwork(
                            url = coverUrl,
                            contentDescription = null,
                            shape = DowntifyShape.Artwork,
                            placeholderIcon = if (episode != null) DowntifyIcons.Podcasts else DowntifyIcons.Song,
                            modifier = Modifier
                                .widthIn(max = MAX_COVER)
                                .fillMaxWidth()
                                .aspectRatio(1f, matchHeightConstraintsFirst = true)
                                .then(if (scrolled) Modifier else coverModifier),
                        )
                    }
                    val metadata: @Composable () -> Unit = {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                TitleBlock(title, artist, when {
                                    episode != null -> ({ actions.onGoToShow(episode.showId) })
                                    credits.size == 1 -> ({ actions.onGoToArtist(credits.single()) })
                                    credits.isNotEmpty() -> ({ choosingArtist = true })
                                    else -> null
                                }, landscape)
                            }
                            if (episode == null && (stream == null || hasLibraryCopy)) {
                                IconButton(onClick = actions.onToggleLike) {
                                    Icon(
                                        painterResource(if (isLiked) DowntifyIcons.FavoriteFilled else DowntifyIcons.Favorite),
                                        stringResource(if (isLiked) R.string.player_unlike else R.string.player_like),
                                        tint = if (isLiked) scheme.primary else playerContent(),
                                    )
                                }
                            } else if (stream != null && !downloaded) {
                                StreamDownloadButton(downloadJob, stream.title, actions.onDownloadStream)
                            }
                        }
                    }
                    if (landscape) {
                        Row(Modifier.widthIn(max = 1100.dp).fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            Box(Modifier.weight(1f).padding(vertical = 8.dp), contentAlignment = Alignment.Center) { art() }
                            Column(Modifier.fillMaxWidth(.62f),
                                verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                metadata()
                                SeekBar(state, actions.onSeek)
                                TrackTransport(state, actions, compact, landscape = true)
                                if (state.error != null) PlaybackStatus(state)
                            }
                        }
                    } else {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { art() }
                        metadata()
                        SeekBar(state, actions.onSeek)
                        TrackTransport(state, actions, compact)
                        if (state.error != null || state.readAheadTarget > 0) PlaybackStatus(state)
                        if (details == null || episode != null) Spacer(Modifier.height(if (compact) 4.dp else 24.dp))
                    }
                }
                if (menu) {
                    PlayerMenu(
                        title, artist, song = episode == null,
                        share = {
                            val local = track ?: libraryTrack
                            when {
                                episode != null -> share(MusicShare(ShareKind.Episode, episode.showId.toString(),
                                    title, artist, coverUrl = coverUrl))
                                local != null -> share(MusicShare.song(local))
                                stream != null -> share(MusicShare(ShareKind.Song, stream.videoId,
                                    title, artist, coverUrl = coverUrl, videoId = stream.videoId))
                            }
                        },
                        lyrics = episode == null && (stream == null || hasLibraryCopy),
                        jam = track != null, seconds = sleepSeconds, actions = actions,
                        dismiss = { menu = false }, timer = { timerOpen = true }, devices = { devices = true },
                    )
                }
                if (choosingArtist && credits.isNotEmpty()) {
                    ArtistPicker(credits, dismiss = { choosingArtist = false }, open = actions.onGoToArtist)
                }
                if (devices) OutputPicker { devices = false }
                if (timerOpen) {
                    TimerDialog(sleepSeconds, onDismiss = { timerOpen = false }) {
                        actions.onSleepTimer(it)
                        timerOpen = false
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(
    context: PlaybackContext?,
    episode: PlayingEpisode?,
    actions: NowPlayingActions,
    onOptions: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(64.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        CircleButton(
            DowntifyIcons.Collapse,
            stringResource(R.string.player_close),
            actions.onCollapse,
            containerColor = playerTint(),
            contentColor = playerContent(),
        )
        val from = context?.type?.let(::playingFromLabel)
        Column(
            Modifier
                .weight(1f)
                .then(
                    when {
                        episode != null -> Modifier.clickable { actions.onGoToShow(episode.showId) }
                        context != null && from != null -> Modifier.clickable { actions.onOpenContext(context) }
                        else -> Modifier
                    },
                ),
        ) {
            val (overline, title) = when {
                episode != null -> stringResource(R.string.player_playing_from_podcast) to episode.showName
                context != null && from != null -> stringResource(from) to context.title
                else -> null to stringResource(R.string.player_now_playing)
            }
            if (overline != null) {
                Text(
                    overline.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alpha(MUTED_ALPHA),
                )
            }
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        CircleButton(
            DowntifyIcons.MoreVert, stringResource(R.string.player_options), onOptions,
            containerColor = playerTint(), contentColor = playerContent(),
        )
    }
}

@Composable
internal fun TitleBlock(title: String, artist: String, onArtist: (() -> Unit)?, landscape: Boolean = false) {
    if (landscape) {
        Column(Modifier.fillMaxWidth()) {
            Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(artist, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.alpha(SUBTITLE_ALPHA).then(if (onArtist != null) Modifier.clickable(onClick = onArtist) else Modifier))
        }
        return
    }
    Column(Modifier.fillMaxWidth()) {
        MarqueeText(title, style = MaterialTheme.typography.headlineSmall)
        MarqueeText(
            artist,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .alpha(SUBTITLE_ALPHA)
                .then(if (onArtist != null) Modifier.clickable(onClick = onArtist) else Modifier),
        )
    }
}

@Composable
internal fun SeekBar(state: PlayerState, onSeek: (Long) -> Unit) {
    val duration = state.durationMs.coerceAtLeast(1)
    WavySeekBar(
        progress = state.positionMs.toFloat() / duration,
        onSeek = { onSeek((it * duration).toLong()) },
        playing = state.isPlaying,
        timeAt = { formatDuration((it * duration).toLong() / 1000.0) },
        duration = formatDuration(state.durationMs / 1000.0),
        contentDescription = stringResource(R.string.player_seek),
    )
}

@Composable
internal fun TrackTransport(state: PlayerState, actions: NowPlayingActions, compact: Boolean, landscape: Boolean = false) {
    val skip = if (landscape) Modifier.size(60.dp).background(playerTint(), CircleShape) else Modifier
    val episode = state.episode != null
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.widthIn(max = 420.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (episode) {
            val speed = speedLabel(state.speed)
            val label = stringResource(R.string.player_speed, speed)
            IconButton(onClick = actions.onCycleSpeed, modifier = Modifier.semantics { contentDescription = label }) {
                Text(speed, style = MaterialTheme.typography.labelMedium)
            }
        } else {
            PlaybackModeButton(state.mode, actions.onCycleMode)
        }
        IconButton(onClick = if (episode) actions.onSkipBack else actions.onPrevious, modifier = skip) {
            Icon(painterResource(if (episode) DowntifyIcons.SkipBack else DowntifyIcons.Previous),
                stringResource(if (episode) R.string.player_skip_back else R.string.player_previous), Modifier.size(32.dp))
        }
        FilledIconButton(
            onClick = actions.onTogglePlay,
            modifier = Modifier.size(if (landscape) 76.dp else if (compact) 56.dp else 64.dp),
            shape = CircleShape,
        ) {
            if (state.isBuffering) CircularProgressIndicator(Modifier.size(44.dp), strokeWidth = 2.dp, color = scheme.onPrimary)
            Icon(painterResource(if (state.isPlaying) DowntifyIcons.Pause else DowntifyIcons.Play),
                stringResource(if (state.isPlaying) R.string.player_pause else R.string.player_play), Modifier.size(34.dp))
        }
        IconButton(onClick = if (episode) actions.onSkipForward else actions.onNext, modifier = skip) {
            Icon(painterResource(if (episode) DowntifyIcons.SkipForward else DowntifyIcons.Next),
                stringResource(if (episode) R.string.player_skip_forward else R.string.player_next), Modifier.size(32.dp))
        }
        OutputButton()
    }
}

private fun speedLabel(speed: Float): String =
    (if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()) + "×"

/** Download the playing stream to the server, then what the server is doing with it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StreamDownloadButton(job: ServerJob?, title: String, onDownload: () -> Unit) {
    val tint = playerTint()
    val content = playerContent()
    when (job?.status) {
        null -> CircleButton(
            DowntifyIcons.Downloads,
            stringResource(R.string.search_download_to_server, title),
            onDownload,
            containerColor = tint,
            contentColor = content,
        )

        ServerJobStatus.Queued, ServerJobStatus.Downloading -> {
            val label = stringResource(
                if (job.status ==
                    ServerJobStatus.Queued
                ) {
                    R.string.search_job_queued
                } else {
                    R.string.search_job_downloading
                },
            )
            Box(Modifier.size(48.dp).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                LoadingIndicator(color = content, modifier = Modifier.size(40.dp))
            }
        }

        ServerJobStatus.Done -> Icon(
            painterResource(DowntifyIcons.CheckCircle),
            contentDescription = stringResource(R.string.search_job_done),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp).padding(12.dp),
        )

        ServerJobStatus.Error -> CircleButton(
            DowntifyIcons.Error,
            stringResource(R.string.search_job_error),
            onDownload,
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}

@Composable
private fun PlaybackStatus(state: PlayerState) {
    Column(
        Modifier.fillMaxWidth().padding(bottom = Spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        if (state.readAheadTarget > 0) {
            Text(
                stringResource(R.string.player_buffer_ready, state.readAheadReady, state.readAheadTarget),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.alpha(MUTED_ALPHA),
            )
        }
        state.error?.let { error ->
            Text(
                errorText(error),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** "Playing from album" and the like; nothing for the whole library (or search results). */
private fun playingFromLabel(type: PlaybackContextType): Int? = when (type) {
    PlaybackContextType.Album -> R.string.player_playing_from_album
    PlaybackContextType.Artist -> R.string.player_playing_from_artist
    PlaybackContextType.Playlist, PlaybackContextType.Liked -> R.string.player_playing_from_playlist
    PlaybackContextType.Songs -> null
}

@Composable
private fun errorText(error: PlaybackError): String = stringResource(
    when (error) {
        PlaybackError.Network, PlaybackError.Unauthorized -> R.string.player_error_network
        PlaybackError.NotFound -> R.string.player_error_not_found
        PlaybackError.OldServer -> R.string.player_error_old_server
        PlaybackError.Other -> R.string.player_error_other
    },
)

/** The player's round buttons: a wash of the content color on the cover's background. */
@Composable
internal fun playerTint(): Color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = TINT_ALPHA)

/** The player's text and icons on the cover's background. */
@Composable
internal fun playerContent(): Color = MaterialTheme.colorScheme.onPrimaryContainer

private val COMPACT_HEIGHT = 720.dp
private val MAX_COVER = 420.dp
private const val TINT_ALPHA = 0.12f
private const val MUTED_ALPHA = 0.72f
private const val SUBTITLE_ALPHA = 0.8f

@PhonePreviews
@Composable
private fun NowPlayingPreview() {
    DowntifyTheme {
        NowPlayingScreen(
            state = PlayerState(
                track = PreviewData.tracks[1],
                isPlaying = true,
                positionMs = 70_000,
                durationMs = 239_000,
                context = PlaybackContext(PlaybackContextType.Album, "alb-Glass Harbor", "Glass Harbor"),
                quality = StreamQuality.Original,
            ),
            isLiked = true,
            actions = NowPlayingActions(),
        )
    }
}

@PhonePreviews
@Composable
private fun NowPlayingEpisodePreview() {
    DowntifyTheme {
        NowPlayingScreen(
            state = PlayerState(
                episode = PlayingEpisode(7, 1, "The Sweetest Thing", "Radiolab", "", "Podcasts/R/e.mp3"),
                isPlaying = false,
                positionMs = 83_000,
                durationMs = 1_862_000,
                speed = 1.25f,
            ),
            isLiked = false,
            actions = NowPlayingActions(),
        )
    }
}
