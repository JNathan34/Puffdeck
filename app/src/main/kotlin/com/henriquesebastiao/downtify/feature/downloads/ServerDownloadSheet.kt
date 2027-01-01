package com.henriquesebastiao.downtify.feature.downloads

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.data.library.SyncStatus
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.core.designsystem.component.CircleButton
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.model.ServerJob
import com.henriquesebastiao.downtify.core.model.ServerJobStatus
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.model.formatDuration
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import com.henriquesebastiao.downtify.ui.common.PuffSheet

/** A queue song ID belongs to the provider, not to the synced library. */
internal fun LibrarySnapshot.downloadedTrack(job: ServerJob): Track? {
    if (job.status != ServerJobStatus.Done) return null
    if (job.filename.isNotBlank()) return tracks.firstOrNull { it.file == job.filename }
    // Older servers can omit the filename. Never play an arbitrary edition or namesake.
    if (job.title.isBlank() || job.artist.isBlank()) return null
    return tracks.asSequence().filter {
        it.displayTitle.equals(job.title.trim(), ignoreCase = true) &&
            it.displayArtist.equals(job.artist.trim(), ignoreCase = true) &&
            (job.album.isBlank() || it.album.equals(job.album.trim(), ignoreCase = true))
    }.singleOrNull()
}

@Composable
internal fun ServerDownloadSheet(
    job: ServerJob,
    library: LibrarySnapshot?,
    syncStatus: SyncStatus,
    onRefresh: () -> Unit,
    onPlay: (Track) -> Unit,
    onAlbum: (String) -> Unit,
    onArtist: (String) -> Unit,
    dismiss: () -> Unit,
) {
    val track = remember(library, job) { library?.downloadedTrack(job) }
    val cover = LocalCoverUrls.current.track(track?.takeIf { it.hasCover }?.id)
        ?: job.coverUrl.ifBlank { null }
    val details = listOfNotNull(
        (track?.album?.takeIf { it.isNotBlank() } ?: job.album).takeIf { it.isNotBlank() },
        track?.duration?.takeIf { it > 0 }?.let(::formatDuration),
    ).joinToString(" · ")
    PuffSheet(dismiss) {
        val colors = MaterialTheme.colorScheme
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val status = if (job.status == ServerJobStatus.Done && track == null) {
                    stringResource(R.string.downloads_downloaded)
                } else jobStatus(job)
                Text(
                    status, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                    color = when (job.status) {
                        ServerJobStatus.Done -> colors.primary
                        ServerJobStatus.Error -> colors.error
                        else -> colors.onSurfaceVariant
                    },
                )
                CircleButton(DowntifyIcons.Close, stringResource(R.string.action_close), dismiss)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Artwork(cover, null, Modifier.size(68.dp), RoundedCornerShape(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(track?.displayTitle ?: job.title, style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold)
                    Text(track?.displayArtist ?: job.artist, style = MaterialTheme.typography.bodyMedium)
                    if (details.isNotBlank()) Text(details, style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant)
                }
            }

            if (track != null) {
                Button(
                    onClick = { onPlay(track) },
                    modifier = Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Icon(painterResource(DowntifyIcons.Play), null, Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.player_play))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (track.albumId.isNotBlank()) {
                        FilledTonalButton(onClick = { onAlbum(track.albumId) }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.track_go_to_album), textAlign = TextAlign.Center)
                        }
                    }
                    if (track.artistId.isNotBlank()) {
                        FilledTonalButton(onClick = { onArtist(track.artistId) }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.track_go_to_artist), textAlign = TextAlign.Center)
                        }
                    }
                }
            } else if (job.status == ServerJobStatus.Done) {
                if (library == null || syncStatus == SyncStatus.Syncing) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 16.dp))
                } else {
                    val message = if (syncStatus is SyncStatus.Failed) R.string.download_sync_failed
                        else R.string.download_not_matched
                    Text(stringResource(message), Modifier.padding(top = 8.dp), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    FilledTonalButton(onClick = onRefresh) { Text(stringResource(R.string.download_refresh_library)) }
                }
            } else if (job.status == ServerJobStatus.Downloading) {
                LinearProgressIndicator(progress = { job.progress / 100f },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp))
            }
        }
    }
}
