package com.henriquesebastiao.downtify.core.network.dto

import com.henriquesebastiao.downtify.core.model.Capabilities
import com.henriquesebastiao.downtify.core.model.LibraryPage
import com.henriquesebastiao.downtify.core.model.LrcParser
import com.henriquesebastiao.downtify.core.model.Lyrics
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.core.model.ServerInfo
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.model.Transcoding
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Wire shapes of the mobile client contract (api_version 1). Unknown fields are
// ignored and missing ones take the defaults below, so additions on the server
// side never break the app.

@Serializable
data class ServerInfoDto(
    @SerialName("server_id") val serverId: String = "",
    val name: String = "",
    val product: String = "",
    val version: String = "",
    @SerialName("api_version") val apiVersion: Int = 0,
    @SerialName("require_sign_in") val requireSignIn: Boolean = false,
    val capabilities: CapabilitiesDto = CapabilitiesDto(),
) {
    fun toModel() = ServerInfo(serverId, name, product, version, apiVersion, requireSignIn, capabilities.toModel())

    companion object {
        fun from(info: ServerInfo) = ServerInfoDto(
            serverId = info.serverId,
            name = info.name,
            product = info.product,
            version = info.version,
            apiVersion = info.apiVersion,
            requireSignIn = info.requireSignIn,
            capabilities = info.capabilities.let { c ->
                CapabilitiesDto(
                    transcoding = TranscodingDto(
                        c.transcoding.available,
                        c.transcoding.formats,
                        c.transcoding.bitrates,
                    ),
                    signedUrls = c.signedUrls,
                    pairing = c.pairing,
                    podcasts = c.podcasts,
                    discover = c.discover,
                    lyrics = c.lyrics,
                    librarySync = c.librarySync,
                    passwordSignIn = c.passwordSignIn,
                    accountRequests = c.accountRequests,
                    passwordReset = c.passwordReset,
                )
            },
        )
    }
}

@Serializable
data class CapabilitiesDto(
    val transcoding: TranscodingDto = TranscodingDto(),
    @SerialName("signed_urls") val signedUrls: Boolean = false,
    val pairing: Boolean = false,
    val podcasts: Boolean = false,
    val discover: Boolean = false,
    val lyrics: Boolean = false,
    @SerialName("library_sync") val librarySync: Boolean = false,
    /** Missing on servers older than `POST /api/auth/token`, and false while sign-in is turned off. */
    @SerialName("password_sign_in") val passwordSignIn: Boolean = false,
    @SerialName("account_requests") val accountRequests: Boolean = false,
    /** Only queried on an error. Older servers and standalone companions omit this flag. */
    val social: Boolean? = null,
    @SerialName("password_reset") val passwordReset: Boolean = false,
) {
    fun toModel() = Capabilities(
        transcoding.toModel(),
        signedUrls,
        pairing,
        podcasts,
        discover,
        lyrics,
        librarySync,
        passwordSignIn,
        accountRequests,
        passwordReset,
    )
}

@Serializable
data class TranscodingDto(
    val available: Boolean = false,
    val formats: List<String> = emptyList(),
    val bitrates: List<Int> = emptyList(),
) {
    fun toModel() = Transcoding(available, formats, bitrates)
}

@Serializable
data class SignInRequest(
    val username: String,
    val password: String,
    @SerialName("device_name") val deviceName: String,
    val platform: String = "android",
)

@Serializable
data class AccountRequest(
    val username: String, val email: String, val password: String, val code: String,
)
@Serializable
data class SignupUsername(val username: String)
@Serializable
data class SignupAvailability(val available: Boolean)
@Serializable
data class SignupEmail(val username: String, val email: String)
@Serializable
data class SignupCodeResponse(val accepted: Boolean)
@Serializable
data class Approval(val pending: Boolean)

@Serializable
data class ResetRequest(val email: String)

@Serializable
data class BrowserLoginRequest(val scan: String, val action: String)

@Serializable
data class BrowserLoginReply(
    val device: String = "",
    val country: String = "",
    val zone: String = "",
    val number: String = "",
    val seconds: Int = 0,
    val state: String = "",
)

@Serializable
data class ResetConfirmation(val email: String, val code: String, val password: String)
@Serializable
data class ResetResponse(val accepted: Boolean = false, val reset: Boolean = false)

@Serializable
data class SignInResponse(
    val token: String,
    val device: DeviceDto,
    val server: PairedServerDto = PairedServerDto(),
    /** Who showed the code or signed in (servers with accounts, 3.2+); the device belongs to them. */
    val user: UserDto? = null,
    val accountId: Long = 0,
)

@Serializable
data class UserDto(val username: String = "", val role: String = "", val id: Long = 0)

/** `POST /api/stream/prefetch`: warm the server's stream cache for a video. */
@Serializable
data class PrefetchRequestDto(@SerialName("video_id") val videoId: String)

/** `GET /api/me`. */
@Serializable
data class MeResponse(val user: UserDto? = null)

/** `POST /api/activity/playback`: what this player is doing, for the admins' Activity page. */
@Serializable
data class PlaybackActivityRequest(
    val player: String,
    val state: String,
    val track: ActivityTrackDto = ActivityTrackDto(),
    val position: Int = 0,
)

