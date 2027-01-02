package com.henriquesebastiao.downtify.core.network

import com.henriquesebastiao.downtify.core.network.dto.AuthStatusDto
import com.henriquesebastiao.downtify.core.network.dto.BlockArtistRequest
import com.henriquesebastiao.downtify.core.network.dto.DiscoverArtistsDto
import com.henriquesebastiao.downtify.core.network.dto.DiscoverCollectionsDto
import com.henriquesebastiao.downtify.core.network.dto.DiscoverRequest
import com.henriquesebastiao.downtify.core.network.dto.LibraryPageDto
import com.henriquesebastiao.downtify.core.network.dto.LikeRequest
import com.henriquesebastiao.downtify.core.network.dto.LikeResponse
import com.henriquesebastiao.downtify.core.network.dto.LikesDto
import com.henriquesebastiao.downtify.core.network.dto.ListenRequest
import com.henriquesebastiao.downtify.core.network.dto.LyricsDto
import com.henriquesebastiao.downtify.core.network.dto.MeResponse
import com.henriquesebastiao.downtify.core.network.dto.PlaybackActivityRequest
import com.henriquesebastiao.downtify.core.network.dto.PlaylistDto
import com.henriquesebastiao.downtify.core.network.dto.PlaylistBatchesDto
import com.henriquesebastiao.downtify.core.network.dto.PodcastEpisodeDto
import com.henriquesebastiao.downtify.core.network.dto.PodcastEpisodesDto
import com.henriquesebastiao.downtify.core.network.dto.PodcastPlaybackRequest
import com.henriquesebastiao.downtify.core.network.dto.PodcastShowDto
import com.henriquesebastiao.downtify.core.network.dto.PrefetchRequestDto
import com.henriquesebastiao.downtify.core.network.dto.ServerInfoDto
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * The web app's own routes that a device may call: search and link resolving, previews, download
 * requests, the download queue, podcasts and Discover. They aren't versioned like `/api/v1`
 * (the contract only says devices may use them), so what they answer is read leniently.
 */
interface WebApi {
    @GET("api/playlists/batches")
    @retrofit2.http.Headers("Cache-Control: no-cache")
    suspend fun playlistBatches(): PlaylistBatchesDto

    @GET("api/finder/playlist-stats")
    suspend fun playlistStats(@Query("id") id: String): PlaylistStats

    @GET("api/finder/playlists")
    suspend fun searchPlaylists(@Query("query") query: String): JsonArray

    @GET("api/finder/search")
    suspend fun findArtists(@Query("query") query: String, @Query("limit") limit: Int): JsonObject

    @GET("api/finder/artist")
    suspend fun artistProfile(@Query("artist_id") id: String): JsonObject

    @GET("api/finder/artist/songs")
    suspend fun artistSongs(@Query("artist_id") id: String, @Query("name") name: String): JsonObject

    @GET("api/finder/artist/albums")
    suspend fun artistReleases(@Query("artist_id") id: String): JsonArray

    @GET("api/finder/album")
    suspend fun releaseTracks(@Query("album_id") id: String): JsonObject

    @GET("api/songs/search")
    suspend fun searchSongs(@Query("query") query: String): JsonArray

    /** Undocumented in the API reference, but in the server's code and allowed to devices. */
    @GET("api/albums/search")
    suspend fun searchAlbums(@Query("query") query: String, @Query("limit") limit: Int): JsonArray

    @GET("api/url/resolve")
    suspend fun resolve(@Query("url") url: String): JsonObject

    @POST("api/v1/import-audio")
    suspend fun importAudio(
        @retrofit2.http.Tag session: com.henriquesebastiao.downtify.core.network.session.Session,
        @Query("batch") batch: String,
        @Query("kind") kind: String,
        @Query("sid") spotifyId: String,
        @Query("position") position: Int?,
        @Query("name") filename: String,
        @Body audio: okhttp3.RequestBody,
    ): JsonObject

    /** Tracks like one track, from YouTube Music's radio mix (`GET /api/similar/tracks`). Needs no key. */
    @GET("api/similar/tracks")
    suspend fun similarTracks(
        @Query("artist") artist: String,
        @Query("track") track: String,
        @Query("limit") limit: Int,
    ): JsonObject

    /** Start caching a video's audio on the server without waiting for it. */
    @POST("api/stream/prefetch")
    suspend fun prefetchStream(@Body body: PrefetchRequestDto): Response<Unit>

    @POST("api/download/batch")
    suspend fun downloadBatch(@Body body: JsonObject): Response<Unit>

    @GET("api/me/storage")
    suspend fun accountStorage(): AccountStorage

    @POST("api/download/batch")
    suspend fun retryBatch(
        @retrofit2.http.Tag session: com.henriquesebastiao.downtify.core.network.session.Session,
        @Body body: JsonObject,
    ): Response<Unit>

    @GET("api/queue")
    suspend fun queue(@Query("mine") mine: Boolean = true): JsonArray

    @GET("api/podcasts/shows")
    suspend fun podcastShows(): List<PodcastShowDto>

    @GET("api/podcasts/shows/{id}/episodes")
    suspend fun podcastEpisodes(@Path("id") showId: Long): PodcastEpisodesDto

    /** Blocks until the server has the file: use a patient client. */
    @POST("api/podcasts/episodes/{id}/download")
    suspend fun downloadPodcastEpisode(@Path("id") episodeId: Long): PodcastEpisodeDto

    @PUT("api/podcasts/episodes/{id}/playback")
    suspend fun setPodcastPlayback(@Path("id") episodeId: Long, @Body body: PodcastPlaybackRequest): PodcastEpisodeDto

    /** Slow the first time: the server asks Deezer for the library's artists. Use a patient client. */
    @GET("api/discover/chart")
    suspend fun chart(@Query("limit") limit: Int): JsonObject

    @POST("api/discover")
    suspend fun discover(@Body body: DiscoverRequest): DiscoverArtistsDto

    @POST("api/discover/collections")
    suspend fun discoverCollections(@Body body: DiscoverRequest): DiscoverCollectionsDto

    @POST("api/discover/blocked")
    suspend fun blockArtist(@Body body: BlockArtistRequest): Response<Unit>

    @DELETE("api/discover/blocked")
    suspend fun unblockArtist(@Query("name") name: String): Response<Unit>
}

@kotlinx.serialization.Serializable
data class PlaylistStats(
    val fans: Long? = null,
    val duration: Long? = null,
    @kotlinx.serialization.SerialName("nb_tracks") val songs: Int? = null,
)

@kotlinx.serialization.Serializable
data class AccountStorage(
    val used: Long,
    val limit: Long?,
    val unlimited: Boolean,
    val source: String,
    val exceeded: Boolean,
)
