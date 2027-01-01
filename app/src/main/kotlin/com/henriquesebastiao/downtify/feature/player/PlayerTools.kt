package com.henriquesebastiao.downtify.feature.player

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.henriquesebastiao.downtify.ui.common.PuffSheet
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.model.formatDuration
import com.henriquesebastiao.downtify.core.player.PlayingStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

data class ArtistCredit(
    val name: String,
    val catalogId: String = "",
    val libraryId: String = "",
    val songTitle: String = "",
)

internal fun artistCredits(track: Track?, stream: PlayingStream?, copy: Track?): List<ArtistCredit> {
    val label = track?.displayArtist ?: stream?.artist ?: return emptyList()
    if (label.isBlank()) return emptyList()
    val raw = stream?.let { runCatching { Json.parseToJsonElement(it.raw) as? JsonObject }.getOrNull() }
    // Finder's artist id belongs to the primary credit only. Library ids use a different namespace.
    val id = (raw?.get("deezer_artist_id") as? JsonPrimitive)?.contentOrNull
        ?.takeIf { it.all { c -> c in '0'..'9' } }.orEmpty()
    val streamed = (raw?.get("artists") as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    val names = (track?.artists ?: streamed).orEmpty().map { it.trim() }.filter { it.isNotBlank() }
        .distinctBy { it.lowercase() }.ifEmpty { listOf(label.trim()) }
    val title = track?.displayTitle ?: stream?.title.orEmpty()
    return names.mapIndexed { index, name ->
        if (index == 0) ArtistCredit(name, id, (track ?: copy)?.artistId.orEmpty(), title)
        else ArtistCredit(name, songTitle = title)
    }
}

@Composable
internal fun ArtistPicker(credits: List<ArtistCredit>, dismiss: () -> Unit, open: (ArtistCredit) -> Unit) {
    PuffSheet(dismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Text(
                stringResource(R.string.library_artists),
                Modifier.padding(start = 12.dp, bottom = 16.dp),
                style = MaterialTheme.typography.titleLarge,
            )
            Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                Column {
                    credits.forEach { credit ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                dismiss()
                                open(credit)
                            }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Icon(painterResource(DowntifyIcons.Artist), null)
                            Text(credit.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Icon(painterResource(DowntifyIcons.ChevronRight), null)
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
internal fun PlayerMenu(
    title: String, artist: String, song: Boolean, lyrics: Boolean, jam: Boolean,
    seconds: Int, actions: NowPlayingActions, dismiss: () -> Unit, timer: () -> Unit, devices: () -> Unit,
) {
    val context = LocalContext.current
    PuffSheet(dismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Column(Modifier.padding(start = 12.dp, bottom = 16.dp, end = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                Column {
                    @Composable
                    fun option(icon: Int, label: Int, run: () -> Unit) {
                        Row(
                            Modifier.fillMaxWidth().clickable { dismiss(); run() }.heightIn(min = 52.dp)
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
                            Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            if (label == R.string.sleep_timer && seconds > 0) Text(formatDuration(seconds.toDouble()))
                        }
                    }
                    option(R.drawable.ic_player_share, R.string.player_share) {
                        val share = Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, listOf(title, artist).filter(String::isNotBlank).joinToString(" - "))
                        context.startActivity(Intent.createChooser(share, null))
                    }
                    if (lyrics) option(DowntifyIcons.Lyrics, R.string.player_lyrics, actions.onOpenLyrics)
                    if (song) option(DowntifyIcons.Queue, R.string.player_queue, actions.onOpenQueue)
                    if (jam) option(DowntifyIcons.Graphic, if (actions.inJam) R.string.open_jam else R.string.start_jam, actions.onJam)
                    option(R.drawable.ic_player_sleep, R.string.sleep_timer, timer)
                    option(currentOutputIcon(), R.string.audio_devices, devices)
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
