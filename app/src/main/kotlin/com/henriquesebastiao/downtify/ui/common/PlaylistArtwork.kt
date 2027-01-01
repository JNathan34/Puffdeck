package com.henriquesebastiao.downtify.ui.common

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

@Composable
internal fun PlaylistArtwork(ids: List<String>, cover: String?, shape: Shape, modifier: Modifier, size: Int) {
    val covers = LocalCoverUrls.current
    val tiles = ids.mapNotNull { covers.track(it, if (ids.size == 1) size else size.coerceAtMost(300)) }
    CollectionArtwork(cover, tiles, shape, modifier, DowntifyIcons.Playlist)
}

/** Use the provider or user cover first. Only load tile images if that cover is absent or fails. */
@Composable
internal fun CollectionArtwork(
    cover: String?,
    tiles: List<String>,
    shape: Shape,
    modifier: Modifier,
    placeholder: Int,
) {
    var failed by remember(cover) { mutableStateOf(false) }
    val images = remember(tiles) { tiles.filter { it.isNotBlank() }.distinct().take(4) }
    if (!cover.isNullOrBlank() && !failed) {
        Artwork(
            url = cover, contentDescription = null, shape = shape, modifier = modifier,
            placeholderIcon = placeholder, onError = { failed = true },
        )
        return
    }
    if (images.size < 2) {
        Artwork(
            url = images.firstOrNull(), contentDescription = null, shape = shape, modifier = modifier,
            placeholderIcon = placeholder,
        )
        return
    }
    Row(modifier.clip(shape)) {
        repeat(2) { col ->
            Column(Modifier.weight(1f).fillMaxHeight()) {
                val rows = when (images.size) {
                    2 -> listOf(col)
                    3 -> if (col == 0) listOf(0) else listOf(1, 2)
                    else -> listOf(col, col + 2)
                }
                for (index in rows) {
                    Artwork(
                        url = images[index], contentDescription = null, shape = RectangleShape,
                        placeholderIcon = placeholder, modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                }
            }
        }
    }
}
