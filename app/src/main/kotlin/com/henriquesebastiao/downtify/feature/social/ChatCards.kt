package com.henriquesebastiao.downtify.feature.social

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.ServerUrls
import com.henriquesebastiao.downtify.feature.share.SharedCollection
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import com.henriquesebastiao.downtify.ui.common.CollectionArtwork
import com.henriquesebastiao.downtify.ui.common.mosaicIds

internal val LocalChatCovered = compositionLocalOf { false }

internal enum class ChatColour(val bubble: Color, private val accent: Color) {
    Default(Color.Unspecified, Color.Unspecified),
    Mint(Color(0xFF00513C), Color(0xFF27DB93)),
    Ocean(Color(0xFF104667), Color(0xFF50B8FF)),
    Violet(Color(0xFF483472), Color(0xFFAF8EFF)),
    Rose(Color(0xFF6D273F), Color(0xFFFF7FA6)),
    Amber(Color(0xFF653D0D), Color(0xFFFFBA52));

    val key get() = name.lowercase()
    @Composable fun tint() = if (this == Default) MaterialTheme.colorScheme.primary else accent

    companion object {
        fun parse(key: String) = entries.find { it.key == key } ?: Default
    }
}

@Composable
internal fun ChatColourMenu(
    theme: ChatColour?, expanded: Boolean, enabled: Boolean,
    show: (Boolean) -> Unit, studio: () -> Unit = {}, choose: (ChatColour) -> Unit,
) {
    Box {
        IconButton({ show(true) }, enabled = enabled) {
            Icon(painterResource(DowntifyIcons.MoreVert), "Customise chat")
        }
        DropdownMenu(expanded, { show(false) }, shape = RoundedCornerShape(22.dp)) {
            DropdownMenuItem(
                text = { Text("Chat studio", style = MaterialTheme.typography.titleMedium) },
                trailingIcon = { Icon(painterResource(DowntifyIcons.ChevronRight), null) },
                onClick = { show(false); studio() },
            )
            HorizontalDivider()
            Text("Quick colours", Modifier.padding(16.dp, 6.dp), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            ChatColour.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.name) },
                    leadingIcon = { Box(Modifier.size(22.dp).background(option.tint(), CircleShape)) },
                    trailingIcon = {
                        if (theme == option) Icon(painterResource(DowntifyIcons.Check), "Selected", Modifier.size(18.dp))
                    },
                    onClick = { show(false); choose(option) },
                )
            }
        }
    }
}

private val CoverShape = RoundedCornerShape(12.dp)

@Composable
internal fun SharedCollectionCard(
    shared: SharedCollection, body: String, playlist: Playlist?, tracks: Map<String, Track>,
) {
    val covers = LocalCoverUrls.current
    val label = body.substringBeforeLast('\n', "")
    val fallback = label.substringBefore(" — ").ifBlank { shared.id }
    if (shared.playlist) {
        val list = playlist ?: Playlist(shared.id, false, "", emptyList())
        val tiles = remember(list, tracks) { mosaicIds(list, list.trackIds.asSequence().mapNotNull(tracks::get)) }
        val size = list.trackIds.size
        val detail = if (size == 0) label.substringAfter(" — ", "Open playlist")
            else if (size == 1) "1 song" else size.toString() + " songs"
        MusicCard("Playlist", playlist?.title ?: fallback, detail, false) { modifier ->
            val cover = covers.playlist(list, null)
            val images = tiles.mapNotNull { covers.track(it, ServerUrls.COVER_SMALL) }
            if (cover == null && images.isEmpty()) RecordSleeve(modifier, list.title)
            else CollectionArtwork(cover, images, CoverShape, modifier, DowntifyIcons.Playlist)
        }
    } else {
        val album = remember(shared.id, tracks) {
            tracks.values.firstOrNull { it.albumId == shared.id && it.hasCover }
        }
        MusicCard("Album", album?.album?.ifBlank { fallback } ?: fallback,
            label.substringAfter(" — ", album?.displayArtist ?: "Open album"), false) { modifier ->
            TrackCover(covers.track(album?.id), fallback, modifier)
        }
    }
}

@Composable
internal fun SharedSongCard(track: Track?, playing: Boolean = false) {
    MusicCard("Song", track?.displayTitle ?: "Song unavailable", track?.displayArtist ?: "Outside your library",
        true, available = track != null, playing = playing) { modifier ->
        TrackCover(LocalCoverUrls.current.track(track?.takeIf { it.hasCover }?.id), track?.displayTitle.orEmpty(), modifier)
    }
}

@Composable
private fun TrackCover(url: String?, title: String, modifier: Modifier) {
    var failed by remember(url) { mutableStateOf(false) }
    if (url == null || failed) RecordSleeve(modifier, title)
    else Artwork(url, null, modifier, shape = CoverShape, onError = { failed = true })
}

// A title-specific sleeve for music without artwork, including offline shares.
@Composable
private fun RecordSleeve(modifier: Modifier, title: String) {
    val hue = (title.hashCode() and 0xffff) % 360f
    val ink = Color.hsv(hue, .62f, .94f)
    val edge = Color.hsv((hue + 65f) % 360f, .88f, .45f)
    Canvas(modifier.clip(CoverShape).background(Brush.linearGradient(listOf(ink, edge)))) {
        val radius = size.minDimension * .48f
        val origin = Offset(size.width * .64f, size.height * .63f)
        drawCircle(Color(0xF015141D), radius, origin)
        repeat(6) { i ->
            drawCircle(Color.White.copy(alpha = .11f), radius * (.43f + .09f * i), origin,
                style = Stroke(.7.dp.toPx()))
        }
        drawCircle(ink, radius * .32f, origin)
        drawCircle(Color(0xFF18151A), radius * .064f, origin)
    }
}

@Composable
private fun MusicCard(
    kind: String, title: String, subtitle: String, song: Boolean, available: Boolean = true, playing: Boolean = false,
    art: @Composable (Modifier) -> Unit,
) {
    val ink = LocalContentColor.current
    Row(Modifier.width(262.dp).padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        art(Modifier.size(72.dp).semantics { contentDescription = title + " cover" })
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(kind.uppercase(), style = MaterialTheme.typography.labelSmall, color = ink.copy(alpha = .72f))
            Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ink.copy(alpha = .8f),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (available) Box(Modifier.size(31.dp).background(ink.copy(alpha = .14f), CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(painterResource(if (playing) DowntifyIcons.Pause else if (song) DowntifyIcons.Play else DowntifyIcons.ChevronRight),
                if (playing) "Pause song" else if (song) "Play song" else "Open " + kind.lowercase(), Modifier.size(19.dp))
        }
    }
}
