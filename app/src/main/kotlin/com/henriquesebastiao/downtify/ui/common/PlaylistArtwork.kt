package com.henriquesebastiao.downtify.ui.common

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.core.model.Track

internal fun mosaicIds(playlist: Playlist, songs: Sequence<Track>): List<String> {
    if (playlist.cover.startsWith("photo:")) return emptyList()
    return songs.filter { it.hasCover }.distinctBy {
        it.albumId.ifBlank { if (it.album.isBlank()) it.id else it.albumArtist + "/" + it.album }
    }.take(4).map { it.id }.toList()
}

/** Clip the group once. Interior seams are square even when the outer frame is rounded. */
@Composable
internal fun PlaylistArtwork(ids: List<String>, fallback: String?, shape: Shape, modifier: Modifier, size: Int) {
    val covers = LocalCoverUrls.current
    @Composable
    fun tile(url: String?, area: Modifier) {
        Artwork(url = url, contentDescription = null, shape = RectangleShape,
            placeholderIcon = DowntifyIcons.Playlist, modifier = area)
    }
    Row(modifier.clip(shape)) {
        if (ids.size <= 1) {
            tile(ids.firstOrNull()?.let { covers.track(it, size) } ?: fallback, Modifier.fillMaxSize())
        } else {
            repeat(2) { col ->
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    val rows = when (ids.size) {
                        2 -> listOf(col)
                        3 -> if (col == 0) listOf(0) else listOf(1, 2)
                        else -> listOf(col, col + 2)
                    }
                    for (index in rows) {
                        tile(covers.track(ids[index], size.coerceAtMost(300)), Modifier.fillMaxWidth().weight(1f))
                    }
                }
            }
        }
    }
}
