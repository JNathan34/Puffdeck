package com.henriquesebastiao.downtify.feature.share

import android.net.Uri
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.session.ServerRepository
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.Person
import com.henriquesebastiao.downtify.core.network.SocialCommand
import com.henriquesebastiao.downtify.core.network.dto.PlaylistSharing
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.feature.collection.CollectionUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

internal val LocalShare = staticCompositionLocalOf<(MusicShare) -> Unit> { {} }

internal enum class ShareKind(val label: String) {
    Song("Song"), Album("Album"), Playlist("Playlist"), Episode("Podcast"), Look("Theme"),
}

internal data class MusicShare(
    val kind: ShareKind,
    val id: String,
    val title: String,
    val detail: String,
    val coverId: String? = null,
    val coverUrl: String? = null,
    val collection: CollectionUiState? = null,
    val videoId: String? = null,
    val catalogUrl: String? = null,
) {
    fun link(baseUrl: String): String {
        if (catalogUrl != null) return catalogUrl
        val builder = Uri.parse(baseUrl).buildUpon().clearQuery().fragment(null)
        return when (kind) {
            ShareKind.Look -> return id
            ShareKind.Song -> if (videoId != null) {
                Uri.parse("https://music.youtube.com/watch").buildUpon().appendQueryParameter("v", videoId)
            } else builder.appendEncodedPath("library/tracks").appendQueryParameter("track", id)
            ShareKind.Album -> builder.appendEncodedPath("library/album")
                .appendQueryParameter("artist", detail).appendQueryParameter("title", title)
                .appendQueryParameter("albumId", id)
            ShareKind.Playlist -> builder.appendEncodedPath("library/playlist").appendQueryParameter("name", id)
            ShareKind.Episode -> builder.appendEncodedPath("podcasts/show").appendQueryParameter("id", id)
        }.build().toString()
    }

    fun text(baseUrl: String) = if (kind == ShareKind.Look) id else
        listOf(title, detail).filter(String::isNotBlank).joinToString(" — ") + "\n" + link(baseUrl)

    companion object {
        fun look(look: com.henriquesebastiao.downtify.core.data.settings.Look, name: String) =
            MusicShare(ShareKind.Look, look.shareCode(), name, "Simply Sound")

        fun song(track: Track) = MusicShare(
            ShareKind.Song, track.id, track.displayTitle, track.displayArtist, track.id.takeIf { track.hasCover },
        )

        fun collection(state: CollectionUiState): MusicShare {
            val list = state.playlist
            return if (list == null) {
                MusicShare(ShareKind.Album, state.tracks.firstOrNull()?.albumId.orEmpty(), state.title,
                    state.artist, state.coverTrackId)
            } else {
                MusicShare(ShareKind.Playlist, list.name, list.title,
                    if (state.tracks.size == 1) "1 song" else state.tracks.size.toString() + " songs", collection = state)
            }
        }
    }
}

internal fun recentFriends(people: List<Person>, query: String = ""): List<Person> {
    val term = query.trim().removePrefix("@")
    return people.filter {
        it.state == "friend" && (it.name.contains(term, true) || it.handle.contains(term, true))
    }.sortedByDescending { it.latest }
}

internal class ShareProblem(message: String) : Exception(message)

@HiltViewModel
internal class ShareViewModel @Inject constructor(
    private val server: ServerRepository,
    private val factory: ApiFactory,
    private val library: LibraryRepository,
) : ViewModel() {
    val session = server.session

    suspend fun friends(owner: Session) = recentFriends(
        factory.puffdeck(owner.baseUrl).command(SocialCommand("friends")).people,
    )

    suspend fun send(owner: Session, item: MusicShare, person: Person) {
        check(owner == session.value && person.state == "friend")
        val api = factory.puffdeck(owner.baseUrl)
        if (item.kind == ShareKind.Song && item.videoId == null && item.catalogUrl == null) {
            api.command(SocialCommand("send", peer = person.id, track = item.id))
            return
        }
        // Grant a playlist only to the chosen friend. Copying or sharing a URL never changes access.
        var granted = false
        if (item.kind == ShareKind.Playlist && item.catalogUrl == null) {
            val info = library.playlistDetails(item.id)
            if (info.visibility != "public" && info.sharedWith.none { it.equals(person.handle, true) }) {
                if (!info.mine) throw ShareProblem("Only the playlist owner can give this friend access.")
                val friend = friends(owner).singleOrNull { it.id == person.id && it.handle.isNotBlank() }
                    ?: throw ShareProblem("This friend is no longer available.")
                check(owner == session.value)
                library.sharePlaylist(PlaylistSharing(item.id, "shared", info.sharedWith + friend.handle))
                granted = true
            }
        }
        check(owner == session.value)
        try {
            api.command(SocialCommand("message", peer = person.id, text = item.text(owner.baseUrl)))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (granted) throw ShareProblem("Playlist access granted. Couldn’t confirm the chat message.")
            throw error
        }
    }
}

// Only route trusted, same-server collection links into the local library.
internal data class SharedCollection(val playlist: Boolean, val id: String)
internal val LocalOpenCollection = staticCompositionLocalOf<(SharedCollection) -> Unit> { {} }
internal val LocalShareServer = staticCompositionLocalOf { "" }

internal fun sharedCollection(text: String, server: String): SharedCollection? {
    val link = text.substringAfterLast('\n')
    if (server.isBlank() || !link.startsWith(server + "/library/")) return null
    val uri = Uri.parse(link)
    val playlist = when (link.substringBefore('?')) {
        server + "/library/playlist" -> true
        server + "/library/album" -> false
        else -> return null
    }
    val id = uri.getQueryParameter(if (playlist) "name" else "albumId")?.takeIf { it.isNotBlank() } ?: return null
    return SharedCollection(playlist, id)
}
