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
import com.henriquesebastiao.downtify.core.network.dto.LoudnessDto
import com.henriquesebastiao.downtify.core.network.dto.LyricsDto
import com.henriquesebastiao.downtify.core.network.dto.MeResponse
import com.henriquesebastiao.downtify.core.network.dto.SignInResponse
import com.henriquesebastiao.downtify.core.network.dto.PlaybackActivityRequest
import com.henriquesebastiao.downtify.core.network.dto.PlaylistDto
import com.henriquesebastiao.downtify.core.network.dto.CreatePlaylistRequest
import com.henriquesebastiao.downtify.core.network.dto.AddPlaylistTracksRequest
import com.henriquesebastiao.downtify.core.network.dto.PlaylistFavoriteRequest
import com.henriquesebastiao.downtify.core.network.dto.PlaylistFavoriteResponse
import com.henriquesebastiao.downtify.core.network.dto.PodcastEpisodeDto
import com.henriquesebastiao.downtify.core.network.dto.PodcastEpisodesDto
import com.henriquesebastiao.downtify.core.network.dto.PodcastPlaybackRequest
import com.henriquesebastiao.downtify.core.network.dto.PodcastShowDto
import com.henriquesebastiao.downtify.core.network.dto.ServerInfoDto
import com.henriquesebastiao.downtify.core.network.dto.SignInRequest
import com.henriquesebastiao.downtify.core.network.dto.AccountRequest
import com.henriquesebastiao.downtify.core.network.dto.Approval
import com.henriquesebastiao.downtify.core.network.dto.ResetRequest
import com.henriquesebastiao.downtify.core.network.dto.ResetConfirmation
import com.henriquesebastiao.downtify.core.network.dto.ResetResponse
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import com.henriquesebastiao.downtify.core.network.dto.PlaylistAudience
import com.henriquesebastiao.downtify.core.network.dto.PlaylistTitle
import com.henriquesebastiao.downtify.core.network.dto.PlaylistSharing
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * The server routes this app uses — only those in the mobile client contract
 * (`~/git/downtify/docs/mobile-client-contract.md`). Paths are relative so a
 * base URL with a path (a reverse proxy) works.
 */
interface DowntifyApi {
    @GET("api/server/info")
    suspend fun serverInfo(): ServerInfoDto

    @GET("api/auth/status")
    suspend fun authStatus(): AuthStatusDto

    @POST("api/auth/browser/phone")
    suspend fun browserLogin(@Body body: com.henriquesebastiao.downtify.core.network.dto.BrowserLoginRequest):
        com.henriquesebastiao.downtify.core.network.dto.BrowserLoginReply

    @POST("api/auth/password-reset/request")
    suspend fun requestReset(@Body body: ResetRequest): ResetResponse

    @POST("api/auth/password-reset/confirm")
    suspend fun confirmReset(@Body body: ResetConfirmation): ResetResponse

    @POST("api/auth/signup/username")
    suspend fun checkSignupUsername(@Body body: com.henriquesebastiao.downtify.core.network.dto.SignupUsername):
        com.henriquesebastiao.downtify.core.network.dto.SignupAvailability

    @POST("api/auth/signup/code")
    suspend fun sendSignupCode(@Body body: com.henriquesebastiao.downtify.core.network.dto.SignupEmail):
        com.henriquesebastiao.downtify.core.network.dto.SignupCodeResponse

    @POST("api/auth/signup")
    suspend fun signup(@Body body: AccountRequest): Approval

    @POST("api/auth/token")
    suspend fun signIn(@Body body: SignInRequest): SignInResponse

    @GET("api/v1/library")
    suspend fun library(
        @Query("since") since: Long,
        @Query("refresh") refresh: Boolean? = null,
    ): Response<LibraryPageDto>

    @GET("api/v1/playlists")
    @retrofit2.http.Headers("Cache-Control: no-cache")
    suspend fun playlists(): List<PlaylistDto>

    @POST("api/v1/playlists")
    suspend fun createPlaylist(@Body body: CreatePlaylistRequest): PlaylistDto

    @POST("api/v1/playlists/tracks")
    suspend fun addPlaylistTracks(@Body body: AddPlaylistTracksRequest): PlaylistDto

    @POST("api/v1/playlists/title")
    suspend fun changeTitle(@Body body: PlaylistTitle): PlaylistDto

    @PUT("api/v1/playlists/cover")
    suspend fun uploadCover(@Query("name") name: String, @Body image: RequestBody): JsonObject

    @DELETE("api/v1/playlists/cover")
    suspend fun resetCover(@Query("name") name: String): JsonObject

    @GET("api/v1/usernames")
    suspend fun playlistAudience(): PlaylistAudience

    @PUT("api/v1/playlists/visibility")
    suspend fun sharePlaylist(@Body body: PlaylistSharing): PlaylistSharing

    @PUT("api/v1/playlists/favorite")
    suspend fun setPlaylistFavorite(@Body body: PlaylistFavoriteRequest): PlaylistFavoriteResponse

    @GET("api/v1/likes")
    suspend fun likes(): LikesDto

    @PUT("api/v1/likes")
    suspend fun setLike(@Body body: LikeRequest): LikeResponse

    @GET("api/v1/tracks/{id}/lyrics")
    suspend fun lyrics(@Path("id") trackId: String): LyricsDto

    @GET("api/v1/tracks/{id}/loudness")
    suspend fun loudness(@Path("id") trackId: String): LoudnessDto

    @GET("api/me")
    suspend fun me(): MeResponse

    @POST("api/activity/playback")
    suspend fun reportPlayback(@Body body: PlaybackActivityRequest): Response<Unit>

    @POST("api/discover/listens")
    suspend fun reportListen(
        @Body body: ListenRequest,
        @retrofit2.http.Tag session: com.henriquesebastiao.downtify.core.network.session.Session? = null,
    ): Response<Unit>
}