/** Empty (`{}`) with `stopped`. */
@Serializable
data class ActivityTrackDto(
    @SerialName("track_id") val trackId: String? = null,
    /** A podcast episode's library path, for what has no track id. */
    val file: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val duration: Int? = null,
)

@Serializable
data class DeviceDto(val id: String = "", val name: String = "")

@Serializable
data class PairedServerDto(@SerialName("server_id") val serverId: String = "", val name: String = "")

@Serializable
data class AuthStatusDto(
    @SerialName("require_sign_in") val requireSignIn: Boolean = false,
    @SerialName("signed_in") val signedIn: Boolean = false,
    val via: String? = null,
    val device: DeviceDto? = null,
)

@Serializable
data class LibraryPageDto(
    val cursor: Long = 0,
    val full: Boolean = false,
    val tracks: List<TrackDto> = emptyList(),
    val deleted: List<String> = emptyList(),
) {
    fun toModel() = LibraryPage(cursor, full, tracks.map { it.toModel() }, deleted)
}

@Serializable
data class TrackDto(
    val id: String,
    val file: String = "",
    val title: String = "",
    val artist: String = "",
    val artists: List<String> = emptyList(),
    val album: String = "",
    @SerialName("album_artist") val albumArtist: String = "",
    @SerialName("album_id") val albumId: String = "",
    @SerialName("artist_id") val artistId: String = "",
    @SerialName("track_number") val trackNumber: Int = 0,
    val year: String = "",
    val duration: Double = 0.0,
    val codec: String = "",
    val bitrate: Int = 0,
    @SerialName("sample_rate") val sampleRate: Int = 0,
    val channels: Int = 0,
    val size: Long = 0,
    val added: Long = 0,
    @SerialName("has_cover") val hasCover: Boolean = false,
    val playlists: List<String> = emptyList(),
) {
    fun toModel() = Track(
        id = id,
        file = file,
        title = title,
        artist = artist,
        artists = artists,
        album = album,
        albumArtist = albumArtist,
        albumId = albumId,
        artistId = artistId,
        trackNumber = trackNumber,
        year = year,
        duration = duration,
        codec = codec,
        bitrate = bitrate,
        sampleRate = sampleRate,
        channels = channels,
        size = size,
        added = added,
        hasCover = hasCover,
        playlists = playlists,
    )
}

@Serializable
data class CreatePlaylistRequest(val name: String)

@Serializable
data class AddPlaylistTracksRequest(val name: String, val add: List<String>)

@Serializable
data class PlaylistTitle(val name: String, @SerialName("new_name") val title: String)

@Serializable
data class PlaylistAudience(val enabled: Boolean, val usernames: List<String>)

@Serializable
data class PlaylistSharing(
    val name: String,
    val visibility: String,
    @SerialName("shared_with") val users: List<String>,
)

@Serializable
data class PlaylistBatchesDto(val playlists: List<PlaylistBatchDto> = emptyList())

@Serializable
data class PlaylistBatchDto(
    @SerialName("playlist_name") val name: String = "",
    @SerialName("downloaded_count") val downloaded: Int = 0,
    @SerialName("expected_count") val expected: Int = 0,
    @SerialName("active_in_queue") val active: Int = 0,
)

@Serializable
data class PlaylistDto(
    val name: String,
    val liked: Boolean = false,
    val count: Int = 0,
    val cover: String = "",
    @SerialName("track_ids") val trackIds: List<String> = emptyList(),
    val favorite: Boolean? = null,
    @SerialName("display_name") val displayName: String = "",
    @SerialName("can_edit_tracks") val canEditTracks: Boolean = false,
    val manual: Boolean = false,
    val mine: Boolean = false,
    val visibility: String = "private",
    @SerialName("shared_with") val sharedWith: List<String> = emptyList(),
    @SerialName("custom_cover") val customCover: String = "",
) {
    // Keep the photo version with the existing offline cover reference, never a server address or token.
    val coverRef: String get() = when {
        customCover.isNotBlank() -> "photo:$customCover"
        else -> cover
    }
    fun toModel() = Playlist(name, liked, coverRef, trackIds, favorite == true, displayName, favorite != null)
}

@Serializable
data class PlaylistFavoriteRequest(val name: String, val favorite: Boolean)

@Serializable
data class PlaylistFavoriteResponse(val name: String = "", val favorite: Boolean = false)

@Serializable
data class LikesDto(@SerialName("track_ids") val trackIds: List<String> = emptyList())

@Serializable
data class LikeRequest(@SerialName("track_id") val trackId: String, val liked: Boolean)

@Serializable
data class LikeResponse(@SerialName("track_id") val trackId: String = "", val liked: Boolean = false)

@Serializable
data class LyricsDto(
    val synced: String = "",
    val plain: String = "",
    @SerialName("auto_timed") val autoTimed: Boolean = false,
) {
    fun toModel() = Lyrics(if (synced.isBlank()) emptyList() else LrcParser.parse(synced), plain, autoTimed)
}

@Serializable
data class ListenRequest(
    @SerialName("track_id") val trackId: String,
    @SerialName("play_id") val playId: String,
    /** ISO 8601, UTC. */
    @SerialName("played_at") val playedAt: String,
)
