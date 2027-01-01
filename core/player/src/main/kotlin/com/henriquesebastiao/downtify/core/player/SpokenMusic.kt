package com.henriquesebastiao.downtify.core.player

import com.henriquesebastiao.downtify.core.model.PlaybackContext
import com.henriquesebastiao.downtify.core.model.PlaybackContextType
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.core.model.Track
import java.text.Normalizer
import java.util.Locale

internal const val MAX_MUSIC_REQUEST = 512

private val marks = Regex("\\p{M}+")
private val separators = Regex("[^\\p{L}\\p{N}]+")
private val prefix = Regex("^(?:(?:the|my) )?(song|track|playlist|album|artist|(?:music|songs|tracks|something) by)(?: |$)")
private val playlistExtension = Regex("(?i)\\.m3u8?$")

private fun words(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
    .lowercase(Locale.ROOT).replace(marks, "").replace("’", "").replace("'", "")
    .replace("&", " and ").replace(separators, " ").trim()

/**
 * Resolve a final utterance against one library snapshot. Compare full titles before
 * interpreting "by", which can be part of a song title or an artist's name.
 */
internal fun CarLibrary.spokenMusic(text: String, androidSearch: Boolean = false): MusicPlaylist? {
    if (text.isBlank() || text.length > MAX_MUSIC_REQUEST) return null
    val raw = words(text).removeSuffix(" on simply sound")
    val request = raw.removePrefix("play ")
    if (request.isBlank() || raw == "play" || request.startsWith("station ")) return null
    val qualifier = prefix.find(request)
    val kind = when (qualifier?.groupValues?.get(1)) {
        "song", "track" -> PlaybackContextType.Songs
        "playlist" -> PlaybackContextType.Playlist
        "album" -> PlaybackContextType.Album
        null -> null
        else -> PlaybackContextType.Artist
    }
    val name = request.removePrefix(qualifier?.value.orEmpty())
    if (name.isBlank()) return null
    val matches = mutableListOf<MusicPlaylist>()
    fun match(type: PlaybackContextType, id: String, title: String, tracks: List<Track>) {
        matches += MusicPlaylist(PlaybackContext(type, id, title), tracks)
    }

    if (kind == null || kind == PlaybackContextType.Songs) {
        for (track in snapshot.tracks) {
            val title = words(track.displayTitle)
            if (title == name || (name.startsWith("$title by ") && track.hasArtist(name.removePrefix("$title by ")))) {
                match(PlaybackContextType.Songs, track.id, track.displayTitle, listOf(track))
                if (matches.size > 1) return null
            }
        }
    }
    if (kind == null || kind == PlaybackContextType.Artist) {
        snapshot.artists.filter { words(it.name) == name }.forEach {
            match(PlaybackContextType.Artist, it.id, it.name, it.tracks)
        }
    }
    if (kind == null || kind == PlaybackContextType.Album) {
        for (album in snapshot.albums) {
            val title = words(album.title)
            if (title == name || (name.startsWith("$title by ") && words(album.artist) == name.removePrefix("$title by "))) {
                // A single often has an identically named one-track release. Both select the same song.
                val song = matches.singleOrNull()
                if (song?.context?.type == PlaybackContextType.Songs && song.tracks == album.tracks) continue
                match(PlaybackContextType.Album, album.id, album.title, album.tracks)
            }
        }
    }
    if (kind == null || kind == PlaybackContextType.Playlist) {
        if (name == "liked songs") match(PlaybackContextType.Liked, "", "Liked songs", snapshot.tracks(likedIds))
        playlists.filter { !it.liked && it.spokenName() == name }.forEach {
            match(PlaybackContextType.Playlist, it.name, it.title, snapshot.tracks(it.trackIds))
        }
    }

    // Some Android assistants send a partial library search rather than a named request.
    // Never use that fallback for a transcript, a qualified request or an ambiguous result.
    if (matches.isEmpty() && androidSearch && raw == request && kind == null && " by " !in name) {
        val track = search(text).mapNotNull { it.track }.singleOrNull() ?: return null
        match(PlaybackContextType.Songs, track.id, track.displayTitle, listOf(track))
    }
    return matches.singleOrNull()?.takeIf { it.tracks.isNotEmpty() }
}

private fun Track.hasArtist(name: String): Boolean =
    words(displayArtist) == name || artists.any { words(it) == name }

private fun Playlist.spokenName(): String = words(title.replace(playlistExtension, ""))
