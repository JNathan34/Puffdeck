package com.henriquesebastiao.downtify.feature.search

import android.content.ContentResolver
import android.content.ContentUris
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.henriquesebastiao.downtify.core.model.DeviceTrack
import java.text.Normalizer
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class PhoneSong(
    val uri: Uri, val filename: String, val title: String = "", val artist: String = "",
    val album: String = "", val durationMs: Long = 0,
)
internal data class AudioMatch(val track: DeviceTrack, val song: PhoneSong)

private val nonLetters = Regex("[^\\p{L}\\p{N}]+")
private val marks = Regex("\\p{M}+")
private val numberPrefix = Regex("^\\s*\\d{1,3}(?:\\s*[-._]\\s*|\\s+)")
private val extension = Regex("(?i)\\.(mp3|flac|m4a|wav|ogg|opus)$")
private fun String.key() = Normalizer.normalize(this, Normalizer.Form.NFKD)
    .replace(marks, "").lowercase().replace(nonLetters, " ").trim()
private fun String.stems(): Set<String> {
    val base = replace(extension, "")
    return setOf(base.key(), base.replaceFirst(numberPrefix, "").key()) - ""
}

// Index once, then compare only exact titles or artist/title combinations.
// Never assign based on picker order, track number alone or a partial title.
internal fun matchAudio(tracks: List<DeviceTrack>, candidates: List<PhoneSong>): List<AudioMatch> {
    val index = mutableMapOf<String, MutableList<PhoneSong>>()
    for (file in candidates.distinctBy { it.uri }) {
        for (key in file.filename.stems() + file.title.stems()) index.getOrPut(key) { mutableListOf() }.add(file)
    }
    val matches = tracks.mapNotNull { track ->
        val title = track.title.replace(extension, "").key()
        if (title.isEmpty()) return@mapNotNull null
        val artist = track.artist.key()
        val keys = setOf(title, (artist + " " + title).trim(), (title + " " + artist).trim())
        val ranked = keys.flatMap { index[it].orEmpty() }.distinctBy { it.uri }.mapNotNull score@{ file ->
            val performer = file.artist.takeUnless { it == "<unknown>" }.orEmpty().key()
            if (artist.isNotEmpty() && performer.isNotEmpty() && artist != performer) return@score null
            val timed = track.durationMs > 0 && file.durationMs > 0
            if (timed && abs(track.durationMs - file.durationMs) > 2500) return@score null
            val artistMatch = artist.isNotEmpty() && (artist == performer ||
                file.filename.stems().any { it != title && it in keys })
            val albumMatch = track.album.isNotBlank() && track.album.key() == file.album.key()
            val score = (if (artistMatch) 4 else 0) + (if (timed) 2 else 0) + (if (albumMatch) 1 else 0)
            file to score
        }
        val best = ranked.maxOfOrNull { it.second } ?: return@mapNotNull null
        ranked.singleOrNull { it.second == best }?.first?.let { AudioMatch(track, it) }
    }
    val uses = matches.groupingBy { it.song.uri }.eachCount()
    return matches.filter { uses[it.song.uri] == 1 }
}

internal suspend fun findPhoneSongs(resolver: ContentResolver, tracks: List<DeviceTrack>) = withContext(Dispatchers.IO) {
    val audio = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    val columns = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME,
        MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
        MediaStore.Audio.Media.DURATION)
    val songs = mutableListOf<PhoneSong>()
    val filter = "is_music != 0 AND is_ringtone = 0 AND is_alarm = 0 AND is_notification = 0 AND _size BETWEEN 1 AND 100663296"
    resolver.query(audio, columns, filter, null, null)?.use { rows ->
        while (rows.moveToNext()) {
            ensureActive()
            val filename = rows.getString(1) ?: continue
            if (!extension.containsMatchIn(filename)) continue
            songs.add(PhoneSong(ContentUris.withAppendedId(audio, rows.getLong(0)), filename,
                rows.getString(2).orEmpty(), rows.getString(3).orEmpty(), rows.getString(4).orEmpty(), rows.getLong(5)))
        }
    }
    matchAudio(tracks, songs)
}

// The system document picker also covers cloud providers and unindexed folders.
internal suspend fun matchPickedSongs(resolver: ContentResolver, tracks: List<DeviceTrack>, files: List<Uri>) =
    withContext(Dispatchers.IO) {
        val songs = files.distinct().mapNotNull { uri ->
            ensureActive()
            if (uri.scheme != ContentResolver.SCHEME_CONTENT) return@mapNotNull null
            val name = runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
            }.getOrNull() ?: return@mapNotNull null
            runCatching {
                val reader = MediaMetadataRetriever()
                try {
                    resolver.openAssetFileDescriptor(uri, "r")?.use { fd ->
                        if (fd.declaredLength < 0) reader.setDataSource(fd.fileDescriptor)
                        else reader.setDataSource(fd.fileDescriptor, fd.startOffset, fd.declaredLength)
                    }
                    PhoneSong(uri, name, reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty(),
                        reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty(),
                        reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty(),
                        reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0)
                } finally {
                    reader.release()
                }
            }.getOrElse { PhoneSong(uri, name) }
        }
        matchAudio(tracks, songs)
    }
